package pers.roinflam.structworkshop.library;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 缺失方块相关的命令（设计 15.4「命令」）：{@code /sw import} 的处理结果一行、{@code /sw missing <id> [apply]}、
 * {@code /sw importrule list|set|remove}。只接一个结构库实例、返回要发的几行话，命令注册在 {@link SwCommands}，
 * 测试里直接拿临时库调。
 *
 * <p>缺失方块原名可能带 {@code §}，显示时换成 {@code ?}，免得被当成格式码。
 */
public final class RemapCommands {
    private RemapCommands() {
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }

    /** 缺失方块原名的显示：去掉格式码符号。 */
    static String shown(String name) {
        return name.replace('§', '?');
    }

    private static boolean strip() {
        return SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
    }

    // ---- /sw import ----

    /** {@code /sw import <file>}：按记住的规则导入（只套现在能用的那几条），不改记忆表。 */
    public static CompletableFuture<CategoryCommands.Reply> importFile(Library lib, String file, String by) {
        Map<String, RemapRule> rules = lib.importRules().effective(strip());
        return lib.importExport().importFile(file, null, rules, by).thenApply(r -> {
            if (!r.ok()) {
                return CategoryCommands.Reply.fail(error(r));
            }
            List<Component> lines = new ArrayList<>();
            lines.add(tr("cmd.imported", file, r.id()));
            List<String> a = r.args();
            if (!"0".equals(a.get(0))) {
                lines.add(tr("msg.stripped_cmd", a.get(0)));
            }
            int replaced = Integer.parseInt(a.get(1)), voided = Integer.parseInt(a.get(2));
            int kept = Integer.parseInt(a.get(3));
            if (replaced + voided + kept > 0) {
                lines.add(tr("cmd.import_remap", replaced, voided, kept));
            }
            return new CategoryCommands.Reply(true, List.copyOf(lines));
        });
    }

    // ---- /sw missing ----

    /** 一种缺失方块：原名和格数。 */
    public record Kind(String name, long blocks) {
    }

    /** 数模板里每种缺失方块有多少格，按格数从多到少排，格数相同按名字排。 */
    public static List<Kind> count(SwTemplate t) {
        long[] per = new long[t.paletteSize()];
        int volume = (int) t.volume();
        for (int i = 0; i < volume; i++) {
            per[t.indexAt(i)]++;
        }
        Map<String, Long> byName = new LinkedHashMap<>();
        for (int p = 1; p < t.paletteSize(); p++) {
            if (t.missing(p)) {
                byName.merge(t.rawName(p), per[p], Long::sum);
            }
        }
        List<Kind> out = new ArrayList<>();
        byName.forEach((k, v) -> out.add(new Kind(k, v)));
        out.sort((a, b) -> a.blocks() != b.blocks() ? Long.compare(b.blocks(), a.blocks())
                : a.name().compareTo(b.name()));
        return out;
    }

    /** {@code /sw missing <id>}：列出这个结构里每种缺失方块和格数，以及记住的规则会怎么处理。 */
    public static CompletableFuture<CategoryCommands.Reply> missing(Library lib, String id) {
        LibraryStore.StoredItem it = lib.store().get(id);
        if (it == null || it.entry() == null) {
            return CompletableFuture.completedFuture(CategoryCommands.Reply.fail(tr("msg.not_found", id)));
        }
        String hash = it.fileHash();
        if (hash.isEmpty()) {
            return CompletableFuture.completedFuture(CategoryCommands.Reply.fail(tr("msg.template_missing", id)));
        }
        Map<String, RemapRule> all = lib.importRules().all();
        Map<String, RemapRule> usable = lib.importRules().effective(strip());
        CompletableFuture<CategoryCommands.Reply> out = new CompletableFuture<>();
        lib.io().execute(() -> {
            List<Kind> kinds;
            try {
                SwTemplate t = lib.templates().resolve(hash, id, false);
                if (t == null) {
                    throw new IOException("template " + hash + " not found");
                }
                kinds = count(t);
            } catch (IOException | RuntimeException e) {
                lib.main().execute(() -> out.complete(CategoryCommands.Reply.fail(tr("msg.io_error", id))));
                return;
            }
            lib.main().execute(() -> out.complete(missingReply(id, kinds, all, usable)));
        });
        return out;
    }

    static CategoryCommands.Reply missingReply(String id, List<Kind> kinds, Map<String, RemapRule> all,
                                               Map<String, RemapRule> usable) {
        if (kinds.isEmpty()) {
            return CategoryCommands.Reply.ok(tr("cmd.missing.none", id));
        }
        long total = 0;
        for (Kind k : kinds) {
            total += k.blocks();
        }
        List<Component> lines = new ArrayList<>();
        lines.add(tr("cmd.missing.header", id, kinds.size(), total));
        boolean any = false;
        for (Kind k : kinds) {
            RemapRule r = usable.get(k.name());
            Component what;
            if (r != null) {
                what = describe(r);
                any = true;
            } else if (all.containsKey(k.name())) {
                what = tr("cmd.missing.rule_unusable").withStyle(ChatFormatting.YELLOW);
            } else {
                what = tr("cmd.missing.no_rule").withStyle(ChatFormatting.GRAY);
            }
            lines.add(tr("cmd.missing.line", shown(k.name()), k.blocks(), what));
        }
        if (any) {
            lines.add(tr("cmd.missing.apply_hint", "/sw missing " + id + " apply").withStyle(ChatFormatting.GRAY));
        }
        return new CategoryCommands.Reply(true, List.copyOf(lines));
    }

    /** 一条规则的说明：「换成 X」或「清空」。 */
    static MutableComponent describe(RemapRule r) {
        return r.action() == RemapAction.VOID ? tr("cmd.importrule.void")
                : tr("cmd.importrule.replace", String.valueOf(r.to()));
    }

    /** {@code /sw missing <id> apply}：按记住的规则（只套现在能用的那几条）处理这个结构，不改记忆表。 */
    public static CompletableFuture<CategoryCommands.Reply> missingApply(Library lib, String id, String by) {
        Map<String, RemapRule> rules = lib.importRules().effective(strip());
        return lib.importExport().remapEntry(id, rules, by).thenApply(r -> {
            if (!r.ok()) {
                return CategoryCommands.Reply.fail(error(r));
            }
            List<String> a = r.args();
            if (r.entry() == null) {
                return CategoryCommands.Reply.ok(tr("cmd.missing.nothing", id, a.get(2)));
            }
            List<Component> lines = new ArrayList<>();
            lines.add(tr("cmd.missing.applied", id, a.get(0), a.get(1), a.get(2)));
            if (!"0".equals(a.get(3))) {
                lines.add(tr("msg.loot_overrides_dropped", a.get(3)));
            }
            return new CategoryCommands.Reply(true, List.copyOf(lines));
        });
    }

    /** 失败结果的一行；目标不合规时把原因的语言键翻成文字。 */
    static Component error(EntryOps.Result r) {
        if ("msg.remap_bad_target".equals(r.error()) && r.args().size() >= 3) {
            return tr("msg.remap_bad_target", shown(r.args().get(0)), r.args().get(1), tr(r.args().get(2)));
        }
        return tr(String.valueOf(r.error()), r.args().toArray());
    }

    // ---- /sw importrule ----

    /** {@code /sw importrule list}：按记下的先后列出，目标现在不能用的标出来。 */
    public static CategoryCommands.Reply ruleList(Library lib) {
        Map<String, RemapRule> all = lib.importRules().all();
        if (all.isEmpty()) {
            return CategoryCommands.Reply.ok(tr("cmd.importrule.empty"));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(tr("cmd.importrule.header", all.size()));
        boolean strip = strip();
        all.forEach((k, r) -> {
            MutableComponent line = tr("cmd.importrule.line", shown(k), describe(r));
            ImportRules.Bad bad = ImportRules.check(k, r, strip);
            if (bad != null) {
                line.append(" ").append(tr("cmd.importrule.unusable").withStyle(ChatFormatting.YELLOW));
            }
            lines.add(line);
        });
        return new CategoryCommands.Reply(true, List.copyOf(lines));
    }

    /**
     * {@code /sw importrule set <缺失方块 ID> <目标方块 ID | void>}：参数按空格切成两个词（带空格的原名用英文双引号括起来）。
     * 目标走和请求里一样的校验（设计 15.4），不过就不记。
     */
    public static CategoryCommands.Reply ruleSet(Library lib, String args) {
        List<String> w = CategoryCommands.words(args.trim());
        if (w.size() != 2) {
            return CategoryCommands.Reply.fail(tr("cmd.importrule.usage_set"));
        }
        String name = w.get(0);
        if (name.isEmpty() || name.length() > RemapRule.MAX_NAME) {
            return CategoryCommands.Reply.fail(tr("cmd.importrule.bad_name", RemapRule.MAX_NAME));
        }
        RemapRule rule;
        if (w.get(1).equals("void")) {
            rule = RemapRule.VOID;
        } else {
            ResourceLocation to = ResourceLocation.tryParse(w.get(1));
            if (to == null) {
                return CategoryCommands.Reply.fail(tr("cmd.importrule.bad_target", w.get(1),
                        tr("msg.remap_reason.no_block")));
            }
            rule = RemapRule.replace(to);
        }
        ImportRules.Bad bad = ImportRules.check(name, rule, strip());
        if (bad != null) {
            return CategoryCommands.Reply.fail(tr("cmd.importrule.bad_target", bad.target(), tr(bad.key())));
        }
        lib.importRules().set(name, rule);
        return CategoryCommands.Reply.ok(tr("cmd.importrule.set", shown(name), describe(rule)));
    }

    /** {@code /sw importrule remove <缺失方块 ID>}。 */
    public static CategoryCommands.Reply ruleRemove(Library lib, String args) {
        List<String> w = CategoryCommands.words(args.trim());
        if (w.size() != 1) {
            return CategoryCommands.Reply.fail(tr("cmd.importrule.usage_remove"));
        }
        String name = w.get(0);
        return lib.importRules().remove(name)
                ? CategoryCommands.Reply.ok(tr("cmd.importrule.removed", shown(name)))
                : CategoryCommands.Reply.fail(tr("cmd.importrule.not_found", shown(name)));
    }
}
