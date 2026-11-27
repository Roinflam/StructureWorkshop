package pers.roinflam.structworkshop.worldgen;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * 起点判定阶段只有噪声数据：高度用 getBaseHeight（只能用 *_WG 高度图），竖列用 getBaseColumn，
 * 群系用 BiomeSource.getNoiseBiome。这几个原版就在 worker 线程和主线程（locate）上调，线程安全。
 * 洞穴只能找到噪声洞穴，雕刻器挖的洞在起点判定之后才有（和原版下界化石一样）。
 */
public final class NoiseTerrainSampler implements TerrainSampler {
    private final ChunkGenerator generator;
    private final RandomState rs;
    private final LevelHeightAccessor heights;
    private final Long2IntOpenHashMap floors = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap surfs = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<NoiseColumn> columns = new Long2ObjectOpenHashMap<>();
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

    public NoiseTerrainSampler(ChunkGenerator generator, RandomState rs, LevelHeightAccessor heights) {
        this.generator = generator;
        this.rs = rs;
        this.heights = heights;
        floors.defaultReturnValue(Integer.MIN_VALUE);
        surfs.defaultReturnValue(Integer.MIN_VALUE);
    }

    @Override
    public int floorY(int x, int z) {
        long k = ChunkPos.asLong(x, z);
        int v = floors.get(k);
        if (v == Integer.MIN_VALUE) {
            v = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, heights, rs);
            floors.put(k, v);
        }
        return v;
    }

    @Override
    public int surfY(int x, int z) {
        long k = ChunkPos.asLong(x, z);
        int v = surfs.get(k);
        if (v == Integer.MIN_VALUE) {
            v = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, heights, rs);
            surfs.put(k, v);
        }
        return v;
    }

    private NoiseColumn column(int x, int z) {
        long k = ChunkPos.asLong(x, z);
        NoiseColumn c = columns.get(k);
        if (c == null) {
            c = generator.getBaseColumn(x, z, heights, rs);
            columns.put(k, c);
        }
        return c;
    }

    @Override
    public BlockState block(int x, int y, int z) {
        return column(x, z).getBlock(y);
    }

    @Override
    public boolean sturdyUp(int x, int y, int z) {
        BlockState s = block(x, y, z);
        return !s.isAir() && s.isFaceSturdy(EmptyBlockGetter.INSTANCE, probe.set(x, y, z), Direction.UP);
    }

    @Override
    public Holder<Biome> biome(int x, int y, int z) {
        return generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
                QuartPos.fromBlock(z), rs.sampler());
    }

    @Override
    public int minBuildY() {
        return heights.getMinBuildHeight();
    }

    @Override
    public int maxBuildY() {
        return heights.getMaxBuildHeight();
    }

    @Override
    public boolean live() {
        return false;
    }
}
