package pers.roinflam.structworkshop.worldgen;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * 试放用的地形：真实方块，要求区块已加载（没加载的抛 {@link TerrainSampler.Unloaded}）。
 * <p>
 * 实时世界的 OCEAN_FLOOR 把树叶、原木都算地面，和噪声阶段只有地形的 *_WG 不是一回事，所以不直接用高度图：
 * 从 WORLD_SURFACE 往下扫，跳过树、植物、雪层和所有不挡路的方块，第一块地形类实心方块之上就是 floorY；
 * 流体照算进 surfY。这样森林里试放不会把基准高度抬到树冠上。只在主线程用。
 */
public final class LiveTerrainSampler implements TerrainSampler {
    private final ServerLevel level;
    private final Long2IntOpenHashMap floors = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap surfs = new Long2IntOpenHashMap();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final int scanTop;

    public LiveTerrainSampler(ServerLevel level) {
        this(level, Integer.MAX_VALUE);
    }

    /**
     * @param scanTop 往下扫的起点上限：取地面时从 min(WORLD_SURFACE, scanTop) 开始扫。
     *                在地下的空间里（矿洞里、挖空的测试区）只看这一层以下的地形时用
     */
    public LiveTerrainSampler(ServerLevel level, int scanTop) {
        this.level = level;
        this.scanTop = scanTop;
        floors.defaultReturnValue(Integer.MIN_VALUE);
        surfs.defaultReturnValue(Integer.MIN_VALUE);
    }

    private LevelChunk chunk(int x, int z) {
        LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c == null) {
            throw new Unloaded(x >> 4, z >> 4);
        }
        return c;
    }

    @Override
    public int floorY(int x, int z) {
        long k = ChunkPos.asLong(x, z);
        int v = floors.get(k);
        if (v == Integer.MIN_VALUE) {
            v = scan(x, z, false);
            floors.put(k, v);
        }
        return v;
    }

    @Override
    public int surfY(int x, int z) {
        long k = ChunkPos.asLong(x, z);
        int v = surfs.get(k);
        if (v == Integer.MIN_VALUE) {
            v = scan(x, z, true);
            surfs.put(k, v);
        }
        return v;
    }

    private int scan(int x, int z, boolean stopAtFluid) {
        LevelChunk c = chunk(x, z);
        int top = Math.min(c.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), scanTop);
        int min = level.getMinBuildHeight();
        for (int y = top; y >= min; y--) {
            BlockState s = c.getBlockState(pos.set(x, y, z));
            if (stopAtFluid && !s.getFluidState().isEmpty()) {
                return y + 1;
            }
            if (VegetationRules.isGround(s)) {
                return y + 1;
            }
        }
        return min;
    }

    @Override
    public BlockState block(int x, int y, int z) {
        return chunk(x, z).getBlockState(pos.set(x, y, z));
    }

    @Override
    public boolean sturdyUp(int x, int y, int z) {
        BlockState s = block(x, y, z);
        return !s.isAir() && s.isFaceSturdy(level, pos.set(x, y, z), Direction.UP);
    }

    @Override
    public Holder<Biome> biome(int x, int y, int z) {
        return chunk(x, z).getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
    }

    @Override
    public int minBuildY() {
        return level.getMinBuildHeight();
    }

    @Override
    public int maxBuildY() {
        return level.getMaxBuildHeight();
    }

    @Override
    public boolean live() {
        return true;
    }
}
