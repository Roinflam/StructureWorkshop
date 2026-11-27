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
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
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

/**
 * 原版 {@code /locate structure} 指着承载结构（structworkshop:normal / late）时，找最近的一处工坊结构（设计 6.5）。
 * <p>
 * 原版 {@code ChunkGenerator.findNearestMapStructure} 只认 ConcentricRings / RandomSpread 两种放置，碰到
 * {@code WorkshopPlacement} 直接返回找不到；它又是在主线程上同步搜的，照它的路子在主线程上逐个结构预测会卡服。
 * 所以不动注册表、不写 mixin：命令注册时（原版命令已经注册完）把原版 {@code locate structure <structure>}
 * 节点的执行体换成一层包装——Brigadier 往已有的同名节点上合并时，新节点带的执行体会覆盖旧的，权限要求、补全照旧。
 * 参数是承载结构就把这个生成时机下所有在用的结构依次交给 {@link WorldgenService#locate}（搜索线程上跑，
 * 主线程只按批读已加载区块；带核实，已生成没加载的区块会去读存档；前面已经找到一处时，后面的只搜那么远），
 * 全部回来后在主线程上按原版的格式发最近那一处，没核实过的在名字后面标「预测」；
 * 别的结构、结构标签照原版的办法找，但交给 {@link NativeLocate} 分到多个 tick 里搜、有时限（原版在主线程上一口气
 * 搜满 100 圈，在不出结构的世界里能卡死服务器）；时限配成 0 时原样交还原来的执行体。
 * 被整座顶替的结构换成它的承载结构，同样分 tick 找（设计 17.6）。
 * <p>
 * 结果是异步发出的，命令本身的返回值是 1（原版返回距离），{@code execute store} 拿不到距离。
 * 每次 RegisterCommandsEvent（开服、/reload）装一次；接管与否只看原版节点在不在，和配置、权限模组无关。
 */
public final class VanillaLocateBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DynamicCommandExceptionType NOT_FOUND = new DynamicCommandExceptionType(
            s -> Component.translatable("commands.locate.structure.not_found", s));
    private static final DynamicCommandExceptionType INVALID = new DynamicCommandExceptionType(
            s -> Component.translatable("commands.locate.structure.invalid", s));

    /**
     * 正在跑的那一次属于哪个服务端、用的哪个取消标记。搜索线程池只有两个线程，还和 /sw locate、估算共用；
     * 条件很窄时一次能搜一分钟，所以同一时间只放一次，没完时再发就让人等。结构是一个接一个搜的，只占一条线程。
     * 关服时 {@link #stop} 取消并清掉，单人退出世界时没完成的那次不会挡住下一个世界。两个字段只在主线程上改。
     */
    private static volatile @Nullable MinecraftServer busyOn;
    /** 默认搜索半径，和 /sw locate 不写半径时一样。 */
    static final int SEARCH_RADIUS = 6400;
    private static volatile @Nullable CancelToken busyToken;

    private VanillaLocateBridge() {
    }

    /** 在 RegisterCommandsEvent 里调；原版节点不在（被别的模组拿掉了）就什么都不做。 */
    static void install(CommandDispatcher<CommandSourceStack> d) {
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
                        .executes(c -> run(c, original)))));
    }

    /**
     * 关服时调：取消没搜完的那次，放开占位。ServerStoppingEvent 和 ServerStoppedEvent 里各调一次
     * （tick 里崩了的服务端只发后者），第二次什么都不做。
     */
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

    /**
     * 后面的结构搜多远：前面已经找到 bestDist 远的一处时，只有 bestDist 以内的才可能赢。Locator 先按候选区块中心
     * 筛半径，报的却是结构（或接力的那一块）中心，两者能差出结构的大半个对角线，所以再留出长 + 宽和两个区块的余量。
     * 还没找到（bestDist &lt; 0）或剪完反而更远时用默认半径。
     */
    public static int searchRadius(int bestDist, Vec3i size) {
        if (bestDist < 0) {
            return SEARCH_RADIUS;
        }
        long r = (long) bestDist + size.getX() + size.getZ() + 32L;
        return (int) Math.min(SEARCH_RADIUS, r);
    }

    /** 承载结构的 ID 对应哪个生成时机；不是承载结构返回 null。 */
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

    /** 挑出来的一处：index 是第几个结构，hit 是它的那一处。 */
    public record Pick(int index, LocateHit hit) {
    }

    /**
     * 每个结构各自找到的几处里挑最近的一处：距离小的赢；一样近时已生成的赢，再一样就取靠前的结构。
     * 列表可以没排序、可以为空、可以是 null（那个结构没搜成）。一处都没有返回 null。
     */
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

    private static int run(CommandContext<CommandSourceStack> c, Command<CommandSourceStack> original)
            throws CommandSyntaxException {
        ResourceOrTagKeyArgument.Result<?> r = c.getArgument("structure", ResourceOrTagKeyArgument.Result.class);
        ResourceLocation asked = r.unwrap().left().map(k -> k.location()).orElse(null);
        Map.Entry<ResourceLocation, SubRule> sub = asked == null ? null : substituteFor(asked);
        if (sub != null) {
            return locateSubstituted(c, r.asPrintable(), sub.getKey(), sub.getValue());
        }
        WorkshopStage stage = asked == null ? null : stageOf(asked);
        if (stage == null) {
            return locateVanilla(c, original);
        }
        String printable = r.asPrintable();
        Library lib = LibraryModule.current();
        if (lib == null || SwServices.worldgen() == WorldgenService.NOOP) {
            throw NOT_FOUND.create(printable);
        }
        List<StructureEntry> entries = entriesFor(lib, stage);
        if (entries.isEmpty()) {
            throw NOT_FOUND.create(printable);
        }
        CommandSourceStack src = c.getSource();
        ServerLevel level = src.getLevel();
        MinecraftServer server = level.getServer();
        if (busyOn == server) {
            src.sendFailure(Component.translatable("structworkshop.cmd.vanilla_locate_busy"));
            return 0;
        }
        CancelToken token = new CancelToken();
        busyOn = server;
        busyToken = token;
        BlockPos from = BlockPos.containing(src.getPosition());
        long t0 = System.nanoTime();
        // 主线程上花的时间：每个结构的起步（筛条目、draftContext）都在主线程上，第一个在这里，
        // 后面的在前一个回来后的主线程回调里（Locator 用 server.execute 完成 future）
        long[] mainNanos = {0L};
        // 一个结构搜完再交下一个。某一个搜失败只当它没找到，不丢别的结构的结果。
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
                    // 前面已经有一处了，后面的结构只搜得过它的范围（留出这个结构自己的宽度）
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

    /** 被整座顶替的结构 ID 对应哪个承载结构；没被顶替返回 null。 */
    @Nullable
    public static Map.Entry<ResourceLocation, SubRule> substituteFor(ResourceLocation original) {
        for (Map.Entry<ResourceLocation, SubRule> e : SwServices.overrides().snapshot().substitutes().entrySet()) {
            if (e.getValue().original().equals(original)) {
                return e;
            }
        }
        return null;
    }

    /**
     * 原结构的群系已经置空，原版找它只会找不到；承载结构就在原来的集里、用的是原来的摆放，交给原版的定位照常能找。
     * 和原版一样在主线程上同步找，回执里写原结构的 ID 和顶替者的名字。
     */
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

    /**
     * 普通结构和结构标签：原版的搜索不再在一个 tick 里搜到头，交给 {@link NativeLocate} 分到多个 tick 里搜，
     * 超过 worldgen.locateTimeLimitSeconds 停下回超时。找到时的回复和原版一样（LocateCommand.showLocateResult）。
     * 时限设成 0 时原样交还原版的执行体。
     */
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

    /**
     * 当场搜完的照原版：找到返回距离，找不到抛「找不到」。转到之后几个 tick 里搜的先返回 1（execute store 拿不到距离），
     * 结果到时再发。
     */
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

    /** 这个生成时机下在用的结构（和自然生成用的是同一份快照）。 */
    static List<StructureEntry> entriesFor(Library lib, WorkshopStage stage) {
        List<StructureEntry> out = new ArrayList<>();
        for (StructureEntry e : lib.store().snapshot().usable()) {
            if (e.terrain().stage() == stage) {
                out.add(e);
            }
        }
        return out;
    }

    /** 照原版 LocateCommand.showLocateResult 的格式：坐标 Y 写 ~，距离按水平算；点一下填的传送命令见 Teleports。 */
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
