package pers.roinflam.structworkshop.gametest.terrainfit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.neoforged.neoforge.common.ModConfigSpec;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.platform.BeardHint;
import pers.roinflam.structworkshop.terrainfit.ColumnAccess;
import pers.roinflam.structworkshop.terrainfit.ColumnFiller;
import pers.roinflam.structworkshop.terrainfit.ColumnPlan;
import pers.roinflam.structworkshop.terrainfit.ColumnTarget;
import pers.roinflam.structworkshop.terrainfit.CutTarget;
import pers.roinflam.structworkshop.terrainfit.Fit;
import pers.roinflam.structworkshop.terrainfit.FitHooks;
import pers.roinflam.structworkshop.terrainfit.FitNoise;
import pers.roinflam.structworkshop.terrainfit.FitParams;
import pers.roinflam.structworkshop.terrainfit.FitReason;
import pers.roinflam.structworkshop.terrainfit.FitRules;
import pers.roinflam.structworkshop.terrainfit.TerrainFitConfig;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;
import pers.roinflam.structworkshop.terrainfit.TerrainFitSelfCheck;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/**
 * 地形贴合（DESIGN 19.11）：列目标、填充、规则、挂载和配置。测试服是超平坦，不生成噪声区块，
 * 只测纯逻辑和注册表；真地形的效果看回归图。
 */
public final class TerrainFitTests {
    private static final String EMPTY = "empty";
    private static final FitParams P = FitParams.DEFAULT;
    private static final long SEED = 20261116L;
    private static final int SEA = 63;
    private static final TerrainFitFeature.HoverFn FLAT = (box, groundTop) -> 0;

    private TerrainFitTests() {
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

    // ---- 1 占地内的列

    @GameTest(template = EMPTY)
    public static void footprintTargetsBelowBox(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox a = new BoundingBox(0, 70, 0, 9, 80, 9);
            BoundingBox b = new BoundingBox(4, 75, 4, 6, 78, 6);
            List<Fit> fits = List.of(trusted(a, 70, 0));
            ColumnTarget t = ColumnPlan.plan(2, 2, fits, List.of(), P, SEED, -64);
            check(t != null && t.top() == 69 && !t.skirt(), "占地列目标应是 minY-1=69：" + t);
            List<Fit> two = List.of(trusted(a, 70, 0), trusted(b, 75, 0));
            ColumnTarget t2 = ColumnPlan.plan(5, 5, two, List.of(), P, SEED, -64);
            check(t2 != null && t2.top() == 74, "两个 piece 叠在同一列取较高的：" + t2);
        });
    }

    // ---- 2 封顶、非刚性不进封顶表

    @GameTest(template = EMPTY)
    public static void capsStopSkirtUnderNeighbour(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox a = new BoundingBox(0, 70, 0, 9, 80, 9);
            BoundingBox low = new BoundingBox(12, 60, 0, 20, 66, 9);
            ColumnTarget free = ColumnPlan.plan(12, 4, List.of(trusted(a, 70, 0)), List.of(), P, SEED, -64);
            check(free != null && free.top() > 59, "没有封顶时目标应高于 59：" + free);
            ColumnTarget t = ColumnPlan.plan(12, 4, List.of(trusted(a, 70, 0)), List.of(low), P, SEED, -64);
            check(t != null && t.top() == 59 && t.ceil() <= 59, "裙边应被压到邻 piece 的 minY-1=59：" + t);

            MinecraftServer server = helper.getLevel().getServer();
            Structure village = structure(server, BuiltinStructures.VILLAGE_PLAINS);
            StructurePoolElement el = StructurePoolElement.single("minecraft:village/plains/streets/corner_01")
                    .apply(StructureTemplatePool.Projection.TERRAIN_MATCHING);
            PoolElementStructurePiece road = new PoolElementStructurePiece(helper.getLevel().getStructureManager(),
                    el, new BlockPos(2, 64, 2), 1, Rotation.NONE, new BoundingBox(2, 64, 2, 8, 66, 8),
                    LiquidSettings.APPLY_WATERLOGGING);
            List<FitReason> why = new ArrayList<>();
            TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(start(village, road)),
                    rules(server), new ChunkPos(0, 0), SEA, FLAT, (st, p, r) -> why.add(r), null);
            check(c.caps().isEmpty() && c.fits().isEmpty(), "非刚性的拼图 piece 不进封顶表：" + c);
            check(why.equals(List.of(FitReason.NOT_RIGID)), "原因应是 NOT_RIGID：" + why);
        });
    }

    // ---- 3 接缝

    @GameTest(template = EMPTY)
    public static void seamMatchesAcrossChunks(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            FitRules rules = rules(server);
            Structure village = structure(server, BuiltinStructures.VILLAGE_PLAINS);
            StructureStart st = start(village, new Fake(new BoundingBox(6, 72, 3, 13, 80, 10)),
                    new Fake(new BoundingBox(18, 70, 2, 24, 76, 7)));
            assertSeam(st, rules);

            Structure pyramid = structure(server, BuiltinStructures.DESERT_PYRAMID);
            StructureStart un = start(pyramid, new Fake(new BoundingBox(4, 70, 4, 11, 76, 11)));
            ColumnTarget near = plan(un, rules, new ChunkPos(0, 0), 15, 6);
            ColumnTarget other = plan(un, rules, new ChunkPos(1, 0), 16, 6);
            check(near != null, "不可信 piece 在相交的区块里有目标");
            check(other == null, "不可信 piece 在不相交的区块里没有目标（断开是预期的）：" + other);
        });
    }

    static void assertSeam(StructureStart st, FitRules rules) {
        ChunkPos a = new ChunkPos(0, 0), b = new ChunkPos(1, 0);
        TerrainFitFeature.Collected ca = TerrainFitFeature.collect(List.of(st), rules, a, SEA, FLAT, null, null);
        TerrainFitFeature.Collected cb = TerrainFitFeature.collect(List.of(st), rules, b, SEA, FLAT, null, null);
        List<Fit> all = new ArrayList<>(ca.fits());
        cb.fits().stream().filter(f -> !all.contains(f)).forEach(all::add);
        List<BoundingBox> caps = new ArrayList<>(ca.caps());
        cb.caps().stream().filter(x -> !caps.contains(x)).forEach(caps::add);
        List<BoundingBox> keep = new ArrayList<>(ca.keep());
        cb.keep().stream().filter(x -> !keep.contains(x)).forEach(keep::add);
        for (int x = 0; x < 32; x++) {
            TerrainFitFeature.Collected own = x < 16 ? ca : cb;
            for (int z = -8; z < 24; z++) {
                ColumnTarget local = ColumnPlan.plan(x, z, own.fits(), own.caps(), P, SEED, -64);
                ColumnTarget big = ColumnPlan.plan(x, z, all, caps, P, SEED, -64);
                check(java.util.Objects.equals(local, big), "列 " + x + "," + z + " 两种算法不同：" + local + " / " + big);
                CutTarget lc = ColumnPlan.cut(x, z, own.fits(), own.keep(), local);
                CutTarget bc = ColumnPlan.cut(x, z, all, keep, big);
                check(java.util.Objects.equals(lc, bc), "列 " + x + "," + z + " 削高两种算法不同：" + lc + " / " + bc);
            }
        }
    }

    // ---- 4 坡形：见 TerrainSlopeTests

    // ---- 5 小件

    @GameTest(template = EMPTY)
    public static void tinyPiecesHaveNoSkirt(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox post = new BoundingBox(0, 70, 0, 1, 74, 5);
            List<Fit> fits = List.of(trusted(post, 70, 5));
            check(fits.get(0).tiny(), "最短边 2 应算小件");
            check(ColumnPlan.plan(3, 2, fits, List.of(), P, SEED, -64) == null, "小件没有裙边");
            ColumnTarget t = ColumnPlan.plan(1, 2, fits, List.of(), P, SEED, -64);
            check(t != null && t.floor() == 69 - FitParams.TINY_DEPTH && !t.fill(), "小件占地列最多补 2 格、不填空腔：" + t);
        });
    }

    // ---- 6 自存结构

    @GameTest(template = EMPTY)
    public static void ownStructureSkirtOnlyAndRelayMerged(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Structure late = server.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .get(ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "late"));
            check(late != null, "找不到 structworkshop:late");
            PieceData data = pieceData(new BlockPos(0, 70, 0), new Vec3i(24, 8, 12),
                    StructureEntry.TerrainRules.DEFAULT, StructureEntry.BlockRules.DEFAULT);
            WorkshopPiece left = new WorkshopPiece(data, new BoundingBox(0, 70, 0, 11, 77, 11));
            WorkshopPiece right = new WorkshopPiece(data, new BoundingBox(12, 70, 0, 23, 77, 11));
            StructureStart s1 = start(late, left), s2 = start(late, right);
            TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(s1, s2), rules(server),
                    new ChunkPos(0, 0), SEA, FLAT, null, null);
            check(c.fits().size() == 1, "接力的两块应只收成一个 fit：" + c.fits().size());
            check(c.fits().get(0).box().equals(data.box()) && c.fits().get(0).skirtOnly(), "fit 应是整个结构的盒、只做裙边");
            for (int z = 0; z < 12; z++) {
                for (int x = 0; x < 16; x++) {
                    check(ColumnPlan.plan(x, z, c.fits(), c.caps(), P, SEED, -64) == null,
                            "自存结构占地内（含内部边界 " + x + "," + z + "）不应有目标");
                }
            }
            check(ColumnPlan.plan(5, 13, c.fits(), c.caps(), P, SEED, -64) != null, "外沿应有裙边");
        });
    }

    // ---- 7 填充材料

    @GameTest(template = EMPTY)
    public static void fillerMaterials(GameTestHelper helper) {
        run(helper, () -> {
            Mem g = grassland();
            check(ColumnFiller.fill(g, skirt(69, 40), 10) > 0, "草地应能补");
            check(g.get(64).is(Blocks.DIRT), "被埋的草方块应变泥土");
            check(g.get(66).is(Blocks.DIRT) && g.get(69).is(Blocks.GRASS_BLOCK), "应补出泥土……草方块");

            Mem sand = new Mem().fill(0, 64, Blocks.SAND.defaultBlockState());
            ColumnFiller.fill(sand, skirt(68, 40), 10);
            check(sand.get(66).is(Blocks.SAND) && sand.get(68).is(Blocks.SAND), "沙漠应补沙");

            Mem deep = new Mem().fill(0, 61, Blocks.STONE.defaultBlockState())
                    .fill(62, 63, Blocks.DIRT.defaultBlockState()).fill(64, 64, Blocks.GRASS_BLOCK.defaultBlockState());
            ColumnFiller.fill(deep, skirt(72, 40), 10);
            check(deep.get(66).is(Blocks.STONE) && deep.get(70).is(Blocks.DIRT) && deep.get(72).is(Blocks.GRASS_BLOCK),
                    "离顶 3 格以下应是石头、上面是土：" + deep.dump(64, 73));

            Mem floor = new Mem().fill(55, 64, Blocks.STONE_BRICKS.defaultBlockState());
            check(ColumnFiller.fill(floor, skirt(68, 40), 10) > 0, "石砖地板上应能补");
            check(floor.get(66).is(Blocks.DIRT) && floor.get(68).is(Blocks.GRASS_BLOCK), "石砖上应补泥土、顶面草方块");

            Mem chest = new Mem().fill(0, 63, Blocks.STONE.defaultBlockState()).fill(64, 64,
                    Blocks.CHEST.defaultBlockState());
            check(ColumnFiller.fill(chest, skirt(68, 40), 10) < 0, "底下是箱子应放弃");
        });
    }

    // ---- 8 放弃的几种

    @GameTest(template = EMPTY)
    public static void fillerGivesUp(GameTestHelper helper) {
        run(helper, () -> {
            Mem lava = grassland().fill(66, 66, Blocks.LAVA.defaultBlockState());
            check(ColumnFiller.fill(lava, skirt(69, 40), 10) < 0, "遇到熔岩应放弃");
            Mem water = new Mem().fill(0, 50, Blocks.SAND.defaultBlockState())
                    .fill(51, 61, Blocks.WATER.defaultBlockState());
            check(ColumnFiller.fill(water, skirt(61, 20), 10) < 0, "穿过 11 格水应放弃");
            Mem ten = new Mem().fill(0, 51, Blocks.SAND.defaultBlockState())
                    .fill(52, 61, Blocks.WATER.defaultBlockState());
            check(ColumnFiller.fill(ten, skirt(61, 20), 10) > 0, "10 格水应照常补");
            check(ColumnFiller.fill(grassland(), skirt(69, 66), 10) < 0, "扫过 floor 应放弃");
            check(ColumnFiller.fill(grassland(), skirt(64, 40), 10) < 0, "裙边目标处已是实心应不动");
            ColumnTarget least = new ColumnTarget(65, false, true, 40, 2, 70, Integer.MAX_VALUE);
            check(ColumnFiller.fill(grassland(), least, 10) < 0, "补的格数少于 least 应放弃");
        });
    }

    // ---- 8b 别的结构的小物件不埋、不清

    @GameTest(template = EMPTY)
    public static void fillerKeepsStructureBits(GameTestHelper helper) {
        run(helper, () -> {
            BlockState[] bits = {Blocks.RAIL.defaultBlockState(), Blocks.TORCH.defaultBlockState(),
                    Blocks.SKELETON_SKULL.defaultBlockState(), Blocks.WHITE_CARPET.defaultBlockState(),
                    Blocks.LADDER.defaultBlockState(), Blocks.BEE_NEST.defaultBlockState(),
                    Blocks.OAK_SIGN.defaultBlockState()};
            for (BlockState bit : bits) {
                Mem m = new Mem().fill(55, 64, Blocks.STONE_BRICKS.defaultBlockState()).fill(65, 65, bit);
                String name = bit.getBlock().getDescriptionId();
                check(ColumnFiller.fill(m, skirt(68, 40), 10) < 0, name + " 上面不应补：" + m.dump(64, 69));
                check(m.get(65) == bit, name + " 应原样留着：" + m.dump(64, 69));
            }

            BlockState[] plants = {Blocks.POPPY.defaultBlockState(), Blocks.SHORT_GRASS.defaultBlockState()};
            for (BlockState p : plants) {
                Mem m = grassland().fill(65, 65, p);
                check(ColumnFiller.fill(m, skirt(68, 40), 10) > 0, "天然植物照常补：" + p);
                check(m.get(65).is(Blocks.DIRT), "植物应被盖掉：" + m.dump(64, 69));
            }

            Mem pocket = grassland().fill(67, 69, Blocks.STONE.defaultBlockState())
                    .fill(65, 65, Blocks.TORCH.defaultBlockState());
            ColumnTarget foot = new ColumnTarget(69, true, false, 69 - 64, 1, 69, 69);
            check(ColumnFiller.fill(pocket, foot, 10) < 0, "空腔里有火把应放弃");
            check(pocket.get(65).is(Blocks.TORCH), "空腔里的火把应还在：" + pocket.dump(63, 70));

            BlockState[] above = {Blocks.WALL_TORCH.defaultBlockState(), Blocks.RAIL.defaultBlockState()};
            for (BlockState bit : above) {
                Mem m = grassland().fill(70, 70, bit);
                check(ColumnFiller.fill(m, skirt(69, 40), 10) > 0, "应能补");
                check(m.get(70) == bit, "新地面上方的 " + bit.getBlock().getDescriptionId() + " 不应被清："
                        + m.dump(68, 71));
            }
            Mem grass = grassland().fill(70, 70, Blocks.SHORT_GRASS.defaultBlockState());
            ColumnFiller.fill(grass, skirt(69, 40), 10);
            check(grass.get(70).isAir(), "新地面上方的草照常清掉：" + grass.dump(68, 71));
        });
    }

    // ---- 9 空腔

    @GameTest(template = EMPTY)
    public static void pocketUnderShell(GameTestHelper helper) {
        run(helper, () -> {
            BlockState stone = Blocks.STONE.defaultBlockState();
            Mem m = grassland().fill(67, 69, stone);
            ColumnTarget t = new ColumnTarget(69, true, false, 69 - 64, 1, 69, 69);
            check(ColumnFiller.fill(m, t, 10) > 0, "空腔应被填实");
            check(m.get(65).is(Blocks.DIRT) && m.get(66).is(Blocks.DIRT) && m.get(64).is(Blocks.DIRT),
                    "空腔里应是泥土：" + m.dump(63, 70));
            check(m.get(69).is(Blocks.STONE) && m.get(70).isAir(), "表面不动");

            Mem wet = grassland().fill(65, 66, Blocks.WATER.defaultBlockState()).fill(67, 69, stone);
            check(ColumnFiller.fill(wet, t, 10) < 0, "空腔是水应放弃");

            Mem off = grassland().fill(67, 69, stone);
            ColumnTarget noFill = new ColumnTarget(69, false, false, 5, 1, 69, 69);
            check(ColumnFiller.fill(off, noFill, 10) < 0 && off.get(66).isAir(), "fill 为假时不动");
        });
    }

    // ---- 10 雪

    @GameTest(template = EMPTY)
    public static void snowOnNewGround(GameTestHelper helper) {
        run(helper, () -> {
            Mem m = grassland().fill(65, 65, Blocks.SNOW.defaultBlockState());
            check(ColumnFiller.fill(m, skirt(68, 40), 10) > 0, "应能补");
            check(m.get(69).is(Blocks.SNOW), "新顶上应放雪层：" + m.dump(64, 70));
            check(m.get(68).is(Blocks.GRASS_BLOCK) && m.get(68).getValue(BlockStateProperties.SNOWY), "草方块应 snowy");

            Mem biome = grassland();
            biome.snowy = true;
            ColumnFiller.fill(biome, skirt(68, 40), 10);
            check(biome.get(69).is(Blocks.SNOW), "下雪的群系也应放雪层");

            Mem wet = new Mem().fill(0, 55, Blocks.GRASS_BLOCK.defaultBlockState())
                    .fill(56, 70, Blocks.WATER.defaultBlockState());
            wet.snowy = true;
            ColumnFiller.fill(wet, skirt(65, 40), 10);
            check(wet.get(66).is(Blocks.WATER), "新顶上方是水时不放雪");
            check(wet.get(65).is(Blocks.DIRT), "水下的顶面应是泥土");
        });
    }

    // ---- 11 规则

    @GameTest(template = EMPTY)
    public static void rulesOnRealStructures(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            FitRules r = rules(server);
            expect(r, server, BuiltinStructures.VILLAGE_PLAINS, FitReason.DEFAULT_ON);
            expect(r, server, BuiltinStructures.STRONGHOLD, FitReason.BURY);
            expect(r, server, BuiltinStructures.MINESHAFT, FitReason.UNDERGROUND_STEP);
            expect(r, server, BuiltinStructures.BURIED_TREASURE, FitReason.UNDERGROUND_STEP);
            expect(r, server, BuiltinStructures.SHIPWRECK, FitReason.SKIP_TAG);
            expect(r, server, BuiltinStructures.SWAMP_HUT, FitReason.SKIP_TAG);
            expect(r, server, BuiltinStructures.TRAIL_RUINS, FitReason.BURY);

            expect(rules(server, List.of(), List.of("minecraft:village_plains")), server,
                    BuiltinStructures.VILLAGE_PLAINS, FitReason.EXCLUDED);
            FitRules allOff = rules(server, List.of(), List.of("minecraft:*"));
            expect(allOff, server, BuiltinStructures.VILLAGE_PLAINS, FitReason.EXCLUDED);
            expect(allOff, server, BuiltinStructures.PILLAGER_OUTPOST, FitReason.EXCLUDED);
            expect(rules(server, List.of(), List.of("#minecraft:village")), server,
                    BuiltinStructures.VILLAGE_PLAINS, FitReason.EXCLUDED);
            expect(rules(server, List.of("minecraft:village_plains"), List.of("minecraft:village_plains")), server,
                    BuiltinStructures.VILLAGE_PLAINS, FitReason.EXCLUDED);
            expect(rules(server, List.of("minecraft:mineshaft"), List.of()), server,
                    BuiltinStructures.MINESHAFT, FitReason.INCLUDED);

            List<String> warnings = new ArrayList<>();
            FitRules.build(server.registryAccess(), settings(List.of("#structworkshop:no_such_tag", "Bad Id"),
                    List.of()), warnings::add);
            check(warnings.size() == 2, "两条写错的项应各记一条警告：" + warnings);

            Function<ResourceLocation, FitHooks.Choice> old = FitHooks.overrides;
            try {
                Map<ResourceLocation, FitHooks.Choice> set = new HashMap<>();
                set.put(BuiltinStructures.VILLAGE_PLAINS.location(), FitHooks.Choice.OFF);
                set.put(BuiltinStructures.MINESHAFT.location(), FitHooks.Choice.ON);
                FitHooks.overrides = id -> set.getOrDefault(id, FitHooks.Choice.DEFAULT);
                check(r.resolve(r.verdict(structure(server, BuiltinStructures.VILLAGE_PLAINS)))
                        == FitReason.FORCED_OFF, "单设 OFF 应覆盖默认");
                check(r.resolve(r.verdict(structure(server, BuiltinStructures.MINESHAFT)))
                        == FitReason.FORCED_ON, "单设 ON 应覆盖默认");
                check(r.resolve(r.verdict(structure(server, BuiltinStructures.DESERT_PYRAMID)))
                        == FitReason.DEFAULT_ON, "没单设的照默认");
            } finally {
                FitHooks.overrides = old;
            }
        });
    }

    private static void expect(FitRules r, MinecraftServer server, ResourceKey<Structure> key, FitReason want) {
        FitReason got = r.verdict(structure(server, key)).reason();
        check(got == want, key.location() + " 应是 " + want + "，实际 " + got);
    }

    // ---- 13 挂载

    @GameTest(template = EMPTY)
    public static void featureMountedLastInEveryBiome(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
            int step = GenerationStep.Decoration.TOP_LAYER_MODIFICATION.ordinal();
            List<Holder<PlacedFeature>> top = biomes.getOrThrow(Biomes.PLAINS).getGenerationSettings().features()
                    .get(step).stream().toList();
            check(!top.isEmpty() && top.get(top.size() - 1).is(TerrainFitFeature.PLACED),
                    "plains 最后一步的最后一个应是 terrain_fit");
            int freeze = indexOf(top, ResourceLocation.fromNamespaceAndPath("minecraft", "freeze_top_layer"));
            check(freeze >= 0 && freeze < top.size() - 1, "应排在 freeze_top_layer 后面");

            // 测试服主世界是普通地形，应能过；不开装饰的超平坦要报 NOT_IN_BIOMES
            TerrainFitSelfCheck.Result r = TerrainFitSelfCheck.check(server);
            if (server.overworld().getChunkSource().getGenerator() instanceof FlatLevelSource) {
                check(!r.available() && r.reasonCode() == TerrainFitSelfCheck.NOT_IN_BIOMES,
                        "超平坦不开装饰时自检应报 NOT_IN_BIOMES：" + r);
            } else {
                check(r.available() && r.reasonCode() == TerrainFitSelfCheck.OK, "普通地形自检应通过：" + r);
            }
            // 超平坦那一支另用一个不开装饰的生成器直接核
            FlatLevelGeneratorSettings fs = FlatLevelGeneratorSettings.getDefault(
                    server.registryAccess().lookupOrThrow(Registries.BIOME),
                    server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET),
                    server.registryAccess().lookupOrThrow(Registries.PLACED_FEATURE));
            ChunkGenerator flatGen = new FlatLevelSource(fs);
            check(flatGen.getBiomeSource().possibleBiomes().stream().allMatch(b -> flatGen.getBiomeGenerationSettings(b)
                            .features().stream().flatMap(HolderSet::stream).noneMatch(h -> h.is(TerrainFitFeature.PLACED))),
                    "不开装饰的超平坦不该跑到 terrain_fit");
        });
    }

    private static int indexOf(List<Holder<PlacedFeature>> list, ResourceLocation id) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).is(id)) {
                return i;
            }
        }
        return -1;
    }

    // ---- 14 配置

    @GameTest(template = EMPTY)
    public static void configReloadAndClamp(GameTestHelper helper) {
        run(helper, () -> {
            check(TerrainFitConfig.SKIRT_WIDTH != null, "TerrainFitConfig 还没挂进 SwConfig");
            MinecraftServer server = helper.getLevel().getServer();
            int old = TerrainFitConfig.SKIRT_WIDTH.get();
            try {
                TerrainFitConfig.SKIRT_WIDTH.set(4);
                FitRules.rebuild(server);
                FitRules cur = FitRules.current();
                check(cur != null && cur.params().skirtWidth() == 4, "重建后应用新值 4");
            } finally {
                TerrainFitConfig.SKIRT_WIDTH.set(old);
                FitRules.rebuild(server);
            }
            ModConfigSpec.ValueSpec spec = SwConfig.SPEC.getSpec().get(TerrainFitConfig.SKIRT_WIDTH.getPath());
            check(Integer.valueOf(16).equals(spec.correct(99)), "超出范围应夹到 16：" + spec.correct(99));
            check(new FitParams(99, 1, -5, true, 99, 0).equals(new FitParams(16, 4, 0, true, 16, 1)),
                    "FitParams 自己也夹住范围");
        });
    }

    // ---- 15 噪声

    @GameTest(template = EMPTY)
    public static void noiseIsStableAndContinuous(GameTestHelper helper) {
        run(helper, () -> {
            check(FitNoise.noise(SEED, -37, 91, 9, 1) == FitNoise.noise(SEED, -37, 91, 9, 1), "同种子同坐标应相同");
            for (int x = -60; x < 60; x++) {
                for (int z = -20; z < 20; z += 7) {
                    double a = FitNoise.noise(SEED, x, z, 9, 1), b = FitNoise.noise(SEED, x + 1, z, 9, 1);
                    check(Math.abs(a - b) < 0.5, "相邻两格差值过大：" + x + "," + z);
                    check(a >= -1 && a <= 1, "值域应在 [-1, 1]：" + a);
                }
            }
        });
    }

    // ---- 17 上限

    @GameTest(template = EMPTY)
    public static void fillNeverClimbsIntoBox(GameTestHelper helper) {
        run(helper, () -> {
            BlockState planks = Blocks.OAK_PLANKS.defaultBlockState();
            Mem porch = grassland().fill(73, 73, planks);
            ColumnTarget foot = new ColumnTarget(69, true, false, 5, 1, 69, 69);
            check(ColumnFiller.fill(porch, foot, 10) > 0, "占地列应补到 69");
            check(porch.get(69).is(Blocks.GRASS_BLOCK) && porch.get(70).isAir() && porch.get(72).isAir(),
                    "门廊底下不应往上补：" + porch.dump(68, 74));

            Mem eave = grassland().fill(69, 69, planks);
            ColumnTarget sk = new ColumnTarget(66, true, true, 40, 1, 68, Integer.MAX_VALUE);
            ColumnFiller.fill(eave, sk, 10);
            check(eave.get(68).is(Blocks.GRASS_BLOCK) && eave.get(69).is(Blocks.OAK_PLANKS), "应补到薄壳底 68");

            Mem high = grassland().fill(70, 70, planks);
            ColumnFiller.fill(high, sk, 10);
            check(high.get(66).is(Blocks.GRASS_BLOCK) && high.get(67).isAir(), "薄壳底高于 ceil+1 时不往上找");

            BoundingBox a = new BoundingBox(0, 70, 0, 9, 80, 9);
            List<Fit> fits = List.of(trusted(a, 72, 5));
            ColumnTarget in = ColumnPlan.plan(3, 3, fits, List.of(a), P, SEED, -64);
            ColumnTarget out = ColumnPlan.plan(11, 3, fits, List.of(a), P, SEED, -64);
            check(in != null && in.ceil() == 69, "占地列 ceil 应是 minY-1：" + in);
            check(out != null && out.ceil() == 72, "裙边列 ceil 应是 groundTop：" + out);
        });
    }

    // ---- 18 不可信 piece 的裙边只在区块矩形里

    @GameTest(template = EMPTY)
    public static void untrustedSkirtStaysInChunkRect(GameTestHelper helper) {
        run(helper, () -> {
            BoundingBox box = new BoundingBox(4, 70, 4, 11, 76, 11);
            Fit closed = Fit.of(box, 69, 0, P, false, false);
            Fit open = Fit.of(box, 69, 0, P, false, true);
            check(closed.rect() != null && closed.rect().maxX() == 15, "区块矩形应是 0..15");
            for (int z = 4; z <= 11; z++) {
                for (int x = 12; x <= 15; x++) {
                    ColumnTarget a = ColumnPlan.plan(x, z, List.of(closed), List.of(), P, SEED, -64);
                    ColumnTarget b = ColumnPlan.plan(x, z, List.of(open), List.of(), P, SEED, -64);
                    check(a != null && b != null && a.top() == b.top(), "矩形里的坡和可信的一样：" + a + " / " + b);
                }
                for (int x = 16; x <= 19; x++) {
                    check(ColumnPlan.plan(x, z, List.of(closed), List.of(), P, SEED, -64) == null, "矩形外不应有目标");
                }
            }

            MinecraftServer server = helper.getLevel().getServer();
            Structure pyramid = structure(server, BuiltinStructures.DESERT_PYRAMID);
            assertSeam(start(pyramid, new Fake(new BoundingBox(10, 70, 4, 20, 76, 11))), rules(server));
        });
    }

    // ---- 19 水

    @GameTest(template = EMPTY)
    public static void waterCountsByFluid(GameTestHelper helper) {
        run(helper, () -> {
            Mem kelp = new Mem().fill(0, 50, Blocks.SAND.defaultBlockState())
                    .fill(51, 60, Blocks.KELP_PLANT.defaultBlockState()).fill(61, 61, Blocks.KELP.defaultBlockState());
            check(ColumnFiller.fill(kelp, skirt(61, 20), 10) < 0, "穿过 11 格海带也应放弃");

            Mem sea = new Mem().fill(0, 52, Blocks.SAND.defaultBlockState())
                    .fill(53, 60, Blocks.WATER.defaultBlockState()).fill(56, 56, Blocks.SEAGRASS.defaultBlockState());
            check(ColumnFiller.fill(sea, skirt(55, 20), 10) > 0, "浅水里应能补");
            check(sea.get(56).is(Blocks.WATER), "新顶上方的海草应换成水：" + sea.dump(52, 58));
        });
    }

    // ---- 20 别的模组部件的找平声明

    @GameTest(template = EMPTY)
    public static void beardifierModifierPieces(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            FitRules rules = rules(server);
            Structure village = structure(server, BuiltinStructures.VILLAGE_PLAINS);
            BoundingBox box = new BoundingBox(2, 70, 2, 10, 78, 10);

            List<FitReason> why = new ArrayList<>();
            TerrainFitFeature.Collected bury = TerrainFitFeature.collect(
                    List.of(start(village, new Beard(box, TerrainAdjustment.BURY, 1))), rules, new ChunkPos(0, 0), SEA,
                    FLAT, (st, p, r) -> why.add(r), null);
            check(bury.fits().isEmpty() && bury.caps().contains(box), "BURY 不补、照样进封顶表");
            check(why.equals(List.of(FitReason.PIECE_BURY)), "原因应是 PIECE_BURY：" + why);

            TerrainFitFeature.Collected delta = TerrainFitFeature.collect(
                    List.of(start(village, new Beard(box, TerrainAdjustment.BEARD_THIN, 3))), rules,
                    new ChunkPos(0, 0), SEA, FLAT, null, null);
            check(delta.fits().size() == 1 && delta.fits().get(0).groundTop() == 72, "偏移 3 时 groundTop = minY+2");
            check(delta.fits().get(0).rect() == null, "非 NONE 应可信");

            TerrainFitFeature.Collected none = TerrainFitFeature.collect(
                    List.of(start(village, new Beard(box, TerrainAdjustment.NONE, 1))), rules, new ChunkPos(0, 0), SEA,
                    FLAT, null, null);
            check(none.fits().size() == 1 && none.fits().get(0).rect() != null, "NONE 应按不可信");
        });
    }

    // ---- 工具

    static Fit trusted(BoundingBox box, int groundTop, int hover) {
        return Fit.of(box, groundTop, hover, P, false, true);
    }

    private static ColumnTarget skirt(int top, int floor) {
        return new ColumnTarget(top, false, true, floor, 1, top + 2, Integer.MAX_VALUE);
    }

    @Nullable
    private static ColumnTarget plan(StructureStart st, FitRules rules, ChunkPos cp, int x, int z) {
        TerrainFitFeature.Collected c = TerrainFitFeature.collect(List.of(st), rules, cp, SEA, FLAT, null, null);
        return ColumnPlan.plan(x, z, c.fits(), c.caps(), P, SEED, -64);
    }

    static Mem grassland() {
        return new Mem().fill(0, 60, Blocks.STONE.defaultBlockState()).fill(61, 63, Blocks.DIRT.defaultBlockState())
                .fill(64, 64, Blocks.GRASS_BLOCK.defaultBlockState());
    }

    static FitRules rules(MinecraftServer server) {
        return FitRules.build(server.registryAccess(), FitRules.Settings.defaults(), w -> {
        });
    }

    private static FitRules rules(MinecraftServer server, List<String> include, List<String> exclude) {
        return FitRules.build(server.registryAccess(), settings(include, exclude), w -> {
        });
    }

    private static FitRules.Settings settings(List<String> include, List<String> exclude) {
        FitRules.Settings d = FitRules.Settings.defaults();
        return new FitRules.Settings(true, d.dimensionBlacklist(), include, exclude, d.params(), false);
    }

    static Structure structure(MinecraftServer server, ResourceKey<Structure> key) {
        return server.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(key);
    }

    static StructureStart start(Structure s, StructurePiece... pieces) {
        return new StructureStart(s, new ChunkPos(0, 0), 0, new PiecesContainer(Arrays.asList(pieces)));
    }

    private static PieceData pieceData(BlockPos origin, Vec3i size, StructureEntry.TerrainRules terrain,
                                       StructureEntry.BlockRules blocks) {
        return new PieceData(SwIds.PIECE_VERSION, "t", "h", size, origin, Rotation.NONE, Mirror.NONE, 0L, 1, terrain,
                blocks, StructureEntry.EntityRules.DEFAULT, StructureEntry.LootRules.DEFAULT);
    }

    static class Fake extends StructurePiece {
        Fake(BoundingBox box) {
            super(StructurePieceType.JIGSAW, 0, box);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                                BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        }
    }

    static final class Beard extends Fake implements BeardHint {
        private final TerrainAdjustment adj;
        private final int delta;

        Beard(BoundingBox box, TerrainAdjustment adj, int delta) {
            super(box);
            this.adj = adj;
            this.delta = delta;
        }

        @Override
        public BoundingBox getBeardifierBox() {
            return boundingBox;
        }

        @Override
        public TerrainAdjustment getTerrainAdjustment() {
            return adj;
        }

        @Override
        public int getGroundLevelDelta() {
            return delta;
        }
    }

    static final class Mem implements ColumnAccess {
        private static final int MIN = 0, MAX = 128;
        private final BlockState[] cells = new BlockState[MAX - MIN];
        boolean snowy;
        // 邻格有流体的高度段，含两端；没有时 lo > hi
        int wetLo = 1, wetHi = 0;

        Mem() {
            Arrays.fill(cells, Blocks.AIR.defaultBlockState());
        }

        Mem fill(int y0, int y1, BlockState s) {
            for (int y = y0; y <= y1; y++) {
                cells[y - MIN] = s;
            }
            return this;
        }

        int top() {
            for (int y = MAX - 1; y >= MIN; y--) {
                if (!cells[y - MIN].isAir()) {
                    return y;
                }
            }
            return MIN - 1;
        }

        String dump(int y0, int y1) {
            StringBuilder b = new StringBuilder();
            for (int y = y0; y <= y1; y++) {
                b.append(y).append('=').append(get(y).getBlock().getDescriptionId()).append(' ');
            }
            return b.toString();
        }

        @Override
        public BlockState get(int y) {
            return y < MIN || y >= MAX ? Blocks.AIR.defaultBlockState() : cells[y - MIN];
        }

        @Override
        public void set(int y, BlockState state) {
            if (y >= MIN && y < MAX) {
                cells[y - MIN] = state;
            }
        }

        @Override
        public boolean fullBlock(int y, BlockState state) {
            return state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        }

        @Override
        public boolean shouldSnow(int y) {
            return snowy;
        }

        @Override
        public int minBuildHeight() {
            return MIN;
        }

        @Override
        public boolean fluidBeside(int y) {
            return y >= wetLo && y <= wetHi;
        }
    }
}
