package pers.roinflam.structworkshop.gametest.worldgen;

import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.WritableLevelData;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.WaterRule;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.worldgen.CandidateResolver;
import pers.roinflam.structworkshop.worldgen.Decision;
import pers.roinflam.structworkshop.worldgen.DimInfo;
import pers.roinflam.structworkshop.worldgen.Evaluator;
import pers.roinflam.structworkshop.worldgen.RelayResolver;
import pers.roinflam.structworkshop.worldgen.FixedResolver;
import pers.roinflam.structworkshop.worldgen.GenEntry;
import pers.roinflam.structworkshop.worldgen.GenSnapshot;
import pers.roinflam.structworkshop.worldgen.LevelRegistry;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;
import pers.roinflam.structworkshop.worldgen.NoiseTerrainSampler;
import pers.roinflam.structworkshop.worldgen.TerrainSampler;
import pers.roinflam.structworkshop.worldgen.WorldgenServiceImpl;

/**
 * 世界生成判定的测试（设计 12.3 WG）：网格、概率、确定性、自家不重叠、预筛、避让、出生点、快照时机、
 * 各维度高度区间、固定点落盘、尺寸上限、高度模式。都在手建的固定种子世界上算，不生成区块。
 */
public final class TestWorldgen {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String EMPTY = "empty";

    private TestWorldgen() {
    }

    interface Body {
        void run() throws Exception;
    }

    static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        helper.succeed();
    }

    static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    /** 一个区块上判定通过的那个（平地取样，只关心水平位置）。 */
    private static Decision decideFlat(LevelInfo li, GenSnapshot snap, WgTestWorld w, int cx, int cz) {
        List<CandidateResolver.Cand> cands = CandidateResolver.candidates(li, snap, cx, cz);
        TerrainSampler flat = new WgTestWorld.Flat(w.access, 64);
        for (CandidateResolver.Cand c : cands) {
            Evaluator.Result r = Evaluator.evaluate(c.entry(), li.seed(), snap.dim(li.dim()).info(), flat, cx, cz,
                    null, null, null, false);
            if (r.passed()) {
                return r.decision;
            }
        }
        return null;
    }

    private static String key(List<CandidateResolver.Cand> cands) {
        StringBuilder sb = new StringBuilder();
        for (CandidateResolver.Cand c : cands) {
            sb.append(c.entry().id).append('#').append(c.fixedPoint()).append(',');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------

    @GameTest(template = EMPTY)
    public static void gridMatchesVanilla(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("g", 8, 8, 8), 32, 8, 14357617, 1f);
            GenSnapshot snap = w.snapshot(List.of(e));
            GenEntry g = snap.byId().get("g");
            LevelInfo li = w.info(null, null);
            RandomSpreadStructurePlacement vanilla = new RandomSpreadStructurePlacement(32, 8, RandomSpreadType.LINEAR,
                    14357617);
            for (int gx = -32; gx < 32; gx++) {
                for (int gz = -32; gz < 32; gz++) {
                    ChunkPos vp = vanilla.getPotentialStructureChunk(w.seed, gx * 32, gz * 32);
                    long ours = CandidateResolver.cellChunk(g, w.seed, gx, gz);
                    check(ours == vp.toLong(), "网格点和原版不一致：格子 " + gx + "," + gz);
                    check(!CandidateResolver.candidates(li, snap, vp.x, vp.z).isEmpty(), "命中区块没有候选：" + vp);
                    check(CandidateResolver.candidates(li, snap, vp.x + 1, vp.z).isEmpty(),
                            "相邻区块不该有候选：" + vp);
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void chanceKeepsPositions(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry full = WgTestWorld.grid(WgTestWorld.entry("c", 8, 8, 8), 20, 5, 777, 1f);
            StructureEntry half = WgTestWorld.grid(full, 20, 5, 777, 0.5f);
            GenSnapshot s1 = w.snapshot(List.of(full));
            GenSnapshot s2 = w.snapshot(List.of(half));
            LevelInfo li = w.info(null, null);
            Set<Long> all = new HashSet<>();
            Set<Long> kept = new HashSet<>();
            for (int gx = -32; gx < 32; gx++) {
                for (int gz = -32; gz < 32; gz++) {
                    long p = CandidateResolver.cellChunk(s1.byId().get("c"), w.seed, gx, gz);
                    int cx = CandidateResolver.unpackX(p);
                    int cz = CandidateResolver.unpackZ(p);
                    if (!CandidateResolver.candidates(li, s1, cx, cz).isEmpty()) {
                        all.add(p);
                    }
                    if (!CandidateResolver.candidates(li, s2, cx, cz).isEmpty()) {
                        kept.add(p);
                    }
                }
            }
            check(all.size() == 64 * 64, "概率 1 时每格都该有一个：" + all.size());
            check(all.containsAll(kept), "概率 0.5 留下的位置必须是原来那些");
            double ratio = (double) kept.size() / all.size();
            check(ratio > 0.4 && ratio < 0.6, "概率 0.5 留下的比例不对：" + ratio);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void deterministicAcrossOrderAndThreads(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED ^ 0x9E3779B97F4AL);
            List<StructureEntry> entries = new ArrayList<>();
            int[] spacings = {6, 8, 12, 16, 24};
            for (int i = 0; i < 20; i++) {
                int sp = spacings[i % spacings.length];
                StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("d" + i, 8 + i, 8, 6 + i), sp, sp / 4,
                        1000 + i * 7919, 0.7f);
                StructureEntry.PlacementRules p = e.placement();
                e = e.withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(),
                        p.chance(), p.salt(), i % 3 - 1, 1 + i * 13 % 50, 0, 0, List.of(), 0, i % 2, List.of(),
                        p.rings(), p.scale()));
                entries.add(e);
            }
            GenSnapshot snap = w.snapshot(entries);
            LevelInfo li = w.info(null, null);
            int n = 2000;
            int[] xs = new int[n];
            int[] zs = new int[n];
            for (int i = 0; i < n; i++) {
                xs[i] = i % 50 - 25;
                zs[i] = i / 50 - 20;
            }
            String[] fwd = new String[n];
            for (int i = 0; i < n; i++) {
                fwd[i] = key(CandidateResolver.candidates(li, snap, xs[i], zs[i]));
            }
            String[] rev = new String[n];
            for (int i = n - 1; i >= 0; i--) {
                rev[i] = key(CandidateResolver.candidates(li, snap, xs[i], zs[i]));
            }
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                order.add(i);
            }
            Collections.shuffle(order, new Random(WgTestWorld.SEED));
            String[] par = new String[n];
            ExecutorService pool = Executors.newFixedThreadPool(4);
            try {
                List<Future<?>> fs = new ArrayList<>();
                for (int t = 0; t < 4; t++) {
                    List<Integer> part = order.subList(t * n / 4, (t + 1) * n / 4);
                    fs.add(pool.submit(() -> {
                        for (int i : part) {
                            par[i] = key(CandidateResolver.candidates(li, snap, xs[i], zs[i]));
                        }
                    }));
                }
                for (Future<?> f : fs) {
                    f.get(60, TimeUnit.SECONDS);
                }
            } finally {
                pool.shutdownNow();
            }
            int nonEmpty = 0;
            for (int i = 0; i < n; i++) {
                check(fwd[i].equals(rev[i]), "正序、逆序结果不同：" + xs[i] + "," + zs[i]);
                check(fwd[i].equals(par[i]), "多线程乱序结果不同：" + xs[i] + "," + zs[i]);
                if (!fwd[i].isEmpty()) {
                    nonEmpty++;
                }
            }
            check(nonEmpty >= 10, "候选太少，测不出东西：" + nonEmpty);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void candidateTiming300(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            List<StructureEntry> entries = new ArrayList<>();
            for (int i = 0; i < 300; i++) {
                int sp = 24 + i % 40;
                entries.add(WgTestWorld.grid(WgTestWorld.entry("p" + i, 24, 8, 24), sp, sp / 4, 50000 + i * 104729,
                        1f));
            }
            GenSnapshot snap = w.snapshot(entries);
            LevelInfo li = w.info(null, null);
            int n = 4000;
            for (int i = 0; i < 500; i++) {
                CandidateResolver.candidates(li, snap, 10000 + i, 7);
            }
            long t0 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                CandidateResolver.candidates(li, snap, (i % 80) - 40, (i / 80) - 25);
            }
            double us = (System.nanoTime() - t0) / 1000.0 / n;
            LOGGER.info("structworkshop test: isPlacementChunk with 300 entries, {} us per chunk", us);
            // 设计目标 ≤ 50 µs；GameTest 服上和别的测试抢 CPU，这里只拦数量级的退化
            check(us < 500, "300 个条目每区块判定太慢：" + us + " µs");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void ownStructuresNeverOverlap(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry a = WgTestWorld.grid(WgTestWorld.entry("oa", 100, 10, 100), 4, 1, 11, 1f);
            StructureEntry b = WgTestWorld.grid(WgTestWorld.entry("ob", 100, 10, 100), 4, 1, 22, 1f);
            GenSnapshot snap = w.snapshot(List.of(a, b));
            LevelInfo li = w.info(null, null);
            List<BoundingBox> boxes = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (int cx = -64; cx < 64; cx++) {
                for (int cz = -64; cz < 64; cz++) {
                    Decision d = decideFlat(li, snap, w, cx, cz);
                    if (d != null) {
                        boxes.add(d.box().inflatedBy(12));
                        ids.add(d.entry().id);
                    }
                }
            }
            check(boxes.size() >= 10, "起点太少，测不出东西：" + boxes.size());
            check(ids.size() == 2, "两个条目都该有起点：" + ids);
            for (int i = 0; i < boxes.size(); i++) {
                for (int j = i + 1; j < boxes.size(); j++) {
                    BoundingBox p = boxes.get(i);
                    BoundingBox q = boxes.get(j);
                    boolean xz = p.minX() <= q.maxX() && p.maxX() >= q.minX() && p.minZ() <= q.maxZ()
                            && p.maxZ() >= q.minZ();
                    check(!xz, "两个起点的包围盒相交：" + p + " / " + q);
                }
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void overlapPrefilterAndFixedWins(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry desert = WgTestWorld.biomes(WgTestWorld.height(WgTestWorld.grid(
                    WgTestWorld.entry("desert", 16, 8, 16), 8, 2, 31, 1f), HeightMode.ABSOLUTE, 100, 100),
                    List.of("minecraft:desert"));
            StructureEntry snowy = WgTestWorld.biomes(WgTestWorld.height(WgTestWorld.grid(
                    WgTestWorld.entry("snowy", 16, 8, 16), 8, 2, 47, 1f), HeightMode.ABSOLUTE, 100, 100),
                    List.of("minecraft:snowy_plains", "minecraft:snowy_taiga", "minecraft:ice_spikes",
                            "minecraft:snowy_slopes", "minecraft:grove", "minecraft:frozen_peaks",
                            "minecraft:jagged_peaks", "minecraft:snowy_beach", "minecraft:frozen_river"));
            GenSnapshot both = w.snapshot(List.of(desert, snowy));
            GenSnapshot onlyD = w.snapshot(List.of(desert));
            GenSnapshot onlyS = w.snapshot(List.of(snowy));
            LevelInfo li = w.info(null, null);
            Map<String, Set<Long>> sBoth = starts(li, both, w, 256);
            Map<String, Set<Long>> sD = starts(li, onlyD, w, 256);
            Map<String, Set<Long>> sS = starts(li, onlyS, w, 256);
            Set<Long> d1 = sBoth.getOrDefault("desert", Set.of());
            Set<Long> s1 = sBoth.getOrDefault("snowy", Set.of());
            check(!d1.isEmpty() && !s1.isEmpty(), "测试范围里要同时有沙漠和雪原：" + d1.size() + " / " + s1.size());
            check(d1.equals(sD.getOrDefault("desert", Set.of())), "沙漠结构被雪原结构挡了位置");
            check(s1.equals(sS.getOrDefault("snowy", Set.of())), "雪原结构被沙漠结构挡了位置");

            // 固定点永远赢过网格
            StructureEntry fixed = WgTestWorld.height(WgTestWorld.entry("fx", 16, 8, 16), HeightMode.ABSOLUTE, 100,
                    100);
            StructureEntry.PlacementRules p = fixed.placement();
            fixed = fixed.withPlacement(new StructureEntry.PlacementRules(PlacementMode.FIXED, p.spacing(),
                    p.separation(), p.spread(), 1f, 5, -100, 1, 0, 0, List.of(), 0, 0,
                    List.of(new StructureEntry.FixedPoint(ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 40, 40)),
                    p.rings(), p.scale()));
            StructureEntry dense = WgTestWorld.height(WgTestWorld.grid(WgTestWorld.entry("dense", 16, 8, 16), 2, 0,
                    63, 1f), HeightMode.ABSOLUTE, 100, 100);
            StructureEntry.PlacementRules dp = dense.placement();
            dense = dense.withPlacement(new StructureEntry.PlacementRules(dp.mode(), 2, 0, dp.spread(), 1f, 63, 100,
                    1000, 0, 0, List.of(), 0, 0, List.of(), dp.rings(), -1f));
            GenSnapshot fs = w.snapshot(List.of(fixed, dense));
            LevelInfo lf = w.info(null, new FixedResolver(null));
            List<FixedResolver.Solution> sols = lf.fixed().allSolutions(lf, fs, fs.dim(w.dim), fs.byId().get("fx"));
            check(sols.size() == 1, "固定点应该解出来：" + sols.size());
            FixedResolver.Solution s = sols.get(0);
            check(CandidateResolver.candidates(lf, fs, s.cx(), s.cz()).stream().anyMatch(c -> c.entry().id.equals("fx")),
                    "固定点所在区块应该有它的候选");
            int blocked = 0;
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (CandidateResolver.Cand c : CandidateResolver.candidates(lf, fs, s.cx() + dx, s.cz() + dz)) {
                        check(!c.entry().id.equals("dense"), "固定点旁边不该还有网格结构（优先级再高也不行）");
                    }
                    if (CandidateResolver.gridHit(fs.byId().get("dense"), lf.seed(), s.cx() + dx, s.cz() + dz)) {
                        blocked++;
                    }
                }
            }
            check(blocked > 0, "固定点旁边应该有被挡掉的网格点");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void estimateMatchesDecisions(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry a = WgTestWorld.height(WgTestWorld.grid(WgTestWorld.entry("ea", 24, 8, 24), 6, 1, 501, 0.8f),
                    HeightMode.SURFACE, 0, 0);
            StructureEntry b = WgTestWorld.height(WgTestWorld.grid(WgTestWorld.entry("eb", 24, 8, 24), 5, 1, 502, 1f),
                    HeightMode.ABSOLUTE, 90, 90);
            GenSnapshot snap = w.snapshot(List.of(a, b));
            LevelInfo li = w.info(null, null);
            pers.roinflam.structworkshop.data.EstimateResult r = pers.roinflam.structworkshop.worldgen.Estimator
                    .estimateIn(li, snap, "ea", -32, -32, 31, 31, 100000);
            int decided = 0;
            for (int cx = -32; cx <= 31; cx++) {
                for (int cz = -32; cz <= 31; cz++) {
                    Decision d = WorldgenServiceImpl.INSTANCE.decide(li, snap, cx, cz, w.generator, w.rs, w.heights);
                    if (d != null && d.entry().id.equals("ea")) {
                        decided++;
                    }
                }
            }
            check(r.done() && !r.sampled(), "估算应该一次算完");
            check(r.passed() == decided, "估算通过数应该等于逐区块判定选中它的次数：" + r.passed() + " / " + decided);
            int sum = r.passed();
            for (int v : r.rejects().values()) {
                sum += v;
            }
            check(sum == r.candidates(), "通过数加各失败原因应该等于候选数");
            check(r.rejects().getOrDefault(RejectReason.OVERLAP, 0) > 0, "旁边有更密的自家结构，应该有被挤掉的");
            check(r.rejects().getOrDefault(RejectReason.CHANCE, 0) > 0, "概率 0.8 应该有没抽中的");
            pers.roinflam.structworkshop.data.EstimateResult s = pers.roinflam.structworkshop.worldgen.Estimator
                    .estimateIn(li, snap, "ea", -32, -32, 31, 31, 30);
            check(s.sampled() && s.candidates() == r.candidates(), "候选超过上限时应该抽样");
        });
    }

    @GameTest(template = EMPTY)
    public static void generationPointRoutesByStage(GameTestHelper helper) {
        run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            StructureEntry e = WgTestWorld.height(WgTestWorld.grid(WgTestWorld.entry("st", 9, 5, 9), 8, 4, 88, 1f),
                    HeightMode.ABSOLUTE, 80, 80);
            try (FakeLibrary lib = FakeLibrary.install(List.of(e), Map.of())) {
                impl.onLibraryChanged(lib.snapshot());
                LevelRegistry.register(li);
                GenEntry g = GenSnapshot.current().byId().get("st");
                check(g != null, "快照里应该有测试条目");
                long p = CandidateResolver.cellChunk(g, w.seed, -3, 5);
                ChunkPos cp = new ChunkPos(CandidateResolver.unpackX(p), CandidateResolver.unpackZ(p));
                net.minecraft.world.level.levelgen.structure.Structure.GenerationContext ctx =
                        new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(w.access,
                                w.generator, w.generator.getBiomeSource(), w.rs, level.getServer().getStructureManager(),
                                w.seed, cp, w.heights, h -> true);
                var late = impl.findGenerationPoint(pers.roinflam.structworkshop.data.WorkshopStage.LATE, ctx);
                var normal = impl.findGenerationPoint(pers.roinflam.structworkshop.data.WorkshopStage.NORMAL, ctx);
                check(late.isPresent(), "默认生成时机是 late，late 承载结构应该给出起点");
                check(normal.isEmpty(), "normal 承载结构不该再给同一个起点");
                var pieces = late.get().getPiecesBuilder().build().pieces();
                check(pieces.size() == 1 && pieces.get(0) instanceof pers.roinflam.structworkshop.worldgen.WorkshopPiece wp
                        && wp.data().sid().equals("st") && wp.data().origin().getY() == 80, "起点里应该是这个结构的 piece");
                ChunkPos off = new ChunkPos(cp.x + 1, cp.z);
                net.minecraft.world.level.levelgen.structure.Structure.GenerationContext ctx2 =
                        new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(w.access,
                                w.generator, w.generator.getBiomeSource(), w.rs, level.getServer().getStructureManager(),
                                w.seed, off, w.heights, h -> true);
                check(impl.findGenerationPoint(pers.roinflam.structworkshop.data.WorkshopStage.LATE, ctx2).isEmpty(),
                        "不是候选的区块（locate 一类的调用）应该直接返回空");
            } finally {
                LevelRegistry.unregister(w.state, w.rs);
                impl.onLibraryChanged(pers.roinflam.structworkshop.core.SwServices.library().snapshot());
            }
        });
    }

    /**
     * 取消标记先取消再找：搜索线程马上收工，future 照样完成（空列表、不是异常），
     * 原版 /locate 的占位、命令回调都靠它放开。完成是排到主线程上做的，所以隔几 tick 再看。
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void cancelledLocateStillCompletes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("lc", 9, 5, 9), 8, 4, 91, 1f);
        CancelToken token = new CancelToken();
        token.cancel();
        List<CompletableFuture<List<LocateHit>>> fs = new ArrayList<>();
        try {
            fs.add(WorldgenServiceImpl.INSTANCE.locate(level, e, BlockPos.ZERO, 0, true, token));
            fs.add(WorldgenServiceImpl.INSTANCE.locate(level, e, BlockPos.ZERO, 3000, false, token));
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException("发起定位就抛了：" + t);
        }
        helper.succeedWhen(() -> {
            for (CompletableFuture<List<LocateHit>> f : fs) {
                check(f.isDone(), "取消后的定位还没完成");
                check(!f.isCompletedExceptionally(), "取消后的定位不该异常完成");
                check(f.join().isEmpty(), "先取消的定位不该有结果：" + f.join());
            }
        });
    }

    /** 范围内（±half 区块）每个区块按噪声判定选中谁，按条目分组。 */
    private static Map<String, Set<Long>> starts(LevelInfo li, GenSnapshot snap, WgTestWorld w, int half) {
        Map<String, Set<Long>> out = new HashMap<>();
        for (GenEntry g : snap.dim(w.dim).grid()) {
            for (int gx = Math.floorDiv(-half, g.spacing); gx <= Math.floorDiv(half, g.spacing); gx++) {
                for (int gz = Math.floorDiv(-half, g.spacing); gz <= Math.floorDiv(half, g.spacing); gz++) {
                    long p = CandidateResolver.cellChunk(g, w.seed, gx, gz);
                    int cx = CandidateResolver.unpackX(p);
                    int cz = CandidateResolver.unpackZ(p);
                    Decision d = WorldgenServiceImpl.INSTANCE.decide(li, snap, cx, cz, w.generator, w.rs, w.heights);
                    if (d != null) {
                        out.computeIfAbsent(d.entry().id, k -> new HashSet<>()).add(ChunkPos.asLong(cx, cz));
                    }
                }
            }
        }
        return out;
    }

    @GameTest(template = EMPTY)
    public static void avoidIgnoresImpossibleSets(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            ResourceLocation nether = ResourceLocation.fromNamespaceAndPath("minecraft", "nether_complexes");
            ResourceLocation villages = ResourceLocation.fromNamespaceAndPath("minecraft", "villages");
            check(li.possibleKeys().stream().noneMatch(k -> k.location().equals(nether)), "下界要塞集不该出现在主世界");
            check(li.possibleKeys().stream().anyMatch(k -> k.location().equals(villages)), "村庄集应该出现在主世界");
            StructureEntry base = WgTestWorld.grid(WgTestWorld.entry("av", 16, 8, 16), 4, 1, 99, 1f);
            StructureEntry withNether = withAvoid(base, nether, 8);
            StructureEntry withVillage = withAvoid(base, villages, 8);
            GenSnapshot s0 = w.snapshot(List.of(base));
            GenSnapshot s1 = w.snapshot(List.of(withNether));
            GenSnapshot s2 = w.snapshot(List.of(withVillage));
            int c0 = 0;
            int c2 = 0;
            for (int cx = -64; cx < 64; cx++) {
                for (int cz = -64; cz < 64; cz++) {
                    String k0 = key(CandidateResolver.candidates(li, s0, cx, cz));
                    String k1 = key(CandidateResolver.candidates(li, s1, cx, cz));
                    check(k0.equals(k1), "避开本维度不会生成的集，结果应该和不避开一样：" + cx + "," + cz);
                    c0 += k0.isEmpty() ? 0 : 1;
                    c2 += CandidateResolver.candidates(li, s2, cx, cz).isEmpty() ? 0 : 1;
                }
            }
            check(c2 < c0, "避开村庄应该少一些候选：" + c2 + " / " + c0);
        });
    }

    private static StructureEntry withAvoid(StructureEntry e, ResourceLocation set, int chunks) {
        StructureEntry.PlacementRules p = e.placement();
        return e.withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(),
                p.chance(), p.salt(), p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(),
                List.of(new StructureEntry.Avoid(set, chunks)), p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(),
                p.scale()));
    }

    @GameTest(template = EMPTY)
    public static void spawnDistanceUsesLiveSpawn(GameTestHelper helper) {
        run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WritableLevelData data = (WritableLevelData) level.getLevelData();
            BlockPos old = data.getSpawnPos();
            float oldAngle = data.getSpawnAngle();
            try {
                // 只改存档里的出生点数字，不搬出生区块的票（setDefaultSpawnPos 会在那边生成一大片区块）
                data.setSpawn(new BlockPos(3000, 64, -2000), 0f);
                WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
                LevelInfo li = w.info(level, null);
                StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("sp", 16, 8, 16), 4, 1, 5, 1f);
                StructureEntry.PlacementRules p = e.placement();
                e = e.withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(),
                        p.chance(), p.salt(), 0, 10, 0, 500, List.of(), 0, 0, List.of(), p.rings(), p.scale()));
                GenSnapshot snap = w.snapshot(List.of(e));
                int near = 0;
                for (int cx = 187 - 40; cx <= 187 + 40; cx++) {
                    for (int cz = -125 - 40; cz <= -125 + 40; cz++) {
                        if (!CandidateResolver.candidates(li, snap, cx, cz).isEmpty()) {
                            near++;
                            long dx = (cx << 4) + 8 - 3000;
                            long dz = (cz << 4) + 8 + 2000;
                            check(dx * dx + dz * dz <= 500L * 500, "候选离出生点超过 500 格：" + cx + "," + cz);
                        }
                    }
                }
                check(near > 0, "出生点附近应该有候选");
                for (int cx = -40; cx <= 40; cx++) {
                    for (int cz = -40; cz <= 40; cz++) {
                        check(CandidateResolver.candidates(li, snap, cx, cz).isEmpty(), "(0,0) 附近不该有候选");
                    }
                }
            } finally {
                data.setSpawn(old, oldAngle);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void snapshotReadyBeforeFirstChunk(GameTestHelper helper) {
        run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
            GenSnapshot saved = GenSnapshot.current();
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("tm", 16, 8, 16), 8, 4, 77, 1f);
            try (FakeLibrary lib = FakeLibrary.install(List.of(e), Map.of())) {
                GenSnapshot.set(GenSnapshot.EMPTY);
                LevelRegistry.register(li);
                long before = impl.notReadyAsks();
                check(!impl.isPlacementChunk(w.state, 0, 0), "快照没建时必须返回 false");
                check(!impl.isPlacementChunk(w.state, 1, 0), "快照没建时必须返回 false");
                check(impl.notReadyAsks() == before + 2, "快照没建时应该记下被问到");
                // 照开服顺序：先跑 AboutToStart 的处理器（库已经在 HIGH 里发过快照），再生成区块
                impl.onLibraryChanged(lib.snapshot());
                impl.onAboutToStart(level.getServer());
                LevelRegistry.register(li);
                check(GenSnapshot.current().ready(), "AboutToStart 之后快照应该就绪");
                GenEntry g = GenSnapshot.current().byId().get("tm");
                check(g != null, "快照里应该有测试条目");
                long p = CandidateResolver.cellChunk(g, w.seed, 3, -2);
                check(impl.isPlacementChunk(w.state, CandidateResolver.unpackX(p), CandidateResolver.unpackZ(p)),
                        "第一个被问到的网格点应该已经能命中");
            } finally {
                LevelRegistry.unregister(w.state, w.rs);
                impl.onLibraryChanged(pers.roinflam.structworkshop.core.SwServices.library().snapshot());
                if (!GenSnapshot.current().ready()) {
                    GenSnapshot.set(saved);
                }
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void dimensionRanges(GameTestHelper helper) {
        run(helper, () -> {
            DimInfo ow = DimInfo.of(-64, 384, 384, false, 63);
            check(ow.undergroundMin() == -48 && ow.undergroundMax() == 31, "主世界地下区间不对");
            check(ow.caveMin() == -48 && ow.caveMax() == 47, "主世界洞穴区间不对");
            DimInfo ne = DimInfo.of(0, 256, 128, true, 32);
            check(ne.undergroundMin() == 8 && ne.undergroundMax() == 88, "下界地下区间不对");
            check(ne.caveMin() == 32 && ne.caveMax() == 100, "下界洞穴区间不对");
            DimInfo end = DimInfo.of(0, 256, 256, false, 0);
            check(end.undergroundFallback() && end.caveFallback(), "末地区间为空时应该用兜底区间");
            check(end.undergroundMin() == 16 && end.undergroundMax() == 64, "兜底区间不对");

            WgTestWorld n = WgTestWorld.nether(helper.getLevel().getServer(), WgTestWorld.SEED);
            LevelInfo li = n.info(null, null);
            StructureEntry base = WgTestWorld.entry("nb", 7, 5, 7);
            StructureEntry surface = WgTestWorld.height(base, HeightMode.SURFACE, 0, 0);
            StructureEntry cave = WgTestWorld.height(base, HeightMode.CAVE_FLOOR, 0, 0);
            StructureEntry under = WgTestWorld.height(base, HeightMode.UNDERGROUND, 0, 0);
            for (StructureEntry e : List.of(surface, cave, under)) {
                GenSnapshot snap = n.snapshot(List.of(e));
                GenEntry g = snap.byId().get("nb");
                int pass = 0;
                for (int i = 0; i < 80 && pass == 0; i++) {
                    int cx = i % 9 * 7 - 30;
                    int cz = i / 9 * 7 - 30;
                    Evaluator.Result r = Evaluator.evaluate(g, n.seed, n.info, new NoiseTerrainSampler(n.generator,
                            n.rs, n.heights), cx, cz, null, null, null, false);
                    if (r.passed()) {
                        pass++;
                        check(r.decision.box().minY() >= 1 && r.decision.box().maxY() <= 127,
                                "下界的结构应该在顶棚以下：" + r.decision.box());
                    }
                }
                check(pass > 0, "下界 " + e.position().heightMode() + " 一个点都放不下");
            }

            WgTestWorld en = WgTestWorld.end(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry eu = WgTestWorld.height(WgTestWorld.entry("eu", 7, 5, 7), HeightMode.UNDERGROUND, 0, 0);
            GenEntry g = en.snapshot(List.of(eu)).byId().get("eu");
            Evaluator.Result r = Evaluator.evaluate(g, en.seed, en.info, new NoiseTerrainSampler(en.generator, en.rs,
                    en.heights), 40, 40, null, null, null, true);
            check(hasKey(r.lines, "structworkshop.wg.detail.void_dimension"), "末地地下应该提示「大多是虚空」");
        });
    }

    static boolean hasKey(List<CheckLine> lines, String key) {
        for (CheckLine l : lines) {
            if (l.detail().getContents() instanceof TranslatableContents t && t.getKey().equals(key)) {
                return true;
            }
        }
        return false;
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void fixedSolutionsPersist(GameTestHelper helper) {
        run(helper, () -> {
            ServerLevel level = helper.getLevel();
            Path file = level.getServer().getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID)
                    .resolve("test-fixed-" + System.nanoTime() + ".json");
            try {
                WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
                StructureEntry e = WgTestWorld.entry("fp", 9, 6, 9);
                StructureEntry.PlacementRules p = e.placement();
                e = e.withPlacement(new StructureEntry.PlacementRules(PlacementMode.FIXED, p.spacing(), p.separation(),
                        p.spread(), 1f, 123, 0, 10, 0, 0, List.of(), 0, 0,
                        List.of(new StructureEntry.FixedPoint(ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), 800,
                                -1200)), p.rings(), p.scale()));
                StructureEntry.PositionRules pos = e.position();
                e = e.withPosition(new StructureEntry.PositionRules(HeightMode.SURFACE, pos.sample(), 0, 0, true,
                        false, -1, 0, WaterRule.ANY, 1, 0, -1, 4, 0.6f, true));
                FixedResolver f1 = new FixedResolver(file);
                GenSnapshot s1 = w.snapshot(List.of(e));
                LevelInfo l1 = w.info(null, f1);
                List<FixedResolver.Solution> a = f1.allSolutions(l1, s1, s1.dim(w.dim), s1.byId().get("fp"));
                check(a.size() == 1, "固定点应该解出来");
                f1.saveNow();
                check(Files.isRegularFile(file), "解出来应该写进 fixed.json");

                // 改参数（版本 +1、高度模式和起伏都换掉）、换一份快照、重启后读回：同一个点的解不变
                StructureEntry changed = e.withRevision(e.revision() + 1)
                        .withPosition(new StructureEntry.PositionRules(HeightMode.SURFACE, pos.sample(), 0, 0, true,
                                false, -1, 0, WaterRule.LAND_ONLY, 1, 0, 0, 4, 0.6f, true));
                FixedResolver f2 = new FixedResolver(file);
                GenSnapshot s2 = w.snapshot(List.of(changed));
                LevelInfo l2 = w.info(null, f2);
                List<FixedResolver.Solution> b = f2.allSolutions(l2, s2, s2.dim(w.dim), s2.byId().get("fp"));
                check(b.size() == 1 && b.get(0).cx() == a.get(0).cx() && b.get(0).cz() == a.get(0).cz(),
                        "改了参数后固定点的解不该变");
                check(f2.staleFor("fp", changed.revision()), "应该能看出固定点是按旧参数选的址");
                int cx = a.get(0).cx();
                int cz = a.get(0).cz();
                check(Math.abs(cx - (800 >> 4)) <= FixedResolver.SEARCH && Math.abs(cz - (-1200 >> 4)) <= FixedResolver.SEARCH,
                        "解应该在指定点附近 8 区块内");

                // 环形：照原版要塞环的排法，个数对、半径大致是 4 × 环距起、同一组参数两次算出一样
                StructureEntry.Rings rings = new StructureEntry.Rings(7, 8, 3);
                long[] r1 = FixedResolver.ringPositions(w.seed ^ 99, rings);
                long[] r2 = FixedResolver.ringPositions(w.seed ^ 99, rings);
                check(r1.length == 7 && java.util.Arrays.equals(r1, r2), "环形各点应该是 7 个且确定");
                for (int i = 0; i < 3; i++) {
                    double d = Math.hypot(CandidateResolver.unpackX(r1[i]), CandidateResolver.unpackZ(r1[i]));
                    check(d > 32 - 11 && d < 32 + 11, "第一圈半径应该约 4 × 环距：" + d);
                }
            } finally {
                Files.deleteIfExists(file);
            }
        });
    }

    /** 分块：盒子里每一列只属于一块，每块外扩 12 格后还在自己中心区块的 ±8 区块里。 */
    @GameTest(template = EMPTY)
    public static void relayTiles(GameTestHelper helper) {
        run(helper, () -> {
            for (int[] c : new int[][]{{586, 449, 3, 9}, {249, 1200, -40, 17}, {2000, 16, 0, 0}}) {
                int w = c[0];
                int d = c[1];
                int ox = c[2];
                int oz = c[3];
                for (int off = 0; off < 16; off += 5) {
                    int minX = Evaluator.clampMin((ox << 4) + off, w, ox << 4);
                    int minZ = Evaluator.clampMin((oz << 4) + off, d, oz << 4);
                    BoundingBox box = new BoundingBox(minX, 60, minZ, minX + w - 1, 90, minZ + d - 1);
                    check(RelayResolver.tile(box, ox, oz) != null, "起点那块不该是空的");
                    int reach = (Math.max(w, d) / 2 >> 4) + 2 + RelayResolver.STEP / 2;
                    long covered = 0;
                    for (int ax = ox - reach; ax <= ox + reach; ax++) {
                        for (int az = oz - reach; az <= oz + reach; az++) {
                            boolean own = ax == ox && az == oz;
                            if (!own && !RelayResolver.aligned(ax - ox, az - oz, reach)) {
                                continue;
                            }
                            BoundingBox t = RelayResolver.tile(box, ax, az);
                            if (t == null) {
                                continue;
                            }
                            covered += (long) t.getXSpan() * t.getZSpan();
                            BoundingBox b = t.inflatedBy(12);
                            check(b.minX() >= (ax << 4) - 128 && b.maxX() <= (ax << 4) + 143
                                    && b.minZ() >= (az << 4) - 128 && b.maxZ() <= (az << 4) + 143,
                                    "接力块超出 ±8 区块：" + b);
                        }
                    }
                    check(covered == (long) w * d, "分块没铺满或重复：" + covered + " / " + (long) w * d);
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void sizeLimit(GameTestHelper helper) {
        run(helper, () -> {
            for (int w : new int[]{1, 16, 100, 247, 248}) {
                for (int off = 0; off < 16; off++) {
                    int x0 = 1600;
                    int min = Evaluator.clampMin(x0 + off, w, x0);
                    int lo = min - 12;
                    int hi = min + w - 1 + 12;
                    check(lo >= x0 - 128 && hi <= x0 + 143, "宽 " + w + " 偏移 " + off + " 的起点盒超出 ±8 区块");
                }
            }
            WgTestWorld ow = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry big = WgTestWorld.grid(WgTestWorld.entry("w248", 248, 8, 248), 32, 8, 3, 1f);
            StructureEntry wider = WgTestWorld.grid(WgTestWorld.entry("w249", 249, 8, 10), 32, 8, 4, 1f);
            GenSnapshot snap = ow.snapshot(List.of(big, wider));
            check(snap.byId().containsKey("w248"), "宽 248 应该进快照");
            check(!snap.byId().get("w248").big, "宽 248 一个起点管得下");
            check(snap.byId().containsKey("w249") && snap.byId().get("w249").big, "宽 249 进快照、分块接力");
            GenEntry g = snap.byId().get("w248");
            TerrainSampler flat = new WgTestWorld.Flat(ow.access, 64);
            for (int i = 0; i < 40; i++) {
                long p = CandidateResolver.cellChunk(g, ow.seed, i - 20, 7 - i);
                int cx = CandidateResolver.unpackX(p);
                int cz = CandidateResolver.unpackZ(p);
                Evaluator.Result r = Evaluator.evaluate(g, ow.seed, ow.info, flat, cx, cz, null, null, null, false);
                check(r.passed(), "平地上宽 248 应该放得下：" + r.reject);
                BoundingBox b = r.decision.box().inflatedBy(12);
                check(b.minX() >= (cx << 4) - 128 && b.maxX() <= (cx << 4) + 143
                        && b.minZ() >= (cz << 4) - 128 && b.maxZ() <= (cz << 4) + 143, "起点盒超出 ±8 区块：" + b);
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 800)
    public static void heightModes(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            List<int[]> plains = new ArrayList<>();
            List<int[]> oceans = new ArrayList<>();
            for (int cx = -160; cx <= 160 && (plains.size() < 20 || oceans.size() < 20); cx += 5) {
                for (int cz = -160; cz <= 160; cz += 5) {
                    Holder<Biome> b = li.biome((cx << 4) + 8, 64, (cz << 4) + 8);
                    if (b.is(Biomes.PLAINS) && plains.size() < 20) {
                        plains.add(new int[]{cx, cz});
                    } else if (b.is(BiomeTags.IS_DEEP_OCEAN) && oceans.size() < 20) {
                        oceans.add(new int[]{cx, cz});
                    }
                }
            }
            check(!plains.isEmpty() && !oceans.isEmpty(), "测试种子附近要有平原和深海：" + plains.size() + "/"
                    + oceans.size());
            StructureEntry base = WgTestWorld.entry("hm", 8, 6, 8);
            GenEntry surface = compile(w, WgTestWorld.height(base, HeightMode.SURFACE, 0, 0));
            int pass = 0;
            for (int[] c : plains) {
                pass += eval(w, surface, c).passed() ? 1 : 0;
            }
            check(pass > 0, "平原上地表模式一个都没过");

            Evaluator.Result land = eval(w, surface, oceans.get(0));
            check(land.reject == RejectReason.WATER, "深海里 land_only 应该因为水被拒：" + land.reject);
            StructureEntry uw = WgTestWorld.height(base, HeightMode.SURFACE, 0, 0);
            StructureEntry.PositionRules p = uw.position();
            uw = uw.withPosition(new StructureEntry.PositionRules(HeightMode.SURFACE, p.sample(), 0, 0, true, false, -1,
                    0, WaterRule.UNDERWATER, 1, 0, -1, 4, 0.6f, true));
            GenEntry under = compile(w, uw);
            pass = 0;
            for (int[] c : oceans) {
                pass += eval(w, under, c).passed() ? 1 : 0;
            }
            check(pass > 0, "深海里水底模式一个都没过");

            GenEntry ug = compile(w, WgTestWorld.height(base, HeightMode.UNDERGROUND, 0, 0));
            pass = 0;
            for (int i = 0; i < 40; i++) {
                Evaluator.Result r = eval(w, ug, new int[]{i * 3 - 60, 17 - i * 2});
                if (r.passed()) {
                    pass++;
                } else {
                    check(r.reject == RejectReason.NOT_SOLID || r.reject == RejectReason.COVER
                            || r.reject == RejectReason.OUT_OF_WORLD, "地下模式的拒绝原因不对：" + r.reject);
                }
            }
            check(pass > 0, "地下模式一个都没过");

            GenEntry cave = compile(w, WgTestWorld.height(base, HeightMode.CAVE_FLOOR, 0, 0));
            pass = 0;
            for (int i = 0; i < 80; i++) {
                Evaluator.Result r = eval(w, cave, new int[]{i * 5 - 200, i * 3 - 100});
                if (r.passed()) {
                    pass++;
                    BlockPos o = r.decision.origin();
                    check(o.getY() >= -64, "洞穴地面高度不对：" + o);
                } else {
                    check(r.reject == RejectReason.NO_FLOOR || r.reject == RejectReason.SLOPE
                            || r.reject == RejectReason.HEADROOM, "洞穴模式的拒绝原因不对：" + r.reject);
                }
            }
            check(pass > 0, "洞穴模式一个都没过");

            WgTestWorld end = WgTestWorld.end(helper.getLevel().getServer(), WgTestWorld.SEED);
            GenEntry es = compile(end, WgTestWorld.height(base, HeightMode.SURFACE, 0, 0));
            Evaluator.Result r = Evaluator.evaluate(es, end.seed, end.info, new NoiseTerrainSampler(end.generator,
                    end.rs, end.heights), 40, 40, null, null, null, false);
            check(r.reject == RejectReason.NO_FLOOR, "末地虚空应该记 NO_FLOOR：" + r.reject);
        });
    }

    /**
     * 「放在」多选（设计 3.3a）：地表 + 水面在平原落地表、深海落水面，落下的那种带着自己的空气 / 融入地形；
     * 同一处判两次结果一样；尝试顺序是确定的排列，试放按列表顺序；两种都放得下时用的是顺序里第一种。
     */
    @GameTest(template = EMPTY, timeoutTicks = 800)
    public static void multiPlaces(GameTestHelper helper) {
        run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            List<int[]> plains = new ArrayList<>();
            List<int[]> oceans = new ArrayList<>();
            for (int cx = -160; cx <= 160 && (plains.size() < 30 || oceans.size() < 30); cx += 5) {
                for (int cz = -160; cz <= 160; cz += 5) {
                    Holder<Biome> b = li.biome((cx << 4) + 8, 64, (cz << 4) + 8);
                    if (b.is(Biomes.PLAINS) && plains.size() < 30) {
                        plains.add(new int[]{cx, cz});
                    } else if (b.is(BiomeTags.IS_DEEP_OCEAN) && oceans.size() < 30) {
                        oceans.add(new int[]{cx, cz});
                    }
                }
            }
            check(!plains.isEmpty() && !oceans.isEmpty(), "测试种子附近要有平原和深海");
            StructureEntry base = WgTestWorld.height(WgTestWorld.entry("mp", 8, 6, 8), HeightMode.SURFACE, 0, 0);
            StructureEntry two = SimpleMappings.togglePlace(SimpleMappings.withPlace(base, SimplePlace.SURFACE),
                    SimplePlace.WATER_SURFACE);
            GenEntry g = compile(w, two);
            check(g.places.length == 2, "编译后应有两种放法：" + g.places.length);

            int land = 0;
            for (int[] c : plains) {
                Evaluator.Result r = eval(w, g, c);
                if (r.passed() && r.decision.place().position().heightMode() == HeightMode.SURFACE) {
                    // 平原里也有河、湖，那些区块落水面是对的，只核落地表的那些
                    check(r.decision.pieceData().terrain().adapt() == TerrainAdjustment.BEARD_THIN
                            && r.decision.pieceData().blocks().air() == PlaceAir.CLEAR, "地表那种的地形设置没带上");
                    land++;
                }
                Evaluator.Result again = eval(w, g, c);
                check(again.passed() == r.passed() && (!r.passed() || (again.decision.origin().equals(
                        r.decision.origin()) && again.decision.place().equals(r.decision.place()))),
                        "同一处判两次结果不同：" + c[0] + "," + c[1]);
            }
            int sea = 0;
            for (int[] c : oceans) {
                Evaluator.Result r = eval(w, g, c);
                if (r.passed()) {
                    check(r.decision.place().position().heightMode() == HeightMode.WATER_SURFACE, "深海里落的应是水面");
                    check(r.decision.pieceData().terrain().adapt() == TerrainAdjustment.NONE
                            && r.decision.pieceData().blocks().air() == PlaceAir.KEEP_FLUIDS, "水面那种的地形设置没带上");
                    sea++;
                }
            }
            check(land > 0 && sea > 0, "地表 + 水面应两种落点都有：地表 " + land + "，水面 " + sea);

            // 地表 + 空中：平原上两种都放得下，用的应是打乱后顺序里的第一种，而且两种都出现过
            StructureEntry skyLand = SimpleMappings.togglePlace(SimpleMappings.withPlace(base, SimplePlace.SURFACE),
                    SimplePlace.SKY);
            GenEntry gs = compile(w, skyLand);
            GenEntry onlyLand = compile(w, SimpleMappings.withPlace(base, SimplePlace.SURFACE));
            GenEntry onlySky = compile(w, SimpleMappings.withPlace(base, SimplePlace.SKY));
            Set<HeightMode> seen = new java.util.HashSet<>();
            for (int[] c : plains) {
                boolean a = eval(w, onlyLand, c).passed();
                boolean b = eval(w, onlySky, c).passed();
                Evaluator.Result r = eval(w, gs, c);
                check(r.passed() == (a || b), "多选应等于各种放法里有一种能放：" + c[0] + "," + c[1]);
                if (a && b) {
                    int[] order = Evaluator.placeOrder(gs, w.seed, c[0], c[1], false);
                    HeightMode want = gs.places[order[0]].position().heightMode();
                    check(r.decision.place().position().heightMode() == want, "两种都能放时应用顺序里的第一种");
                    seen.add(want);
                }
            }
            check(seen.size() == 2, "打乱顺序后两种放法都该被先试到过：" + seen);

            StructureEntry three = SimpleMappings.togglePlace(skyLand, SimplePlace.UNDERGROUND);
            GenEntry g3 = compile(w, three);
            Set<Integer> firsts = new java.util.HashSet<>();
            for (int i = 0; i < 200; i++) {
                int[] o = Evaluator.placeOrder(g3, w.seed, i * 7 - 300, 41 - i * 3, false);
                int[] o2 = Evaluator.placeOrder(g3, w.seed, i * 7 - 300, 41 - i * 3, false);
                check(java.util.Arrays.equals(o, o2), "同一处的尝试顺序应固定");
                int[] sorted = o.clone();
                java.util.Arrays.sort(sorted);
                check(java.util.Arrays.equals(sorted, new int[]{0, 1, 2}), "尝试顺序应是 0..2 的排列");
                firsts.add(o[0]);
            }
            check(firsts.size() == 3, "200 处里三种放法都该当过第一个：" + firsts);
            check(java.util.Arrays.equals(Evaluator.placeOrder(g3, w.seed, 5, 9, true), new int[]{0, 1, 2}),
                    "试放应按列表顺序");
            check(!java.util.Arrays.equals(Evaluator.placeOrder(g3, w.seed, 5, 9, false),
                    Evaluator.placeOrder(g3, w.seed + 1, 5, 9, false))
                    || !java.util.Arrays.equals(Evaluator.placeOrder(g3, w.seed, 6, 9, false),
                    Evaluator.placeOrder(g3, w.seed + 1, 6, 9, false)), "换种子顺序应会变");
        });
    }

    private static GenEntry compile(WgTestWorld w, StructureEntry e) {
        return w.snapshot(List.of(e)).byId().get(e.id());
    }

    private static Evaluator.Result eval(WgTestWorld w, GenEntry g, int[] c) {
        return Evaluator.evaluate(g, w.seed, w.info, new NoiseTerrainSampler(w.generator, w.rs, w.heights), c[0], c[1],
                null, null, null, false);
    }
}
