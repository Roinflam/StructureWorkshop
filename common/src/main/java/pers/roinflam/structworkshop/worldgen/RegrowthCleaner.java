package pers.roinflam.structworkshop.worldgen;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.template.SwTemplate;

// 逐格对照模板这一格「该是什么」，只动世界里现在是树木类的格子：该是空的（模板是空气且空气规则不是 keep、完整度拿掉的格、头顶清理范围）清成空气（树叶含水的留下水），该是某个方块而现在是别的树木类方块就恢复成放置时会放的方块。
// 地面以下、结构外面、不是树木类的方块都不碰，所以和完整度、老化、废墟（故意缺块）不冲突；要等区块的 8 个邻居都跑完 FEATURES 之后才清
public final class RegrowthCleaner {
    // 做邻居形状更新（贴着被清掉的原木的可可、藤蔓随之掉落，树叶重算距离），但不掉落物品
    public static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS;

    public static final List<TagKey<Block>> TREE_TAGS = List.of(BlockTags.LOGS, BlockTags.LEAVES, BlockTags.BEEHIVES,
            BlockTags.WART_BLOCKS);
    public static final List<Block> TREE_BLOCKS = List.of(Blocks.VINE, Blocks.COCOA, Blocks.MANGROVE_PROPAGULE,
            Blocks.MANGROVE_ROOTS, Blocks.MOSS_CARPET, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK,
            Blocks.MUSHROOM_STEM, Blocks.SHROOMLIGHT, Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT);

    private RegrowthCleaner() {
    }

    public enum Cell {
        KEEP,
        EMPTY,
        BLOCK
    }

    public enum Fix {
        NONE, CLEAR, RESTORE
    }

    public record Stats(int cleared, int restored) {
        public static final Stats NONE = new Stats(0, 0);

        public Stats plus(Stats o) {
            return new Stats(cleared + o.cleared, restored + o.restored);
        }
    }

    public static boolean isTreeGrowth(BlockState s) {
        if (s.isAir()) {
            return false;
        }
        for (TagKey<Block> tag : TREE_TAGS) {
            if (s.is(tag)) {
                return true;
            }
        }
        for (Block b : TREE_BLOCKS) {
            if (s.is(b)) {
                return true;
            }
        }
        return false;
    }

    // BLOCK 时 expected 是放置时会放的方块；current 不是树木类一律不动，BLOCK 格同一种方块算已经对了（树叶另看是不是被换成了会凋零的自然树叶）
    public static Fix judge(Cell cell, @Nullable BlockState expected, BlockState current) {
        if (!isTreeGrowth(current)) {
            return Fix.NONE;
        }
        return switch (cell) {
            case KEEP -> Fix.NONE;
            case EMPTY -> Fix.CLEAR;
            case BLOCK -> expected == null || sameBlock(expected, current) ? Fix.NONE : Fix.RESTORE;
        };
    }

    private static boolean sameBlock(BlockState expected, BlockState current) {
        if (!current.is(expected.getBlock())) {
            return false;
        }
        // 邻区块的树叶能盖掉模板里的树叶（树叶在 replaceable_by_trees 里），自然树叶没有原木连着会凋零
        if (expected.hasProperty(LeavesBlock.PERSISTENT) && current.hasProperty(LeavesBlock.PERSISTENT)) {
            return expected.getValue(LeavesBlock.PERSISTENT) == current.getValue(LeavesBlock.PERSISTENT);
        }
        return true;
    }

    // 模板盒以内按模板；头顶清理范围（有结构方块的列、结构顶以上 height 格）算 EMPTY。
    // expectedOut[0] 在 BLOCK 时填放置时会放的方块（未处理含水），beOut[0] 填模板方块实体（可能为 null）
    static Cell cellAt(SwTemplate t, PieceData d, PaletteRules pr, int wx, int wy, int wz, int[] loc,
                       BlockState[] expectedOut, CompoundTag[] beOut, int[] linOut) {
        BlockPos origin = d.origin();
        Rotation rot = d.rotation();
        Mirror mir = d.mirror();
        Transforms.inverse(wx - origin.getX(), wz - origin.getZ(), t.sizeX(), t.sizeZ(), rot, mir, loc);
        if (loc[0] < 0 || loc[0] >= t.sizeX() || loc[1] < 0 || loc[1] >= t.sizeZ()) {
            return Cell.KEEP;
        }
        int cm = t.colMax(loc[0], loc[1]);
        StructureEntry.Clear clear = d.terrain().clear();
        if (cm >= 0 && clear.mode() != ClearMode.NONE && clear.height() > 0) {
            int top = origin.getY() + cm;
            if (wy > top && wy <= top + clear.height()) {
                return Cell.EMPTY;
            }
        }
        int ly = wy - origin.getY();
        if (ly < 0 || ly >= t.sizeY()) {
            return Cell.KEEP;
        }
        int lin = t.linear(loc[0], ly, loc[1]);
        int idx = t.indexAt(lin);
        if (pr.skip(idx)) {
            return Cell.KEEP;
        }
        if (pr.air(idx)) {
            return d.blocks().air() == PlaceAir.KEEP ? Cell.KEEP : Cell.EMPTY;
        }
        CompoundTag be = t.blockEntityAt(lin);
        BlockState st = pr.resolve(lin, idx, be != null);
        if (st == null) {
            // 完整度拿掉的格：不补回模板方块（那是故意缺的），只把长进来的树清掉
            return Cell.EMPTY;
        }
        expectedOut[0] = st;
        beOut[0] = be;
        linOut[0] = lin;
        return Cell.BLOCK;
    }

    public static Stats clean(SwTemplate t, PieceData d, WorldGenLevel level, BoundingBox area, int flags) {
        BoundingBox box = d.box();
        StructureEntry.Clear clear = d.terrain().clear();
        int clearH = clear.mode() != ClearMode.NONE ? Math.max(0, clear.height()) : 0;
        int topY = Math.min(box.maxY() + clearH, Math.min(area.maxY(), level.getMaxBuildHeight() - 1));
        int minX = Math.max(box.minX(), area.minX());
        int maxX = Math.min(box.maxX(), area.maxX());
        int minZ = Math.max(box.minZ(), area.minZ());
        int maxZ = Math.min(box.maxZ(), area.maxZ());
        int minY = Math.max(box.minY(), Math.max(area.minY(), level.getMinBuildHeight()));
        if (minX > maxX || minZ > maxZ || minY > topY) {
            return Stats.NONE;
        }
        PaletteRules pr = null;
        Map<BlockPos, StructureEntry.LootOverride> overrides = null;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] loc = new int[2];
        BlockState[] expected = new BlockState[1];
        CompoundTag[] beTag = new CompoundTag[1];
        int[] lin = new int[1];
        int cleared = 0;
        int restored = 0;
        for (int wz = minZ; wz <= maxZ; wz++) {
            for (int wx = minX; wx <= maxX; wx++) {
                for (int wy = minY; wy <= topY; wy++) {
                    BlockState cur = level.getBlockState(pos.set(wx, wy, wz));
                    // 绝大多数格子不是树，先用世界格筛掉，不算模板
                    if (!isTreeGrowth(cur)) {
                        continue;
                    }
                    if (pr == null) {
                        pr = new PaletteRules(t, d);
                    }
                    expected[0] = null;
                    beTag[0] = null;
                    Cell cell = cellAt(t, d, pr, wx, wy, wz, loc, expected, beTag, lin);
                    Fix fix = judge(cell, expected[0], cur);
                    if (fix == Fix.CLEAR) {
                        BlockPos at = pos.immutable();
                        if (cur.hasBlockEntity()) {
                            Placer.emptyContainer(level.getBlockEntity(at));
                        }
                        // 含水的树叶（红树林）清掉后留下水，不在水面上开个洞
                        level.setBlock(at, cur.getFluidState().createLegacyBlock(), flags);
                        cleared++;
                    } else if (fix == Fix.RESTORE) {
                        if (overrides == null) {
                            overrides = d.loot().byPos();
                        }
                        restore(level, pos.immutable(), cur, pr.waterlogged(expected[0], cur), beTag[0], d, overrides,
                                new BlockPos(loc[0], wy - d.origin().getY(), loc[1]), lin[0], flags);
                        restored++;
                    }
                }
            }
        }
        return new Stats(cleared, restored);
    }

    // 方块实体先放屏障请走旧的，再 load 模板里的数据
    static void restore(WorldGenLevel level, BlockPos at, BlockState cur, BlockState st,
                                @Nullable CompoundTag beTag, PieceData d, Map<BlockPos, StructureEntry.LootOverride> overrides,
                                BlockPos local, int lin, int flags) {
        if (cur.hasBlockEntity()) {
            Placer.emptyContainer(level.getBlockEntity(at));
        }
        if (beTag != null) {
            level.setBlock(at, Blocks.BARRIER.defaultBlockState(), 20);
        }
        if (!level.setBlock(at, st, flags) || beTag == null) {
            return;
        }
        BlockEntity be = level.getBlockEntity(at);
        if (be != null) {
            Placer.loadBlockEntity(be, beTag.copy(), d, overrides, local, Mix.mix(d.seed(), lin, Mix.C_LOOT),
                    level.registryAccess());
            be.setChanged();
        }
    }
}
