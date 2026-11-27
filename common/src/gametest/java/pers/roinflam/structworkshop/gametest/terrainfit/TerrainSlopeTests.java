package pers.roinflam.structworkshop.gametest.terrainfit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.structures.IglooPieces;
import pers.roinflam.structworkshop.terrainfit.ColumnFiller;
import pers.roinflam.structworkshop.terrainfit.ColumnPlan;
import pers.roinflam.structworkshop.terrainfit.ColumnTarget;
import pers.roinflam.structworkshop.terrainfit.Fit;
import pers.roinflam.structworkshop.terrainfit.FitParams;
import pers.roinflam.structworkshop.terrainfit.FitReason;
import pers.roinflam.structworkshop.terrainfit.FitRules;
import pers.roinflam.structworkshop.terrainfit.Landing;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;

/**
 * 悬在坡上的 piece（DESIGN 19.5「坡要落回地面」）：补出来的列和四邻的高差都不超过 STEP；别人的小件悬空时
 * 四面接不出平缓的坡就整个不补；自存结构和大件照补，坡在外沿落回地面。
 * 在内存里铺一片地形，逐区块收集、逐列补，和正式生成走同一套代码；噪声地形就用这片地形本身。
 */
public final class TerrainSlopeTests {
    private static final String EMPTY = "empty";
    private static final FitParams P = FitParams.DEFAULT;
    private static final long SEED = 20261118L;
    private static final int SEA = 63;
    private static final int LO = -32, HI = 80;

    private TerrainSlopeTests() {
    }

    @GameTest(template = EMPTY)
    public static void hangingPieceSlopesOrStaysBare(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            FitRules rules = TerrainFitTests.rules(server);
            Structure village = TerrainFitTests.structure(server, BuiltinStructures.VILLAGE_PLAINS);
            Structure pyramid = TerrainFitTests.structure(server, BuiltinStructures.DESERT_PYRAMID);
            // 9×9 的可信 piece，地面层 80，往 +x 是下坡
            BoundingBox temple = new BoundingBox(24, 81, 24, 32, 89, 32);
            for (double k : new double[]{0.25, 0.5, 0.75, 1.0, 1.5, 3.0}) {
                IntBinaryOperator hill = (x, z) -> clampY(80 - (int) Math.round(k * (x - 24)));
                Result r = simulate(rules, TerrainFitTests.start(village, new TerrainFitTests.Fake(temple)), temple, hill);
                if (k <= 0.5) {
                    check(r.changed > 0 && !r.noSlope, "缓坡 k=" + k + " 应补出坡");
                }
                if (k >= 1.5) {
                    check(r.changed == 0 && r.noSlope, "陡坡 k=" + k + " 应整个不补，补了 " + r.changed + " 列");
                }
            }
            // 平台边上一刀切的悬崖
            IntBinaryOperator cliff = (x, z) -> x <= 32 ? 80 : 58;
            Result c = simulate(rules, TerrainFitTests.start(village, new TerrainFitTests.Fake(temple)), temple, cliff);
            check(c.changed == 0 && c.noSlope, "悬崖边应整个不补，补了 " + c.changed + " 列");

            // 放置时才定高度的：裙边只在自己的区块里。离区块边只剩一列的那一侧是下坡，悬着又接不出坡
            BoundingBox hut = new BoundingBox(8, 81, 4, 14, 85, 10);
            IntBinaryOperator east = (x, z) -> clampY(80 - (int) Math.round(1.0 * (x - 8)));
            Result ie = simulate(rules, TerrainFitTests.start(pyramid, new TerrainFitTests.Fake(hut)), hut, east);
            check(ie.changed == 0 && ie.noSlope, "区块边一侧是下坡的悬空小件应整个不补，补了 " + ie.changed + " 列");
            // 下坡朝着区块里面有地方放坡的那一侧
            IntBinaryOperator west = (x, z) -> clampY(80 - (int) Math.round(0.5 * (14 - x)));
            Result iw = simulate(rules, TerrainFitTests.start(pyramid, new TerrainFitTests.Fake(hut)), hut, west);
            check(iw.changed > 0 && !iw.noSlope, "坡朝区块里面的应补出坡");
        });
    }

    @GameTest(template = EMPTY)
    public static void ownAndBigPiecesLandOnSteepGround(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            FitRules rules = TerrainFitTests.rules(server);
            Structure village = TerrainFitTests.structure(server, BuiltinStructures.VILLAGE_PLAINS);
            // 自存结构：占地归地基管，坡在外面一圈；陡坡、悬崖都照补，外沿不留直壁（simulate 里逐列核）
            BoundingBox own = new BoundingBox(16, 81, 16, 47, 100, 43);
            for (double k : new double[]{0.5, 1.0, 2.0}) {
                IntBinaryOperator hill = (x, z) -> clampY(80 - (int) Math.round(k * Math.max(0, x - 16)));
                Fit f = Fit.of(own, 80, 0, P, true, true);
                Result r = simulateFits(List.of(f.with(0, Landing.sample(f, hill))), own, hill);
                check(r.changed > 0, "自存结构坡度 k=" + k + " 应补出坡");
            }
            IntBinaryOperator drop = (x, z) -> x <= 47 ? 80 : 60;
            Fit f = Fit.of(own, 80, 0, P, true, true);
            Result rc = simulateFits(List.of(f.with(0, Landing.sample(f, drop))), own, drop);
            check(rc.changed > 0, "自存结构在悬崖边也应补");

            // 大件（两边都不小于 16）悬在坡上：底下垫实，四面落回地面
            BoundingBox mill = new BoundingBox(16, 81, 16, 39, 100, 47);
            IntBinaryOperator slope = (x, z) -> clampY(80 - (int) Math.round(0.6 * (x - 16)));
            Result rm = simulate(rules, TerrainFitTests.start(village, new TerrainFitTests.Fake(mill)), mill, slope);
            check(rm.changed > 0 && !rm.noSlope, "大件在坡上应补出坡");
        });
    }

    @GameTest(template = EMPTY)
    public static void landingMatchesPlainScan(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            // 逐格取（stride 1）时，cone 提前停、deficit 记住结果、near 查表之后，和逐个样本扫一遍的结果要一模一样
            java.util.Random rnd = new java.util.Random(SEED);
            for (int round = 0; round < 40; round++) {
                int sx = 3 + rnd.nextInt(30), sz = 3 + rnd.nextInt(30);
                BoundingBox box = new BoundingBox(0, 81, 0, sx - 1, 90, sz - 1);
                int seedG = rnd.nextInt();
                IntBinaryOperator ground = (x, z) -> clampY(60 + Math.floorMod((x * 31 + z * 17) ^ seedG, 37) - 18);
                List<BoundingBox> soft = round % 3 == 0 ? List.of(new BoundingBox(sx, 60, -4, sx + 6, 64, 4)) : List.of();
                Fit f = Fit.of(box, 80, rnd.nextInt(6), P, false, round % 4 != 1);
                java.util.Map<Long, Integer> seen = new java.util.HashMap<>();
                Landing land = Landing.sample(f, soft, (x, z) -> {
                    int g = ground.applyAsInt(x, z);
                    seen.put((long) x << 32 | (z & 0xFFFFFFFFL), g);
                    return g;
                }, 1, 0);
                check(land.samples() == seen.size() && land.measured() == seen.size(), "样本数");
                for (double rate : new double[]{FitParams.NATURAL_RATE, FitParams.LAND_RATE}) {
                    for (int i = 0; i < 60; i++) {
                        int x = rnd.nextInt(sx + 40) - 20, z = rnd.nextInt(sz + 40) - 20;
                        check(land.cone(x, z, rate) == plainCone(seen, x, z, rate), "cone (" + x + ", " + z + ")");
                    }
                    int d = plainDeficit(seen, f, rate);
                    check(land.deficit(f, rate) == d && land.deficit(f, rate) == d, "deficit " + rate);
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void sparseLandingStaysClose(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            // 隔格取样：平地上只取几分之一；起伏的地形上 cone 和逐格取差不过两格；同一个 piece 谁来取结果都一样
            java.util.Random rnd = new java.util.Random(SEED + 1);
            long exactN = 0, sparseN = 0;
            for (int round = 0; round < 40; round++) {
                int sx = 3 + rnd.nextInt(30), sz = 3 + rnd.nextInt(30);
                BoundingBox box = new BoundingBox(0, 81, 0, sx - 1, 90, sz - 1);
                long s = SEED + round * 7919L;
                double kx = rnd.nextDouble() - 0.5, kz = rnd.nextDouble() - 0.5;
                IntBinaryOperator ground = (x, z) -> clampY((int) Math.round(70 - kx * x - kz * z
                        + 3 * noise(s, x, z, 11)));
                List<BoundingBox> soft = round % 3 == 0 ? List.of(new BoundingBox(sx, 60, -4, sx + 6, 64, 4)) : List.of();
                Fit f = Fit.of(box, 80, rnd.nextInt(6), P, false, round % 4 != 1);
                Landing exact = Landing.sample(f, soft, ground, 1, 0);
                Landing sparse = Landing.sample(f, soft, ground);
                check(sparse.samples() == exact.samples(), "外圈格数应和逐格一样");
                exactN += exact.measured();
                sparseN += sparse.measured();
                java.util.List<int[]> order = new java.util.ArrayList<>();
                Landing again = Landing.sample(f, soft, (x, z) -> {
                    order.add(new int[]{x, z});
                    return ground.applyAsInt(x, z);
                });
                check(again.measured() == sparse.measured() && order.size() == sparse.measured(), "两次取样次数应一样");
                for (int i = 0; i < 80; i++) {
                    int x = rnd.nextInt(sx + 40) - 20, z = rnd.nextInt(sz + 40) - 20;
                    double a = sparse.cone(x, z, FitParams.LAND_RATE), e = exact.cone(x, z, FitParams.LAND_RATE);
                    check(a == again.cone(x, z, FitParams.LAND_RATE), "同一个 piece 两次取样结果应一样");
                    check(Math.abs(a - e) <= 2, "cone 和逐格取差 " + (a - e) + "：(" + x + ", " + z + ")");
                }
                check(Math.abs(sparse.deficit(f, FitParams.NATURAL_RATE) - exact.deficit(f, FitParams.NATURAL_RATE)) <= 2,
                        "deficit 差太多");
            }
            check(sparseN * 2 < exactN, "隔格取样应至少省一半：" + sparseN + " / " + exactN);

            BoundingBox box = new BoundingBox(0, 81, 0, 15, 90, 15);
            Fit f = Fit.of(box, 80, 0, P, false, true);
            Landing flat = Landing.sample(f, List.of(), (x, z) -> 70);
            check(flat.measured() * 3 < flat.samples(), "平地上应只取几分之一：" + flat.measured() + " / " + flat.samples());
        });
    }

    private static double plainCone(java.util.Map<Long, Integer> seen, int x, int z, double rate) {
        double best = Double.POSITIVE_INFINITY;
        for (java.util.Map.Entry<Long, Integer> e : seen.entrySet()) {
            double dx = x - (int) (e.getKey() >> 32), dz = z - (int) (long) e.getKey();
            double v = e.getValue() - FitParams.LAND_MARGIN + rate * Math.sqrt(dx * dx + dz * dz);
            best = Math.min(best, v);
        }
        return best;
    }

    private static int plainDeficit(java.util.Map<Long, Integer> seen, Fit f, double rate) {
        BoundingBox b = f.box();
        double worst = Double.NEGATIVE_INFINITY;
        for (int x = b.minX() - 1; x <= b.maxX() + 1; x++) {
            worst = Math.max(worst, f.groundTop() - plainNear(seen, x, b.minZ() - 1, rate));
            worst = Math.max(worst, f.groundTop() - plainNear(seen, x, b.maxZ() + 1, rate));
        }
        for (int z = b.minZ(); z <= b.maxZ(); z++) {
            worst = Math.max(worst, f.groundTop() - plainNear(seen, b.minX() - 1, z, rate));
            worst = Math.max(worst, f.groundTop() - plainNear(seen, b.maxX() + 1, z, rate));
        }
        return (int) Math.ceil(worst);
    }

    // 只有在补的范围外的格子才会被取样，所以「是样本」就等于原来的「不在范围里且有样本」
    private static double plainNear(java.util.Map<Long, Integer> seen, int x, int z, double rate) {
        Integer g = seen.get((long) x << 32 | (z & 0xFFFFFFFFL));
        return g != null ? g : plainCone(seen, x, z, rate);
    }

    @GameTest(template = EMPTY)
    public static void softNeighbourGetsNoDirt(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            // 风车东半边悬在谷里，紧挨着同一结构里随地形放的农田：农田上不铺，占地底下靠农田那边也按坡垫，不留土墙
            BoundingBox mill = new BoundingBox(16, 81, 16, 39, 100, 47);
            BoundingBox farm = new BoundingBox(40, 64, 10, 60, 67, 54);
            IntBinaryOperator ground = (x, z) -> x < 30 ? 80 : 66;
            Fit f = Fit.of(mill, 80, 0, P, false, true);
            List<Fit> fits = List.of(f.with(0, Landing.sample(f, List.of(farm), ground)));
            Result r = simulateFits(fits, mill, ground);
            check(r.changed > 0, "谷里那半边应补");
            for (int x = farm.minX(); x <= farm.maxX(); x++) {
                for (int z = farm.minZ(); z <= farm.maxZ(); z++) {
                    check(ColumnPlan.plan(x, z, fits, List.of(), P, SEED, -64) == null, "农田上 (" + x + ", " + z + ") 不该补");
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void slopeRandomTerrainNeverLeavesWalls(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            FitRules rules = TerrainFitTests.rules(server);
            Structure village = TerrainFitTests.structure(server, BuiltinStructures.VILLAGE_PLAINS);
            Structure pyramid = TerrainFitTests.structure(server, BuiltinStructures.DESERT_PYRAMID);
            int filled = 0, bare = 0;
            for (int i = 0; i < 24; i++) {
                long s = SEED + i * 7919L;
                // 起伏的山坡：一个整体坡度加两层不同尺度的起伏
                double kx = (i % 6) * 0.3 - 0.6, kz = (i / 6) * 0.25 - 0.3;
                IntBinaryOperator h = (x, z) -> clampY((int) Math.round(78 - kx * (x - 28) - kz * (z - 28)
                        + 4 * noise(s, x, z, 11) + 1.5 * noise(s + 1, x, z, 4)));
                BoundingBox box = i % 2 == 0 ? new BoundingBox(24, 81, 24, 32, 89, 32)
                        : new BoundingBox(20 + i % 5, 81, 21, 26 + i % 5, 85, 27);
                StructureStart st = TerrainFitTests.start(i % 2 == 0 ? village : pyramid, new TerrainFitTests.Fake(box));
                Result r = simulate(rules, st, box, h);
                if (r.changed > 0) {
                    filled++;
                }
                if (r.noSlope) {
                    bare++;
                }
            }
            // 这组地形里两种情况都要有，免得测试只走了一边
            check(filled > 0 && bare > 0, "补了的 " + filled + " 个、不补的 " + bare + " 个，应两种都有");
        });
    }

    @GameTest(template = EMPTY)
    public static void skirtStepsStayGentle(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            BoundingBox a = new BoundingBox(0, 71, 0, 15, 80, 15);
            List<Fit> fits = List.of(TerrainFitTests.trusted(a, 70, 0));
            for (long seed = 1; seed <= 64; seed++) {
                Integer[][] top = new Integer[33][33];
                for (int x = -8; x <= 24; x++) {
                    for (int z = -8; z <= 24; z++) {
                        ColumnTarget t = ColumnPlan.plan(x, z, fits, List.of(), P, seed, -64);
                        top[x + 8][z + 8] = t == null ? null : t.top();
                    }
                }
                for (int i = 0; i < 33; i++) {
                    for (int j = 0; j < 33; j++) {
                        Integer v = top[i][j];
                        if (v == null) {
                            continue;
                        }
                        if (i + 1 < 33 && top[i + 1][j] != null) {
                            check(Math.abs(v - top[i + 1][j]) <= FitParams.STEP, "相邻列目标差超过 2：seed " + seed);
                        }
                        if (j + 1 < 33 && top[i][j + 1] != null) {
                            check(Math.abs(v - top[i][j + 1]) <= FitParams.STEP, "相邻列目标差超过 2：seed " + seed);
                        }
                    }
                }
                for (int z = 0; z < 16; z++) {
                    ColumnTarget t = ColumnPlan.plan(23, z, fits, List.of(), P, seed, -64);
                    int drop = 70 - t.top();
                    // 离占地 8 格：1.5 × 7 加减 0.5 的抖动
                    check(drop >= 10 && drop <= 11, "离占地 8 格降幅应在 10～11：" + drop);
                    check(t.least() == 1, "裙边列不再要求至少补 2 格");
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void noSlopeReasonInExplain(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Structure village = TerrainFitTests.structure(server, BuiltinStructures.VILLAGE_PLAINS);
            BoundingBox box = new BoundingBox(4, 81, 4, 12, 89, 12);
            StructureStart st = TerrainFitTests.start(village, new TerrainFitTests.Fake(box));
            List<FitReason> seen = new ArrayList<>();
            // 悬空 5 格，四周地面都在 60：接不出坡
            TerrainFitFeature.HoverFn deep = new TerrainFitFeature.HoverFn() {
                @Override
                public int hover(BoundingBox b, int groundTop) {
                    return 5;
                }

                @Override
                public Landing landing(Fit f, List<BoundingBox> soft) {
                    return Landing.sample(f, (x, z) -> 60);
                }
            };
            TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(st), TerrainFitTests.rules(server),
                    new ChunkPos(0, 0), SEA, deep, (s, p, r) -> seen.add(r), null);
            check(c.fits().isEmpty() && seen.contains(FitReason.NO_SLOPE), "补不出坡时应报 NO_SLOPE：" + seen);
            check(!c.caps().isEmpty(), "不补的 piece 照样进封顶表");

            // 小件不看外沿，只垫占地、最多 2 格
            BoundingBox post = new BoundingBox(4, 81, 4, 5, 85, 5);
            seen.clear();
            TerrainFitFeature.Collected t = TerrainFitFeature.collect(
                    List.of(TerrainFitTests.start(village, new TerrainFitTests.Fake(post))), TerrainFitTests.rules(server),
                    new ChunkPos(0, 0), SEA, deep, (s, p, r) -> seen.add(r), null);
            check(t.fits().size() == 1 && t.fits().get(0).tiny(), "小件不受外沿判定影响：" + seen);
        });
    }

    @GameTest(template = EMPTY)
    public static void stackedPieceLeftToTheOneBelow(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Structure village = TerrainFitTests.structure(server, BuiltinStructures.VILLAGE_PLAINS);
            // 风车那样上下两截，上截的底挨着下截的顶；旁边一间矮屋只擦到下截一角，照常补
            TerrainFitTests.Fake low = new TerrainFitTests.Fake(new BoundingBox(0, 65, 0, 19, 96, 19));
            TerrainFitTests.Fake top = new TerrainFitTests.Fake(new BoundingBox(0, 97, 0, 19, 128, 19));
            TerrainFitTests.Fake shed = new TerrainFitTests.Fake(new BoundingBox(18, 70, 18, 27, 76, 27));
            StructureStart st = TerrainFitTests.start(village, low, top, shed);
            List<FitReason> seen = new ArrayList<>();
            TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(st), TerrainFitTests.rules(server),
                    new ChunkPos(0, 0), SEA, (b, g) -> 1, (s, p, r) -> {
                        if (p == top) {
                            seen.add(r);
                        }
                    }, null);
            check(seen.equals(List.of(FitReason.STACKED)), "上截应报 STACKED：" + seen);
            check(c.fits().size() == 2 && c.fits().stream().noneMatch(f -> f.box().minY() == 97),
                    "只补下截和矮屋：" + c.fits().stream().map(Fit::box).toList());
        });
    }

    @GameTest(template = EMPTY)
    public static void iglooUsesPlacedHeight(GameTestHelper helper) {
        TerrainFitTests.run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Structure igloo = TerrainFitTests.structure(server, BuiltinStructures.IGLOO);
            IglooPieces.IglooPiece top = new IglooPieces.IglooPiece(server.getStructureManager(),
                    ResourceLocation.parse("igloo/top"), new BlockPos(4, IglooPieces.GENERATION_HEIGHT, 4), Rotation.NONE, 0);
            BoundingBox raw = top.getBoundingBox();
            TerrainFitFeature.HoverFn at108 = new TerrainFitFeature.HoverFn() {
                @Override
                public int hover(BoundingBox b, int groundTop) {
                    return 0;
                }

                @Override
                public int surface(int x, int z) {
                    return 108;
                }
            };
            TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(TerrainFitTests.start(igloo, top)),
                    TerrainFitTests.rules(server), new ChunkPos(0, 0), SEA, at108, null, null);
            check(c.fits().size() == 1, "雪屋应收进来：" + c.fits().size());
            Fit f = c.fits().get(0);
            // 放置时按 108 − 91 = 17 往上挪，雪屋底层落在地面最高一格 107
            check(f.box().minY() == raw.minY() + 17 && f.box().minY() == 107, "雪屋盒子应挪到放置高度：" + f.box());
            check(f.rect() == null, "挪过的雪屋盒子各区块算出来一样，按可信处理");
        });
    }

    // ---- 模拟

    private record Result(int changed, boolean noSlope) {
    }

    private static Result simulateFits(List<Fit> fits, BoundingBox box, IntBinaryOperator ground) {
        return simulate(null, null, fits, box, ground);
    }

    private static Result simulate(FitRules rules, StructureStart st, BoundingBox box, IntBinaryOperator ground) {
        return simulate(rules, st, null, box, ground);
    }

    private static Result simulate(@Nullable FitRules rules, @Nullable StructureStart st, @Nullable List<Fit> fixed,
                                   BoundingBox box, IntBinaryOperator ground) {
        int n = HI - LO;
        TerrainFitTests.Mem[][] cols = new TerrainFitTests.Mem[n][n];
        for (int x = LO; x < HI; x++) {
            for (int z = LO; z < HI; z++) {
                int h = ground.applyAsInt(x, z);
                cols[x - LO][z - LO] = new TerrainFitTests.Mem().fill(0, h - 1, Blocks.STONE.defaultBlockState())
                        .fill(h, h, Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        TerrainFitFeature.HoverFn hoverFn = new TerrainFitFeature.HoverFn() {
            @Override
            public int hover(BoundingBox b, int groundTop) {
                return groundTop - ground.applyAsInt((b.minX() + b.maxX()) >> 1, (b.minZ() + b.maxZ()) >> 1);
            }

            @Override
            public Landing landing(Fit f, List<BoundingBox> soft) {
                return Landing.sample(f, soft, ground);
            }
        };
        boolean[] noSlope = {false};
        boolean[][] changed = new boolean[n][n];
        int count = 0;
        for (int cx = LO >> 4; cx < HI >> 4; cx++) {
            for (int cz = LO >> 4; cz < HI >> 4; cz++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                List<Fit> fits = fixed;
                List<BoundingBox> caps = List.of();
                if (fits == null) {
                    TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(st), rules, cp, SEA, hoverFn,
                            (s, p, r) -> noSlope[0] |= r == FitReason.NO_SLOPE, null);
                    fits = c.fits();
                    caps = c.caps();
                }
                for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
                    for (int z = cp.getMinBlockZ(); z <= cp.getMaxBlockZ(); z++) {
                        ColumnTarget t = ColumnPlan.plan(x, z, fits, caps, P, SEED, -64);
                        if (t != null && ColumnFiller.fill(cols[x - LO][z - LO], t, P.waterMax()) > 0) {
                            changed[x - LO][z - LO] = true;
                            count++;
                        }
                    }
                }
            }
        }
        int[][] dir = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                if (!changed[i][j]) {
                    continue;
                }
                int top = cols[i][j].top();
                for (int[] d : dir) {
                    int a = i + d[0], b = j + d[1];
                    if (a < 0 || b < 0 || a >= n || b >= n || inside(box, a + LO, b + LO)) {
                        continue;
                    }
                    int other = cols[a][b].top();
                    check(top - other <= FitParams.STEP, "补出的列 (" + (i + LO) + ", " + (j + LO) + ") 顶 " + top
                            + " 比邻列 (" + (a + LO) + ", " + (b + LO) + ") 顶 " + other + " 高出 " + (top - other) + " 格");
                }
            }
        }
        return new Result(count, noSlope[0]);
    }

    private static boolean inside(BoundingBox b, int x, int z) {
        return x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ();
    }

    private static int clampY(int y) {
        return Math.max(5, Math.min(120, y));
    }

    // 测试自己的平滑起伏，和 FitNoise 分开，免得地形和抖动同相
    private static double noise(long seed, int x, int z, int cell) {
        double fx = Math.floorMod(x, cell) / (double) cell, fz = Math.floorMod(z, cell) / (double) cell;
        int gx = Math.floorDiv(x, cell), gz = Math.floorDiv(z, cell);
        double a = h(seed, gx, gz), b = h(seed, gx + 1, gz), c = h(seed, gx, gz + 1), d = h(seed, gx + 1, gz + 1);
        return (a + (b - a) * fx) * (1 - fz) + (c + (d - c) * fx) * fz;
    }

    private static double h(long seed, int x, int z) {
        long v = seed * 0x9E3779B97F4A7C15L ^ x * 0xBF58476D1CE4E5B9L ^ z * 0x94D049BB133111EBL;
        v ^= v >>> 31;
        v *= 0xD6E8FEB86659FD93L;
        v ^= v >>> 32;
        return (v >>> 11) * 0x1.0p-53 * 2 - 1;
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new net.minecraft.gametest.framework.GameTestAssertException(msg);
        }
    }
}
