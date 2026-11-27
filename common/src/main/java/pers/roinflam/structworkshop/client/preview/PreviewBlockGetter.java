package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

/**
 * 烘焙时给方块模型和液体渲染器看的假世界（设计 10.6「PreviewBlockGetter」）：方块从 {@link BlockGrid} 读，
 * 范围外一律空气（外表面全画）；没有方块实体；面明暗照 ClientLevel.getShade（下 0.5、上 1.0、南北 0.8、东西 0.6）；
 * 亮度一律 15；光照引擎是个空壳，只为不返回 null。群系染色用调用方给的群系，没有就用平原的常数。
 */
final class PreviewBlockGetter implements BlockAndTintGetter {
    /** 没进世界、拿不到群系注册表时的默认色（平原）。 */
    static final int GRASS = 0x91BD59, FOLIAGE = 0x77AB2F, WATER = 0x3F76E4;

    private static final LevelLightEngine EMPTY_LIGHT = new LevelLightEngine(new LightChunkGetter() {
        @Nullable
        @Override
        public LightChunk getChunkForLighting(int x, int z) {
            return null;
        }

        @Override
        public BlockGetter getLevel() {
            return EmptyBlockGetter.INSTANCE;
        }
    }, false, false);

    private final BlockGrid grid;
    @Nullable
    private final Biome biome;
    private final int height;

    PreviewBlockGetter(BlockGrid grid, @Nullable Biome biome) {
        this.grid = grid;
        this.biome = biome;
        int h = grid.sizeY() + 32;
        this.height = (h + 15) / 16 * 16;
    }

    BlockGrid grid() {
        return grid;
    }

    @Override
    public float getShade(Direction dir, boolean shade) {
        if (!shade) {
            return 1.0f;
        }
        return switch (dir) {
            case DOWN -> 0.5f;
            case UP -> 1.0f;
            case NORTH, SOUTH -> 0.8f;
            case WEST, EAST -> 0.6f;
        };
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return EMPTY_LIGHT;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return 15;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int skyDarken) {
        return 15;
    }

    @Override
    public boolean canSeeSky(BlockPos pos) {
        return true;
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        if (biome != null) {
            return resolver.getColor(biome, pos.getX(), pos.getZ());
        }
        if (resolver == BiomeColors.FOLIAGE_COLOR_RESOLVER) {
            return FOLIAGE;
        }
        if (resolver == BiomeColors.WATER_COLOR_RESOLVER) {
            return WATER;
        }
        return GRASS;
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return grid.get(pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public int getMinBuildHeight() {
        return -16;
    }
}
