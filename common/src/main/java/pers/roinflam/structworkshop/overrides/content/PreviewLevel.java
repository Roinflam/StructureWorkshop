package pers.roinflam.structworkshop.overrides.content;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;

/**
 * 只活在内存里的世界：结构的各块往里放方块，这里只记下来，不碰真世界的区块。
 * 没记过的格子，ground 以下当石头、以上当空气，等于把结构摆在一块平地上。
 * 读写真世界的东西（实体、光照、方块实体）一律给空的或直接丢掉。
 */
final class PreviewLevel implements WorldGenLevel {
    static final class Abort extends RuntimeException {
        final boolean timeout;

        Abort(boolean timeout) {
            super(null, null, false, false);
            this.timeout = timeout;
        }
    }

    private static final BlockState GROUND = Blocks.STONE.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private final ServerLevel real;
    private final long seed;
    private final int ground;
    private final int maxCells;
    private final long deadline;
    private final Long2ObjectOpenHashMap<BlockState> cells = new Long2ObjectOpenHashMap<>();
    private final Long2IntOpenHashMap tops = new Long2IntOpenHashMap();
    private final Long2ObjectOpenHashMap<ProtoChunk> chunks = new Long2ObjectOpenHashMap<>();
    private final RandomSource random = RandomSource.create(0L);
    private int writes;

    PreviewLevel(ServerLevel real, long seed, int ground, int maxCells, long deadline) {
        this.real = real;
        this.seed = seed;
        this.ground = ground;
        this.maxCells = maxCells;
        this.deadline = deadline;
        tops.defaultReturnValue(Integer.MIN_VALUE);
    }

    Long2ObjectMap<BlockState> cells() {
        return cells;
    }

    int ground() {
        return ground;
    }

    void checkTime() {
        if (System.nanoTime() > deadline) {
            throw new Abort(true);
        }
    }

    // ---- 方块 ----

    @Override
    public BlockState getBlockState(BlockPos pos) {
        BlockState s = cells.get(pos.asLong());
        if (s != null) {
            return s;
        }
        return pos.getY() < ground ? GROUND : AIR;
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        long key = pos.asLong();
        cells.put(key, state);
        if (!state.isAir()) {
            long col = ChunkPos.asLong(pos.getX(), pos.getZ());
            if (pos.getY() > tops.get(col)) {
                tops.put(col, pos.getY());
            }
        }
        if (cells.size() > maxCells) {
            throw new Abort(false);
        }
        if ((++writes & 4095) == 0) {
            checkTime();
        }
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean moving) {
        return setBlock(pos, getFluidState(pos).createLegacyBlock(), 3, 512);
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drop, @Nullable Entity by, int recursionLeft) {
        return setBlock(pos, getFluidState(pos).createLegacyBlock(), 3, recursionLeft);
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> test) {
        return test.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> test) {
        return test.test(getFluidState(pos));
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        int top = tops.get(ChunkPos.asLong(x, z));
        return Math.max(ground, top == Integer.MIN_VALUE ? ground : top + 1);
    }

    @Override
    public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos pos) {
        return new BlockPos(pos.getX(), getHeight(type, pos.getX(), pos.getZ()), pos.getZ());
    }

    // 有的块（栅栏、墙）放下后要在区块上记一笔待更新，给一个只在内存里的空区块应付
    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
        long key = ChunkPos.asLong(x, z);
        ProtoChunk c = chunks.get(key);
        if (c == null) {
            if (chunks.size() >= 4096) {
                throw new Abort(false);
            }
            c = new ProtoChunk(new ChunkPos(x, z), UpgradeData.EMPTY, real,
                    real.registryAccess().registryOrThrow(Registries.BIOME), null);
            chunks.put(key, c);
        }
        return c;
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return true;
    }

    @Override
    public BlockGetterView getChunkForCollisions(int x, int z) {
        return new BlockGetterView(this);
    }

    // ---- 实体：都不要 ----

    @Override
    public boolean addFreshEntity(Entity entity) {
        return true;
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity except, AABB box, Predicate<? super Entity> test) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB box,
                                                  Predicate<? super T> test) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    // ---- 其余：借真世界的只读信息，或者什么也不做 ----

    @Override
    public long getSeed() {
        return seed;
    }

    @Override
    public ServerLevel getLevel() {
        return real;
    }

    @Override
    public long nextSubTickCount() {
        return 0L;
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelData getLevelData() {
        return real.getLevelData();
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return new DifficultyInstance(Difficulty.NORMAL, 0L, 0L, 0f);
    }

    @Nullable
    @Override
    public MinecraftServer getServer() {
        return real.getServer();
    }

    @Override
    public ChunkSource getChunkSource() {
        return real.getChunkSource();
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public void playSound(@Nullable Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume,
                          float pitch) {
    }

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double dx, double dy, double dz) {
    }

    @Override
    public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public BiomeManager getBiomeManager() {
        return real.getBiomeManager();
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return real.registryAccess().registryOrThrow(Registries.BIOME)
                .getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS);
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public int getSeaLevel() {
        return ground - 1;
    }

    @Override
    public DimensionType dimensionType() {
        return real.dimensionType();
    }

    @Override
    public RegistryAccess registryAccess() {
        return real.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return real.enabledFeatures();
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return 1f;
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return real.getLightEngine();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return real.getWorldBorder();
    }

    @Override
    public long dayTime() {
        return 6000L;
    }

    @Override
    public int getHeight() {
        return real.getHeight();
    }

    @Override
    public int getMinBuildHeight() {
        return real.getMinBuildHeight();
    }

    /** 碰撞查询用的只读视图。 */
    static final class BlockGetterView implements net.minecraft.world.level.BlockGetter {
        private final PreviewLevel level;

        BlockGetterView(PreviewLevel level) {
            this.level = level;
        }

        @Nullable
        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            return level.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return level.getFluidState(pos);
        }

        @Override
        public int getHeight() {
            return level.getHeight();
        }

        @Override
        public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }
    }
}
