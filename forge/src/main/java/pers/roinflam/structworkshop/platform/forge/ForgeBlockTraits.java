package pers.roinflam.structworkshop.platform.forge;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.Tags;

final class ForgeBlockTraits {
    private ForgeBlockTraits() {
    }

    static boolean isOre(BlockState state) {
        return state.is(Tags.Blocks.ORES);
    }

    static boolean isPlantable(BlockState state) {
        return state.getBlock() instanceof IPlantable;
    }
}
