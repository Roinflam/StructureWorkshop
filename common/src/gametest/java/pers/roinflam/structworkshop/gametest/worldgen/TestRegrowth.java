package pers.roinflam.structworkshop.gametest.worldgen;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.worldgen.Placer;
import pers.roinflam.structworkshop.worldgen.RegrowthCleaner;
import pers.roinflam.structworkshop.worldgen.RegrowthCleaner.Cell;
import pers.roinflam.structworkshop.worldgen.RegrowthCleaner.Fix;

/**
 * 事后清树（设计 5.6「邻区块长进来的树」）：模板格 vs 世界格的判定，以及在真实方块上清一遍的结果。
 * 时机（8 个邻居都跑完 FEATURES）依赖真实的区块生成流程，在开发客户端里实测。
 */
public final class TestRegrowth {
    private static final String XL = "empty_xl";
    private static final int LIVE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private TestRegrowth() {
    }

    private static void check(boolean ok, String msg) {
        TestWorldgen.check(ok, msg);
    }

    @GameTest(template = XL)
    public static void regrowthJudge(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            BlockState log = Blocks.JUNGLE_LOG.defaultBlockState();
            BlockState stone = Blocks.STONE_BRICKS.defaultBlockState();
            check(RegrowthCleaner.isTreeGrowth(log), "原木算树");
            check(RegrowthCleaner.isTreeGrowth(Blocks.DARK_OAK_LEAVES.defaultBlockState()), "树叶算树");
            check(RegrowthCleaner.isTreeGrowth(Blocks.VINE.defaultBlockState()), "藤蔓算树");
            check(RegrowthCleaner.isTreeGrowth(Blocks.COCOA.defaultBlockState()), "可可算树");
            check(RegrowthCleaner.isTreeGrowth(Blocks.BEE_NEST.defaultBlockState()), "蜂巢算树");
            check(RegrowthCleaner.isTreeGrowth(Blocks.MOSS_CARPET.defaultBlockState()), "苔藓地毯算树");
            check(RegrowthCleaner.isTreeGrowth(Blocks.RED_MUSHROOM_BLOCK.defaultBlockState()), "蘑菇方块算树");
            check(!RegrowthCleaner.isTreeGrowth(stone), "石砖不算树");
            check(!RegrowthCleaner.isTreeGrowth(Blocks.SHORT_GRASS.defaultBlockState()), "草不算树（只清树）");
            check(!RegrowthCleaner.isTreeGrowth(Blocks.WATER.defaultBlockState()), "水不算树");
            check(!RegrowthCleaner.isTreeGrowth(Blocks.AIR.defaultBlockState()), "空气不算树");

            check(RegrowthCleaner.judge(Cell.EMPTY, null, log) == Fix.CLEAR, "该空的格长了原木要清");
            check(RegrowthCleaner.judge(Cell.EMPTY, null, stone) == Fix.NONE, "该空的格是石砖不动（不是树）");
            check(RegrowthCleaner.judge(Cell.KEEP, null, log) == Fix.NONE, "空位 / 模板外的树不动");
            check(RegrowthCleaner.judge(Cell.BLOCK, stone, log) == Fix.RESTORE, "该是石砖的格变成原木要恢复");
            check(RegrowthCleaner.judge(Cell.BLOCK, stone, Blocks.DIRT.defaultBlockState()) == Fix.NONE,
                    "该是石砖的格变成泥土不动（不是树）");
            check(RegrowthCleaner.judge(Cell.BLOCK, log, log.setValue(
                    net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X)) == Fix.NONE,
                    "模板本来就是这种原木：不动");
            BlockState kept = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
            BlockState wild = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, false);
            check(RegrowthCleaner.judge(Cell.BLOCK, kept, wild) == Fix.RESTORE, "模板树叶被盖成会凋零的自然树叶要恢复");
            check(RegrowthCleaner.judge(Cell.BLOCK, kept, kept.setValue(LeavesBlock.DISTANCE, 3)) == Fix.NONE,
                    "模板树叶只是距离变了：不动");
        });
    }

    /** 5×3×5：地板石砖、(2,1,2) 模板树叶、(3,1,1) 苔石（完整度 0 只拿掉它）、(4,1..2,4) 空位，其余存下来的空气。 */
    private static SwTemplate arena() {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(5, 3, 5));
        for (int z = 0; z < 5; z++) {
            for (int x = 0; x < 5; x++) {
                b.set(x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
                for (int y = 1; y < 3; y++) {
                    b.set(x, y, z, Blocks.AIR.defaultBlockState());
                }
            }
        }
        b.set(2, 1, 2, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        b.set(3, 1, 1, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
        b.set(4, 1, 4, Blocks.STRUCTURE_VOID.defaultBlockState());
        b.set(4, 2, 4, Blocks.STRUCTURE_VOID.defaultBlockState());
        return b.build().withHash("regrow00");
    }

    private static PieceData piece(SwTemplate t, BlockPos origin, ClearMode clear) {
        StructureEntry.TerrainRules terrain = new StructureEntry.TerrainRules(TerrainAdjustment.NONE,
                WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.NONE,
                ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 1), new StructureEntry.Clear(clear, 3),
                TerrainFit.ON);
        StructureEntry.BlockRules blocks = new StructureEntry.BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 0f,
                List.of("minecraft:mossy_cobblestone"), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());
        return TestPlacement.piece(t, origin, Rotation.CLOCKWISE_90, Mirror.NONE, 5L, terrain, blocks,
                StructureEntry.LootRules.DEFAULT);
    }

    /** 模板局部坐标 → 世界坐标（和放置同一套变换）。 */
    private static BlockPos at(SwTemplate t, PieceData d, int x, int y, int z) {
        int[] out = new int[2];
        pers.roinflam.structworkshop.worldgen.Transforms.forward(x, z, t.sizeX(), t.sizeZ(), d.rotation(),
                d.mirror(), out);
        return d.origin().offset(out[0], y, out[1]);
    }

    @GameTest(template = XL)
    public static void regrowthCleanup(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = arena();
            PieceData d = piece(t, helper.absolutePos(new BlockPos(4, 2, 4)), ClearMode.NONE);
            Placer.place(t, d, level, d.box(), Placer.FLAGS_LIVE, null);
            check(level.getBlockState(at(t, d, 3, 1, 1)).isAir(), "完整度 0 应该拿掉苔石");

            BlockPos airCell = at(t, d, 1, 1, 1);
            BlockPos voidCell = at(t, d, 4, 1, 4);
            BlockPos leafCell = at(t, d, 2, 1, 2);
            BlockPos missingCell = at(t, d, 3, 1, 1);
            BlockPos floorCell = at(t, d, 0, 0, 0);
            BlockPos dirtCell = at(t, d, 4, 0, 0);
            BlockPos above = at(t, d, 1, 3, 1);
            BlockPos outside = d.box().getCenter().relative(Direction.EAST, 3);
            BlockState log = Blocks.JUNGLE_LOG.defaultBlockState();
            level.setBlock(airCell, log, LIVE);
            level.setBlock(voidCell, Blocks.OAK_LOG.defaultBlockState(), LIVE);
            level.setBlock(leafCell, Blocks.OAK_LEAVES.defaultBlockState(), LIVE);
            level.setBlock(missingCell, Blocks.DARK_OAK_LOG.defaultBlockState(), LIVE);
            level.setBlock(floorCell, Blocks.MUSHROOM_STEM.defaultBlockState(), LIVE);
            level.setBlock(dirtCell, Blocks.DIRT.defaultBlockState(), LIVE);
            level.setBlock(above, Blocks.OAK_LEAVES.defaultBlockState(), LIVE);
            level.setBlock(outside, log, LIVE);

            BoundingBox area = d.box().inflatedBy(8);
            RegrowthCleaner.Stats s = RegrowthCleaner.clean(t, d, level, area, RegrowthCleaner.FLAGS);
            check(level.getBlockState(airCell).isAir(), "模板空气格里的原木应清掉");
            check(level.getBlockState(missingCell).isAir(), "完整度拿掉的格：树清掉，不补回苔石");
            check(level.getBlockState(voidCell).is(Blocks.OAK_LOG), "空位里的东西不动");
            BlockState leaf = level.getBlockState(leafCell);
            check(leaf.is(Blocks.OAK_LEAVES) && leaf.getValue(LeavesBlock.PERSISTENT), "模板树叶应恢复成不凋零的");
            check(level.getBlockState(floorCell).is(Blocks.STONE_BRICKS), "地板被蘑菇柄占了应恢复石砖");
            check(level.getBlockState(dirtCell).is(Blocks.DIRT), "不是树木类的方块不动");
            check(level.getBlockState(above).is(Blocks.OAK_LEAVES), "不清头顶时模板盒以上的树叶不动");
            check(level.getBlockState(outside).is(Blocks.JUNGLE_LOG), "结构外面的原木不动");
            check(s.cleared() == 2 && s.restored() == 2, "应清 2 格、恢复 2 格：" + s);

            // 再清一遍什么都不做
            RegrowthCleaner.Stats again = RegrowthCleaner.clean(t, d, level, area, RegrowthCleaner.FLAGS);
            check(again.cleared() == 0 && again.restored() == 0, "第二遍不该再动：" + again);
        });
    }

    @GameTest(template = XL)
    public static void regrowthClearAbove(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = arena();
            PieceData d = piece(t, helper.absolutePos(new BlockPos(20, 2, 20)), ClearMode.VEGETATION);
            Placer.place(t, d, level, d.box(), Placer.FLAGS_LIVE, null);
            // 列顶 y=2，清理 3 格：y=3..5 是头顶清理范围
            BlockPos inZone = at(t, d, 1, 5, 1);
            BlockPos overZone = at(t, d, 1, 6, 1);
            BlockPos voidCol = at(t, d, 4, 1, 4);
            BlockPos cocoa = at(t, d, 2, 4, 2);
            level.setBlock(inZone, Blocks.BIRCH_LEAVES.defaultBlockState(), LIVE);
            level.setBlock(overZone, Blocks.BIRCH_LEAVES.defaultBlockState(), LIVE);
            // 空位那一列的列顶是地板（y=0），y=1..3 落在头顶清理范围里，放置时也会清
            level.setBlock(voidCol, Blocks.OAK_LOG.defaultBlockState(), LIVE);
            level.setBlock(cocoa, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, Direction.NORTH),
                    LIVE);
            RegrowthCleaner.Stats s = RegrowthCleaner.clean(t, d, level, d.box().inflatedBy(16),
                    RegrowthCleaner.FLAGS);
            check(level.getBlockState(inZone).isAir(), "头顶清理范围里的树叶应清掉");
            check(level.getBlockState(overZone).is(Blocks.BIRCH_LEAVES), "超出清理高度的不动");
            check(level.getBlockState(voidCol).isAir(), "空位列的头顶清理范围也清");
            check(level.getBlockState(cocoa).isAir(), "可可也清");
            check(s.cleared() == 3, "应清 3 格：" + s);
            level.setBlock(overZone, Blocks.AIR.defaultBlockState(), LIVE);
        });
    }

    /** 事后清树恢复容器时照单设处理（设计 15.3）：一个单设 empty、一个单设 table，整体 keep。 */
    @GameTest(template = XL)
    public static void regrowthRestoresContainerOverrides(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 1, 1));
            b.set(0, 0, 0, Blocks.CHEST.defaultBlockState());
            b.blockEntity(0, 0, 0, TestPlacement.chestNbt());
            b.set(1, 0, 0, Blocks.STONE_BRICKS.defaultBlockState());
            b.set(2, 0, 0, Blocks.CHEST.defaultBlockState());
            b.blockEntity(2, 0, 0, TestPlacement.chestNbt());
            SwTemplate t = b.build().withHash("regrowc0");
            StructureEntry.LootRules loot = new StructureEntry.LootRules(LootMode.KEEP, TestPlacement.T1, List.of(
                    TestPlacement.ov(0, 0, 0, LootMode.EMPTY, null),
                    TestPlacement.ov(2, 0, 0, LootMode.TABLE, TestPlacement.T2)));
            StructureEntry.TerrainRules terrain = new StructureEntry.TerrainRules(TerrainAdjustment.NONE,
                    WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.NONE,
                    ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 1), new StructureEntry.Clear(ClearMode.NONE, 0),
                    TerrainFit.ON);
            StructureEntry.BlockRules blocks = new StructureEntry.BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 1f,
                    List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());
            PieceData d = TestPlacement.piece(t, helper.absolutePos(new BlockPos(30, 2, 30)), Rotation.NONE,
                    Mirror.NONE, 9L, terrain, blocks, loot);
            Placer.place(t, d, level, d.box(), Placer.FLAGS_LIVE, null);
            BlockPos c0 = at(t, d, 0, 0, 0);
            BlockPos c2 = at(t, d, 2, 0, 0);
            // 树长进了两个箱子的格子：先清掉箱子里的东西，免得换方块时掉一地
            for (BlockPos p : List.of(c0, c2)) {
                net.minecraft.world.Clearable.tryClear(level.getBlockEntity(p));
                level.setBlock(p, Blocks.OAK_LOG.defaultBlockState(), LIVE);
            }
            RegrowthCleaner.Stats s = RegrowthCleaner.clean(t, d, level, d.box().inflatedBy(4), RegrowthCleaner.FLAGS);
            check(s.restored() == 2, "应恢复 2 格：" + s);
            String g0 = TestPlacement.contentAt(level, c0);
            String g2 = TestPlacement.contentAt(level, c2);
            check(g0.equals("empty"), "单设清空的箱子恢复后应是空的，实际 " + g0);
            check(g2.equals("table:" + TestPlacement.T2), "单设战利品表的箱子恢复后应带那张表，实际 " + g2);
        });
    }
}
