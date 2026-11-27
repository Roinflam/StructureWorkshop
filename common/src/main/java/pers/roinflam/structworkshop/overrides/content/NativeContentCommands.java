package pers.roinflam.structworkshop.overrides.content;

import com.google.gson.JsonElement;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;

/** /sw native 下模板、顶替、样品的子命令，和 NativeCommands 挂在同一个节点上。 */
public final class NativeContentCommands {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_ROWS = 40;

    private NativeContentCommands() {
    }

    private static final SuggestionProvider<CommandSourceStack> STRUCTURES = (c, b) ->
            SharedSuggestionProvider.suggestResource(c.getSource().registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .keySet().stream().filter(id -> !id.getNamespace().equals(SwIds.MODID)), b);

    private static final SuggestionProvider<CommandSourceStack> TEMPLATES = (c, b) ->
            SharedSuggestionProvider.suggestResource(c.getSource().getServer().getStructureManager().listTemplates(), b);

    private static final SuggestionProvider<CommandSourceStack> ENTRIES = (c, b) -> {
        Library lib = LibraryModule.current();
        return SharedSuggestionProvider.suggest(lib == null ? Stream.<String>empty()
                : lib.store().items().stream().map(it -> it.id), b);
    };

    private static final SuggestionProvider<CommandSourceStack> ENTRIES_OR_NONE = (c, b) -> {
        Library lib = LibraryModule.current();
        Stream<String> ids = lib == null ? Stream.empty() : lib.store().items().stream().map(it -> it.id);
        return SharedSuggestionProvider.suggest(Stream.concat(Stream.of("none"), ids), b);
    };

    private static final SuggestionProvider<CommandSourceStack> POOLS = (c, b) ->
            SharedSuggestionProvider.suggestResource(c.getSource().registryAccess()
                    .registryOrThrow(Registries.TEMPLATE_POOL).keySet(), b);

    private static final SuggestionProvider<CommandSourceStack> POOL_TEMPLATES = (c, b) -> {
        ResourceLocation id;
        try {
            id = ResourceLocationArgument.getId(c, "pool");
        } catch (IllegalArgumentException e) {
            return b.buildFuture();
        }
        var pool = c.getSource().registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(id);
        if (pool == null) {
            return b.buildFuture();
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, c.getSource().registryAccess());
        Stream<ResourceLocation> base = PoolEditor.baselineEntries(id, pool, ops).stream()
                .map(TemplateIndex.PoolEntry::template).distinct();
        var rec = SwServices.overrides().snapshot().pools().get(id);
        Stream<ResourceLocation> added = rec == null ? Stream.empty() : rec.add().stream()
                .map(OverridesSnapshot.PoolAdd::template);
        return SharedSuggestionProvider.suggestResource(Stream.concat(base, added), b);
    };

    private static boolean can(CommandSourceStack s, Perm p) {
        return SwPermissions.has(s, p);
    }

    public static void register(LiteralArgumentBuilder<CommandSourceStack> natives, CommandBuildContext ctx) {
        natives.then(Commands.literal("templates").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("structure", ResourceLocationArgument.id()).suggests(STRUCTURES)
                        .executes(c -> templates(c, ""))
                        .then(Commands.argument("filter", StringArgumentType.greedyString())
                                .executes(c -> templates(c, StringArgumentType.getString(c, "filter"))))));
        natives.then(Commands.literal("adopt").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(TEMPLATES)
                        .executes(c -> adopt(c, null))
                        .then(Commands.argument("entry", StringArgumentType.word()).executes(
                                c -> adopt(c, StringArgumentType.getString(c, "entry"))))));
        natives.then(Commands.literal("apply").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(TEMPLATES)
                        .then(Commands.argument("entry", StringArgumentType.word()).suggests(ENTRIES)
                                .executes(c -> apply(c, false))
                                .then(Commands.literal("confirm").executes(c -> apply(c, true))))));
        natives.then(Commands.literal("revert").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(TEMPLATES)
                        .executes(NativeContentCommands::revert)));
        natives.then(Commands.literal("sample").requires(s -> can(s, Perm.PLACE))
                .then(Commands.argument("structure", ResourceLocationArgument.id()).suggests(STRUCTURES)
                        .executes(NativeContentCommands::sample)));
        natives.then(Commands.literal("pool").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("pool", ResourceLocationArgument.id()).suggests(POOLS)
                        .executes(NativeContentCommands::poolInfo)
                        .then(Commands.literal("weight")
                                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(POOL_TEMPLATES)
                                        .then(Commands.literal("default").executes(c -> poolWeight(c, null)))
                                        .then(Commands.argument("weight", IntegerArgumentType.integer(
                                                PoolEditor.MIN_WEIGHT, PoolEditor.MAX_WEIGHT)).executes(c -> poolWeight(c,
                                                IntegerArgumentType.getInteger(c, "weight"))))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(POOL_TEMPLATES)
                                        .executes(c -> poolSimple(c, true))))
                        .then(Commands.literal("restore")
                                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(POOL_TEMPLATES)
                                        .executes(c -> poolSimple(c, false))))
                        .then(Commands.literal("copy")
                                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(POOL_TEMPLATES)
                                        .executes(c -> poolCopy(c, null))
                                        .then(Commands.argument("entry", StringArgumentType.word()).executes(
                                                c -> poolCopy(c, StringArgumentType.getString(c, "entry"))))))
                        .then(Commands.literal("add")
                                .then(Commands.argument("template", ResourceLocationArgument.id()).suggests(POOL_TEMPLATES)
                                        .then(Commands.argument("entry", StringArgumentType.word()).suggests(ENTRIES)
                                                .executes(c -> poolAdd(c, 0))
                                                .then(Commands.argument("weight", IntegerArgumentType.integer(
                                                        PoolEditor.MIN_WEIGHT, PoolEditor.MAX_WEIGHT))
                                                        .executes(c -> poolAdd(c, IntegerArgumentType.getInteger(c,
                                                                "weight")))))))));
        natives.then(Commands.literal("replace").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("structure", ResourceLocationArgument.id()).suggests(STRUCTURES)
                        .then(Commands.argument("entry", StringArgumentType.word()).suggests(ENTRIES_OR_NONE)
                                .executes(NativeContentCommands::replace))));
    }

    static @Nullable Library lib(CommandSourceStack src) {
        Library lib = LibraryModule.current();
        if (lib == null) {
            Replies.fail(src, Component.translatable("structworkshop.msg.error"));
        }
        return lib;
    }

    static String by(CommandSourceStack src) {
        return src.getTextName();
    }

    private static int templates(CommandContext<CommandSourceStack> c, String filter) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        ResourceLocation id = ResourceLocationArgument.getId(c, "structure");
        MinecraftServer server = src.getServer();
        NativeContentNet.listing(server, id, "").whenCompleteAsync((l, err) -> {
            if (err != null || l == null) {
                if (err != null) {
                    LOGGER.warn("structworkshop: cannot list templates of {}", id, err);
                }
                Replies.fail(src, ContentResult.tr(err != null ? "io_error" : "structure_not_found", id.toString()));
                return;
            }
            List<NativeTemplateInfo> rows = NativeContentNet.infos(lib, server, l, filter);
            Component klass = ContentResult.tr("klass." + l.klass().name().toLowerCase(Locale.ROOT));
            if (rows.isEmpty()) {
                if (!filter.isEmpty()) {
                    Replies.ok(src, ContentResult.tr("templates_no_match", id.toString(), klass, filter));
                } else {
                    Replies.ok(src, ContentResult.tr("templates_empty", id.toString(), klass));
                    if (l.klass() == pers.roinflam.structworkshop.data.ContentClass.CODE) {
                        Replies.line(src, ContentResult.tr("templates_code"));
                    }
                }
                if (l.truncated()) {
                    Replies.line(src, ContentResult.tr("templates_truncated"));
                }
                return;
            }
            Replies.ok(src, ContentResult.tr("templates_header", id.toString(), klass, rows.size()));
            for (int i = 0; i < rows.size() && i < MAX_ROWS; i++) {
                Replies.line(src, row(rows.get(i)));
            }
            if (rows.size() > MAX_ROWS) {
                Replies.line(src, ContentResult.tr("more_rows", rows.size() - MAX_ROWS));
            }
            if (l.truncated()) {
                Replies.line(src, ContentResult.tr("templates_truncated"));
            }
        }, lib.main());
        return 1;
    }

    static Component row(NativeTemplateInfo t) {
        String dims = t.sizeX() + "×" + t.sizeY() + "×" + t.sizeZ();
        String weight = t.weight() < 0 ? "-" : String.valueOf(t.weight());
        Component state = ContentResult.tr("state." + t.state().name().toLowerCase(Locale.ROOT));
        return ContentResult.tr("template_row", t.id().toString(), dims, t.jigsaws(), t.markers(), weight,
                t.pools(), state, t.entry().isEmpty() ? "-" : t.entry());
    }

    private static int adopt(CommandContext<CommandSourceStack> c, @Nullable String entry) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        ResourceLocation tpl = ResourceLocationArgument.getId(c, "template");
        report(src, lib, AdoptService.adopt(lib, src.getServer(), tpl, entry, by(src)), null);
        return 1;
    }

    private static int apply(CommandContext<CommandSourceStack> c, boolean confirm) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        ResourceLocation tpl = ResourceLocationArgument.getId(c, "template");
        String entry = StringArgumentType.getString(c, "entry");
        String again = "/" + c.getInput().trim() + " confirm";
        report(src, lib, ContentActions.applyTemplate(lib, src.getServer(), tpl, entry, confirm), again);
        return 1;
    }

    private static int revert(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        ResourceLocation tpl = ResourceLocationArgument.getId(c, "template");
        report(src, lib, PoolEditor.isAddedTemplate(tpl) ? PoolEditor.revertAdded(lib, src.getServer(), tpl)
                : TemplateSubstitution.revert(lib, src.getServer(), tpl), null);
        return 1;
    }

    private static int sample(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        ServerPlayer p = src.getPlayerOrException();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        report(src, lib, SampleGenerator.generate(lib, p, ResourceLocationArgument.getId(c, "structure")), null);
        return 1;
    }

    private static int replace(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        String entry = StringArgumentType.getString(c, "entry");
        ContentResult r = ContentActions.setReplacedBy(lib, src.getServer(), ResourceLocationArgument.getId(c,
                "structure"), entry.equals("none") ? null : entry);
        print(src, r, null);
        return r.ok() ? 1 : 0;
    }

    private static int poolInfo(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        ResourceLocation id = ResourceLocationArgument.getId(c, "pool");
        MinecraftServer server = src.getServer();
        var pool = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(id);
        if (pool == null) {
            Replies.fail(src, ContentResult.tr("pool_not_found", id.toString()));
            return 0;
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        var rec = SwServices.overrides().snapshot().pools().get(id);
        List<PoolEditor.BaseEntry> base = PoolEditor.baseline(id, pool, ops);
        Replies.ok(src, ContentResult.tr("pool_header", id.toString(), base.size()));
        for (int i = 0; i < base.size() && i < MAX_ROWS; i++) {
            PoolEditor.BaseEntry e = base.get(i);
            String names = e.templates().isEmpty() ? "-" : String.join(", ",
                    e.templates().stream().map(ResourceLocation::toString).toList());
            String weight = String.valueOf(e.weight());
            boolean removed = false;
            if (rec != null) {
                for (ResourceLocation t : e.templates()) {
                    Integer w = rec.weights().get(t);
                    if (w != null) {
                        weight = e.weight() + " -> " + w;
                    }
                    removed |= rec.remove().contains(t);
                }
            }
            Replies.line(src, ContentResult.tr("pool_row", names, weight, removed
                    ? ContentResult.tr("state.removed") : Component.empty()));
        }
        if (base.size() > MAX_ROWS) {
            // pool 命令没有筛选词参数，不能用 templates 那句「可加筛选词」
            Replies.line(src, ContentResult.tr("pool_more_rows", base.size() - MAX_ROWS));
        }
        if (rec != null) {
            for (OverridesSnapshot.PoolAdd a : rec.add()) {
                Replies.line(src, ContentResult.tr("pool_row", a.template().toString(), String.valueOf(a.weight()),
                        ContentResult.tr("state.added")));
            }
        }
        if (PoolEditor.restartPending(id)) {
            Replies.line(src, ContentResult.tr("restart_needed"));
        }
        return 1;
    }

    private static int poolWeight(CommandContext<CommandSourceStack> c, @Nullable Integer weight) {
        CommandSourceStack src = c.getSource();
        ContentResult r = PoolEditor.setWeight(src.getServer(), ResourceLocationArgument.getId(c, "pool"),
                ResourceLocationArgument.getId(c, "template"), weight);
        print(src, r, null);
        return r.ok() ? 1 : 0;
    }

    private static int poolSimple(CommandContext<CommandSourceStack> c, boolean remove) {
        CommandSourceStack src = c.getSource();
        ResourceLocation pool = ResourceLocationArgument.getId(c, "pool");
        ResourceLocation tpl = ResourceLocationArgument.getId(c, "template");
        ContentResult r = remove ? PoolEditor.remove(src.getServer(), pool, tpl)
                : PoolEditor.restore(src.getServer(), pool, tpl);
        print(src, r, null);
        return r.ok() ? 1 : 0;
    }

    private static int poolCopy(CommandContext<CommandSourceStack> c, @Nullable String entry) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        report(src, lib, PoolEditor.copyForPool(lib, src.getServer(), ResourceLocationArgument.getId(c, "pool"),
                ResourceLocationArgument.getId(c, "template"), entry, by(src)), null);
        return 1;
    }

    private static int poolAdd(CommandContext<CommandSourceStack> c, int weight) {
        CommandSourceStack src = c.getSource();
        Library lib = lib(src);
        if (lib == null) {
            return 0;
        }
        report(src, lib, PoolEditor.addToPool(lib, src.getServer(), ResourceLocationArgument.getId(c, "pool"),
                ResourceLocationArgument.getId(c, "template"), StringArgumentType.getString(c, "entry"), weight), null);
        return 1;
    }

    static void report(CommandSourceStack src, Library lib, CompletableFuture<ContentResult> f,
                       @Nullable String confirmCommand) {
        f.whenCompleteAsync((r, err) -> {
            if (err != null) {
                LOGGER.warn("structworkshop: /sw native command by {} failed", src.getTextName(), err);
            }
            print(src, err != null ? ContentResult.fail(NativeActionStatus.ERROR, "io_error") : r, confirmCommand);
        }, lib.main());
    }

    static void print(CommandSourceStack src, ContentResult r, @Nullable String confirmCommand) {
        List<Component> lines = r.lines();
        Component head = lines.isEmpty()
                ? ContentResult.tr("status." + r.status().name().toLowerCase(Locale.ROOT)) : lines.get(0);
        if (r.ok()) {
            Replies.ok(src, head);
        } else {
            Replies.fail(src, head);
        }
        for (int i = 1; i < lines.size(); i++) {
            Replies.line(src, lines.get(i));
        }
        if (r.status() == NativeActionStatus.NEED_CONFIRM && confirmCommand != null) {
            Replies.line(src, ContentResult.tr("confirm_hint", confirmCommand));
        }
    }
}
