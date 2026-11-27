package pers.roinflam.structworkshop.overrides;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.Teleports;


/**
 * 按原版的办法找最近的结构，但不在主线程上一口气搜到头。{@code /sw native locate} 和接管的原版
 * {@code /locate structure}（{@code VanillaLocateBridge}）都走这里。
 * <p>
 * 原版 findNearestMapStructure 在主线程上一口气搜满 100 圈，候选区块要一路生成到结构起点才知道有没有，
 * 不能挪到别的线程。在 VoidGen 这类不出结构的世界里一次能卡一到几分钟，看门狗 30 秒就关服。
 * 所以照原版的搜索顺序拆成一步一个候选：命令里先搜 {@link #FIRST_SLICE_NANOS}，没完就在之后每个 tick 末尾
 * 搜 {@link #TICK_BUDGET_NANOS}，从开始算超过 worldgen.locateTimeLimitSeconds 就停下按超时回。同一时间只跑一次。
 */
public final class NativeLocate {
    private static final Logger LOGGER = LogUtils.getLogger();
    // 和原版 /locate 一样的搜索半径（圈数）
    public static final int RADIUS = 100;
    // 主世界里多数结构原版一两百毫秒就找到，命令里当场搜完、当场回话
    static final long FIRST_SLICE_NANOS = 50_000_000L;
    // 每 tick 多占半个 tick；10 秒上限下总共能搜约 5 秒，原版在主世界搜沉没之城约 1.1 秒
    static final long TICK_BUDGET_NANOS = 25_000_000L;

    public record Result(boolean found, List<Component> lines) {
    }

    /** 搜完（hit 为 null 是没找到）或超时时调，都在主线程上。 */
    public interface Done {
        void accept(@Nullable Pair<BlockPos, Holder<Structure>> hit, boolean timedOut, int coveredBlocks,
                    Duration took);
    }

    public enum Start {
        /** 已经有一次在跑，没开始，done 不会被调。 */
        BUSY,
        /** 当场搜完，done 已经调过了。 */
        DONE,
        /** 之后在某个 tick 里调 done。 */
        PENDING
    }

    private static @Nullable Job running;

    private NativeLocate() {
    }

    // 测试里用，代替配置的时限和命令里先搜的那一段（测试不改真配置）
    public static volatile @Nullable Long limitOverride;
    public static volatile @Nullable Long firstSliceOverride;

    /** 配置的时限（纳秒），0 是不限。 */
    public static long limitNanos() {
        Long o = limitOverride;
        if (o != null) {
            return o;
        }
        int s = SwConfig.SPEC.isLoaded() ? SwConfig.WORLDGEN_LOCATE_TIME_LIMIT.get() : 10;
        return s * 1_000_000_000L;
    }

    /** 主线程上调。timeoutNanos 为 0 时不限时间（仍然分到多个 tick 里搜）。 */
    public static Start search(ServerLevel level, HolderSet<Structure> structures, BlockPos from, long timeoutNanos,
                               Done done) {
        if (running != null) {
            return Start.BUSY;
        }
        Job job = new Job(level, new Search(level, structures, from, RADIUS, false), timeoutNanos, done);
        running = job;
        Long first = firstSliceOverride;
        step(job, first != null ? first : FIRST_SLICE_NANOS);
        return running == job ? Start.PENDING : Start.DONE;
    }

    /**
     * {@code /sw native locate}。当场有结果（搜完了、找不到这个结构、已经有一次在跑）就直接返回，不调 later；
     * 否则返回 null，之后在主线程的某个 tick 里把结果交给 later。
     */
    public static @Nullable Result find(OverridesModule.Runtime rt, ServerLevel level, BlockPos from,
                                        ResourceLocation id, Consumer<Result> later) {
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        ResourceLocation target = id;
        boolean replaced = false;
        for (var e : rt.store.data().substitutes().entrySet()) {
            if (e.getValue().original().equals(id)) {
                target = e.getKey();
                replaced = true;
                break;
            }
        }
        Optional<Holder.Reference<Structure>> h = reg.getHolder(ResourceKey.create(Registries.STRUCTURE, target));
        if (h.isEmpty()) {
            return new Result(false, List.of(tr("msg.not_found", id.toString())));
        }
        boolean rep = replaced;
        boolean partial = rt.partial();
        String dim = level.dimension().location().toString();
        boolean[] sync = {true};
        Result[] now = {null};
        long limit = limitNanos();
        Start s = search(level, HolderSet.direct(h.get()), from, limit, (hit, timedOut, covered, took) -> {
            Result r = timedOut ? timeout(id.toString(), dim, limit, covered)
                    : toResult(hit, from, id, level.dimension(), rep, partial);
            if (sync[0]) {
                now[0] = r;
            } else {
                later.accept(r);
            }
        });
        sync[0] = false;
        if (s == Start.BUSY) {
            return new Result(false, List.of(tr("native.locate.busy")));
        }
        return now[0];
    }

    /** 服务端 tick 末尾调。 */
    static void tick(MinecraftServer server) {
        Job job = running;
        if (job == null) {
            return;
        }
        if (job.level.getServer() != server || server.getLevel(job.level.dimension()) != job.level) {
            // 世界被卸载了（插件卸世界、单人换存档），不能再往里读区块
            running = null;
            job.finish(null, false);
            return;
        }
        step(job, TICK_BUDGET_NANOS);
    }

    static void stop() {
        running = null;
    }

    /** 现在有没有一次在跑（测试用）。 */
    public static boolean busy() {
        return running != null;
    }

    private static void step(Job job, long budget) {
        boolean finished;
        try {
            finished = job.search.step(System.nanoTime() + budget);
        } catch (RuntimeException e) {
            LOGGER.warn("structworkshop: structure search in {} failed", job.level.dimension().location(), e);
            running = null;
            job.finish(null, false);
            return;
        }
        if (finished) {
            running = null;
            job.finish(job.search.result(), false);
        } else if (job.timeout > 0 && System.nanoTime() - job.started > job.timeout) {
            running = null;
            LOGGER.info("structworkshop: structure search in {} stopped after {} s, {} rings searched",
                    job.level.dimension().location(), job.timeout / 1_000_000_000L, job.search.ringsDone());
            job.finish(null, true);
        }
    }

    /** 超时的回复：第一行说明没找到、已停止，第二行提示换位置或维度。 */
    public static Result timeout(String what, String dim, long limitNanos, int covered) {
        long secs = limitNanos / 1_000_000_000L;
        List<Component> lines = new ArrayList<>();
        lines.add(covered > 0 ? tr("native.locate.timeout", what, dim, secs, covered)
                : tr("native.locate.timeout_early", what, dim, secs));
        lines.add(tr("native.locate.timeout_hint").withStyle(ChatFormatting.GRAY));
        return new Result(false, lines);
    }

    private static Result toResult(@Nullable Pair<BlockPos, Holder<Structure>> hit, BlockPos from,
                                   ResourceLocation id, ResourceKey<Level> dim, boolean replaced,
                                   boolean partial) {
        List<Component> lines = new ArrayList<>();
        if (hit == null) {
            lines.add(tr("native.locate.none", id.toString(), dim.location().toString()));
        } else {
            BlockPos p = hit.getFirst();
            int dist = Mth.floor(Mth.sqrt((float) (Mth.square(p.getX() - from.getX())
                    + Mth.square(p.getZ() - from.getZ()))));
            Component coords = ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates",
                    p.getX(), "~", p.getZ())).withStyle(s -> s.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,
                            Teleports.command(dim, p.getX(), "~", p.getZ())))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                            Component.translatable("chat.coordinates.tooltip"))));
            lines.add(tr(replaced ? "native.locate.found_replaced" : "native.locate.found", id.toString(), coords,
                    dist));
        }
        if (partial) {
            lines.add(tr("native.locate.partial").withStyle(ChatFormatting.GRAY));
        }
        return new Result(hit != null, lines);
    }

    private static final class Job {
        final ServerLevel level;
        final Search search;
        final long timeout;
        final Done done;
        final long started = System.nanoTime();

        Job(ServerLevel level, Search search, long timeout, Done done) {
            this.level = level;
            this.search = search;
            this.timeout = timeout;
            this.done = done;
        }

        void finish(@Nullable Pair<BlockPos, Holder<Structure>> hit, boolean timedOut) {
            try {
                done.accept(hit, timedOut, search.coveredBlocks(), Duration.ofNanos(System.nanoTime() - started));
            } catch (RuntimeException e) {
                LOGGER.warn("structworkshop: cannot send the result of a structure search", e);
            }
        }
    }

    /**
     * 原版 ChunkGenerator.findNearestMapStructure 拆成一步一个候选：先把环形摆放的落点挨个看完，
     * 再按圈往外搜随机摆放，某一圈里有哪个摆放找到了就在这圈搜完后停。顺序、判定、结果都和原版一样。
     * 只能在主线程上用（候选区块会同步生成到结构起点）。
     */
    public static final class Search {
        private final ServerLevel level;
        private final BlockPos from;
        private final int radius;
        private final boolean skipKnown;
        private final long seed;
        private final List<Map.Entry<StructurePlacement, Set<Holder<Structure>>>> rings = new ArrayList<>();
        private final List<Map.Entry<StructurePlacement, Set<Holder<Structure>>>> spreads = new ArrayList<>();
        private final int minSpacing;
        private final int cx, cz;

        private @Nullable Pair<BlockPos, Holder<Structure>> best;
        private double bestDist = Double.MAX_VALUE;
        private boolean done;

        // 环形：第几个摆放、第几个落点，这个摆放里目前离得最近的落点
        private int ringIdx, ringPos;
        private @Nullable Pair<BlockPos, Holder<Structure>> ringBest;
        private double ringBestDist = Double.MAX_VALUE;
        private @Nullable List<ChunkPos> ringList;

        // 随机：第几圈、第几个摆放、圈上第几格；这一圈有没有摆放找到
        private int r, spreadIdx, j, k;
        private boolean ringFound;
        private boolean spreadFoundThisEntry;

        public Search(ServerLevel level, HolderSet<Structure> structures, BlockPos from, int radius, boolean skipKnown) {
            this.level = level;
            this.from = from;
            this.radius = radius;
            this.skipKnown = skipKnown;
            ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
            this.seed = state.getLevelSeed();
            Map<StructurePlacement, Set<Holder<Structure>>> map = new Object2ObjectArrayMap<>();
            for (Holder<Structure> holder : structures) {
                for (StructurePlacement p : state.getPlacementsForStructure(holder)) {
                    map.computeIfAbsent(p, x -> new ObjectArraySet<>()).add(holder);
                }
            }
            int min = Integer.MAX_VALUE;
            for (Map.Entry<StructurePlacement, Set<Holder<Structure>>> e : map.entrySet()) {
                if (e.getKey() instanceof ConcentricRingsStructurePlacement) {
                    rings.add(e);
                } else if (e.getKey() instanceof RandomSpreadStructurePlacement rs) {
                    spreads.add(e);
                    min = Math.min(min, rs.spacing());
                }
            }
            this.minSpacing = min == Integer.MAX_VALUE ? 0 : min;
            this.cx = SectionPos.blockToSectionCoord(from.getX());
            this.cz = SectionPos.blockToSectionCoord(from.getZ());
            this.done = map.isEmpty();
        }

        /** 搜到 deadline（System.nanoTime）或搜完为止；至少看一个候选。搜完返回 true。 */
        public boolean step(long deadline) {
            while (!done) {
                if (ringIdx < rings.size()) {
                    stepRing();
                } else if (!spreads.isEmpty() && r <= radius) {
                    stepSpread();
                } else {
                    done = true;
                    break;
                }
                if (System.nanoTime() >= deadline) {
                    break;
                }
            }
            return done;
        }

        public @Nullable Pair<BlockPos, Holder<Structure>> result() {
            return best;
        }

        /** 随机摆放已经搜完了几圈。 */
        public int ringsDone() {
            return spreads.isEmpty() ? 0 : r;
        }

        /** 随机摆放已经确定搜过的范围（格）：按最密的那个摆放的间距算，没有随机摆放时是 0。 */
        public int coveredBlocks() {
            return ringsDone() * minSpacing * 16;
        }

        private void stepRing() {
            Map.Entry<StructurePlacement, Set<Holder<Structure>>> e = rings.get(ringIdx);
            ConcentricRingsStructurePlacement placement = (ConcentricRingsStructurePlacement) e.getKey();
            if (ringList == null) {
                ringList = level.getChunkSource().getGeneratorState().getRingPositionsFor(placement);
                if (ringList == null) {
                    throw new IllegalStateException("Somehow tried to find structures for a placement that doesn't exist");
                }
            }
            if (ringPos < ringList.size()) {
                ChunkPos cp = ringList.get(ringPos++);
                BlockPos center = new BlockPos(SectionPos.sectionToBlockCoord(cp.x, 8), 32,
                        SectionPos.sectionToBlockCoord(cp.z, 8));
                double d = center.distSqr(from);
                if (ringBest == null || d < ringBestDist) {
                    Pair<BlockPos, Holder<Structure>> hit = generatingAt(e.getValue(), placement, cp);
                    if (hit != null) {
                        ringBest = hit;
                        ringBestDist = d;
                    }
                }
                return;
            }
            if (ringBest != null) {
                double d = from.distSqr(ringBest.getFirst());
                if (d < bestDist) {
                    bestDist = d;
                    best = ringBest;
                }
            }
            ringIdx++;
            ringPos = 0;
            ringList = null;
            ringBest = null;
            ringBestDist = Double.MAX_VALUE;
        }

        private void stepSpread() {
            Map.Entry<StructurePlacement, Set<Holder<Structure>>> e = spreads.get(spreadIdx);
            RandomSpreadStructurePlacement placement = (RandomSpreadStructurePlacement) e.getKey();
            if (!spreadFoundThisEntry && j <= r) {
                if (j == -r || j == r || k == -r || k == r) {
                    ChunkPos cp = placement.getPotentialStructureChunk(seed, cx + placement.spacing() * j,
                            cz + placement.spacing() * k);
                    Pair<BlockPos, Holder<Structure>> hit = generatingAt(e.getValue(), placement, cp);
                    if (hit != null) {
                        spreadFoundThisEntry = true;
                        ringFound = true;
                        double d = from.distSqr(hit.getFirst());
                        if (d < bestDist) {
                            bestDist = d;
                            best = hit;
                        }
                    }
                }
                // 只看圈上的格子，圈里面的跳过
                k = j != -r && j != r && k == -r ? r : k + 1;
                if (k > r) {
                    k = -r;
                    j++;
                }
                return;
            }
            // 这个摆放的这一圈搜完了（或找到了），换下一个摆放；都搜完就看这圈有没有收获
            spreadFoundThisEntry = false;
            j = -r;
            k = -r;
            if (++spreadIdx < spreads.size()) {
                return;
            }
            spreadIdx = 0;
            if (ringFound) {
                done = true;
                return;
            }
            r++;
            j = -r;
            k = -r;
        }

        private @Nullable Pair<BlockPos, Holder<Structure>> generatingAt(Set<Holder<Structure>> structures,
                                                                        StructurePlacement placement, ChunkPos cp) {
            StructureManager sm = level.structureManager();
            for (Holder<Structure> holder : structures) {
                StructureCheckResult check = sm.checkStructurePresence(cp, holder.value(), placement, skipKnown);
                if (check == StructureCheckResult.START_NOT_PRESENT) {
                    continue;
                }
                if (!skipKnown && check == StructureCheckResult.START_PRESENT) {
                    return Pair.of(placement.getLocatePos(cp), holder);
                }
                ChunkAccess chunk = level.getChunk(cp.x, cp.z, ChunkStatus.STRUCTURE_STARTS);
                StructureStart start = sm.getStartForStructure(SectionPos.bottomOf(chunk), holder.value(), chunk);
                if (start != null && start.isValid() && (!skipKnown || tryAddReference(sm, start))) {
                    return Pair.of(placement.getLocatePos(start.getChunkPos()), holder);
                }
            }
            return null;
        }

        private static boolean tryAddReference(StructureManager sm, StructureStart start) {
            if (start.canBeReferenced()) {
                sm.addReference(start);
                return true;
            }
            return false;
        }
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }
}
