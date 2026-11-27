package pers.roinflam.structworkshop.terrainfit;

import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;

final class RegionColumn implements ColumnAccess {
    // 出对比图时记下被改掉的原方块；平时是 null
    @Nullable
    static volatile BiConsumer<BlockPos, BlockState> trace;

    private final WorldGenRegion level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private int x, z;

    RegionColumn(WorldGenRegion level) {
        this.level = level;
    }

    RegionColumn at(int x, int z) {
        this.x = x;
        this.z = z;
        return this;
    }

    @Override
    public BlockState get(int y) {
        return level.getBlockState(pos.set(x, y, z));
    }

    @Override
    public void set(int y, BlockState state) {
        pos.set(x, y, z);
        BiConsumer<BlockPos, BlockState> t = trace;
        if (t != null) {
            t.accept(pos.immutable(), level.getBlockState(pos));
        }
        level.setBlock(pos, state, 2);
    }

    @Override
    public boolean fullBlock(int y, BlockState state) {
        return state.isCollisionShapeFullBlock(level, pos.set(x, y, z));
    }

    @Override
    public boolean shouldSnow(int y) {
        pos.set(x, y, z);
        return level.getBiome(pos).value().shouldSnow(level, pos);
    }

    @Override
    public int minBuildHeight() {
        return level.getMinBuildHeight();
    }

    @Override
    public boolean fluidBeside(int y) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int nx = x + d.getStepX(), nz = z + d.getStepZ();
            // 别的模组建的生成区域可能没有这个邻区块，取不到就当有水，不削
            if (!level.hasChunk(SectionPos.blockToSectionCoord(nx), SectionPos.blockToSectionCoord(nz))) {
                return true;
            }
            if (!level.getFluidState(pos.set(nx, y, nz)).isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
