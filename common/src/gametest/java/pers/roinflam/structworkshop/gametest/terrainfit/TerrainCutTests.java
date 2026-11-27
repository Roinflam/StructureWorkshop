package pers.roinflam.structworkshop.gametest.terrainfit;

import static pers.roinflam.structworkshop.gametest.terrainfit.TerrainFitTests.check;
import static pers.roinflam.structworkshop.gametest.terrainfit.TerrainFitTests.run;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.terrainfit.ColumnCutter;
import pers.roinflam.structworkshop.terrainfit.ColumnPlan;
import pers.roinflam.structworkshop.terrainfit.ColumnTarget;
import pers.roinflam.structworkshop.terrainfit.CutField;
import pers.roinflam.structworkshop.terrainfit.CutTarget;
import pers.roinflam.structworkshop.terrainfit.Fit;
import pers.roinflam.structworkshop.terrainfit.FitHooks;
import pers.roinflam.structworkshop.terrainfit.FitParams;
import pers.roinflam.structworkshop.terrainfit.FitRules;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/** 地形贴合的削高（DESIGN 19.5「削高」、19.11 第 21 条）：下限、逐列削、按区域定高度、上限和开关。 */
public final class TerrainCutTests {
    private static final String EMPTY = "empty";
    private static final FitParams P = FitParams.DEFAULT;
    private static final long SEED = 20261116L;
    private static final int SEA = 63;
    private static final TerrainFitFeature.HoverFn FLAT = (box, groundTop) -> 0;
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();
    private static final BlockState GRASS = Blocks.GRASS_BLOCK.defaultBlockState();
    private static final BlockState SAND = Blocks.SAND.defaultBlockState();
    private static final BoundingBox HOUSE = new BoundingBox(0, 66, 0, 15, 75, 15);

    private TerrainCutTests() {
    }

    // ---- 下限：贴着占地是地面层，往外每 2 格升 1 格；占地和别的 piece 里不削

    @GameTest(template = EMPTY)
    public static void cutTargetRisesOutward(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox a = new BoundingBox(0, 70, 0, 15, 80, 15);
            List<Fit> fits = List.of(TerrainFitTests.trusted(a, 69, 0));
            CutTarget near = ColumnPlan.cut(16, 5, fits, List.of(), null);
            check(near != null && near.floorY() == 69 && near.base() == 69, "紧贴占地的一列应削到地面层 69：" + near);
            check(ColumnPlan.cut(5, 5, fits, List.of(), null) == null, "占地里不削");
            for (int d = 1; d <= P.cutWidth(); d++) {
                CutTarget t = ColumnPlan.cut(15 + d, 5, fits, List.of(), null);
                check(t != null && Math.abs(t.top() - (69 + 0.5 * (d - 1))) < 1e-9,
                        "离占地 " + d + " 格应升 " + 0.5 * (d - 1) + " 格：" + t);
            }
            check(ColumnPlan.cut(16 + P.cutWidth(), 5, fits, List.of(), null) == null, "外扩以外没有目标");

            BoundingBox other = new BoundingBox(16, 60, 0, 20, 66, 5);
            check(ColumnPlan.cut(17, 2, fits, List.of(other), null) == null, "别的 piece 的占地里不削");
            ColumnTarget fill = new ColumnTarget(75, false, true, 40, 1, 75, Integer.MAX_VALUE);
            CutTarget guarded = ColumnPlan.cut(16, 5, fits, List.of(), fill);
            check(guarded != null && guarded.floorY() == 75, "不削到这一列补的目标以下：" + guarded);
        });
    }

    // ---- 新地表照原来的表层

    @GameTest(template = EMPTY)
    public static void cutResurfacesLikeOriginal(GameTestHelper helper) {
        run(helper, () -> {
            TerrainFitTests.Mem dune = new TerrainFitTests.Mem().fill(0, 60, STONE)
                    .fill(61, 66, Blocks.SANDSTONE.defaultBlockState()).fill(67, 71, SAND)
                    .fill(72, 72, Blocks.DEAD_BUSH.defaultBlockState());
            check(ColumnCutter.cut(dune, new CutTarget(69, 69), 6) > 0, "沙丘应能削");
            check(dune.get(69).is(Blocks.SAND) && dune.get(66).is(Blocks.SAND) && dune.get(65).is(Blocks.SANDSTONE),
                    "新地表应是沙，下面照原来的砂岩：" + dune.dump(64, 73));
            check(dune.get(70).isAir() && dune.get(71).isAir() && dune.get(72).isAir(), "削掉的和枯灌木应清空");

            TerrainFitTests.Mem meadow = meadow().fill(71, 71, Blocks.SHORT_GRASS.defaultBlockState());
            check(ColumnCutter.cut(meadow, new CutTarget(67, 66), 6) > 0, "草地应能削");
            check(meadow.get(67).is(Blocks.GRASS_BLOCK) && meadow.get(66).is(Blocks.DIRT)
                            && meadow.get(64).is(Blocks.DIRT) && meadow.get(63).is(Blocks.STONE),
                    "新地表应是草方块、下面是土，不露石头：" + meadow.dump(62, 72));
            check(meadow.get(68).isAir() && meadow.get(71).isAir(), "高出来的部分和草应清空");

            TerrainFitTests.Mem snowy = new TerrainFitTests.Mem().fill(0, 66, STONE).fill(67, 69, DIRT)
                    .fill(70, 70, GRASS.setValue(BlockStateProperties.SNOWY, true))
                    .fill(71, 71, Blocks.SNOW.defaultBlockState());
            ColumnCutter.cut(snowy, new CutTarget(67, 66), 6);
            check(snowy.get(68).is(Blocks.SNOW) && snowy.get(67).getValue(BlockStateProperties.SNOWY),
                    "雪地削完应重新盖雪层：" + snowy.dump(66, 72));

            TerrainFitTests.Mem crown = meadow().fill(76, 77, Blocks.OAK_LEAVES.defaultBlockState());
            check(ColumnCutter.cut(crown, new CutTarget(67, 66), 6) > 0 && crown.get(76).is(Blocks.OAK_LEAVES),
                    "头顶隔着空气的树冠不挡削，树冠原样不动");
        });
    }

    // ---- 不动结构的方块、树、方块实体、流体

    @GameTest(template = EMPTY)
    public static void cutLeavesStructuresAndTreesAlone(GameTestHelper helper) {
        run(helper, () -> {
            String[] names = {"原木", "贴地的树叶", "箱子", "圆石"};
            BlockState[] on = {Blocks.OAK_LOG.defaultBlockState(), Blocks.OAK_LEAVES.defaultBlockState(),
                    Blocks.CHEST.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState()};
            for (int i = 0; i < on.length; i++) {
                TerrainFitTests.Mem m = meadow().fill(71, 72, on[i]);
                check(ColumnCutter.cut(m, new CutTarget(67, 66), 6) < 0, names[i] + "立在地面上时不削");
                check(m.get(70).is(Blocks.GRASS_BLOCK) && m.get(71) == on[i], names[i] + "那一列应原样不动");
            }
            TerrainFitTests.Mem path = new TerrainFitTests.Mem().fill(0, 66, STONE).fill(67, 69, DIRT)
                    .fill(70, 70, Blocks.DIRT_PATH.defaultBlockState());
            check(ColumnCutter.cut(path, new CutTarget(67, 66), 6) < 0 && path.get(70).is(Blocks.DIRT_PATH),
                    "土径（村道）不削");
            TerrainFitTests.Mem bedrock = new TerrainFitTests.Mem().fill(0, 68, STONE)
                    .fill(69, 69, Blocks.BEDROCK.defaultBlockState()).fill(70, 70, STONE);
            check(ColumnCutter.cut(bedrock, new CutTarget(67, 66), 6) < 0 && bedrock.get(70).is(Blocks.STONE),
                    "要削的范围里有基岩时不削");

            TerrainFitTests.Mem wet = meadow();
            wet.wetLo = 68;
            wet.wetHi = 69;
            check(ColumnCutter.cut(wet, new CutTarget(67, 66), 6) < 0 && wet.get(70).is(Blocks.GRASS_BLOCK),
                    "削开的口子挨着水时不削");
            TerrainFitTests.Mem pond = meadow().fill(71, 71, Blocks.WATER.defaultBlockState());
            check(ColumnCutter.cut(pond, new CutTarget(67, 66), 6) < 0 && pond.get(71).is(Blocks.WATER),
                    "地面上有水时不削");

            MinecraftServer server = helper.getLevel().getServer();
            Structure late = server.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .get(ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "late"));
            check(late != null, "找不到 structworkshop:late");
            PieceData data = new PieceData(SwIds.PIECE_VERSION, "t", "h", new Vec3i(12, 8, 12), new BlockPos(0, 70, 0),
                    Rotation.NONE, Mirror.NONE, 0L, 1, StructureEntry.TerrainRules.DEFAULT,
                    StructureEntry.BlockRules.DEFAULT, StructureEntry.EntityRules.DEFAULT,
                    StructureEntry.LootRules.DEFAULT);
            TerrainFitFeature.Collected own = TerrainFitFeature.collect(
                    List.of(TerrainFitTests.start(late, new WorkshopPiece(data, data.box()))),
                    TerrainFitTests.rules(server), new ChunkPos(0, 0), SEA, FLAT, null, null);
            check(ColumnPlan.cut(5, 5, own.fits(), own.keep(), null) == null, "自存结构的占地里不削");
            check(ColumnPlan.cut(13, 5, own.fits(), own.keep(), null) != null, "自存结构外沿应削");
        });
    }

    // ---- 上限：每列最多削 cutDepth 格，要削更深的整列不动

    @GameTest(template = EMPTY)
    public static void cutStaysWithinLimits(GameTestHelper helper) {
        run(helper, () -> {
            int depth = 6, base = 65;
            for (int e = 0; e <= 20; e++) {
                TerrainFitTests.Mem m = new TerrainFitTests.Mem().fill(0, base + e, STONE);
                int n = ColumnCutter.cut(m, new CutTarget(base, base), depth);
                int removed = 0;
                for (int y = base + 1; y <= base + e; y++) {
                    if (m.get(y).isAir()) {
                        removed++;
                    }
                }
                int want = e <= depth ? e : 0;
                check(removed == want, "e=" + e + " 应削 " + want + " 格，实际 " + removed);
                check(e <= depth ? n >= 0 : n < 0, "e=" + e + " 返回值不对：" + n);
            }
            TerrainFitTests.Mem cave = new TerrainFitTests.Mem().fill(0, 60, STONE).fill(64, 70, STONE);
            check(ColumnCutter.cut(cave, new CutTarget(base, base), depth) < 0 || cave.get(70).isAir(),
                    "下面有洞时不应出错");
            TerrainFitTests.Mem hollow = new TerrainFitTests.Mem().fill(0, 66, STONE).fill(69, 70, STONE);
            check(ColumnCutter.cut(hollow, new CutTarget(base, base), depth) < 0 && hollow.get(70).is(Blocks.STONE),
                    "要削的范围里有空洞时不削");
            check(new FitParams(8, 24, 10, true, 99, 99).equals(new FitParams(8, 24, 10, true, 8, 16)),
                    "削高的宽度应夹在 8 以内、深度夹在 16 以内");
            check(P.reach() <= FitParams.MAX_SKIRT, "削高收 piece 的范围不能超过 16：" + P.reach());
        });
    }

    // ---- 按区域算：坡从结构边往外每 2 格升 1 格，外沿和原地面齐平

    @GameTest(template = EMPTY)
    public static void cutFieldMakesGentleFlushSlope(GameTestHelper helper) {
        run(helper, () -> {
            Grid g = new Grid((x, z) -> meadowAt(70));
            List<Fit> fits = List.of(TerrainFitTests.trusted(HOUSE, 66, 0));
            CutField.Result r = CutField.run(g, 16, 0, fits, List.of(HOUSE), List.of(), P, SEED, 0);
            check(r.columns() > 0 && r.blocks() > 0, "高出地面层 4 格的平地应削：" + r);
            runAround(g, fits, List.of(HOUSE), List.of());
            int[] want = {66, 67, 67, 68, 68, 69, 69, 70, 70, 70};
            for (int d = 1; d <= want.length; d++) {
                check(g.top(15 + d, 8) == want[d - 1], "离结构 " + d + " 格应是 " + want[d - 1] + "，这一行："
                        + g.row(16, 26, 8));
            }
            TerrainFitTests.Mem first = g.at(16, 8);
            check(first.get(66).is(Blocks.GRASS_BLOCK) && first.get(65).is(Blocks.DIRT) && first.get(67).isAir(),
                    "削出来的面是草方块、下面是土：" + first.dump(62, 72));
            assertGentle(g, 70);
        });
    }

    // ---- 孤立的一列、一格宽的一条不削，不留坑和槽；村道底下的地面也算数

    @GameTest(template = EMPTY)
    public static void cutFieldSkipsIsolatedColumns(GameTestHelper helper) {
        run(helper, () -> {
            List<Fit> fits = List.of(TerrainFitTests.trusted(HOUSE, 66, 0));
            BlockState log = Blocks.OAK_LOG.defaultBlockState();
            // 结构边上一整片立着树，只留 (17,8) 一列和 x=19 那一条是空地
            Grid g = new Grid((x, z) -> {
                TerrainFitTests.Mem m = meadowAt(70);
                return (x == 17 && z == 8) || x == 19 ? m : m.fill(71, 74, log);
            });
            runAround(g, fits, List.of(HOUSE), List.of());
            check(g.top(17, 8) == 70, "四周都削不动的一列不该削成坑：" + g.top(17, 8));
            for (int z = 0; z < 16; z++) {
                check(g.top(19, z) == 70, "一格宽的一条不该削成槽：19," + z + " = " + g.top(19, z));
            }

            BoundingBox road = new BoundingBox(16, 60, 4, 30, 70, 6);
            Grid g2 = new Grid((x, z) -> meadowAt(70));
            runAround(g2, fits, List.of(HOUSE, road), List.of(road));
            for (int x = 16; x <= 30; x++) {
                check(g2.top(x, 5) == 70, "村道那几列不削：" + x);
                check(g2.top(x, 3) == 70 && g2.top(x, 7) == 70, "紧挨村道的列不该比村道低：" + x);
            }
            check(g2.top(16, 12) < 70, "离村道远的地方照样削");
            assertGentle(g2, 70);
        });
    }

    // ---- 不挖山：往外一路升的坡（一格升一格）整片不动；悬崖不动；缓坡削完还是缓坡

    @GameTest(template = EMPTY)
    public static void cutFieldLeavesHillsAlone(GameTestHelper helper) {
        run(helper, () -> {
            List<Fit> fits = List.of(TerrainFitTests.trusted(HOUSE, 66, 0));
            Grid hill = new Grid((x, z) -> meadowAt(x <= 15 ? 70 : Math.min(120, 66 + (x - 15))));
            check(CutField.plan(hill, 16, 0, fits, List.of(HOUSE), List.of(), P, SEED, 0) == null,
                    "一格升一格的山坡本来就不陡，不该削");
            Grid cliff = new Grid((x, z) -> meadowAt(x <= 15 ? 70 : 90));
            check(CutField.plan(cliff, 16, 0, fits, List.of(HOUSE), List.of(), P, SEED, 0) == null, "贴着悬崖不削");
            // 四格升一格、比结构底面高 2 格起的缓坡：贴着结构那几列削低，削完还是缓坡
            Grid gentle = new Grid((x, z) -> meadowAt(Grid.inside(x, z) ? 70 : 68 + (Math.max(x, 16) - 16) / 4));
            runAround(gentle, fits, List.of(HOUSE), List.of());
            check(gentle.top(16, 8) < 68, "贴着结构那几列应削低：" + gentle.row(16, 26, 8));
            assertGentle(gentle, 200);
        });
    }

    // ---- 区块边界：两个区块谁先生成结果都一样，接缝两侧最多差 1 格

    @GameTest(template = EMPTY)
    public static void cutFieldSeamIgnoresOrder(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox a = new BoundingBox(20, 66, 2, 31, 75, 13);
            List<Fit> fits = List.of(TerrainFitTests.trusted(a, 66, 0));
            BiFunction<Integer, Integer, TerrainFitTests.Mem> terrain =
                    (x, z) -> meadowAt(69 + Math.floorMod(x * 7 + z * 3, 5) / 4);
            Grid ab = new Grid(terrain), ba = new Grid(terrain);
            CutField.run(ab, 16, 0, fits, List.of(a), List.of(), P, SEED, 0);
            CutField.run(ab, 32, 0, fits, List.of(a), List.of(), P, SEED, 0);
            CutField.run(ba, 32, 0, fits, List.of(a), List.of(), P, SEED, 0);
            CutField.run(ba, 16, 0, fits, List.of(a), List.of(), P, SEED, 0);
            int cutA = 0, cutB = 0;
            for (int x = 16; x < 48; x++) {
                for (int z = 0; z < 16; z++) {
                    check(ab.top(x, z) == ba.top(x, z), "列 " + x + "," + z + " 先后顺序不同结果不同："
                            + ab.top(x, z) + " / " + ba.top(x, z));
                    if (ab.top(x, z) < terrain.apply(x, z).top()) {
                        if (x < 32) {
                            cutA++;
                        } else {
                            cutB++;
                        }
                    }
                }
            }
            check(cutA > 0 && cutB > 0, "两边都应削到：" + cutA + " / " + cutB);
            for (int z = 0; z < 16; z++) {
                check(Math.abs(ab.top(31, z) - ab.top(32, z)) <= 1 || (z >= 2 && z <= 13),
                        "接缝两侧差超过 1 格：z=" + z);
            }
            for (int z = 2; z <= 13; z++) {
                check(Math.abs(ab.top(32, z) - ab.top(33, z)) <= 1, "贴着结构往外差超过 1 格：z=" + z);
            }
        });
    }

    // ---- 开关：削高关掉、单个结构关掉都不削

    @GameTest(template = EMPTY)
    public static void cutFollowsSwitches(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox a = new BoundingBox(0, 70, 0, 15, 80, 15);
            FitParams off = new FitParams(8, 24, 10, false, 8, 6);
            Fit f = Fit.of(a, 69, 0, off, false, true);
            check(f.cutWidth() == 0, "削高关掉时 piece 不带削高宽度");
            check(ColumnPlan.cut(16, 5, List.of(f), List.of(), null) == null, "削高关掉时不削");
            check(off.reach() == off.skirtWidth(), "削高关掉时收 piece 的范围照补的");
            check(CutField.plan(new Grid((x, z) -> meadowAt(90)), 16, 0, List.of(f), List.of(a), List.of(), off,
                    SEED, 0) == null, "削高关掉时整片不算");

            MinecraftServer server = helper.getLevel().getServer();
            FitRules.Settings d = FitRules.Settings.defaults();
            FitRules noCut = FitRules.build(server.registryAccess(), new FitRules.Settings(true,
                    d.dimensionBlacklist(), List.of(), List.of(), off, false), w -> {
            });
            Structure village = TerrainFitTests.structure(server, BuiltinStructures.VILLAGE_PLAINS);
            TerrainFitTests.Fake house = new TerrainFitTests.Fake(new BoundingBox(2, 70, 2, 10, 78, 10));
            TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(TerrainFitTests.start(village, house)),
                    noCut, new ChunkPos(0, 0), SEA, FLAT, null, null);
            check(!c.fits().isEmpty() && ColumnPlan.cut(12, 5, c.fits(), c.keep(), null) == null,
                    "按配置关掉削高后，照样补、不削");
            TerrainFitFeature.Collected on = TerrainFitFeature.collect(List.of(TerrainFitTests.start(village, house)),
                    TerrainFitTests.rules(server), new ChunkPos(0, 0), SEA, FLAT, null, null);
            check(ColumnPlan.cut(12, 5, on.fits(), on.keep(), null) != null, "默认应削");

            Function<ResourceLocation, FitHooks.Choice> old = FitHooks.overrides;
            try {
                FitHooks.overrides = id -> id.equals(BuiltinStructures.VILLAGE_PLAINS.location())
                        ? FitHooks.Choice.OFF : FitHooks.Choice.DEFAULT;
                TerrainFitFeature.Collected forcedOff = TerrainFitFeature.collect(
                        List.of(TerrainFitTests.start(village, house)), TerrainFitTests.rules(server),
                        new ChunkPos(0, 0), SEA, FLAT, null, null);
                check(forcedOff.fits().isEmpty()
                                && ColumnPlan.cut(12, 5, forcedOff.fits(), forcedOff.keep(), null) == null,
                        "单独关掉的结构不削");
            } finally {
                FitHooks.overrides = old;
            }
            check(!FitRules.build(server.registryAccess(), new FitRules.Settings(false, d.dimensionBlacklist(),
                    List.of(), List.of(), P, false), w -> {
            }).enabled(), "总开关关掉后规则快照应报关闭，地物整个不跑");
        });
    }

    // HOUSE 所在区块和四周一圈区块都跑一遍
    private static void runAround(Grid g, List<Fit> fits, List<BoundingBox> keep, List<BoundingBox> soft) {
        for (int cx = -1; cx <= 1; cx++) {
            for (int cz = -1; cz <= 1; cz++) {
                CutField.run(g, cx * 16, cz * 16, fits, keep, soft, P, SEED, 0);
            }
        }
    }

    // 跑过的区块里每列和东、南邻列最多差 1 格（结构占地和高过 ceiling 的不算）
    private static void assertGentle(Grid g, int ceiling) {
        for (int x = -16; x < 32; x++) {
            for (int z = -16; z < 32; z++) {
                if (Grid.inside(x, z) || g.top(x, z) > ceiling) {
                    continue;
                }
                for (int[] o : new int[][]{{1, 0}, {0, 1}}) {
                    int nx = x + o[0], nz = z + o[1];
                    if (nx < 32 && nz < 32 && !Grid.inside(nx, nz) && g.top(nx, nz) <= ceiling) {
                        check(Math.abs(g.top(x, z) - g.top(nx, nz)) <= 1, "相邻两列差超过 1 格：" + x + "," + z
                                + "=" + g.top(x, z) + " 和 " + nx + "," + nz + "=" + g.top(nx, nz));
                    }
                }
            }
        }
    }

    /** 测试用的一片地，按需建列；HOUSE 那块（x 0..15、z 0..15）当结构占地。 */
    static final class Grid implements CutField.Area {
        private final Map<Long, TerrainFitTests.Mem> cols = new HashMap<>();
        private final BiFunction<Integer, Integer, TerrainFitTests.Mem> make;

        Grid(BiFunction<Integer, Integer, TerrainFitTests.Mem> make) {
            this.make = make;
        }

        @Override
        public TerrainFitTests.Mem at(int x, int z) {
            return cols.computeIfAbsent(ChunkPos.asLong(x, z), k -> make.apply(x, z));
        }

        boolean made(int x, int z) {
            return cols.containsKey(ChunkPos.asLong(x, z));
        }

        static boolean inside(int x, int z) {
            return x >= 0 && x <= 15 && z >= 0 && z <= 15;
        }

        int top(int x, int z) {
            return at(x, z).top();
        }

        String row(int x0, int x1, int z) {
            StringBuilder b = new StringBuilder();
            for (int x = x0; x <= x1; x++) {
                b.append(top(x, z)).append(' ');
            }
            return b.toString();
        }
    }

    private static TerrainFitTests.Mem meadowAt(int top) {
        return new TerrainFitTests.Mem().fill(0, top - 4, STONE).fill(top - 3, top - 1, DIRT).fill(top, top, GRASS);
    }

    private static TerrainFitTests.Mem meadow() {
        return meadowAt(70);
    }
}
