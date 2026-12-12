package pers.roinflam.structworkshop.library;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.TemplateMirrorArgument;
import net.minecraft.commands.arguments.TemplateRotationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.ConfigReload;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.core.Teleports;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.OpenScreen;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.item.Wands;
import pers.roinflam.structworkshop.net.s2c.S2COpenScreen;
import pers.roinflam.structworkshop.overrides.NativeCommands;
import pers.roinflam.structworkshop.overrides.content.NativeContentCommands;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.service.WorldgenService;
import pers.roinflam.structworkshop.terrainfit.TerrainFitCommands;
import pers.roinflam.structworkshop.worldgen.RegrowthQueue;

/**
 * 根命令 /structworkshop 和别名（默认 /sw，第八节整棵树）。玩家按权限节点查，控制台 / 命令方块按 OP 等级。
 *
 * <p>brigadier 不带引号的字符串只允许 0-9 A-Z a-z _ - . +，所以 ID、回收站键用 word()；名称、筛选词、文件名、
 * 多个 ID 一律 greedyString() 放在最后，自己按空格切、自己认 * 和 category:&lt;分类&gt;（分类里有空格时加引号）。
 * 文字一律发 Component.translatable，由客户端的语言文件出。
 */
public final class SwCommands {
    public static final String ROOT = "structworkshop";
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 见 {@link #shortRoot()}；每次 RegisterCommandsEvent（开服、/reload）重新记。 */
    private static volatile String shortRoot = ROOT;
    private static final int PAGE = 10;
    private static final long CONFIRM_MS = 10_000L;
    private static final SimpleCommandExceptionType NO_LIBRARY =
            new SimpleCommandExceptionType(Component.translatable("structworkshop.msg.error"));
    private static final List<String> DIRS = List.of("look", "up", "down", "north", "south", "east", "west", "vert");

    private SwCommands() {
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }

    private static void ok(CommandSourceStack src, Component c) {
        Replies.ok(src, c);
    }

    private static void fail(CommandSourceStack src, Component c) {
        Replies.fail(src, c);
    }

    private static Library lib() throws CommandSyntaxException {
        Library lib = LibraryModule.current();
        if (lib == null) {
            throw NO_LIBRARY.create();
        }
        return lib;
    }

    private static Component button(String key, String command, @Nullable String hoverKey) {
        Style s = Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command));
        if (hoverKey != null) {
            s = s.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, tr(hoverKey)));
        }
        return Component.literal("[").append(tr(key)).append("]").withStyle(s);
    }

    private static final SuggestionProvider<CommandSourceStack> IDS = (ctx, b) -> {
        Library lib = LibraryModule.current();
        Stream<String> ids = lib == null ? Stream.empty() : lib.store().snapshot().all().keySet().stream();
        return SharedSuggestionProvider.suggest(ids, b);
    };

    private static final SuggestionProvider<CommandSourceStack> PATHS = (ctx, b) ->
            SharedSuggestionProvider.suggest(EntryPaths.PATHS.stream().filter(EntryPaths.PathInfo::editable)
                    .map(EntryPaths.PathInfo::path), b);

    private static final SuggestionProvider<CommandSourceStack> ALL_PATHS = (ctx, b) ->
            SharedSuggestionProvider.suggest(EntryPaths.PATHS.stream().map(EntryPaths.PathInfo::path), b);

    private static final SuggestionProvider<CommandSourceStack> TRASH_KEYS = (ctx, b) -> {
        Library lib = LibraryModule.current();
        Stream<String> keys = lib == null ? Stream.empty() : lib.trash().listNow().stream().map(TrashService.TrashItem::key);
        return SharedSuggestionProvider.suggest(keys, b);
    };

    /** 多个 ID 的补全：结构 ID、*、category:"分类"。 */
    private static final SuggestionProvider<CommandSourceStack> ID_LIST = (ctx, b) -> {
        Library lib = LibraryModule.current();
        List<String> s = new ArrayList<>(List.of("*"));
        if (lib != null) {
            s.addAll(lib.store().snapshot().all().keySet());
            // 分类表里的、自带的、结构在用的分类键都列出来
            for (String c : CategoryCommands.suggestions(lib, false)) {
                s.add("category:" + c);
            }
        }
        String rem = b.getRemaining();
        int sp = rem.lastIndexOf(' ');
        com.mojang.brigadier.suggestion.SuggestionsBuilder sub = sp < 0 ? b : b.createOffset(b.getStart() + sp + 1);
        return SharedSuggestionProvider.suggest(s, sub);
    };

    private static final SuggestionProvider<CommandSourceStack> IMPORT_FILES = (ctx, b) -> {
        Library lib = LibraryModule.current();
        Stream<String> files = lib == null ? Stream.empty()
                : lib.importExport().listFiles().stream().map(pers.roinflam.structworkshop.data.LookupEntry::id);
        return SharedSuggestionProvider.suggest(files, b);
    };

    private static final SuggestionProvider<CommandSourceStack> RARITIES = (ctx, b) ->
            SharedSuggestionProvider.suggest(Stream.of(Rarity.values()).map(r -> r.name().toLowerCase(Locale.ROOT)), b);

    /** places 的值：逗号分隔的简易页放法名，补全最后一个。 */
    private static final SuggestionProvider<CommandSourceStack> PLACES = (ctx, b) -> {
        String typed = b.getRemaining();
        int cut = Math.max(typed.lastIndexOf(','), typed.lastIndexOf(' ')) + 1;
        return SharedSuggestionProvider.suggest(Stream.of(SimplePlace.values()).map(SimplePlace::getSerializedName),
                b.createOffset(b.getStart() + cut));
    };

    private static final SuggestionProvider<CommandSourceStack> DIR_SUGGEST = (ctx, b) ->
            SharedSuggestionProvider.suggest(DIRS, b);

    /** set 的值：列表字段在 add / remove 之后补群系、方块的 ID 和标签。 */
    private static final SuggestionProvider<CommandSourceStack> VALUES = (ctx, b) -> {
        String path = StringArgumentType.getString(ctx, "path");
        String rem = b.getRemaining();
        if (!rem.startsWith("add ") && !rem.startsWith("remove ")) {
            return SharedSuggestionProvider.suggest(List.of("add ", "remove "), b);
        }
        int sp = rem.indexOf(' ');
        com.mojang.brigadier.suggestion.SuggestionsBuilder sub = b.createOffset(b.getStart() + sp + 1);
        var access = ctx.getSource().registryAccess();
        if (path.contains("iome")) {
            var reg = access.registryOrThrow(Registries.BIOME);
            Stream<String> ids = Stream.concat(reg.keySet().stream().map(Object::toString),
                    reg.getTagNames().map(t -> "#" + t.location()));
            return SharedSuggestionProvider.suggest(ids, sub);
        }
        var reg = access.registryOrThrow(Registries.BLOCK);
        Stream<String> ids = Stream.concat(reg.keySet().stream().map(Object::toString),
                reg.getTagNames().map(t -> "#" + t.location()));
        return SharedSuggestionProvider.suggest(ids, sub);
    };

    private static boolean can(CommandSourceStack s, Perm p) {
        return SwPermissions.has(s, p);
    }

    public static void register(CommandDispatcher<CommandSourceStack> d, CommandBuildContext ctx) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(ROOT)
                .requires(s -> can(s, Perm.VIEW) || can(s, Perm.EDIT) || can(s, Perm.PLACE) || can(s, Perm.ADMIN));

        root.then(Commands.literal("wand").requires(s -> can(s, Perm.EDIT)).executes(SwCommands::wand));
        for (int which = 0; which < 2; which++) {
            int w = which;
            root.then(Commands.literal(which == 0 ? "pos1" : "pos2").requires(s -> can(s, Perm.EDIT))
                    .executes(c -> pos(c, w, null))
                    .then(Commands.argument("pos", BlockPosArgument.blockPos())
                            .executes(c -> pos(c, w, BlockPosArgument.getLoadedBlockPos(c, "pos")))));
        }
        LiteralArgumentBuilder<CommandSourceStack> sel = Commands.literal("sel").requires(s -> can(s, Perm.EDIT))
                .executes(SwCommands::selShow)
                .then(Commands.literal("clear").executes(SwCommands::selClear));
        for (SelOp op : List.of(SelOp.EXPAND, SelOp.CONTRACT, SelOp.SHIFT)) {
            sel.then(Commands.literal(op.name().toLowerCase(Locale.ROOT))
                    .then(Commands.argument("n", IntegerArgumentType.integer(1, 64))
                            .executes(c -> selOp(c, op, "look"))
                            .then(Commands.argument("dir", StringArgumentType.word()).suggests(DIR_SUGGEST)
                                    .executes(c -> selOp(c, op, StringArgumentType.getString(c, "dir"))))));
        }
        root.then(sel);
        // /sw save <id> [entities <none|decor|named_or_leashed|all_non_player>] [name]
        // 不写 entities 时不带实体，和保存框的默认一致；四档和保存框「实体」那一栏同一套过滤（刷怪笼刷的一律不收）。
        // 字面量优先于参数：名字第一个词恰好是 entities 时会被当成这个开关，要这样的名字就先把 entities none 写上。
        LiteralArgumentBuilder<CommandSourceStack> saveEntities = Commands.literal("entities");
        for (EntityFilter f : EntityFilter.values()) {
            saveEntities.then(Commands.literal(f.getSerializedName())
                    .executes(c -> save(c, null, f, true))
                    .then(Commands.argument("name", StringArgumentType.greedyString())
                            .executes(c -> save(c, StringArgumentType.getString(c, "name"), f, true))));
        }
        root.then(Commands.literal("save").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word())
                        .executes(c -> save(c, null, EntityFilter.NONE, false))
                        .then(saveEntities)
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(c -> save(c, StringArgumentType.getString(c, "name"), EntityFilter.NONE,
                                        false)))));
        root.then(Commands.literal("list").requires(s -> can(s, Perm.VIEW))
                .executes(c -> list(c, ""))
                .then(Commands.argument("filter", StringArgumentType.greedyString())
                        .executes(c -> list(c, StringArgumentType.getString(c, "filter")))));
        LiteralArgumentBuilder<CommandSourceStack> cat = Commands.literal("category").requires(s -> can(s, Perm.VIEW));
        cat.then(Commands.literal("list").executes(SwCommands::categoryList));
        for (String sub : CategoryCommands.SUBS) {
            cat.then(Commands.literal(sub).requires(s -> can(s, Perm.EDIT))
                    .then(Commands.argument("args", StringArgumentType.greedyString()).suggests(CATEGORY_ARGS)
                            .executes(c -> category(c, sub, StringArgumentType.getString(c, "args")))));
        }
        root.then(cat);
        root.then(Commands.literal("info").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS).executes(SwCommands::info)));
        root.then(Commands.literal("get").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .then(Commands.argument("path", StringArgumentType.word()).suggests(ALL_PATHS)
                                .executes(SwCommands::get))));
        root.then(Commands.literal("set").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .then(Commands.argument("path", StringArgumentType.word()).suggests(PATHS)
                                .then(Commands.argument("value", StringArgumentType.greedyString()).suggests(VALUES)
                                        .executes(SwCommands::set)))));
        for (boolean on : new boolean[]{true, false}) {
            root.then(Commands.literal(on ? "enable" : "disable").requires(s -> can(s, Perm.EDIT))
                    .then(Commands.argument("ids", StringArgumentType.greedyString()).suggests(ID_LIST)
                            .executes(c -> enable(c, on))));
        }
        root.then(Commands.literal("rarity").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .then(Commands.argument("tier", StringArgumentType.word()).suggests(RARITIES)
                                .executes(SwCommands::rarity))));
        root.then(Commands.literal("places").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .then(Commands.argument("places", StringArgumentType.greedyString()).suggests(PLACES)
                                .executes(SwCommands::places))));
        root.then(Commands.literal("reseed").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS).executes(SwCommands::reseed)));
        root.then(Commands.literal("copy").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .then(Commands.argument("newId", StringArgumentType.word()).executes(c -> copyOrRename(c, true)))));
        root.then(Commands.literal("rename").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .then(Commands.argument("newId", StringArgumentType.word())
                                .executes(c -> copyOrRename(c, false)))));
        root.then(Commands.literal("delete").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS).executes(SwCommands::delete)));
        root.then(Commands.literal("trash")
                .then(Commands.literal("list").requires(s -> can(s, Perm.EDIT)).executes(SwCommands::trashList))
                .then(Commands.literal("restore").requires(s -> can(s, Perm.EDIT))
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(TRASH_KEYS)
                                .executes(c -> restore(c, null))
                                .then(Commands.argument("newId", StringArgumentType.word())
                                        .executes(c -> restore(c, StringArgumentType.getString(c, "newId"))))))
                .then(Commands.literal("purge").requires(s -> can(s, Perm.ADMIN))
                        .executes(c -> purge(c, null))
                        .then(Commands.argument("key", StringArgumentType.word()).suggests(TRASH_KEYS)
                                .executes(c -> purge(c, StringArgumentType.getString(c, "key"))))));
        root.then(placeTree());
        root.then(Commands.literal("undo").requires(s -> can(s, Perm.PLACE)).executes(SwCommands::undo));
        root.then(Commands.literal("locate").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .executes(c -> locate(c, 6400, false))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(16,
                                        ServerNetHandlerImpl.MAX_LOCATE_RADIUS))
                                .executes(c -> locate(c, IntegerArgumentType.getInteger(c, "radius"), false))
                                .then(Commands.literal("verify").executes(c -> locate(c,
                                        IntegerArgumentType.getInteger(c, "radius"), true))))));
        root.then(Commands.literal("estimate").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .executes(c -> estimate(c, 2048))
                        .then(Commands.argument("window", IntegerArgumentType.integer(256, 8192))
                                .executes(c -> estimate(c, IntegerArgumentType.getInteger(c, "window"))))));
        root.then(Commands.literal("import").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("file", StringArgumentType.greedyString()).suggests(IMPORT_FILES)
                        .executes(SwCommands::importFile)));
        root.then(Commands.literal("missing").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .executes(SwCommands::missing)
                        .then(Commands.literal("apply").requires(s -> can(s, Perm.EDIT))
                                .executes(SwCommands::missingApply))));
        root.then(Commands.literal("importrule").requires(s -> can(s, Perm.VIEW))
                .then(Commands.literal("list").executes(c -> send(c.getSource(), RemapCommands.ruleList(lib()))))
                .then(Commands.literal("set").requires(s -> can(s, Perm.EDIT))
                        .then(Commands.argument("args", StringArgumentType.greedyString())
                                .executes(c -> send(c.getSource(), RemapCommands.ruleSet(lib(),
                                        StringArgumentType.getString(c, "args"))))))
                .then(Commands.literal("remove").requires(s -> can(s, Perm.EDIT))
                        .then(Commands.argument("args", StringArgumentType.greedyString()).suggests(RULE_NAMES)
                                .executes(c -> send(c.getSource(), RemapCommands.ruleRemove(lib(),
                                        StringArgumentType.getString(c, "args")))))));
        root.then(Commands.literal("export").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                        .executes(c -> export(c, false))
                        .then(Commands.literal("nbt").executes(c -> export(c, false)))
                        .then(Commands.literal("schem").executes(c -> export(c, true)))));
        root.then(Commands.literal("relocate").requires(s -> can(s, Perm.EDIT))
                .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS).executes(SwCommands::relocate)));
        root.then(Commands.literal("reload").requires(s -> can(s, Perm.ADMIN)).executes(SwCommands::reload));
        root.then(Commands.literal("cache").requires(s -> can(s, Perm.ADMIN))
                .then(Commands.literal("prune").then(Commands.argument("days", IntegerArgumentType.integer(0, 36500))
                        .executes(SwCommands::prune))));
        root.then(Commands.literal("debug").requires(s -> can(s, Perm.ADMIN))
                .then(Commands.literal("chunk").executes(SwCommands::debugChunk))
                .then(Commands.literal("generate")
                        .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                                .executes(c -> debugGenerate(c, 5))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                        .executes(c -> debugGenerate(c, IntegerArgumentType.getInteger(c, "count")))))));
        // 空的子树不挂，免得补全里多出一个什么都不做的节点
        LiteralArgumentBuilder<CommandSourceStack> natives = Commands.literal("native")
                .requires(s -> can(s, Perm.VIEW) || can(s, Perm.EDIT) || can(s, Perm.PLACE) || can(s, Perm.ADMIN));
        NativeCommands.register(natives, ctx);
        NativeContentCommands.register(natives, ctx);
        if (!natives.getArguments().isEmpty()) {
            root.then(natives);
        }
        LiteralArgumentBuilder<CommandSourceStack> terrain = Commands.literal("terrain")
                .requires(s -> can(s, Perm.VIEW) || can(s, Perm.ADMIN));
        TerrainFitCommands.register(terrain, ctx);
        if (!terrain.getArguments().isEmpty()) {
            root.then(terrain);
        }
        root.then(Commands.literal("panel").requires(s -> can(s, Perm.VIEW))
                .executes(c -> panel(c, OpenScreen.LIBRARY))
                .then(Commands.literal("library").executes(c -> panel(c, OpenScreen.LIBRARY)))
                .then(Commands.literal("save").executes(c -> panel(c, OpenScreen.SAVE)))
                .then(Commands.literal("native").executes(c -> panel(c, OpenScreen.NATIVE))));

        LiteralCommandNode<CommandSourceStack> node = d.register(root);
        String alias = SwConfig.COMMAND_ALIAS.get().trim();
        String shortest = ROOT;
        if (!alias.isEmpty() && !alias.equals(ROOT)) {
            d.register(Commands.literal(alias).requires(node.getRequirement()).redirect(node));
            shortest = alias;
        }
        shortRoot = shortest;
    }

    /** 最近一次注册时装上的短命令名（配了别名就是别名，否则是全名），提示里拼命令用。 */
    public static String shortRoot() {
        return shortRoot;
    }

    /** 点一下把命令填进聊天栏（不直接执行，删除这类还要自己确认）。 */
    private static Component fillButton(String command) {
        return Component.literal(command).withStyle(Style.EMPTY.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, tr("cmd.fill_hint"))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> placeTree() {
        LiteralArgumentBuilder<CommandSourceStack> place = Commands.literal("place").requires(s -> can(s, Perm.PLACE));
        var id = Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                .executes(c -> place(c, false, false, false, PlaceMode.RULES));
        var pos = Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(c -> place(c, true, false, false, PlaceMode.RULES));
        var rot = Commands.argument("rotation", TemplateRotationArgument.templateRotation())
                .executes(c -> place(c, true, true, false, PlaceMode.RULES));
        var mir = Commands.argument("mirror", TemplateMirrorArgument.templateMirror())
                .executes(c -> place(c, true, true, true, PlaceMode.RULES));
        for (PlaceMode m : PlaceMode.values()) {
            mir.then(Commands.literal(m.name().toLowerCase(Locale.ROOT)).executes(c -> place(c, true, true, true, m)));
        }
        rot.then(mir);
        pos.then(rot);
        id.then(pos);
        place.then(id);
        return place;
    }

    // ---- 选区 ----

    private static int wand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Wands.give(p);
        ok(c.getSource(), tr("cmd.wand_given"));
        return 1;
    }

    private static int pos(CommandContext<CommandSourceStack> c, int which, @Nullable BlockPos pos)
            throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SelectionManager.Result r = lib().selections().setPointCommand(p, which, pos != null ? pos : p.blockPosition());
        if (!r.ok()) {
            fail(c.getSource(), tr(r.error(), r.args()));
            return 0;
        }
        return 1;
    }

    private static int selShow(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        SelectionBox b = lib().selections().get(p.getUUID());
        if (b == null || (b.p1() == null && b.p2() == null)) {
            ok(c.getSource(), tr("cmd.sel_none"));
            return 0;
        }
        String p1 = b.p1() == null ? "-" : b.p1().toShortString();
        String p2 = b.p2() == null ? "-" : b.p2().toShortString();
        String size = b.complete() ? b.size().getX() + "×" + b.size().getY() + "×" + b.size().getZ() : "-";
        ok(c.getSource(), tr("cmd.sel_info", b.dim().location().toString(), p1, p2, size,
                b.complete() ? b.volume() : 0));
        return 1;
    }

    private static int selClear(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        lib().selections().op(p, SelOp.CLEAR, Direction.NORTH, 1);
        return 1;
    }

    private static int selOp(CommandContext<CommandSourceStack> c, SelOp op, String dirName)
            throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        int n = IntegerArgumentType.getInteger(c, "n");
        Library lib = lib();
        SelectionManager.Result r;
        if (dirName.equals("vert")) {
            if (op != SelOp.EXPAND) {
                fail(c.getSource(), tr("cmd.vert_expand_only"));
                return 0;
            }
            r = lib.selections().expandVertical(p);
        } else {
            Direction dir = dirName.equals("look") ? Direction.orderedByNearest(p)[0] : Direction.byName(dirName);
            if (dir == null) {
                fail(c.getSource(), tr("cmd.bad_dir", dirName));
                return 0;
            }
            r = lib.selections().op(p, op, dir, n);
        }
        if (!r.ok()) {
            fail(c.getSource(), tr(r.error(), r.args()));
            return 0;
        }
        SelectionBox b = r.box();
        ok(c.getSource(), tr("cmd.sel_changed", b.size().getX() + "×" + b.size().getY() + "×" + b.size().getZ()));
        return 1;
    }

    // ---- 保存与查看 ----

    /** explicitEntities：命令里写了 entities 开关（写了 none 就是有意不带，不再提示）。 */
    private static int save(CommandContext<CommandSourceStack> c, @Nullable String name, EntityFilter entities,
                            boolean explicitEntities) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(c, "id");
        String n = name == null ? id : name;
        CommandSourceStack src = c.getSource();
        Library lib = lib();
        // 和保存框一样：没写 entities、选区里却有生物 / 装饰时，存完提示怎么带上
        int leftBehind = entities == EntityFilter.NONE && !explicitEntities ? leftBehindEntities(lib, p) : 0;
        int[] lastTenth = {-1};
        lib.saves().save(p, SaveService.commandForm(id, n, entities), f -> {
            int tenth = (int) (f * 10);
            if (tenth != lastTenth[0]) {
                lastTenth[0] = tenth;
                p.displayClientMessage(tr("msg.capturing", tenth * 10), true);
            }
        }, o -> {
            saveReply(src, n, o);
            if (o.status() == SaveStatus.OK && leftBehind > 0) {
                // 同名再存会回 NAME_TAKEN（命令保存只问不覆盖），所以让人先删再存
                String[] again = saveAgainHint(o.id(), n);
                ok(src, tr("cmd.save_entities_hint", leftBehind, fillButton(again[0]), fillButton(again[1])));
            }
        });
        return 1;
    }

    /**
     * 存完没带实体时提示里的两条命令：先删、再带实体重存。命令名用注册时实际装上的短别名（没配就用全名），
     * 不现读配置：别名只在注册命令时（开服、/reload）装上，热改配置后现读会提示一条还不存在的命令。
     * 名字和 ID 不一样时重存要把名字带上，不然名字会变成 ID。
     */
    public static String[] saveAgainHint(String id, String name) {
        String cmd = "/" + shortRoot;
        String again = cmd + " save " + id + " entities " + EntityFilter.ALL_NON_PLAYER.getSerializedName();
        if (!name.equals(id)) {
            again += " " + name;
        }
        return new String[]{cmd + " delete " + id, again};
    }

    /** 选区里会被「除玩家外全部」收进去的实体个数（刷怪笼刷的不算）；选区不完整或不在这个维度时 0。 */
    public static int leftBehindEntities(Library lib, ServerPlayer p) {
        SelectionBox sel = lib.selections.get(p.getUUID());
        if (sel == null || !sel.complete() || !p.level().dimension().equals(sel.dim())) {
            return 0;
        }
        BoundingBox b = sel.box();
        AABB aabb = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1);
        return p.serverLevel().getEntities((Entity) null, aabb,
                e -> aabb.contains(e.position()) && RegionCapturer.accept(e, EntityFilter.ALL_NON_PLAYER)).size();
    }

    private static void saveReply(CommandSourceStack src, String name, SaveService.Outcome o) {
        switch (o.status()) {
            case OK -> {
            }
            case NAME_TAKEN -> {
                fail(src, tr("msg.name_taken", name));
                if (!o.suggestedId().isEmpty()) {
                    fail(src, tr("cmd.suggest_id", o.suggestedId()));
                }
            }
            case INVALID -> {
                fail(src, tr("msg.invalid", o.errors().size()));
                for (FieldError fe : o.errors()) {
                    fail(src, Component.literal(" - " + fe.path() + ": ").append(Component.translatable(fe.langKey(),
                            fe.args().toArray())));
                }
            }
            case INCOMPLETE -> fail(src, tr("msg.sel_incomplete"));
            case WRONG_DIMENSION -> fail(src, tr("msg.sel_wrong_dim", "?"));
            case TOO_BIG -> {
                if (o.errors().isEmpty()) {
                    fail(src, tr("msg.sel_too_big", "?", SwConfig.SELECTION_MAX_AXIS.get()));
                }
                for (FieldError fe : o.errors()) {
                    fail(src, Component.translatable(fe.langKey(), fe.args().toArray()));
                }
            }
            case UNLOADED -> fail(src, tr("msg.unloaded"));
            case BUSY -> fail(src, tr("msg.busy"));
            default -> {
                Component line = SaveService.failureLine(o);
                fail(src, line != null ? line : tr("msg.io_error", o.id()));
            }
        }
    }

    /** greedy 参数按空格切；双引号里的空格不切（category:"村落 小屋"）。 */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
            } else if (ch == ' ' && !quoted) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(ch);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString());
        }
        return out;
    }

    /** 解析 &lt;ids&gt;：结构 ID、*（全部）、category:&lt;分类&gt;。不认识的 ID 放进 unknown。 */
    static List<String> resolveIds(Library lib, String text, List<String> unknown) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String t : tokens(text)) {
            if (t.equals("*")) {
                for (LibraryStore.StoredItem it : lib.store().items()) {
                    out.add(it.id);
                }
            } else if (t.startsWith("category:")) {
                String cat = t.substring("category:".length());
                for (LibraryStore.StoredItem it : lib.store().items()) {
                    if (it.entry() != null && it.entry().meta().category().equals(cat)) {
                        out.add(it.id);
                    }
                }
            } else if (lib.store().contains(t)) {
                out.add(t);
            } else {
                unknown.add(t);
            }
        }
        return new ArrayList<>(out);
    }

    private static int list(CommandContext<CommandSourceStack> c, String filter) throws CommandSyntaxException {
        Library lib = lib();
        int page = 1;
        List<String> words = new ArrayList<>();
        String category = null;
        for (String t : tokens(filter)) {
            if (t.startsWith("page:")) {
                try {
                    page = Math.max(1, Integer.parseInt(t.substring(5)));
                } catch (NumberFormatException ignored) {
                    // 页码写错就当第一页
                }
            } else if (t.startsWith("category:")) {
                category = t.substring(9);
            } else if (!t.equals("*")) {
                words.add(t.toLowerCase(Locale.ROOT));
            }
        }
        List<EntrySummary> hits = new ArrayList<>();
        for (LibraryStore.StoredItem it : lib.store().items()) {
            EntrySummary s = lib.store().summary(it);
            if (category != null && !s.category().equals(category)) {
                continue;
            }
            String hay = (s.id() + " " + s.name() + " " + s.category() + " " + String.join(" ", s.tags()))
                    .toLowerCase(Locale.ROOT);
            boolean match = true;
            for (String w : words) {
                if (!hay.contains(w)) {
                    match = false;
                    break;
                }
            }
            if (match) {
                hits.add(s);
            }
        }
        int pages = Math.max(1, (hits.size() + PAGE - 1) / PAGE);
        page = Math.min(page, pages);
        ok(c.getSource(), tr("cmd.list_header", hits.size(), page, pages));
        for (EntrySummary s : hits.subList((page - 1) * PAGE, Math.min(hits.size(), page * PAGE))) {
            MutableComponent line = Component.literal(s.enabled() ? " ✔ " : " ✘ ")
                    .withStyle(s.enabled() ? ChatFormatting.GREEN : ChatFormatting.GRAY)
                    .append(Component.literal(s.name()).withStyle(Style.EMPTY.withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + ROOT + " info " + s.id()))))
                    .append(Component.literal(" (" + s.id() + ")").withStyle(ChatFormatting.DARK_GRAY));
            if ((s.flags() & (EntrySummary.TEMPLATE_MISSING | EntrySummary.TEMPLATE_BROKEN
                    | EntrySummary.JSON_BROKEN)) != 0) {
                line.append(Component.literal(" ⚠").withStyle(ChatFormatting.RED));
            }
            ok(c.getSource(), line);
        }
        if (page < pages) {
            String next = "/" + ROOT + " list " + (filter.isBlank() ? "" : stripPage(filter) + " ") + "page:" + (page + 1);
            ok(c.getSource(), button("cmd.next_page", next.replaceAll("\\s+", " "), null));
        }
        return hits.size();
    }

    private static String stripPage(String filter) {
        return filter.replaceAll("page:\\S*", "").trim();
    }

    private static @Nullable LibraryStore.StoredItem item(CommandSourceStack src, Library lib, String id) {
        LibraryStore.StoredItem it = lib.store().get(id);
        if (it == null) {
            fail(src, tr("msg.not_found", id));
        }
        return it;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        LibraryStore.StoredItem it = item(c.getSource(), lib, id);
        if (it == null) {
            return 0;
        }
        EntrySummary s = lib.store().summary(it);
        CommandSourceStack src = c.getSource();
        ok(src, tr("cmd.info_title", s.name(), s.id(), s.revision()));
        ok(src, tr(s.enabled() ? "cmd.info_enabled" : "cmd.info_disabled"));
        ok(src, tr("cmd.info_size", s.size().getX() + "×" + s.size().getY() + "×" + s.size().getZ(), s.blocks(),
                s.blockEntities(), s.entities()));
        StructureEntry e = it.entry();
        if (e != null) {
            Component rarity = SimpleMappings.rarityOf(e).map(r -> (Component) Component.translatable(r.langKey()))
                    .orElse(Component.translatable("structworkshop.rarity.custom"));
            ok(src, tr("cmd.info_spread", e.placement().mode().getSerializedName(), e.placement().spacing(),
                    e.placement().separation(), Math.round(e.placement().chance() * 1000) / 10.0, rarity));
            List<String> dims = new ArrayList<>();
            e.where().dimensions().forEach(d -> dims.add(d.toString()));
            List<String> modes = new ArrayList<>();
            for (StructureEntry.PlaceOption o : e.places()) {
                modes.add(o.position().heightMode().getSerializedName());
            }
            ok(src, tr("cmd.info_where", dims.isEmpty() ? "*" : String.join(", ", dims), String.join(" / ", modes)));
        }
        String[] flagKeys = {"template_missing", "template_broken", "json_broken", "too_big_natural", "no_biome_match",
                "newer_format", "new_import"};
        int[] flagBits = {EntrySummary.TEMPLATE_MISSING, EntrySummary.TEMPLATE_BROKEN, EntrySummary.JSON_BROKEN,
                EntrySummary.TOO_BIG_NATURAL, EntrySummary.NO_BIOME_MATCH, EntrySummary.NEWER_FORMAT,
                EntrySummary.NEW_IMPORT};
        for (int i = 0; i < flagKeys.length; i++) {
            if ((s.flags() & flagBits[i]) != 0) {
                ok(src, Component.literal(" ⚠ ").withStyle(ChatFormatting.YELLOW)
                        .append(tr("status." + flagKeys[i])));
            }
        }
        for (FieldError fe : it.problems()) {
            ok(src, Component.literal(" - " + fe.path() + ": ").withStyle(fe.severity()
                            == pers.roinflam.structworkshop.data.Severity.ERROR ? ChatFormatting.RED : ChatFormatting.YELLOW)
                    .append(Component.translatable(fe.langKey(), fe.args().toArray())));
        }
        return 1;
    }

    private static int get(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        String path = StringArgumentType.getString(c, "path");
        LibraryStore.StoredItem it = item(c.getSource(), lib, id);
        if (it == null || it.entry() == null) {
            return 0;
        }
        JsonElement v = EntryPaths.get(EntryCodecs.toTree(it.entry()), path);
        if (v == null) {
            fail(c.getSource(), tr("cmd.bad_path", path));
            return 0;
        }
        ok(c.getSource(), Component.literal(path + " = ").append(Component.literal(v.toString())
                .withStyle(ChatFormatting.AQUA)));
        return 1;
    }

    /** value 按 JSON 解析，不是合法 JSON 就当字符串；add / remove 开头的往列表里加 / 删一项。 */
    static Map<String, JsonElement> setChange(String path, String value) {
        String v = value.trim();
        if (v.startsWith("add ") || v.startsWith("remove ")) {
            boolean add = v.startsWith("add ");
            String item = v.substring(add ? 4 : 7).trim();
            return Map.of(path + (add ? "+" : "-"), parseValue(item));
        }
        return Map.of(path, parseValue(v));
    }

    private static JsonElement parseValue(String v) {
        try {
            JsonElement e = JsonParser.parseString(v);
            if (e != null && !e.isJsonNull()) {
                return e;
            }
        } catch (JsonParseException ignored) {
            // 不是 JSON，当字符串
        }
        return new JsonPrimitive(v);
    }

    private static int set(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        String path = StringArgumentType.getString(c, "path");
        String value = StringArgumentType.getString(c, "value");
        LibraryStore.StoredItem it = item(c.getSource(), lib, id);
        if (it == null) {
            return 0;
        }
        int base = it.entry() == null ? 0 : it.entry().revision();
        EditService.Outcome o = lib.edits().patch(id, base, setChange(path, value), true, c.getSource().getTextName());
        if (o.status() == EditStatus.OK || o.status() == EditStatus.MERGED) {
            lib.store().publish();
            JsonElement now = EntryPaths.get(EntryCodecs.toTree(lib.store().entry(id)), path);
            ok(c.getSource(), tr("cmd.set_ok", path, String.valueOf(now)));
            ok(c.getSource(), tr("msg.only_new_chunks").withStyle(ChatFormatting.GRAY));
            return 1;
        }
        editFailure(c.getSource(), id, o.status(), o.errors());
        return 0;
    }

    private static void editFailure(CommandSourceStack src, String id, EditStatus st, List<FieldError> errors) {
        switch (st) {
            case NOT_FOUND -> fail(src, tr("msg.not_found", id));
            case READ_ONLY -> fail(src, tr("msg.read_only", id));
            case BUSY -> fail(src, tr("msg.busy"));
            default -> {
                fail(src, tr("msg.invalid", errors.size()));
                for (FieldError fe : errors) {
                    fail(src, Component.literal(" - " + fe.path() + ": ").append(Component.translatable(fe.langKey(),
                            fe.args().toArray())));
                }
            }
        }
    }

    private static int enable(CommandContext<CommandSourceStack> c, boolean on) throws CommandSyntaxException {
        Library lib = lib();
        List<String> unknown = new ArrayList<>();
        List<String> ids = resolveIds(lib, StringArgumentType.getString(c, "ids"), unknown);
        for (String u : unknown) {
            fail(c.getSource(), tr("msg.not_found", u));
        }
        int n = 0;
        String lastName = "";
        for (String id : ids) {
            EntryOps.Result r = lib.ops().setEnabled(id, on, c.getSource().getTextName());
            if (r.ok()) {
                n++;
                lastName = r.entry() == null ? id : r.entry().meta().name();
            } else {
                fail(c.getSource(), tr(r.error(), r.args().toArray()));
            }
        }
        lib.store().publish();
        if (n == 1) {
            ok(c.getSource(), tr(on ? "msg.enabled" : "msg.disabled", lastName));
        } else {
            ok(c.getSource(), tr(on ? "cmd.enabled_count" : "cmd.disabled_count", n));
        }
        return n;
    }

    private static int rarity(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        String tier = StringArgumentType.getString(c, "tier");
        Rarity r;
        try {
            r = Rarity.valueOf(tier.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            fail(c.getSource(), tr("cmd.bad_rarity", tier));
            return 0;
        }
        if (item(c.getSource(), lib, id) == null) {
            return 0;
        }
        StructureEntry e = lib.edits().commit(id, x -> SimpleMappings.withRarity(x, r), c.getSource().getTextName());
        if (e == null) {
            fail(c.getSource(), lib.store().isBusy(id) ? tr("msg.busy") : tr("msg.read_only", id));
            return 0;
        }
        lib.store().publish();
        ok(c.getSource(), tr("cmd.rarity_set", e.meta().name(), Component.translatable(r.langKey())));
        return 1;
    }

    /**
     * 「放在」多选的命令版（设计 3.3a，和简易页一致）：已有的那种放法保留它自己的参数，新加的按主放法套这一档的默认。
     * 列表顺序就是放法顺序，第一个成主放法。
     */
    private static int places(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        String raw = StringArgumentType.getString(c, "places");
        List<SimplePlace> wanted = new ArrayList<>();
        for (String tok : raw.trim().split("[,\\s]+")) {
            if (tok.isEmpty()) {
                continue;
            }
            SimplePlace sp = null;
            for (SimplePlace p : SimplePlace.values()) {
                if (p.getSerializedName().equalsIgnoreCase(tok)) {
                    sp = p;
                }
            }
            if (sp == null) {
                fail(c.getSource(), tr("cmd.bad_place", tok));
                return 0;
            }
            if (!wanted.contains(sp)) {
                wanted.add(sp);
            }
        }
        if (wanted.isEmpty()) {
            fail(c.getSource(), tr("cmd.bad_place", raw));
            return 0;
        }
        if (item(c.getSource(), lib, id) == null) {
            return 0;
        }
        // 原有放法里没法按简易选项留下的（认不出的、和留下那种同属一个选项的）记下来，回复里列出
        List<Component> dropped = new ArrayList<>();
        StructureEntry e = lib.edits().commit(id, x -> {
            dropped.clear();
            List<StructureEntry.PlaceOption> all = new ArrayList<>();
            boolean[] used = new boolean[x.placeCount()];
            for (SimplePlace sp : wanted) {
                StructureEntry.PlaceOption keep = null;
                for (int k = 0; k < x.placeCount() && keep == null; k++) {
                    StructureEntry one = x.onlyPlace(k);
                    if (SimpleMappings.placeOf(one).filter(p -> p == sp).isPresent()) {
                        keep = one.primaryPlace();
                        used[k] = true;
                    }
                }
                all.add(keep != null ? keep : SimpleMappings.withPlace(x.onlyPlace(0), sp).primaryPlace());
            }
            for (int k = 0; k < x.placeCount(); k++) {
                if (used[k]) {
                    continue;
                }
                StructureEntry one = x.onlyPlace(k);
                java.util.Optional<SimplePlace> p = SimpleMappings.placeOf(one);
                Component mode = Component.translatable("structworkshop.enum.height_mode."
                        + one.position().heightMode().getSerializedName());
                if (p.isEmpty()) {
                    dropped.add(tr("cmd.places_dropped_custom", k + 1, mode));
                } else if (wanted.contains(p.get())) {
                    dropped.add(tr("cmd.places_dropped_same", k + 1, mode,
                            Component.translatable("structworkshop.simple.place." + p.get().getSerializedName())));
                }
            }
            return x.withPlaces(all);
        }, c.getSource().getTextName());
        if (e == null) {
            fail(c.getSource(), lib.store().isBusy(id) ? tr("msg.busy") : tr("msg.read_only", id));
            return 0;
        }
        lib.store().publish();
        MutableComponent names = Component.empty();
        for (int i = 0; i < wanted.size(); i++) {
            if (i > 0) {
                names.append(Component.translatable("structworkshop.overview.summary.list_sep"));
            }
            names.append(Component.translatable("structworkshop.simple.place." + wanted.get(i).getSerializedName()));
        }
        ok(c.getSource(), tr("cmd.places_set", e.meta().name(), names));
        for (Component d : dropped) {
            ok(c.getSource(), d.copy().withStyle(ChatFormatting.GOLD));
        }
        ok(c.getSource(), tr("msg.only_new_chunks").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    private static int reseed(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        EntryOps.Result r = lib.ops().reseed(id, c.getSource().getTextName());
        if (!r.ok()) {
            fail(c.getSource(), tr(r.error(), r.args().toArray()));
            return 0;
        }
        lib.store().publish();
        ok(c.getSource(), tr("msg.reseeded", r.entry() == null ? id : r.entry().meta().name()));
        return 1;
    }

    private static int copyOrRename(CommandContext<CommandSourceStack> c, boolean copy) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        String newId = StringArgumentType.getString(c, "newId");
        CommandSourceStack src = c.getSource();
        CompletableFuture<EntryOps.Result> f = copy ? lib.ops().duplicate(id, newId, src.getTextName())
                : lib.ops().renameId(id, newId, src.getTextName());
        f.thenAccept(r -> {
            if (r.ok()) {
                ok(src, tr(copy ? "cmd.copied" : "cmd.renamed", id, r.id()));
            } else {
                fail(src, tr(r.error(), r.args().toArray()));
            }
        });
        return 1;
    }

    /** 要确认的操作：第一次给提示和 [确认]，10 秒内再执行一次才真的做。 */
    private static boolean confirmed(Library lib, CommandSourceStack src, String action) {
        String key = src.getTextName() + "|" + action;
        long now = System.currentTimeMillis();
        Long at = lib.confirms.get(key);
        lib.confirms.entrySet().removeIf(e -> now - e.getValue() > CONFIRM_MS);
        if (at != null && now - at <= CONFIRM_MS) {
            lib.confirms.remove(key);
            return true;
        }
        lib.confirms.put(key, now);
        return false;
    }

    private static int delete(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        String id = StringArgumentType.getString(c, "id");
        LibraryStore.StoredItem it = item(c.getSource(), lib, id);
        if (it == null) {
            return 0;
        }
        String name = it.entry() == null ? id : it.entry().meta().name();
        CommandSourceStack src = c.getSource();
        if (!confirmed(lib, src, "delete " + id)) {
            ok(src, tr("msg.delete_confirm", name).append(" ")
                    .append(button("cmd.confirm", "/" + ROOT + " delete " + id, null)));
            return 0;
        }
        lib.trash().delete(id, src.getTextName(), false).thenAccept(r -> {
            if (r.ok()) {
                ok(src, tr("msg.deleted", name, SwConfig.STORAGE_TRASH_KEEP_DAYS.get()));
            } else {
                fail(src, tr(r.error(), (Object[]) r.args()));
            }
        });
        return 1;
    }

    private static int trashList(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        List<TrashService.TrashItem> items = lib.trash().listNow();
        ok(c.getSource(), tr("cmd.trash_header", items.size()));
        for (TrashService.TrashItem t : items) {
            ok(c.getSource(), Component.literal(" " + t.name() + " ").append(Component.literal(t.key())
                            .withStyle(ChatFormatting.DARK_GRAY))
                    .append(" ").append(tr("cmd.trash_line", t.by(), t.daysLeft())).append(" ")
                    .append(button("cmd.restore", "/" + ROOT + " trash restore " + t.key(), null)));
        }
        return items.size();
    }

    private static int restore(CommandContext<CommandSourceStack> c, @Nullable String newId) throws CommandSyntaxException {
        Library lib = lib();
        String key = StringArgumentType.getString(c, "key");
        CommandSourceStack src = c.getSource();
        lib.trash().restore(key, newId, src.getTextName()).thenAccept(r -> {
            if (r.ok()) {
                StructureEntry e = lib.store().entry(r.id());
                ok(src, tr("msg.restored", e == null ? r.id() : e.meta().name()));
            } else {
                fail(src, tr(r.error(), (Object[]) r.args()));
            }
        });
        return 1;
    }

    private static int purge(CommandContext<CommandSourceStack> c, @Nullable String key) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        if (key != null && !Ids.TRASH_KEY.matcher(key).matches()) {
            fail(src, tr("msg.bad_trash_key", key));
            return 0;
        }
        // 彻底删除没法恢复，和 delete 一样先确认一次
        String cmd = "/" + ROOT + " trash purge" + (key == null ? "" : " " + key);
        if (!confirmed(lib, src, "purge " + (key == null ? "*" : key))) {
            Component what;
            if (key == null) {
                int n = lib.trash().listNow().size();
                if (n == 0) {
                    ok(src, tr("cmd.trash_header", 0));
                    return 0;
                }
                what = tr("msg.purge_all_confirm", n);
            } else {
                TrashService.TrashItem t = lib.trash().listNow().stream().filter(i -> i.key().equals(key))
                        .findFirst().orElse(null);
                if (t == null) {
                    fail(src, tr("msg.bad_trash_key", key));
                    return 0;
                }
                what = tr("msg.purge_confirm", t.name());
            }
            ok(src, what.copy().append(" ").append(button("cmd.confirm", cmd, null)));
            return 0;
        }
        lib.trash().purge(key).thenAccept(n -> ok(src, tr("cmd.purged", n)));
        return 1;
    }

    // ---- 试放、定位、估算（交给世界生成模块） ----

    private static boolean worldgenReady(CommandSourceStack src) {
        if (SwServices.worldgen() == WorldgenService.NOOP) {
            fail(src, tr("cmd.not_ready"));
            return false;
        }
        return true;
    }

    private static int place(CommandContext<CommandSourceStack> c, boolean hasPos, boolean hasRot, boolean hasMir,
                             PlaceMode mode) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String id = StringArgumentType.getString(c, "id");
        StructureEntry e = lib.store().entry(id);
        if (e == null) {
            fail(src, tr("msg.not_found", id));
            return 0;
        }
        if (!worldgenReady(src)) {
            return 0;
        }
        BlockPos pos = hasPos ? BlockPosArgument.getLoadedBlockPos(c, "pos") : BlockPos.containing(src.getPosition());
        Rotation rot = hasRot ? TemplateRotationArgument.getRotation(c, "rotation") : null;
        Mirror mir = hasMir ? TemplateMirrorArgument.getMirror(c, "mirror") : null;
        ServerPlayer actor = src.getEntity() instanceof ServerPlayer p ? p : null;
        ServerLevel level = src.getLevel();
        SwServices.worldgen().place(level, actor, e, pos, rot, mir, mode, false)
                .thenAccept(o -> placeReply(src, o));
        return 1;
    }

    private static void placeReply(CommandSourceStack src, PlaceOutcome o) {
        switch (o.status()) {
            // 撤销记录只给玩家记，控制台、命令方块放的撤不了
            case PLACED -> ok(src, Component.translatable(src.getEntity() instanceof ServerPlayer
                    ? "structworkshop.wg.placed" : "structworkshop.wg.placed_no_undo"));
            case CHECK_PASSED -> ok(src, tr("cmd.check_passed"));
            case NEED_CONFIRM_NO_UNDO -> fail(src, Component.translatable("structworkshop.wg.place_no_undo"));
            default -> fail(src, tr("cmd.place_status",
                    Component.translatable("structworkshop.test.status." + o.status().getSerializedName())));
        }
        for (CheckLine l : o.checks()) {
            Replies.line(src, Component.literal(l.isHeader() ? " ▸ " : l.ok() ? " ✔ " : " ✘ ")
                    .withStyle(l.isHeader() ? ChatFormatting.GRAY : l.ok() ? ChatFormatting.GREEN : ChatFormatting.RED)
                    .append(l.label()));
        }
    }

    private static int undo(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        if (!worldgenReady(c.getSource())) {
            return 0;
        }
        CommandSourceStack src = c.getSource();
        SwServices.worldgen().undo(p).thenAccept(o -> {
            if (o.status() == pers.roinflam.structworkshop.data.PlaceStatus.PLACED) {
                ok(src, Component.translatable("structworkshop.wg.undone"));
                for (CheckLine l : o.checks()) {
                    Replies.line(src, Component.literal(l.ok() ? " ✔ " : " ✘ ")
                            .withStyle(l.ok() ? ChatFormatting.GREEN : ChatFormatting.YELLOW).append(l.label()));
                }
            } else if (o.status() == pers.roinflam.structworkshop.data.PlaceStatus.NOT_FOUND) {
                fail(src, Component.translatable("structworkshop.wg.nothing_to_undo"));
            } else {
                placeReply(src, o);
            }
        });
        return 1;
    }

    private static int locate(CommandContext<CommandSourceStack> c, int radius, boolean verify)
            throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String id = StringArgumentType.getString(c, "id");
        StructureEntry e = lib.store().entry(id);
        if (e == null) {
            fail(src, tr("msg.not_found", id));
            return 0;
        }
        if (!worldgenReady(src)) {
            return 0;
        }
        BlockPos from = BlockPos.containing(src.getPosition());
        MinecraftServer server = src.getServer();
        // 关服时 Library 取消它（带 verify 时要读盘，退出世界后不该接着搜）
        CancelToken token = lib.trackCommand();
        var dim = src.getLevel().dimension();
        SwServices.worldgen().locate(src.getLevel(), e, from, radius, verify, token).whenComplete((hits, err) -> {
            lib.untrackCommand(token);
            if (token.cancelled() || !server.isRunning() || server.isStopped()) {
                return;
            }
            if (err != null) {
                LOGGER.error("structworkshop: /sw locate {} failed", id, err);
                fail(src, tr("msg.error"));
                return;
            }
            if (hits.isEmpty()) {
                fail(src, Component.translatable("structworkshop.wg.locate_none", radius, e.meta().name()));
                return;
            }
            // Locator 已按距离排好；只有第一行写「最近的」，后面的按距离往下列
            List<LocateHit> shown = hits.subList(0, Math.min(3, hits.size()));
            for (int i = 0; i < shown.size(); i++) {
                LocateHit h = shown.get(i);
                Component state = Component.translatable(h.verified() ? "structworkshop.wg.locate.verified"
                        : "structworkshop.wg.locate.predicted");
                String tp = Teleports.command(dim, h.pos().getX(), String.valueOf(h.pos().getY()), h.pos().getZ());
                ok(src, Component.translatable(i == 0 ? "structworkshop.wg.locate_found"
                                        : "structworkshop.wg.locate_found_more", e.meta().name(),
                                h.pos().toShortString(), h.distance(), state).append(" ")
                        .append(button("cmd.teleport", tp, "cmd.teleport_hint")));
            }
        });
        return 1;
    }

    private static int estimate(CommandContext<CommandSourceStack> c, int window) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String id = StringArgumentType.getString(c, "id");
        StructureEntry e = lib.store().entry(id);
        if (e == null) {
            fail(src, tr("msg.not_found", id));
            return 0;
        }
        if (!worldgenReady(src)) {
            return 0;
        }
        ServerLevel level = src.getLevel();
        MinecraftServer server = src.getServer();
        CancelToken token = lib.trackCommand();
        SwServices.worldgen().estimate(level, e, level.getSharedSpawnPos(), window, r -> {
        }, token).whenComplete((r, err) -> {
            lib.untrackCommand(token);
            if (token.cancelled() || !server.isRunning() || server.isStopped()) {
                return;
            }
            if (err != null) {
                LOGGER.error("structworkshop: /sw estimate {} failed", id, err);
                fail(src, tr("msg.error"));
                return;
            }
            ok(src, Component.translatable("structworkshop.wg.estimate", r.candidates(), r.passed(),
                    Math.round(r.perMillion() * 10) / 10.0));
            if (r.candidates() > 0 && r.passed() * 10 < r.candidates()) {
                ok(src, Component.translatable("structworkshop.wg.estimate_narrow"));
            }
            for (Component h : r.hints()) {
                ok(src, h);
            }
        });
        return 1;
    }

    // ---- 导入导出、重新选址、维护 ----

    /** 按记住的缺失方块规则导入（设计 15.4「整批导入、命令导入的默认规则」）。 */
    private static int importFile(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String file = StringArgumentType.getString(c, "file").trim();
        RemapCommands.importFile(lib, file, src.getTextName()).thenAccept(r -> send(src, r));
        return 1;
    }

    private static int missing(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        RemapCommands.missing(lib(), StringArgumentType.getString(c, "id")).thenAccept(r -> send(src, r));
        return 1;
    }

    private static int missingApply(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        RemapCommands.missingApply(lib(), StringArgumentType.getString(c, "id"), src.getTextName())
                .thenAccept(r -> send(src, r));
        return 1;
    }

    /** 记住的缺失方块规则的补全：原名带冒号等字符时加上英文双引号。 */
    private static final SuggestionProvider<CommandSourceStack> RULE_NAMES = (ctx, b) -> {
        Library lib = LibraryModule.current();
        List<String> names = new java.util.ArrayList<>();
        if (lib != null) {
            for (String k : lib.importRules().all().keySet()) {
                names.add(k.contains(" ") ? '"' + k + '"' : k);
            }
        }
        return SharedSuggestionProvider.suggest(names, b);
    };

    private static int export(CommandContext<CommandSourceStack> c, boolean schem) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String id = StringArgumentType.getString(c, "id");
        ServerPlayer p = src.getEntity() instanceof ServerPlayer sp ? sp : null;
        lib.importExport().export(id, schem, p, 0).thenAccept(x -> {
            if (x.ok()) {
                ok(src, tr("cmd.exported", String.valueOf(x.file())));
            } else {
                fail(src, tr(String.valueOf(x.error()), id));
            }
        });
        return 1;
    }

    private static int relocate(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String id = StringArgumentType.getString(c, "id");
        if (item(src, lib, id) == null) {
            return 0;
        }
        if (!confirmed(lib, src, "relocate " + id)) {
            ok(src, tr("msg.relocate_confirm").append(" ")
                    .append(button("cmd.confirm", "/" + ROOT + " relocate " + id, null)));
            return 0;
        }
        if (!worldgenReady(src)) {
            return 0;
        }
        SwServices.worldgen().relocateFixed(id);
        // 黄点「固定点是按旧参数选的址」跟着清掉
        lib.store().publish();
        ok(src, tr("cmd.relocated", id));
        return 1;
    }

    /** 分类名的补全：按空格切开后补最后一个词。 */
    private static final SuggestionProvider<CommandSourceStack> CATEGORY_ARGS = (ctx, b) -> {
        Library lib = LibraryModule.current();
        List<String> s = lib == null ? List.of() : CategoryCommands.suggestions(lib, true);
        String rem = b.getRemaining();
        int sp = rem.lastIndexOf(' ');
        com.mojang.brigadier.suggestion.SuggestionsBuilder sub = sp < 0 ? b : b.createOffset(b.getStart() + sp + 1);
        return SharedSuggestionProvider.suggest(s, sub);
    };

    private static int categoryList(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return send(c.getSource(), CategoryCommands.list(lib()));
    }

    private static int category(CommandContext<CommandSourceStack> c, String sub, String args)
            throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        return send(src, CategoryCommands.run(lib(), sub, args, src.getTextName()));
    }

    private static int send(CommandSourceStack src, CategoryCommands.Reply r) {
        for (Component line : r.lines()) {
            if (r.ok()) {
                ok(src, line);
            } else {
                fail(src, line);
            }
        }
        return r.ok() ? 1 : 0;
    }

    private static int reload(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        ConfigReload.Outcome config = ConfigReload.reload();
        reportConfig(src, config);
        String overridesError = pers.roinflam.structworkshop.overrides.OverridesModule.reload();
        if (overridesError != null) {
            fail(src, tr("native.reload.read_failed", overridesError));
        }
        lib.reloadAll(src.getTextName(), stats -> {
            ok(src, tr("msg.reloaded", stats.total(), stats.problems()));
            if (lib.categoryReloadKept()) {
                ok(src, tr("msg.reload_categories_kept").withStyle(ChatFormatting.YELLOW));
            }
            if (lib.importRulesReloadKept()) {
                ok(src, tr("msg.reload_import_rules_kept").withStyle(ChatFormatting.YELLOW));
            }
        });
        return config.ok() && overridesError == null ? 1 : 0;
    }

    // 变了的键最多列这么多行，再多的只报个数
    private static final int CONFIG_LINES = 12;

    private static void reportConfig(CommandSourceStack src, ConfigReload.Outcome o) {
        reportConfig(src, o, "msg.config_reloaded");
    }

    /** 配置界面保存后给房主的回报，格式和 /sw reload 一样，只是开头一句不同；没有变化时不报。 */
    public static void reportConfigSaved(CommandSourceStack src, ConfigReload.Outcome o) {
        if (!o.ok() || !o.changes().isEmpty() || o.corrected()) {
            reportConfig(src, o, "config.saved");
        }
    }

    private static void reportConfig(CommandSourceStack src, ConfigReload.Outcome o, String header) {
        if (!o.ok()) {
            fail(src, tr(o.badSyntax() ? "msg.config_read_failed" : "msg.config_io_failed", o.file(), o.error()));
            return;
        }
        if (o.changes().isEmpty()) {
            ok(src, tr("msg.config_unchanged", o.file()));
        } else {
            ok(src, tr(header, o.file(), o.changes().size()));
            List<String> restart = new ArrayList<>();
            for (int i = 0; i < o.changes().size(); i++) {
                ConfigReload.Change ch = o.changes().get(i);
                if (ch.needsRestart()) {
                    restart.add(ch.key());
                }
                if (i < CONFIG_LINES) {
                    Replies.line(src, Component.literal("  " + ch.key() + ": " + ch.before() + " → " + ch.after())
                            .withStyle(ChatFormatting.GRAY));
                }
            }
            if (o.changes().size() > CONFIG_LINES) {
                Replies.line(src, tr("msg.config_more", o.changes().size() - CONFIG_LINES)
                        .withStyle(ChatFormatting.GRAY));
            }
            if (!restart.isEmpty()) {
                Replies.line(src, tr("msg.config_restart", String.join(", ", restart))
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        if (o.corrected()) {
            Replies.line(src, tr("msg.config_corrected").withStyle(ChatFormatting.YELLOW));
        }
    }

    private static int prune(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        int days = IntegerArgumentType.getInteger(c, "days");
        ok(src, tr("cmd.prune_warn").withStyle(ChatFormatting.GRAY));
        lib.io().supply(() -> lib.templates().prune(days)).thenAccept(n -> lib.main().execute(() -> {
            lib.templates().flushIndex();
            ok(src, tr("cmd.pruned_cache", n));
        }));
        return 1;
    }

    private static int debugChunk(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        if (!worldgenReady(src)) {
            return 0;
        }
        List<CheckLine> lines = SwServices.worldgen().debugChunk(src.getLevel(),
                new ChunkPos(BlockPos.containing(src.getPosition())));
        if (lines.isEmpty()) {
            ok(src, tr("cmd.debug_empty"));
        }
        for (CheckLine l : lines) {
            ok(src, Component.literal(l.isHeader() ? " ▸ " : l.ok() ? " ✔ " : " ✘ ").withStyle(l.isHeader()
                    ? ChatFormatting.GRAY : l.ok() ? ChatFormatting.GREEN : ChatFormatting.RED).append(l.label()));
        }
        // 事后清树（5.6）：本区块是否还在排队，以及开服以来的累计耗时
        RegrowthQueue.Totals rt = RegrowthQueue.totals();
        ok(src, tr("cmd.debug_regrowth", tr(RegrowthQueue.pending(src.getLevel(),
                        new ChunkPos(BlockPos.containing(src.getPosition()))) ? "cmd.debug_regrowth.pending"
                        : "cmd.debug_regrowth.done"), rt.chunks(),
                rt.chunks() == 0 ? "0" : String.format(java.util.Locale.ROOT, "%.1f", rt.nanos() / 1000.0 / rt.chunks()),
                rt.cleared(), rt.restored()).withStyle(ChatFormatting.GRAY));
        return lines.size();
    }

    private static int debugGenerate(CommandContext<CommandSourceStack> c, int count) throws CommandSyntaxException {
        Library lib = lib();
        CommandSourceStack src = c.getSource();
        String id = StringArgumentType.getString(c, "id");
        StructureEntry e = lib.store().entry(id);
        if (e == null) {
            fail(src, tr("msg.not_found", id));
            return 0;
        }
        if (!worldgenReady(src)) {
            return 0;
        }
        SwServices.worldgen().debugGenerate(src.getLevel(), e, BlockPos.containing(src.getPosition()), count)
                .thenAccept(lines -> lines.forEach(l -> ok(src, l)));
        return 1;
    }

    private static int panel(CommandContext<CommandSourceStack> c, OpenScreen screen) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        lib().out().send(p, new S2COpenScreen(screen, null));
        return 1;
    }
}
