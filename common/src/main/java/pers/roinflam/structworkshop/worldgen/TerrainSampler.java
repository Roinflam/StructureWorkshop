package pers.roinflam.structworkshop.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 判定取地形的口子（设计 6.4「判定只有一份」）：自然生成用噪声（{@link NoiseTerrainSampler}），
 * 试放用真实方块（{@link LiveTerrainSampler}），判定逻辑 {@link Evaluator} 只认这个接口。
 * <p>
 * floorY = 不含水的实地顶上第一格，surfY = 含水和熔岩的顶上第一格（和 OCEAN_FLOOR_WG / WORLD_SURFACE_WG 同口径）。
 * 一个实例只给一次判定用，内部按 (x, z) 缓存，不跨线程共享。
 */
public interface TerrainSampler {
    int floorY(int x, int z);

    int surfY(int x, int z);

    BlockState block(int x, int y, int z);

    /** 这一格的上表面能不能站东西（洞穴地面判定用）。 */
    boolean sturdyUp(int x, int y, int z);

    Holder<Biome> biome(int x, int y, int z);

    /** 世界最低一格的 Y。 */
    int minBuildY();

    /** 世界最高一格之上（不含）。 */
    int maxBuildY();

    /** 是不是按真实方块取的（试放）。 */
    boolean live();

    /** 试放要求取样的区块都已加载；碰到没加载的就抛这个，判定记 UNLOADED。 */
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
