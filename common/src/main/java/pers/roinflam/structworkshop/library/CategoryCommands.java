package pers.roinflam.structworkshop.library;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * {@code /sw category list|add|remove|rename|merge|move}（设计 15.2「命令」）的解析和执行。只接一个结构库实例、
 * 返回要发的几行话，命令注册在 {@link SwCommands}，测试里直接拿临时库调。
 *
 * <p>名字按空格切词，带空格的名字用英文双引号括起来；{@code ""} 是一个空词，表示未分类（{@code merge} 的目标）。
 */
public final class CategoryCommands {
    public static final List<String> SUBS = List.of("add", "remove", "rename", "merge", "move");

    /** 执行结果：ok 时按成功发，否则按失败发；lines 一行一条。 */
    public record Reply(boolean ok, List<Component> lines) {
        static Reply ok(Component... lines) {
            return new Reply(true, List.of(lines));
        }

        static Reply fail(Component... lines) {
            return new Reply(false, List.of(lines));
        }
    }

    private CategoryCommands() {
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }

    /** 分类的显示名：未分类、自带分类按语言键，自建分类就是名字本身。 */
    static Component display(String key) {
        if (key.isEmpty()) {
            return tr("library.uncategorized");
        }
        if (CategoryKeys.knownPreset(key)) {
            return tr(CategoryKeys.presetLangKey(key));
        }
        return Component.literal(key);
    }

    /** 按空格切词；双引号里的空格不切，成对的引号中间什么都没有时算一个空词。 */
    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        boolean hadQuote = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
                hadQuote = true;
            } else if (ch == ' ' && !quoted) {
                if (cur.length() > 0 || hadQuote) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                hadQuote = false;
            } else {
                cur.append(ch);
            }
        }
        if (cur.length() > 0 || hadQuote) {
            out.add(cur.toString());
        }
        return out;
    }

    /** 带空格的名字加上引号（补全、提示里的命令用）。 */
    static String quote(String name) {
        return name.isEmpty() || name.contains(" ") ? "\"" + name + "\"" : name;
    }

    /**
     * 按界面的顺序列出分类和各自的结构个数：自带（开关关着时只列有结构的）→ 分类表 → 有结构在用、表里没有的
     * （按字符串顺序，提示改名）→ 未分类。
     */
    public static Reply list(Library lib) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (LibraryStore.StoredItem it : lib.store().items()) {
            StructureEntry e = it.entry();
            if (e != null) {
                counts.merge(CategoryKeys.shown(e.meta().category()), 1, Integer::sum);
            }
        }
        boolean presets = SwConfig.LIBRARY_PRESET_CATEGORIES.get();
        List<Component> rows = new ArrayList<>();
        for (String k : CategoryKeys.PRESETS) {
            int n = counts.getOrDefault(k, 0);
            if (presets || n > 0) {
                rows.add(line(display(k).copy().append(" (" + k + ")"), n));
            }
        }
        List<String> table = lib.categories().custom();
        for (String k : table) {
            rows.add(line(Component.literal(shownName(k)), counts.getOrDefault(k, 0)));
        }
        Set<String> extra = new TreeSet<>();
        for (String k : counts.keySet()) {
            if (!k.isEmpty() && !CategoryKeys.knownPreset(k) && !table.contains(k)) {
                extra.add(k);
            }
        }
        for (String k : extra) {
            rows.add(line(Component.literal(shownName(k)), counts.get(k)).append(tr("cmd.category.not_in_table")
                    .withStyle(ChatFormatting.GRAY)));
        }
        rows.add(line(display("").copy(), counts.getOrDefault("", 0)));
        List<Component> out = new ArrayList<>();
        out.add(tr("cmd.category.list_header", rows.size()));
        out.addAll(rows);
        return new Reply(true, out);
    }

    private static MutableComponent line(Component name, int n) {
        return tr("cmd.category.list_line", name, n);
    }

    /** 补全：表里的名字、自带分类、有结构在用的名字（带空格的加引号）。 */
    public static List<String> suggestions(Library lib, boolean withUncategorized) {
        Set<String> s = new LinkedHashSet<>(lib.categories().custom());
        s.addAll(CategoryKeys.PRESETS);
        for (LibraryStore.StoredItem it : lib.store().items()) {
            StructureEntry e = it.entry();
            if (e != null && !e.meta().category().isEmpty()) {
                s.add(e.meta().category());
            }
        }
        List<String> out = new ArrayList<>();
        for (String k : s) {
            out.add(quote(k));
        }
        if (withUncategorized) {
            out.add("\"\"");
        }
        return out;
    }

    /** 执行一个改表的子命令；text 是子命令后面的全部参数。 */
    public static Reply run(Library lib, String sub, String text, String by) {
        List<String> w = words(text);
        CategoryService svc = lib.categoryService();
        switch (sub) {
            case "add" -> {
                if (w.size() != 1) {
                    return usage(sub);
                }
                CategoryService.Outcome o = svc.apply(CategoryOp.CREATE, "", w.get(0), by);
                return switch (o.status()) {
                    case OK -> Reply.ok(tr("cmd.category.added", o.key()));
                    case EXISTS -> Reply.fail(CategoryKeys.knownPreset(o.key())
                            ? tr("cmd.category.exists_preset", display(o.key()))
                            : tr("cmd.category.exists", display(o.key())));
                    case FULL -> Reply.fail(tr("cmd.category.full", CategoryKeys.MAX_CUSTOM));
                    default -> Reply.fail(tr("cmd.category.invalid_name"));
                };
            }
            case "remove" -> {
                if (w.size() != 1) {
                    return usage(sub);
                }
                String key = w.get(0);
                if (fixed(key)) {
                    return Reply.fail(tr("cmd.category.fixed"));
                }
                CategoryService.Outcome o = svc.apply(CategoryOp.DELETE, key, "", by);
                return done(o, tr("cmd.category.removed", key, o.moved()), key);
            }
            case "rename" -> {
                if (w.size() != 2) {
                    return usage(sub);
                }
                String key = w.get(0);
                if (fixed(key)) {
                    return Reply.fail(tr("cmd.category.fixed"));
                }
                CategoryService.Outcome o = svc.apply(CategoryOp.RENAME, key, w.get(1), by);
                if (o.status() == CategoryStatus.EXISTS) {
                    String hint = "/" + SwCommands.shortRoot() + " category merge " + quote(key) + " "
                            + quote(o.key());
                    return Reply.fail(tr(CategoryKeys.knownPreset(o.key()) ? "cmd.category.rename_exists_preset"
                            : "cmd.category.rename_exists", display(o.key()), hint));
                }
                return done(o, tr("cmd.category.renamed", key, o.key(), o.moved()), key);
            }
            case "merge" -> {
                if (w.size() != 2) {
                    return usage(sub);
                }
                String key = w.get(0);
                if (fixed(key)) {
                    return Reply.fail(tr("cmd.category.fixed"));
                }
                CategoryService.Outcome o = svc.apply(CategoryOp.MERGE, key, w.get(1), by);
                if (o.status() == CategoryStatus.INVALID) {
                    return Reply.fail(tr("cmd.category.bad_target", display(w.get(1))));
                }
                return done(o, tr("cmd.category.merged", key, display(o.key()), o.moved()), key);
            }
            case "move" -> {
                if (w.size() != 2) {
                    return usage(sub);
                }
                String key = w.get(0);
                if (fixed(key)) {
                    return Reply.fail(tr("cmd.category.fixed"));
                }
                int pos;
                try {
                    pos = Integer.parseInt(w.get(1).strip());
                } catch (NumberFormatException e) {
                    pos = 0;
                }
                if (pos < 1) {
                    return Reply.fail(tr("cmd.category.bad_index"));
                }
                List<String> rest = new ArrayList<>(lib.categories().custom());
                rest.remove(key);
                String before = pos - 1 < rest.size() ? rest.get(pos - 1) : "";
                CategoryService.Outcome o = svc.apply(CategoryOp.MOVE, key, before, by);
                int at = lib.categories().custom().indexOf(key) + 1;
                return done(o, tr("cmd.category.moved", key, at), key);
            }
            default -> {
                return usage("add");
            }
        }
    }

    /** 未分类和自带分类不能改名、删除、挪位置，也不能被并走。 */
    private static boolean fixed(String key) {
        return key.isEmpty() || CategoryKeys.knownPreset(key);
    }

    private static Reply done(CategoryService.Outcome o, Component okLine, String key) {
        return switch (o.status()) {
            case OK -> Reply.ok(okLine);
            case PARTIAL -> new Reply(true, List.of(okLine, tr("cmd.category.partial", o.failed())
                    .withStyle(ChatFormatting.YELLOW)));
            case NOT_FOUND -> Reply.fail(tr("cmd.category.not_found", key));
            case FULL -> Reply.fail(tr("cmd.category.full", CategoryKeys.MAX_CUSTOM));
            default -> Reply.fail(tr("cmd.category.invalid_name"));
        };
    }

    private static Reply usage(String sub) {
        return Reply.fail(tr("cmd.category.usage", Component.literal("/" + SwCommands.shortRoot() + " category " + sub
                + " ").append(tr("cmd.category.syntax." + sub))));
    }

    /** 旧版本留下的名字可能带 {@code §}，聊天栏会把它当格式码画；显示时换成问号，键本身不动。 */
    private static String shownName(String k) {
        return k.replace('§', '?');
    }
}
