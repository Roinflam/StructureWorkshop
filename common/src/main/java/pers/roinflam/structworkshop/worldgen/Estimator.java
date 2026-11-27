package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.service.CancelToken;

/**
 * 在当前世界抽样估算实际密度和失败原因（设计 6.5，P1）。
 * <p>
 * 枚举窗口（默认 2048×2048 格）里这个条目的全部网格候选，草稿替换掉同 ID 的已存条目一起参与重叠裁决，
 * 每个候选完整跑一遍「自然生成会怎么判」（{@link Judge}），按被拒的那一步计数；OVERLAP 单列，就是「被自家其它结构挤掉」。
 * 候选太多（worldgen.estimateMaxCandidates）时按固定种子随机抽一部分再按比例放大。
 * 在低优先级线程上跑，每 250 ms 回报一次进度，可以取消；进度和结果都在主线程交出去。
 */
public final class Estimator {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int DEFAULT_WINDOW = 2048;
    private static final long REPORT_NANOS = 250_000_000L;

    private Estimator() {
    }

    static CompletableFuture<EstimateResult> estimate(ServerLevel level, StructureEntry entry, BlockPos center,
                                                      int windowBlocks, Consumer<EstimateResult> progress,
                                                      CancelToken cancel) {
        MinecraftServer server = level.getServer();
        int window = Mth.clamp(windowBlocks <= 0 ? DEFAULT_WINDOW : windowBlocks, 64, 32768);
        int cx0 = (center.getX() - window / 2) >> 4;
        int cz0 = (center.getZ() - window / 2) >> 4;
        int cx1 = (center.getX() + window / 2 - 1) >> 4;
        int cz1 = (center.getZ() + window / 2 - 1) >> 4;
        RejectReason early = null;
        if (!GenSnapshotBuilder.allowedIn(entry, level.dimension())) {
            early = RejectReason.DIMENSION;
        } else if (!entry.naturalAllowed()) {
            early = RejectReason.TOO_BIG;
        } else if (entry.template().hash().isEmpty()) {
            early = RejectReason.TEMPLATE_MISSING;
        }
        if (early != null) {
            Map<RejectReason, Integer> r = new EnumMap<>(RejectReason.class);
            r.put(early, 1);
            return CompletableFuture.completedFuture(new EstimateResult(1f, true, false, 0, 0, r, 0f, -1, List.of()));
        }
        WorldgenServiceImpl.DraftContext ctx = WorldgenServiceImpl.draftContext(level, entry);
        int max = WgSettings.estimateMaxCandidates();
        CompletableFuture<EstimateResult> out = new CompletableFuture<>();
        WgExecutors.search().execute(() -> {
            EstimateResult res;
            try {
                res = run(ctx, cx0, cz0, cx1, cz1, max, p -> server.execute(() -> progress.accept(p)), cancel);
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: estimating {} failed", entry.id(), e);
                res = new EstimateResult(1f, true, false, 0, 0, Map.of(), 0f, -1, List.of());
            }
            EstimateResult fin = res;
            server.execute(() -> out.complete(fin));
        });
        return out;
    }

    /**
     * 不经过 ServerLevel：拿现成的生成上下文和快照里的条目直接算（窗口是区块坐标、两端都含）。
     * 手建的固定种子世界上核对估算和逐区块判定一致时用。
     */
    public static EstimateResult estimateIn(LevelRegistry.LevelInfo li, GenSnapshot snap, String id, int cx0, int cz0,
                                            int cx1, int cz1, int max) {
        GenSnapshot.DimIndex dim = snap.dim(li.dim());
        GenEntry e = snap.byId().get(id);
        if (dim == null || e == null) {
            throw new IllegalArgumentException("entry " + id + " is not in the snapshot");
        }
        return run(new WorldgenServiceImpl.DraftContext(li, snap, dim, e), cx0, cz0, cx1, cz1, max, p -> {
        }, new CancelToken());
    }

    /** 在当前线程上算完。窗口是区块坐标、两端都含。 */
    static EstimateResult run(WorldgenServiceImpl.DraftContext ctx, int cx0, int cz0, int cx1, int cz1, int max,
                              Consumer<EstimateResult> progress, CancelToken cancel) {
        GenEntry e = ctx.entry();
        LevelRegistry.LevelInfo li = ctx.li();
        long seed = li.seed();
        List<Component> hints = hints(ctx);
        Map<RejectReason, Integer> rejects = new EnumMap<>(RejectReason.class);
        List<long[]> cands = new ArrayList<>();
        if (e.grid()) {
            int gx0 = Math.floorDiv(cx0, e.spacing);
            int gx1 = Math.floorDiv(cx1, e.spacing);
            int gz0 = Math.floorDiv(cz0, e.spacing);
            int gz1 = Math.floorDiv(cz1, e.spacing);
            for (int gx = gx0; gx <= gx1; gx++) {
                for (int gz = gz0; gz <= gz1; gz++) {
                    long p = CandidateResolver.cellChunk(e, seed, gx, gz);
                    int x = CandidateResolver.unpackX(p);
                    int z = CandidateResolver.unpackZ(p);
                    if (x >= cx0 && x <= cx1 && z >= cz0 && z <= cz1) {
                        cands.add(new long[]{x, z, -1});
                    }
                }
            }
        } else if (li.fixed() != null) {
            long[] pts = li.fixed().points(li, e);
            for (int i = 0; i < pts.length; i++) {
                if (pts[i] == Long.MIN_VALUE) {
                    continue;
                }
                int x = CandidateResolver.unpackX(pts[i]);
                int z = CandidateResolver.unpackZ(pts[i]);
                FixedResolver.Stored s = li.fixed().solve(li, ctx.snap(), ctx.dim(), e, i, x, z);
                if (s == null) {
                    if (x >= cx0 && x <= cx1 && z >= cz0 && z <= cz1) {
                        rejects.merge(unsolvedReason(ctx, e, x, z), 1, Integer::sum);
                    }
                    continue;
                }
                if (s.cx() >= cx0 && s.cx() <= cx1 && s.cz() >= cz0 && s.cz() <= cz1) {
                    cands.add(new long[]{s.cx(), s.cz(), i});
                }
            }
        }
        int total = cands.size() + rejects.values().stream().mapToInt(Integer::intValue).sum();
        boolean sampled = cands.size() > max;
        double scale = 1.0;
        if (sampled) {
            // 抽样用固定种子：同一份参数、同一个窗口，两次估算结果一样
            java.util.Collections.shuffle(cands, new Random(seed ^ (long) e.salt * 0x9E3779B97F4A7C15L ^ Mix.C_SAMPLE));
            scale = (double) cands.size() / max;
            cands = new ArrayList<>(cands.subList(0, max));
        }
        int passed = 0;
        long nearestD2 = Long.MAX_VALUE;
        List<Long> points = new ArrayList<>();
        long areaBlocks = (long) (cx1 - cx0 + 1) * 16 * (long) (cz1 - cz0 + 1) * 16;
        long lastReport = System.nanoTime();
        int done = 0;
        for (long[] c : cands) {
            if (cancel.cancelled()) {
                break;
            }
            int x = (int) c[0];
            int z = (int) c[1];
            Judge.Verdict v = Judge.judge(li, ctx.snap(), ctx.dim(), e, (int) c[2], x, z);
            if (v.passed()) {
                passed++;
                if (points.size() < EstimateResult.MAX_POINTS) {
                    points.add(ChunkPos.asLong(x, z));
                }
                BlockPos p = v.decision().locatePos();
                long dx = p.getX() - li.spawnX();
                long dz = p.getZ() - li.spawnZ();
                nearestD2 = Math.min(nearestD2, dx * dx + dz * dz);
            } else {
                rejects.merge(v.reject(), 1, Integer::sum);
            }
            done++;
            long now = System.nanoTime();
            if (now - lastReport >= REPORT_NANOS) {
                lastReport = now;
                progress.accept(result((float) done / Math.max(1, cands.size()), false, sampled, total, passed,
                        rejects, scale, areaBlocks, nearestD2, points, hints));
            }
        }
        return result(1f, true, sampled, total, passed, rejects, scale, areaBlocks, nearestD2, points, hints);
    }

    /**
     * 估算结果卡片上的提示：avoid 里有本维度根本不会生成的结构集（判定时直接跳过，见 CandidateResolver.avoidOk）；
     * 地下 / 洞穴按维度自动区间、而这个维度算不出区间只能用兜底区间（末地这类大多是虚空的维度）。
     */
    static List<Component> hints(WorldgenServiceImpl.DraftContext ctx) {
        GenEntry e = ctx.entry();
        LevelRegistry.LevelInfo li = ctx.li();
        List<Component> out = new ArrayList<>();
        for (Holder<StructureSet> h : e.avoid) {
            ResourceKey<StructureSet> key = h.unwrapKey().orElse(null);
            if (key != null && !li.possibleKeys().contains(key) && out.size() < EstimateResult.MAX_HINTS - 1) {
                out.add(Component.translatable("structworkshop.wg.estimate_avoid_ignored",
                        key.location().toString()));
            }
        }
        DimInfo di = ctx.dim().info();
        boolean voidRange = false;
        for (StructureEntry place : e.places) {
            HeightMode mode = place.position().heightMode();
            boolean auto = place.position().autoRange();
            boolean forcedCave = mode == HeightMode.SURFACE && di.hasCeiling();
            voidRange |= (mode == HeightMode.UNDERGROUND && auto && di.undergroundFallback())
                    || ((mode == HeightMode.CAVE_FLOOR && auto || forcedCave) && di.caveFallback());
        }
        if (voidRange) {
            out.add(Component.translatable("structworkshop.wg.estimate_void"));
        }
        return List.copyOf(out);
    }

    private static RejectReason unsolvedReason(WorldgenServiceImpl.DraftContext ctx, GenEntry e, int cx, int cz) {
        NoiseTerrainSampler ts = new NoiseTerrainSampler(ctx.li().generator(), ctx.li().rs(), ctx.li().heights());
        Evaluator.Result r = Evaluator.evaluate(e, ctx.li().seed(), ctx.dim().info(), ts, cx, cz, null, null, null,
                false);
        return r.reject != null ? r.reject : RejectReason.AVOID;
    }

    private static EstimateResult result(float progress, boolean done, boolean sampled, int total, int passed,
                                         Map<RejectReason, Integer> rejects, double scale, long areaBlocks,
                                         long nearestD2, List<Long> points, List<Component> hints) {
        Map<RejectReason, Integer> scaled = new EnumMap<>(RejectReason.class);
        for (Map.Entry<RejectReason, Integer> r : rejects.entrySet()) {
            scaled.put(r.getKey(), (int) Math.round(r.getValue() * scale));
        }
        int passedScaled = (int) Math.round(passed * scale);
        float perMillion = areaBlocks <= 0 ? 0f : (float) (passedScaled / (areaBlocks / 1_000_000.0));
        int nearest = nearestD2 == Long.MAX_VALUE ? -1 : (int) Math.round(Math.sqrt(nearestD2));
        return new EstimateResult(progress, done, sampled, total, passedScaled, scaled, perMillion, nearest,
                List.copyOf(points), hints);
    }
}
