package pers.roinflam.structworkshop.platform.neoforge;

import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.PumpkinBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

final class NeoForgeBlockTraits {
    private NeoForgeBlockTraits() {
    }

    static boolean isOre(BlockState state) {
        return state.is(Tags.Blocks.ORES);
    }

    // NeoForge 删了 IPlantable。这里照 Forge 1.20.1 实现了它的那几类方块认（StemGrownBlock 在 1.21.1 拆成了南瓜和西瓜），
    // 不用标签：别的模组的植物多半继承 BushBlock，却不一定进任何标签
    static boolean isPlantable(BlockState state) {
        Block b = state.getBlock();
        return b instanceof BushBlock || b instanceof CactusBlock || b instanceof SugarCaneBlock
                || b instanceof BambooStalkBlock || b instanceof PumpkinBlock || state.is(Blocks.MELON);
    }
}
