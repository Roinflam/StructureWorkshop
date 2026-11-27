package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;

/** /sw native 下改间距、权重、开关这一类的子命令（17.8、18.7）。 */
public final class NativeCommands {
    // 改过的池算在用到它的结构上，和界面清单的「已修改」一致
    private static final int OWN_MODIFIED = NativeStructureSummary.FLAG_MODIFIED
            | NativeStructureSummary.FLAG_POOLS_MODIFIED;
    private static final int PAGE_ROWS = 12;
    private static final long CONFIRM_MS = 10_000L;
    private static final Map<String, Long> resetAllAsked = new HashMap<>();

    private NativeCommands() {
    }

    private static final SuggestionProvider<CommandSourceStack> SETS = (c, b) -> {
        OverridesModule.Runtime rt = OverridesModule.runtime();
        return SharedSuggestionProvider.suggestResource(
                rt == null ? Stream.empty() : rt.baseline().sets().keySet().stream(), b);
    };
    private static final SuggestionProvider<CommandSourceStack> STRUCTURES = (c, b) -> {
        OverridesModule.Runtime rt = OverridesModule.runtime();
        return SharedSuggestionProvider.suggestResource(
                rt == null ? Stream.empty() : rt.baseline().structures().keySet().stream(), b);
    };

    private static SuggestionProvider<CommandSourceStack> paths(NativeKind kind, boolean withWeights) {
        return (c, b) -> {
            List<String> out = new ArrayList<>();
            for (OverridePaths.PathInfo p : OverridePaths.all(kind)) {
                if (!p.path().equals(OverridePaths.WEIGHTS)) {
                    out.add(p.path());
                }
            }
            if (kind == NativeKind.STRUCTURE) {
                out.add("biomes");
            }
            OverridesModule.Runtime rt = OverridesModule.runtime();
            if (withWeights && kind == NativeKind.SET && rt != null) {
                BaselineData.SetBase sb = rt.baseline().sets().get(ResourceLocationArgument.getId(c, "id"));
                if (sb != null) {
                    sb.members().forEach(m -> out.add(OverridePaths.WEIGHTS + "." + m.structure()));
                }
            }
            return SharedSuggestionProvider.suggest(out, b);
        };
    }

    private static boolean can(CommandSourceStack s, Perm p) {
        return SwPermissions.has(s, p);
    }

    public static void register(LiteralArgumentBuilder<CommandSourceStack> natives, CommandBuildContext ctx) {
        natives.then(Commands.literal("status").requires(s -> can(s, Perm.VIEW)).executes(NativeCommands::status));
        natives.then(Commands.literal("list").requires(s -> can(s, Perm.VIEW))
                .executes(c -> list(c, ""))
                .then(Commands.argument("filter", StringArgumentType.greedyString())
                        .executes(c -> list(c, StringArgumentType.getString(c, "filter")))));
        natives.then(Commands.literal("info").requires(s -> can(s, Perm.VIEW))
                .then(Commands.literal("set").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(SETS).executes(c -> info(c, NativeKind.SET))))
                .then(Commands.literal("structure").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(STRUCTURES).executes(c -> info(c, NativeKind.STRUCTURE)))));
        natives.then(Commands.literal("get").requires(s -> can(s, Perm.VIEW))
                .then(getNode("set", NativeKind.SET, SETS))
                .then(getNode("structure", NativeKind.STRUCTURE, STRUCTURES)));
        natives.then(Commands.literal("set").requires(s -> can(s, Perm.EDIT))
                .then(Commands.literal("set").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(SETS)
                        .then(Commands.literal("weight").then(Commands.argument("structure", ResourceLocationArgument.id())
                                .suggests(memberSuggestions())
                                .then(Commands.argument("value", StringArgumentType.word())
                                        .executes(NativeCommands::setWeight))))
                        .then(setPath(NativeKind.SET))))
                .then(Commands.literal("structure").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests(STRUCTURES).then(setPath(NativeKind.STRUCTURE)))));
        natives.then(Commands.literal("enable").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("ids", StringArgumentType.greedyString()).suggests(STRUCTURES)
                        .executes(c -> enable(c, true))));
        natives.then(Commands.literal("disable").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("ids", StringArgumentType.greedyString()).suggests(STRUCTURES)
                        .executes(c -> enable(c, false))));
        natives.then(Commands.literal("reset").requires(s -> can(s, Perm.EDIT))
                .then(resetNode("set", NativeKind.SET, SETS))
                .then(resetNode("structure", NativeKind.STRUCTURE, STRUCTURES))
                .then(Commands.literal("all").requires(s -> can(s, Perm.ADMIN)).executes(NativeCommands::resetAll)));
        natives.then(Commands.literal("scale").requires(s -> can(s, Perm.VIEW))
                .executes(NativeCommands::scaleShow)
                .then(Commands.argument("k", FloatArgumentType.floatArg(0.25f, 8f)).requires(s -> can(s, Perm.ADMIN))
                        .executes(c -> global(c, "spacing.scale",
                                new JsonPrimitive(OverridePaths.roundGlobalScale(FloatArgumentType.getFloat(c, "k"))))))
                .then(scaleSwitch("own", "spacing.own"))
                .then(scaleSwitch("rings", "spacing.rings"))
                .then(scaleSwitch("approximate", "spacing.approximate")));
        natives.then(Commands.literal("locate").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", ResourceLocationArgument.id()).suggests(STRUCTURES)
                        .executes(NativeCommands::locate)));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> getNode(String lit, NativeKind kind,
                                                                  SuggestionProvider<CommandSourceStack> ids) {
        return Commands.literal(lit).then(Commands.argument("id", ResourceLocationArgument.id()).suggests(ids)
                .then(Commands.argument("path", StringArgumentType.greedyString()).suggests(paths(kind, true))
                        .executes(c -> get(c, kind))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> setPath(NativeKind kind) {
        return Commands.argument("path", StringArgumentType.word()).suggests(paths(kind, false))
                .then(Commands.argument("value", StringArgumentType.greedyString())
                        .executes(c -> set(c, kind)));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> resetNode(String lit, NativeKind kind,
                                                                    SuggestionProvider<CommandSourceStack> ids) {
        return Commands.literal(lit).then(Commands.argument("id", ResourceLocationArgument.id()).suggests(ids)
                .executes(c -> reset(c, kind, ""))
                .then(Commands.argument("path", StringArgumentType.greedyString()).suggests(paths(kind, true))
                        .executes(c -> reset(c, kind, StringArgumentType.getString(c, "path")))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> scaleSwitch(String lit, String path) {
        return Commands.literal(lit).requires(s -> can(s, Perm.ADMIN))
                .then(Commands.argument("value", BoolArgumentType.bool())
                        .executes(c -> global(c, path, new JsonPrimitive(BoolArgumentType.getBool(c, "value")))));
    }

    private static SuggestionProvider<CommandSourceStack> memberSuggestions() {
        return (c, b) -> {
            OverridesModule.Runtime rt = OverridesModule.runtime();
            BaselineData.SetBase sb = rt == null ? null
                    : rt.baseline().sets().get(ResourceLocationArgument.getId(c, "id"));
            return SharedSuggestionProvider.suggestResource(
                    sb == null ? Stream.empty() : sb.members().stream().map(BaselineData.Member::structure), b);
        };
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }

    private static @Nullable OverridesModule.Runtime runtime(CommandSourceStack src) {
        OverridesModule.Runtime rt = OverridesModule.runtime();
        if (rt == null) {
            Replies.fail(src, tr("native.cmd.unavailable", tr("native.reason.0")));
        }
        return rt;
    }

    private static @Nullable OverridesModule.Runtime writable(CommandSourceStack src) {
        OverridesModule.Runtime rt = runtime(src);
        if (rt != null && !rt.store.available()) {
            Replies.fail(src, tr("native.cmd.unavailable", reason(rt.reason())));
            return null;
        }
        if (rt != null && rt.store.writeBlocked()) {
            Replies.fail(src, tr("native.cmd.unavailable", tr("native.reason.write_blocked")));
            return null;
        }
        return rt;
    }

    private static Component reason(byte code) {
        return tr("native.reason." + Math.max(0, Math.min(5, code)));
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = runtime(src);
        if (rt == null) {
            return 0;
        }
        NativeCatalog cat = new NativeCatalog(rt);
        if (rt.available()) {
            Replies.ok(src, tr(rt.partial() ? "native.status.partial" : "native.status.ok"));
        } else {
            Replies.ok(src, tr("native.status.off", reason(rt.reason())));
        }
        Replies.line(src, tr("native.status.counts", cat.editedCount(), cat.disabledCount(),
                rt.baseline().structures().size(), rt.baseline().sets().size()));
        if (rt.store.anyPendingRestart()) {
            Replies.line(src, tr("native.status.restart").withStyle(ChatFormatting.YELLOW));
        }
        int orphans = cat.orphans().size();
        if (orphans > 0) {
            Replies.line(src, tr("native.status.orphans", orphans).withStyle(ChatFormatting.GRAY));
        }
        String brokenName = rt.store.brokenFileName();
        if (rt.store.writeBlocked()) {
            Replies.line(src, tr("native.status.write_blocked").withStyle(ChatFormatting.RED));
        } else if (rt.store.readFailed()) {
            Replies.line(src, tr("native.status.read_failed", String.valueOf(brokenName)).withStyle(ChatFormatting.RED));
        } else if (rt.store.loadedBroken()) {
            Replies.line(src, tr("native.status.broken", String.valueOf(brokenName)).withStyle(ChatFormatting.RED));
        }
        for (String w : rt.store.loadWarnings()) {
            Replies.line(src, Component.literal(w).withStyle(ChatFormatting.GRAY));
        }
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c, String filter) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = runtime(src);
        if (rt == null) {
            return 0;
        }
        NativeCatalog cat = new NativeCatalog(rt);
        Map<ResourceLocation, NativeSetSummary> sets = cat.setSummaryMap();
        String ns = null, text = null;
        boolean modified = false, disabled = false, replaced = false;
        int page = 1;
        List<String> kept = new ArrayList<>();
        for (String t : filter.trim().split("\\s+")) {
            if (t.isEmpty()) {
                continue;
            }
            String lt = t.toLowerCase(Locale.ROOT);
            if (lt.startsWith("mod:")) {
                ns = lt.substring(4);
            } else if (lt.equals("modified")) {
                modified = true;
            } else if (lt.equals("disabled")) {
                disabled = true;
            } else if (lt.equals("replaced")) {
                replaced = true;
            } else if (lt.matches("\\d{1,4}")) {
                page = Math.max(1, Integer.parseInt(lt));
                continue;
            } else {
                text = lt;
            }
            kept.add(t);
        }
        List<NativeStructureSummary> rows = new ArrayList<>();
        String needle = text;
        for (NativeStructureSummary s : cat.structureSummaries()) {
            if (ns != null && !s.id().getNamespace().equals(ns)) {
                continue;
            }
            if (modified && (s.flags() & OWN_MODIFIED) == 0
                    && s.sets().stream().noneMatch(id -> sets.containsKey(id)
                    && (sets.get(id).flags() & NativeSetSummary.FLAG_MODIFIED) != 0)) {
                continue;
            }
            if (disabled && s.enabled()) {
                continue;
            }
            if (replaced && s.replacedBy().isEmpty()) {
                continue;
            }
            if (needle != null && !s.id().toString().contains(needle)
                    && s.sets().stream().noneMatch(id -> id.toString().contains(needle))) {
                continue;
            }
            rows.add(s);
        }
        int pages = Math.max(1, (rows.size() + PAGE_ROWS - 1) / PAGE_ROWS);
        page = Math.min(page, pages);
        Replies.ok(src, tr("native.list.header", rows.size(), page, pages));
        for (int i = (page - 1) * PAGE_ROWS; i < Math.min(rows.size(), page * PAGE_ROWS); i++) {
            Replies.line(src, row(rows.get(i), sets));
        }
        if (pages > 1) {
            String base = "/sw native list " + String.join(" ", kept);
            MutableComponent nav = Component.empty();
            if (page > 1) {
                nav.append(link(tr("native.list.prev"), (base + " " + (page - 1)).replaceAll("\\s+", " ")));
                nav.append(" ");
            }
            if (page < pages) {
                nav.append(link(tr("native.list.next"), (base + " " + (page + 1)).replaceAll("\\s+", " ")));
            }
            Replies.line(src, nav);
        }
        return rows.size();
    }

    private static Component row(NativeStructureSummary s, Map<ResourceLocation, NativeSetSummary> sets) {
        MutableComponent name = Component.literal(s.id().toString()).withStyle(st -> st
                .withColor(s.enabled() ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,
                        "/sw native info structure " + s.id()))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, tr("native.list.hover"))));
        MutableComponent line = Component.empty().append(name).append(Component.literal(" · ").withStyle(ChatFormatting.GRAY));
        if (s.sets().isEmpty()) {
            line.append(tr("native.list.no_set").withStyle(ChatFormatting.GRAY));
        } else {
            NativeSetSummary set = sets.get(s.sets().get(0));
            line.append(Component.literal(s.sets().get(0).getPath()).withStyle(ChatFormatting.GRAY));
            if (set != null && set.effSpacing() > 0) {
                line.append(Component.literal(" " + set.effSpacing() + " / " + set.effSeparation())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if ((s.flags() & OWN_MODIFIED) != 0) {
            line.append(Component.literal(" ").append(tr("native.list.modified").withStyle(ChatFormatting.AQUA)));
        }
        if (!s.enabled()) {
            line.append(Component.literal(" ").append(tr("native.list.disabled").withStyle(ChatFormatting.RED)));
        }
        if (!s.replacedBy().isEmpty()) {
            line.append(Component.literal(" → " + s.replacedBy()).withStyle(ChatFormatting.GOLD));
        }
        return line;
    }

    private static Component link(Component text, String command) {
        return Component.literal("[").append(text).append("]").withStyle(st -> st.withColor(ChatFormatting.GREEN)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command.trim())));
    }

    private static int info(CommandContext<CommandSourceStack> c, NativeKind kind) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = runtime(src);
        if (rt == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        JsonObject d = new NativeCatalog(rt).detail(kind, id);
        if (d == null) {
            Replies.fail(src, tr("msg.not_found", id.toString()));
            return 0;
        }
        Replies.ok(src, tr(kind == NativeKind.SET ? "native.info.set" : "native.info.structure", id.toString(),
                NativeCatalog.modName(id.getNamespace())));
        if (d.has("orphan")) {
            Replies.line(src, tr("native.info.orphan").withStyle(ChatFormatting.GRAY));
        }
        if (kind == NativeKind.SET && d.has("placement")) {
            Replies.line(src, tr("native.info.placement", d.get("placementType").getAsString(),
                    d.get("placement").getAsString()));
        }
        boolean setWeightChanged = false;
        if (kind == NativeKind.STRUCTURE && d.has("klass")) {
            Replies.line(src, tr("native.info.klass", d.get("type").getAsString(),
                    tr("content.klass." + d.get("klass").getAsString())));
            JsonArray sets = d.getAsJsonArray("sets");
            if (sets.isEmpty()) {
                Replies.line(src, tr("native.list.no_set").withStyle(ChatFormatting.GRAY));
            }
            NativeStructureSummary sum = new NativeCatalog(rt).structureSummary(rt.baseline().structures().get(id),
                    rt.store.data());
            if (!sets.isEmpty()) {
                // 权重记在结构集上：结构本身「没有修改」时集上的权重也可能改过，默认值和当前值分开写
                int defWeight = 0, defTotal = 0;
                BaselineData.SetBase sb = rt.baseline().sets().get(ResourceLocation.parse(sets.get(0).getAsString()));
                if (sb != null) {
                    for (BaselineData.Member m : sb.members()) {
                        defTotal += m.weight();
                        if (m.structure().equals(id)) {
                            defWeight = m.weight();
                        }
                    }
                }
                setWeightChanged = sb != null && (defWeight != sum.weight() || defTotal != sum.weightTotal());
                Replies.line(src, setWeightChanged
                        ? tr("native.info.in_set_changed", sets.get(0).getAsString(), sum.weight(), sum.weightTotal(),
                                defWeight, defTotal)
                        : tr("native.info.in_set", sets.get(0).getAsString(), sum.weight(), sum.weightTotal()));
            }
            for (int i = 1; i < sets.size(); i++) {
                Replies.line(src, tr("native.info.in_set_more", sets.get(i).getAsString()));
            }
        }
        Replies.line(src, tr("native.info.default", flatText(d.getAsJsonObject("default"))));
        JsonObject eff = d.getAsJsonObject("effective");
        if (eff.size() > 0) {
            Replies.line(src, tr("native.info.effective", flatText(eff)));
        }
        JsonObject later = d.getAsJsonObject("afterRestart");
        if (later != null && later.size() > 0) {
            Replies.line(src, tr("native.info.after_restart", flatText(later)).withStyle(ChatFormatting.YELLOW));
        }
        JsonObject ov = d.getAsJsonObject("override");
        Replies.line(src, ov.size() > 0 ? tr("native.info.override", flatText(ov)).withStyle(ChatFormatting.AQUA)
                : setWeightChanged ? tr("native.info.not_modified_own") : tr("native.info.not_modified"));
        JsonArray restart = d.getAsJsonArray("restartPending");
        if (!restart.isEmpty()) {
            Replies.line(src, tr("native.info.restart", joined(restart)).withStyle(ChatFormatting.YELLOW));
        }
        for (JsonElement w : d.getAsJsonArray("warnings")) {
            Replies.line(src, Component.literal(w.getAsString()).withStyle(ChatFormatting.GRAY));
        }
        return 1;
    }

    private static String joined(JsonArray a) {
        List<String> out = new ArrayList<>();
        a.forEach(e -> out.add(e.getAsString()));
        return String.join(", ", out);
    }

    private static String flatText(JsonObject o) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            JsonElement v = e.getValue();
            parts.add(e.getKey() + " = " + (v.isJsonPrimitive() ? v.getAsJsonPrimitive().getAsString() : v.toString()));
        }
        String s = String.join(", ", parts);
        return s.length() > 1500 ? s.substring(0, 1500) + "…" : s;
    }

    private static int get(CommandContext<CommandSourceStack> c, NativeKind kind) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = runtime(src);
        if (rt == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        String path = StringArgumentType.getString(c, "path").trim();
        JsonObject d = new NativeCatalog(rt).detail(kind, id);
        if (d == null) {
            Replies.fail(src, tr("msg.not_found", id.toString()));
            return 0;
        }
        JsonElement ov = d.getAsJsonObject("override").get(path);
        JsonElement eff = d.getAsJsonObject("effective").get(path);
        JsonElement def = d.getAsJsonObject("default").get(path);
        if (ov == null && eff == null && def == null && OverridePaths.find(kind, path) == null
                && !path.startsWith(OverridePaths.WEIGHTS + ".")) {
            Replies.fail(src, tr("native.cmd.bad_path", path));
            return 0;
        }
        Replies.ok(src, tr("native.get", id.toString(), path, text(ov != null ? ov : eff != null ? eff : def),
                text(def), ov != null ? tr("native.get.modified") : tr("native.get.default")));
        return 1;
    }

    private static String text(@Nullable JsonElement e) {
        if (e == null || e.isJsonNull()) {
            return "-";
        }
        return e.isJsonPrimitive() ? e.getAsJsonPrimitive().getAsString() : e.toString();
    }

    private static int set(CommandContext<CommandSourceStack> c, NativeKind kind) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = writable(src);
        if (rt == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        String path = StringArgumentType.getString(c, "path");
        String raw = StringArgumentType.getString(c, "value").trim();
        JsonObject ch = new JsonObject();
        if (kind == NativeKind.STRUCTURE && path.equals("biomes")) {
            if (!biomeChange(rt, id, raw, ch)) {
                Replies.fail(src, tr("native.cmd.biomes_usage"));
                return 0;
            }
        } else {
            OverridePaths.PathInfo info = OverridePaths.find(kind, path);
            if (info == null || path.equals(OverridePaths.WEIGHTS)) {
                Replies.fail(src, tr("native.cmd.bad_path", path));
                return 0;
            }
            JsonElement v = parseValue(info, raw);
            if (v == null) {
                Replies.fail(src, tr("msg.bad_value", raw));
                return 0;
            }
            ch.add(path, v);
        }
        return submit(src, rt, kind, id, ch);
    }

    private static int setWeight(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = writable(src);
        if (rt == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        ResourceLocation member = ResourceLocationArgument.getId(c, "structure");
        String raw = StringArgumentType.getString(c, "value");
        JsonObject ch = new JsonObject();
        if (raw.equals("default") || raw.equals("null")) {
            ch.add(OverridePaths.WEIGHTS + "." + member, JsonNull.INSTANCE);
        } else {
            try {
                ch.addProperty(OverridePaths.WEIGHTS + "." + member, Integer.parseInt(raw));
            } catch (NumberFormatException e) {
                Replies.fail(src, tr("msg.bad_value", raw));
                return 0;
            }
        }
        return submit(src, rt, NativeKind.SET, id, ch);
    }

    // biomes add <群系或 #标签...> / biomes remove <...>：在现有的列表上追加
    private static boolean biomeChange(OverridesModule.Runtime rt, ResourceLocation id, String raw, JsonObject ch) {
        String[] parts = raw.split("\\s+");
        if (parts.length < 2 || !(parts[0].equals("add") || parts[0].equals("remove"))) {
            return false;
        }
        String path = "biomes." + parts[0];
        JsonElement cur = rt.store.recordJson(NativeKind.STRUCTURE, id).get(path);
        Set<String> items = new LinkedHashSet<>();
        if (cur != null && cur.isJsonArray()) {
            cur.getAsJsonArray().forEach(e -> items.add(e.getAsString()));
        }
        for (int i = 1; i < parts.length; i++) {
            items.add(parts[i]);
        }
        JsonArray a = new JsonArray();
        items.forEach(a::add);
        ch.add(path, a);
        return true;
    }

    public static @Nullable JsonElement parseValue(OverridePaths.PathInfo info, String raw) {
        if (raw.equals("null") || raw.equals("default") || raw.equals("follow")) {
            return JsonNull.INSTANCE;
        }
        try {
            return switch (info.kind()) {
                case INT -> new JsonPrimitive(Long.parseLong(raw));
                case FLOAT -> new JsonPrimitive(Double.parseDouble(raw));
                case BOOL -> raw.equals("true") ? new JsonPrimitive(true)
                        : raw.equals("false") ? new JsonPrimitive(false) : null;
                case ENUM, STRING -> new JsonPrimitive(raw);
                case STRING_LIST, ID_LIST -> {
                    if (raw.startsWith("[")) {
                        JsonElement e = JsonParser.parseString(raw);
                        yield e.isJsonArray() ? e : null;
                    }
                    JsonArray a = new JsonArray();
                    for (String s : raw.split("[\\s,]+")) {
                        if (!s.isEmpty()) {
                            a.add(s);
                        }
                    }
                    yield a;
                }
                case JSON_OBJECT -> {
                    JsonElement e = JsonParser.parseString(raw);
                    yield e.isJsonObject() ? e : null;
                }
                default -> null;
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int submit(CommandSourceStack src, OverridesModule.Runtime rt, NativeKind kind,
                              ResourceLocation id, JsonObject ch) {
        ServerPlayer by = src.getEntity() instanceof ServerPlayer p ? p : null;
        EditResult r = rt.store.submit(by, kind, id, 0, true, ch);
        return report(src, r, String.join(", ", ch.keySet()));
    }

    private static int report(CommandSourceStack src, EditResult r, String paths) {
        switch (r.status()) {
            case OK, MERGED -> {
                Replies.ok(src, tr("native.cmd.saved", paths));
                if (!r.restartPaths().isEmpty()) {
                    Replies.line(src, tr("native.cmd.restart", String.join(", ", r.restartPaths()))
                            .withStyle(ChatFormatting.YELLOW));
                    // 倍率只有一部分结构集要等重启，单说「重启后生效」会让人以为全部都要
                    if (r.restartPaths().contains("spacing.scale")) {
                        Replies.line(src, tr("native.cmd.restart_scale").withStyle(ChatFormatting.YELLOW));
                    }
                }
                return 1;
            }
            case INVALID -> {
                Replies.fail(src, tr("native.cmd.invalid"));
                for (FieldError e : r.errors()) {
                    Replies.line(src, Component.literal(e.path().isEmpty() ? "" : e.path() + ": ")
                            .append(Component.translatable(e.langKey(), e.args().toArray()))
                            .withStyle(ChatFormatting.RED));
                }
            }
            case DENIED -> Replies.fail(src, tr("msg.no_permission"));
            case NOT_FOUND -> Replies.fail(src, tr("native.cmd.not_found"));
            case UNAVAILABLE -> {
                OverridesModule.Runtime rt = OverridesModule.runtime();
                Replies.fail(src, tr("native.cmd.unavailable", tr(rt != null && rt.store.writeBlocked()
                        ? "native.reason.write_blocked" : "native.reason.0")));
            }
            default -> Replies.fail(src, tr("native.cmd.failed", r.status().name()));
        }
        return 0;
    }

    private static int enable(CommandContext<CommandSourceStack> c, boolean on) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = writable(src);
        if (rt == null) {
            return 0;
        }
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        for (String t : StringArgumentType.getString(c, "ids").trim().split("\\s+")) {
            if (t.equals("*")) {
                ids.addAll(rt.baseline().structures().keySet());
            } else if (t.startsWith("mod:")) {
                String ns = t.substring(4);
                rt.baseline().structures().keySet().stream().filter(id -> id.getNamespace().equals(ns))
                        .forEach(ids::add);
            } else if (!t.isEmpty()) {
                ResourceLocation id = ResourceLocation.tryParse(t);
                if (id == null || !rt.baseline().structures().containsKey(id)) {
                    Replies.fail(src, tr("msg.not_found", t));
                    return 0;
                }
                ids.add(id);
            }
        }
        ServerPlayer by = src.getEntity() instanceof ServerPlayer p ? p : null;
        int done = 0;
        for (ResourceLocation id : ids) {
            NativeEditStatus s = NativeNet.setEnabled(rt, by, id, on).status();
            if (s == NativeEditStatus.OK || s == NativeEditStatus.MERGED) {
                done++;
            }
        }
        Replies.ok(src, tr(on ? "native.cmd.enabled" : "native.cmd.disabled", done));
        return done;
    }

    private static int reset(CommandContext<CommandSourceStack> c, NativeKind kind, String path) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = writable(src);
        if (rt == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        ServerPlayer by = src.getEntity() instanceof ServerPlayer p ? p : null;
        if (!NativeNet.reset(rt, by, kind, id, path.trim())) {
            Replies.fail(src, tr("native.cmd.nothing_to_reset", id.toString()));
            return 0;
        }
        Replies.ok(src, tr(path.isBlank() ? "native.cmd.reset" : "native.cmd.reset_path", id.toString(), path.trim()));
        return 1;
    }

    private static int resetAll(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = writable(src);
        if (rt == null) {
            return 0;
        }
        String who = src.getTextName();
        long now = System.currentTimeMillis();
        Long asked = resetAllAsked.get(who);
        int n = new NativeCatalog(rt).editedCount();
        if (asked == null || now - asked > CONFIRM_MS) {
            resetAllAsked.put(who, now);
            Replies.ok(src, tr("native.reset_all.confirm", n).append(" ")
                    .append(link(tr("native.reset_all.button"), "/sw native reset all")));
            return 0;
        }
        resetAllAsked.remove(who);
        rt.store.resetAll();
        Replies.ok(src, tr("native.reset_all.done", n));
        if (rt.store.anyPendingRestart()) {
            Replies.line(src, tr("native.status.restart").withStyle(ChatFormatting.YELLOW));
        }
        return 1;
    }

    private static int scaleShow(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = runtime(src);
        if (rt == null) {
            return 0;
        }
        OverridesSnapshot d = rt.store.data();
        OverridesSnapshot.Global g = d.global();
        int perSet = 0, notAffected = 0;
        for (OverridesSnapshot.SetRecord r : d.sets().values()) {
            if (r.scale() != null) {
                perSet++;
                if (r.scale() == 1f) {
                    notAffected++;
                }
            }
        }
        Replies.ok(src, tr("native.scale.show", String.format(Locale.ROOT, "%.2f", g.scale())));
        Replies.line(src, tr("native.scale.switches", yes(g.own()), yes(g.rings()), yes(g.approximate())));
        Replies.line(src, tr("native.scale.sets", notAffected, perSet - notAffected));
        for (String mod : new NativeCatalog(rt).global().sameKindMods()) {
            Replies.line(src, tr("native.scale.same_kind", mod).withStyle(ChatFormatting.YELLOW));
        }
        return 1;
    }

    private static Component yes(boolean b) {
        return tr(b ? "native.scale.on" : "native.scale.off");
    }

    private static int global(CommandContext<CommandSourceStack> c, String path, JsonElement v) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = writable(src);
        if (rt == null) {
            return 0;
        }
        JsonObject ch = new JsonObject();
        ch.add(path, v);
        return submit(src, rt, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, ch);
    }

    private static int locate(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        OverridesModule.Runtime rt = runtime(src);
        if (rt == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "id");
        NativeLocate.Result now = NativeLocate.find(rt, src.getLevel(), BlockPos.containing(src.getPosition()), id,
                r -> sendLocate(src, r));
        if (now == null) {
            // 转到之后几个 tick 里搜，结果到时再发
            return 1;
        }
        sendLocate(src, now);
        return now.found() ? 1 : 0;
    }

    private static void sendLocate(CommandSourceStack src, NativeLocate.Result r) {
        for (int i = 0; i < r.lines().size(); i++) {
            if (i == 0 && !r.found()) {
                Replies.fail(src, r.lines().get(0));
            } else if (i == 0) {
                Replies.ok(src, r.lines().get(0));
            } else {
                Replies.line(src, r.lines().get(i));
            }
        }
    }
}
