package pers.roinflam.structworkshop.gametest.worldgen;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.biome.TheEndBiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.worldgen.DimInfo;
import pers.roinflam.structworkshop.worldgen.FixedResolver;
import pers.roinflam.structworkshop.worldgen.GenSnapshot;
import pers.roinflam.structworkshop.worldgen.GenSnapshotBuilder;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;
import pers.roinflam.structworkshop.worldgen.TerrainSampler;

/**
 * 世界生成测试用的「固定种子世界」：GameTest 服建的是超平坦，结构本来就不生成，所以生成相关的测试自己搭生成器——
 * 原版主世界 / 下界 / 末地的噪声设置和群系源，按固定种子手建 RandomState 和 ChunkGeneratorStructureState。
 * 不生成区块、不建世界，只给判定代码当输入。
 */
final class WgTestWorld {
    /** 固定种子：大奇数打散过，不用 0、1、2 这种相邻小种子。 */
    static final long SEED = 0x2545F4914F6CDD1DL * 20261031L;

    final ResourceKey<Level> dim;
    final NoiseBasedChunkGenerator generator;
    final RandomState rs;
    final ChunkGeneratorStructureState state;
    final LevelHeightAccessor heights;
    final DimInfo info;
    final long seed;
    final RegistryAccess access;

    private WgTestWorld(ResourceKey<Level> dim, NoiseBasedChunkGenerator generator, RandomState rs,
                        ChunkGeneratorStructureState state, LevelHeightAccessor heights, DimInfo info, long seed,
                        RegistryAccess access) {
        this.dim = dim;
        this.generator = generator;
        this.rs = rs;
        this.state = state;
        this.heights = heights;
        this.info = info;
        this.seed = seed;
        this.access = access;
    }

    static WgTestWorld overworld(MinecraftServer server, long seed) {
        RegistryAccess access = server.registryAccess();
        Holder<MultiNoiseBiomeSourceParameterList> params = access
                .registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
        return build(server, seed, Level.OVERWORLD, MultiNoiseBiomeSource.createFromPreset(params),
                NoiseGeneratorSettings.OVERWORLD, -64, 384, 384, false);
    }

    static WgTestWorld nether(MinecraftServer server, long seed) {
        RegistryAccess access = server.registryAccess();
        Holder<MultiNoiseBiomeSourceParameterList> params = access
                .registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.NETHER);
        return build(server, seed, Level.NETHER, MultiNoiseBiomeSource.createFromPreset(params),
                NoiseGeneratorSettings.NETHER, 0, 256, 128, true);
    }

    static WgTestWorld end(MinecraftServer server, long seed) {
        RegistryAccess access = server.registryAccess();
        return build(server, seed, Level.END, TheEndBiomeSource.create(access.lookupOrThrow(Registries.BIOME)),
                NoiseGeneratorSettings.END, 0, 256, 256, false);
    }

    private static WgTestWorld build(MinecraftServer server, long seed, ResourceKey<Level> dim, BiomeSource biomes,
                                     ResourceKey<NoiseGeneratorSettings> settingsKey, int minY, int height,
                                     int logical, boolean ceiling) {
        RegistryAccess access = server.registryAccess();
        Holder<NoiseGeneratorSettings> settings = access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(settingsKey);
        NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(biomes, settings);
        RandomState rs = RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), seed);
        ChunkGeneratorStructureState state = ChunkGeneratorStructureState.createForNormal(rs, seed, biomes,
                access.lookupOrThrow(Registries.STRUCTURE_SET));
        LevelHeightAccessor heights = LevelHeightAccessor.create(minY, height);
        DimInfo info = DimInfo.of(minY, height, logical, ceiling, gen.getSeaLevel());
        return new WgTestWorld(dim, gen, rs, state, heights, info, seed, access);
    }

    /** 这个世界的生成上下文；spawnLevel 只用来读出生点（主世界才读），fixed 为空就没有固定点求解。 */
    LevelInfo info(@Nullable ServerLevel spawnLevel, @Nullable FixedResolver fixed) {
        return LevelInfo.of(dim, spawnLevel, generator, state, rs, heights, fixed);
    }

    GenSnapshot snapshot(Collection<StructureEntry> entries) {
        return GenSnapshotBuilder.build(access, entries, Map.of(dim, info), true, Set.of());
    }

    // ------------------------------------------------------------------
    // 条目
    // ------------------------------------------------------------------

    static StructureEntry entry(String id, int sx, int sy, int sz) {
        StructureEntry.TemplateInfo t = new StructureEntry.TemplateInfo("t_" + id, new Vec3i(sx, sy, sz), sx * sz,
                0, 0, CaptureAir.SMART, 0, List.of(), List.of());
        StructureEntry e = StructureEntry.defaults(id, t, Level.OVERWORLD, "Roinflam", Instant.EPOCH);
        return e.withEnabled(true).withWhere(StructureEntry.Where.DEFAULT);
    }

    static StructureEntry grid(StructureEntry e, int spacing, int separation, int salt, float chance) {
        StructureEntry.PlacementRules p = e.placement();
        return e.withPlacement(new StructureEntry.PlacementRules(PlacementMode.GRID, spacing, separation,
                RandomSpreadType.LINEAR, chance, salt, p.priority(), p.weight(), p.minSpawnDistance(),
                p.maxSpawnDistance(), p.avoid(), p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), -1f));
    }

    static StructureEntry height(StructureEntry e, HeightMode mode, int minY, int maxY) {
        StructureEntry.PositionRules p = e.position();
        return e.withPosition(new StructureEntry.PositionRules(mode, p.sample(), minY, maxY, p.autoRange(),
                p.relativeToSeaLevel(), p.sink(), p.yOffset(), p.water(), p.minWaterDepth(), p.maxWaterDepth(),
                p.maxSlope(), p.minCover(), p.solidRatio(), p.needHeadroom()));
    }

    static StructureEntry biomes(StructureEntry e, List<String> include) {
        StructureEntry.Where w = e.where();
        return e.withWhere(new StructureEntry.Where(w.dimensions(), w.excludeDimensions(), include,
                w.excludeBiomes(), w.biomeCheck()));
    }

    // ------------------------------------------------------------------
    // 平地取样器：不看噪声，地面一律在 groundY（只关心水平位置的测试用）
    // ------------------------------------------------------------------

    static final class Flat implements TerrainSampler {
        private final int groundY;
        private final Holder<Biome> biome;

        Flat(RegistryAccess access, int groundY) {
            this.groundY = groundY;
            this.biome = access.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        }

        @Override
        public int floorY(int x, int z) {
            return groundY;
        }

        @Override
        public int surfY(int x, int z) {
            return groundY;
        }

        @Override
        public BlockState block(int x, int y, int z) {
            return y < groundY ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }

        @Override
        public boolean sturdyUp(int x, int y, int z) {
            return y < groundY;
        }

        @Override
        public Holder<Biome> biome(int x, int y, int z) {
            return biome;
        }

        @Override
        public int minBuildY() {
            return -64;
        }

        @Override
        public int maxBuildY() {
            return 320;
        }

        @Override
        public boolean live() {
            return false;
        }
    }

    static BlockPos chunkCenter(int cx, int cz, int y) {
        return new BlockPos((cx << 4) + 8, y, (cz << 4) + 8);
    }
}
