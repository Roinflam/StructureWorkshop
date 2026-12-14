package pers.roinflam.structworkshop.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

// floorY = 不含水的实地顶上第一格，surfY = 含水和熔岩的顶上第一格（和 OCEAN_FLOOR_WG / WORLD_SURFACE_WG 同口径）。
// 一个实例只给一次判定用，内部按 (x, z) 缓存，不跨线程共享
public interface TerrainSampler {
    int floorY(int x, int z);

    int surfY(int x, int z);

    BlockState block(int x, int y, int z);

    boolean sturdyUp(int x, int y, int z);

    Holder<Biome> biome(int x, int y, int z);

    int minBuildY();

    int maxBuildY();

    boolean live();

    // 碰到没加载的就抛这个，判定记 UNLOADED
    final class Unloaded extends RuntimeException {
        public final int chunkX;
        public final int chunkZ;

        public Unloaded(int chunkX, int chunkZ) {
            super(null, null, false, false);
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }
    }
}
