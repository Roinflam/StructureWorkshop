package pers.roinflam.structworkshop.library;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.ResourceOrTagKeyArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.core.Teleports;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.overrides.NativeLocate;
import pers.roinflam.structworkshop.overrides.SubRule;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.service.WorldgenService;

// 原版 findNearestMapStructure 只认 ConcentricRings / RandomSpread，碰到 WorkshopPlacement 找不到；
// 不写 mixin，注册命令时换掉原版节点的执行体（Brigadier 合并同名节点时新的覆盖旧的）；结果异步发出，命令返回 1。
public final class VanillaLocateBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DynamicCommandExceptionType NOT_FOUND = new DynamicCommandExceptionType(
            s -> Component.translatable("commands.locate.structure.not_found", s));
    private static final DynamicCommandExceptionType INVALID = new DynamicCommandExceptionType(
            s -> Component.translatable("commands.locate.structure.invalid", s));

    // 搜索线程池只有两个线程，还和 /sw locate、估算共用，条件窄时一次能搜一分钟，所以同一时间只放一次。
    private static volatile @Nullable MinecraftServer busyOn;
    static final int SEARCH_RADIUS = 6400;
    private static volatile @Nullable CancelToken busyToken;

    private VanillaLocateBridge() {
    }

    public static void install(CommandDispatcher<CommandSourceStack> d, Supplier<Library> libs) {
        CommandNode<CommandSourceStack> locate = d.getRoot().getChild("locate");
        CommandNode<CommandSourceStack> structure = locate == null ? null : locate.getChild("structure");
        CommandNode<CommandSourceStack> arg = structure == null ? null : structure.getChild("structure");
        if (arg == null || arg.getCommand() == null) {
            LOGGER.warn("structworkshop: vanilla /locate structure not found, saved structures stay unlocatable there");
            return;
        }
        Command<CommandSourceStack> original = arg.getCommand();
        d.register(Commands.literal("locate").then(Commands.literal("structure")
                .then(Commands.argument("structure", ResourceOrTagKeyArgument.resourceOrTagKey(Registries.STRUCTURE))
                        .executes(c -> run(c, original, libs.get())))
                // 只用来往补全里添存档结构的名字：补全不看 requires，解析和发给客户端的命令树会跳过它。
                // 合并同名节点时补全不会被换掉，所以没法直接改原版那个参数
                .then(Commands.argument("structworkshop_saved", ResourceLocationArgument.id())
                        .requires(s -> false)
                        .suggests((c, b) -> {
                            Library lib = libs.get();
                            return lib == null ? b.buildFuture()
                                    : SavedNames.suggest(lib, c.getSource().getServer(), b);
                        }))));
    }

    // ServerStoppingEvent 和 ServerStoppedEvent 各调一次，tick 里崩了的服务端只发后者。
    static void stop(MinecraftServer server) {
        if (busyOn == server) {
            CancelToken t = busyToken;
            if (t != null) {
                t.cancel();
            }
            busyOn = null;
            busyToken = null;
        }
    }

    // Locator 按候选区块中心筛半径，报的却是结构（或接力那一块）中心，两者能差出大半个对角线，所以留出长 + 宽和两个区块的余量。
    public static int searchRadius(int bestDist, Vec3i size) {
        if (bestDist < 0) {
            return SEARCH_RADIUS;
        }
        long r = (long) bestDist + size.getX() + size.getZ() + 32L;
        return (int) Math.min(SEARCH_RADIUS, r);
    }

    @Nullable
    static WorkshopStage stageOf(ResourceLocation id) {
        if (id.equals(SwIds.id("normal"))) {
            return WorkshopStage.NORMAL;
        }
        if (id.equals(SwIds.id("late"))) {
            return WorkshopStage.LATE;
        }
        return null;
    }

    public record Pick(int index, LocateHit hit) {
    }

    @Nullable
    public static Pick nearest(List<? extends List<LocateHit>> perEntry) {
        Pick best = null;
        for (int i = 0; i < perEntry.size(); i++) {
            List<LocateHit> hits = perEntry.get(i);
            if (hits == null) {
                continue;
            }
            for (LocateHit h : hits) {
                if (best == null || h.distance() < best.hit().distance()
                        || (h.distance() == best.hit().distance() && h.verified() && !best.hit().verified())) {
                    best = new Pick(i, h);
                }
            }
        }
        return best;
    }

    private static int run(CommandContext<CommandSourceStack> c, Command<CommandSourceStack> original,
                           @Nullable Library lib) throws CommandSyntaxException {
        ResourceOrTagKeyArgument.Result<?> r = c.getArgument("structure", ResourceOrTagKeyArgument.Result.class);
        ResourceLocation asked = r.unwrap().left().map(k -> k.location()).orElse(null);
        Map.Entry<ResourceLocation, SubRule> sub = asked == null ? null : substituteFor(asked);
        if (sub != null) {
            return locateSubstituted(c, r.asPrintable(), sub.getKey(), sub.getValue());
        }
        StructureEntry named = asked == null || lib == null ? null
                : SavedNames.find(lib, c.getSource().getServer(), asked);
        WorkshopStage stage = asked == null ? null : stageOf(asked);
        if (stage == null && named == null) {
            return locateVanilla(c, original);
        }
        String printable = r.asPrintable();
        if (lib == null || SwServices.worldgen() == WorldgenService.NOOP) {
            throw NOT_FOUND.create(printable);
        }
        List<StructureEntry> entries = named != null ? List.of(named) : entriesFor(lib, stage);
        if (entries.isEmpty()) {
            throw NOT_FOUND.create(printable);
        }
        CommandSourceStack src = c.getSource();
        ServerLevel level = src.getLevel();
        MinecraftServer server = level.getServer();
        Component wrongDim = entries.size() == 1 ? SavedNames.wrongDimension(level, entries.get(0)) : null;
        if (wrongDim != null) {
            Replies.fail(src, wrongDim);
            return 0;
        }
        if (busyOn == server) {
            src.sendFailure(Component.translatable("structworkshop.cmd.vanilla_locate_busy"));
            return 0;
        }
        CancelToken token = new CancelToken();
        busyOn = server;
        busyToken = token;
        BlockPos from = BlockPos.containing(src.getPosition());
        long t0 = System.nanoTime();
        long[] mainNanos = {0L};
        // 一个搜失败只当没找到，不丢别的结构的结果
        List<List<LocateHit>> results = new ArrayList<>(entries.size());
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (StructureEntry e : entries) {
            chain = chain.thenCompose(v -> {
                if (token.cancelled() || !server.isRunning() || server.isStopped()) {
                    results.add(null);
                    return CompletableFuture.completedFuture(null);
                }
                long s0 = System.nanoTime();
                CompletableFuture<List<LocateHit>> one;
                try {
                    Pick sofar = nearest(results);
                    int radius = searchRadius(sofar == null ? -1 : sofar.hit().distance(), e.template().size());
                    one = SwServices.worldgen().locate(level, e, from, radius, true, token);
                } catch (Throwable ex) {
                    // 起步就抛（Error 也算）不能让整条链断在这里，不然占位放不开
                    one = CompletableFuture.failedFuture(ex);
                }
                mainNanos[0] += System.nanoTime() - s0;
                return one.handle((hits, err) -> {
                    if (err != null) {
                        LOGGER.error("structworkshop: /locate structure {} failed on {}", printable, e.id(), err);
                    }
                    results.add(err == null ? hits : null);
                    return null;
                });
            });
        }
        chain.whenComplete((v, err) -> {
            if (busyToken == token) {
                busyOn = null;
                busyToken = null;
            }
            if (err != null) {
                LOGGER.error("structworkshop: /locate structure {} failed", printable, err);
            }
            if (token.cancelled() || !server.isRunning() || server.isStopped()) {
                return;
            }
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            LOGGER.info("structworkshop: /locate structure {} searched {} saved structures in {} ms "
                    + "(main thread {} us to start them)", printable, entries.size(), ms, mainNanos[0] / 1000L);
            Pick best = nearest(results);
            if (best == null) {
                src.sendFailure(Component.translatable("commands.locate.structure.not_found", printable));
                return;
            }
            String name = entries.get(best.index()).meta().name();
            show(src, from, best.hit().pos(), Component.translatable(best.hit().verified()
                    ? "structworkshop.cmd.vanilla_locate_name"
                    : "structworkshop.cmd.vanilla_locate_name_predicted", printable, name));
        });
        return 1;
    }

    @Nullable
    public static Map.Entry<ResourceLocation, SubRule> substituteFor(ResourceLocation original) {
        for (Map.Entry<ResourceLocation, SubRule> e : SwServices.overrides().snapshot().substitutes().entrySet()) {
            if (e.getValue().original().equals(original)) {
                return e;
            }
        }
        return null;
    }

    // 原结构的群系已置空，原版找它找不到；承载结构在原来的集里、摆放也是原来的，交给原版定位照常能找。
    private static int locateSubstituted(CommandContext<CommandSourceStack> c, String printable,
                                         ResourceLocation carrierId, SubRule rule) throws CommandSyntaxException {
        CommandSourceStack src = c.getSource();
        ServerLevel level = src.getLevel();
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Holder<Structure> carrier = reg.getHolder(ResourceKey.create(Registries.STRUCTURE, carrierId)).orElse(null);
        if (carrier == null) {
            throw NOT_FOUND.create(printable);
        }
        BlockPos from = BlockPos.containing(src.getPosition());
        Library lib = LibraryModule.current();
        StructureEntry by = lib == null ? null : lib.store().snapshot().all().get(rule.entryId());
        String name = by != null ? by.meta().name() : rule.entryId();
        Component label = Component.translatable("structworkshop.cmd.vanilla_locate_substituted", printable, name);
        long limit = NativeLocate.limitNanos();
        if (limit <= 0) {
            Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
                    .findNearestMapStructure(level, HolderSet.direct(carrier), from, NativeLocate.RADIUS, false);
            if (found == null) {
                throw NOT_FOUND.create(printable);
            }
            return show(src, from, found.getFirst(), label);
        }
        return timed(src, printable, HolderSet.direct(carrier), limit,
                (hit, took) -> show(src, from, hit.getFirst(), label));
    }

    private static int locateVanilla(CommandContext<CommandSourceStack> c, Command<CommandSourceStack> original)
            throws CommandSyntaxException {
        long limit = NativeLocate.limitNanos();
        if (limit <= 0) {
            return original.run(c);
        }
        ResourceOrTagKeyArgument.Result<Structure> r = ResourceOrTagKeyArgument.getResourceOrTagKey(c, "structure",
                Registries.STRUCTURE, INVALID);
        CommandSourceStack src = c.getSource();
        Registry<Structure> reg = src.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<? extends HolderSet<Structure>> set = r.unwrap().map(
                k -> reg.getHolder(k).map(h -> HolderSet.direct(h)), reg::getTag);
        if (set.isEmpty()) {
            throw INVALID.create(r.asPrintable());
        }
        BlockPos from = BlockPos.containing(src.getPosition());
        return timed(src, r.asPrintable(), set.get(), limit, (hit, took) -> {
            // 名字和日志照 LocateCommand.showLocateResult 写；不直接调它是因为它点坐标填的是顶层 /tp
            String name = r.unwrap().map(k -> k.location().toString(), t -> "#" + t.location() + " ("
                    + hit.getSecond().unwrapKey().map(k -> k.location().toString()).orElse("[unregistered]") + ")");
            LOGGER.info("Locating element {} took {} ms", name, took.toMillis());
            return show(src, from, hit.getFirst(), name);
        });
    }

    private interface Show {
        int show(Pair<BlockPos, Holder<Structure>> hit, Duration took);
    }

    // 转到后几个 tick 里搜的先返回 1，execute store 拿不到距离，结果到时再发。
    private static int timed(CommandSourceStack src, String printable, HolderSet<Structure> set, long limit, Show show)
            throws CommandSyntaxException {
        ServerLevel level = src.getLevel();
        String dim = level.dimension().location().toString();
        boolean[] sync = {true};
        int[] ret = {0};
        boolean[] missing = {false};
        NativeLocate.Start s = NativeLocate.search(level, set, BlockPos.containing(src.getPosition()), limit,
                (hit, timedOut, covered, took) -> {
                    if (timedOut) {
                        NativeLocate.Result t = NativeLocate.timeout(printable, dim, limit, covered);
                        Replies.fail(src, t.lines().get(0));
                        for (int i = 1; i < t.lines().size(); i++) {
                            Replies.line(src, t.lines().get(i));
                        }
                    } else if (hit == null) {
                        if (sync[0]) {
                            missing[0] = true;
                        } else {
                            src.sendFailure(Component.translatable("commands.locate.structure.not_found", printable));
                        }
                    } else {
                        ret[0] = show.show(hit, took);
                    }
                });
        sync[0] = false;
        if (s == NativeLocate.Start.BUSY) {
            Replies.fail(src, Component.translatable("structworkshop.native.locate.busy"));
            return 0;
        }
        if (s == NativeLocate.Start.PENDING) {
            return 1;
        }
        if (missing[0]) {
            throw NOT_FOUND.create(printable);
        }
        return ret[0];
    }

    static List<StructureEntry> entriesFor(Library lib, WorkshopStage stage) {
        List<StructureEntry> out = new ArrayList<>();
        for (StructureEntry e : lib.store().snapshot().usable()) {
            if (e.terrain().stage() == stage) {
                out.add(e);
            }
        }
        return out;
    }

    // 照原版 showLocateResult：坐标 Y 写 ~，距离按水平算
    private static int show(CommandSourceStack src, BlockPos from, BlockPos pos, Object name) {
        int dx = pos.getX() - from.getX();
        int dz = pos.getZ() - from.getZ();
        int dist = Mth.floor(Mth.sqrt((float) ((double) dx * dx + (double) dz * dz)));
        Component coords = ComponentUtils.wrapInSquareBrackets(
                        Component.translatable("chat.coordinates", pos.getX(), "~", pos.getZ()))
                .withStyle(s -> s.withColor(ChatFormatting.GREEN)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                                Teleports.command(src.getLevel().dimension(), pos.getX(), "~", pos.getZ())))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("chat.coordinates.tooltip"))));
        src.sendSuccess(() -> Component.translatable("commands.locate.structure.success", name, coords, dist), false);
        return dist;
    }
}
