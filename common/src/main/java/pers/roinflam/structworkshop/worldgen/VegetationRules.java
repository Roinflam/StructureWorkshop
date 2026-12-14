package pers.roinflam.structworkshop.worldgen;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// 两边口径一样，所以森林里试放的基准高度是地面而不是树冠，和自然生成基本一致
public final class VegetationRules {
    private VegetationRules() {
    }

    // 流体不算（替换类标签里带着水、熔岩）
    public static boolean isVegetation(BlockState s) {
        if (s.isAir()) {
            return false;
        }
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.REPLACEABLE_BY_TREES)
                || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.BEEHIVES)) {
            return true;
        }
        if (s.is(BlockTags.REPLACEABLE) && s.getFluidState().isEmpty()) {
            return true;
        }
        return isPlantBlock(s);
    }

    // 人造建筑也算地面（结果卡片里注明）
    public static boolean isGround(BlockState s) {
        if (!s.blocksMotion()) {
            return false;
        }
        if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.REPLACEABLE)
                || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS)) {
            return false;
        }
        return !isPlantBlock(s);
    }

    private static boolean isPlantBlock(BlockState s) {
        return s.is(Blocks.BAMBOO) || s.is(Blocks.BAMBOO_SAPLING) || s.is(Blocks.COCOA) || s.is(Blocks.CACTUS)
                || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.SNOW) || s.is(Blocks.BROWN_MUSHROOM_BLOCK)
                || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM) || s.is(BlockTags.BEEHIVES);
    }
}
