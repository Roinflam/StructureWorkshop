package pers.roinflam.structworkshop.terrainfit;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * 噪声地形每一列的 WORLD_SURFACE_WG 高度。相邻 piece 的外圈互相交叉，同一列会被取好几次，getBaseHeight 每次都要新建一列噪声。
 * 键里是生成器和 RandomState 本身（比较的是对象），换种子、重建世界拿到的是新对象，不会读到旧值。
 */
final class SurfaceCache {
    private static final int NONE = Integer.MIN_VALUE;
    // 按 16×16 一块存，每个世界最多 4096 块（约 4 MB），满了整个清掉重来
    private static final int MAX_TILES = 4096;

    private record Src(ChunkGenerator gen, RandomState rs, int minY, int height) {
    }

    private static final ConcurrentHashMap<Src, ConcurrentHashMap<Long, int[]>> MAP = new ConcurrentHashMap<>();

    private final ChunkGenerator gen;
    private final RandomState rs;
    private final LevelHeightAccessor heights;
    private final ConcurrentHashMap<Long, int[]> tiles;

    private SurfaceCache(ChunkGenerator gen, RandomState rs, LevelHeightAccessor heights) {
        this.gen = gen;
        this.rs = rs;
        this.heights = heights;
        this.tiles = MAP.computeIfAbsent(new Src(gen, rs, heights.getMinBuildHeight(), heights.getHeight()),
                k -> new ConcurrentHashMap<>());
    }

    static SurfaceCache of(ChunkGenerator gen, RandomState rs, LevelHeightAccessor heights) {
        return new SurfaceCache(gen, rs, heights);
    }

    /** 和 gen.getBaseHeight(x, z, WORLD_SURFACE_WG, heights, rs) 一样。 */
    int height(int x, int z) {
        long key = ChunkPos.asLong(x >> 4, z >> 4);
        int[] t = tiles.get(key);
        if (t == null) {
            if (tiles.size() >= MAX_TILES) {
                tiles.clear();
            }
            int[] n = new int[256];
            Arrays.fill(n, NONE);
            t = tiles.putIfAbsent(key, n);
            if (t == null) {
                t = n;
            }
        }
        int i = (x & 15) << 4 | (z & 15);
        int v = t[i];
        if (v == NONE) {
            // 几个线程同时算同一列也只是多算一次，写进去的值都一样
            v = gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, rs);
            t[i] = v;
            TerrainFitStats.sampled(1);
        }
        return v;
    }

    static void clear() {
        MAP.clear();
    }
}
