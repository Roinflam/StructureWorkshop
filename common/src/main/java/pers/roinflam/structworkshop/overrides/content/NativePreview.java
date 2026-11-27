package pers.roinflam.structworkshop.overrides.content;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.library.NbtImporter;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 给游戏内结构现算一份预览模板（设计 17.19）：按固定种子算出 StructureStart，把各块放进只在内存里的
 * {@link PreviewLevel}，记下的方块拼成 SwTemplate。不碰真世界、不加载区块，可以在后台线程上跑。
 *
 * <p>先在一块平地上（超平坦生成器，地面 y = 64）算，拼图结构和单模板结构这样出来的都是平地上的样子；
 * 平地上算不出起点的（要求地势高的末地城之类），再借这个结构所在维度的真实生成器换几处区块试。
 */
public final class NativePreview {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long BASE_SEED = 20261120L;
    private static final int GROUND_LAYERS = 128;
    private static final int FLAT_TRIES = 4;
    private static final int REAL_TRIES = 6;

    public enum Status { OK, OUTLINE, NOT_FOUND, NO_START, EMPTY, TIMEOUT, ERROR }

    /** OK 时 bytes / hash 有值；OK 和 OUTLINE 时 size 有值。 */
    public record Result(Status status, @Nullable SwTemplate template, @Nullable byte[] bytes, String hash,
                         @Nullable Vec3i size, int pieces, int failedPieces) {
        static Result of(Status s) {
            return new Result(s, null, null, "", null, 0, 0);
        }

        static Result outline(Vec3i size, int pieces) {
            return new Result(Status.OUTLINE, null, null, "", size, pieces, 0);
        }

        long cost() {
            return 256L + (bytes == null ? 0 : bytes.length);
        }
    }

    /** 块数、记下的格数、外框体积、耗时的上限；超了就退回只发外框（耗时超了回 TIMEOUT）。 */
    public record Limits(int maxPieces, int maxCells, long maxVolume, long timeoutMs) {
        public static final Limits DEFAULT = new Limits(4096, 4_000_000, 8_388_608L, 8_000L);
    }

    private NativePreview() {
    }

    public static long seedOf(int variant) {
        return BASE_SEED + variant * 0x9E3779B97F4A7C15L;
    }

    // ---- 整个结构 ----

    public static Result structure(MinecraftServer server, ResourceLocation id, int variant, Limits lim) {
        long deadline = System.nanoTime() + lim.timeoutMs() * 1_000_000L;
        RegistryAccess ra = server.registryAccess();
        Optional<Holder.Reference<Structure>> holder = ra.registryOrThrow(Registries.STRUCTURE)
                .getHolder(ResourceKey.create(Registries.STRUCTURE, id));
        if (holder.isEmpty()) {
            return Result.of(Status.NOT_FOUND);
        }
        Structure structure = holder.get().value();
        long seed = seedOf(variant);
        ServerLevel overworld = server.overworld();
        try {
            ChunkGenerator flat = flatGenerator(ra);
            RandomState flatRandom = RandomState.create(NoiseGeneratorSettings.dummy(), ra.lookupOrThrow(Registries.NOISE),
                    seed);
            for (int i = 0; i < FLAT_TRIES; i++) {
                StructureStart st = generate(server, structure, flat, flatRandom, seed, new ChunkPos(i * 41, variant * 7),
                        overworld);
                if (st != null) {
                    return place(st, overworld, flat, seed, flat.getBaseHeight(0, 0,
                            net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, overworld, flatRandom),
                            lim, deadline);
                }
                if (System.nanoTime() > deadline) {
                    return Result.of(Status.TIMEOUT);
                }
            }
            ServerLevel level = levelFor(server, holder.get());
            ChunkGenerator real = level.getChunkSource().getGenerator();
            RandomState realRandom = level.getChunkSource().randomState();
            for (int i = 0; i < REAL_TRIES; i++) {
                StructureStart st = generate(server, structure, real, realRandom, seed,
                        new ChunkPos(4000 + i * 97, 4000 + variant * 53), level);
                if (st != null) {
                    return place(st, level, real, seed, st.getBoundingBox().minY(), lim, deadline);
                }
                if (System.nanoTime() > deadline) {
                    return Result.of(Status.TIMEOUT);
                }
            }
            return Result.of(Status.NO_START);
        } catch (PreviewLevel.Abort a) {
            return Result.of(a.timeout ? Status.TIMEOUT : Status.OUTLINE);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("structworkshop: could not build a preview for structure {}", id, e);
            return Result.of(Status.ERROR);
        }
    }

    // 超平坦：石头铺到 y = 64，群系固定平原；海平面放回 63，矿井、要塞这类按海平面定高度的才不会挤到底下
    private static ChunkGenerator flatGenerator(RegistryAccess ra) {
        Holder<Biome> plains = ra.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        FlatLevelGeneratorSettings settings = new FlatLevelGeneratorSettings(Optional.<HolderSet<StructureSet>>empty(),
                plains, List.of()).withBiomeAndLayers(List.of(new FlatLayerInfo(GROUND_LAYERS, Blocks.STONE)),
                Optional.empty(), plains);
        return new FlatLevelSource(settings) {
            @Override
            public int getSeaLevel() {
                return 63;
            }
        };
    }

    /** 哪个维度的生成器会放这个结构；都不放就用主世界。 */
    private static ServerLevel levelFor(MinecraftServer server, Holder<Structure> structure) {
        for (ServerLevel l : server.getAllLevels()) {
            try {
                for (Holder<StructureSet> set : l.getChunkSource().getGeneratorState().possibleStructureSets()) {
                    for (StructureSet.StructureSelectionEntry e : set.value().structures()) {
                        if (e.structure().equals(structure)) {
                            return l;
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // 有的维度的生成器状态还没建好，跳过
            }
        }
        return server.overworld();
    }

    @Nullable
    private static StructureStart generate(MinecraftServer server, Structure structure, ChunkGenerator gen,
                                           RandomState random, long seed, ChunkPos at, ServerLevel heights) {
        StructureStart st = structure.generate(server.registryAccess(), gen, gen.getBiomeSource(), random,
                server.getStructureManager(), seed, at, 0, heights, b -> true);
        return st.isValid() && !st.getPieces().isEmpty() ? st : null;
    }

    private static Result place(StructureStart st, ServerLevel level, ChunkGenerator gen, long seed, int ground,
                                Limits lim, long deadline) {
        List<StructurePiece> pieces = st.getPieces();
        BoundingBox box = st.getBoundingBox();
        Vec3i boxSize = new Vec3i(box.getXSpan(), box.getYSpan(), box.getZSpan());
        if (pieces.size() > lim.maxPieces() || volume(boxSize) > lim.maxVolume()) {
            return Result.outline(boxSize, pieces.size());
        }
        PreviewLevel pl = new PreviewLevel(level, seed, ground, lim.maxCells(), deadline);
        // 方块可能写到块的外框外面一点（往下补的柱子、树），裁剪框放宽一圈
        BoundingBox clip = new BoundingBox(box.minX() - 16, level.getMinBuildHeight(), box.minZ() - 16,
                box.maxX() + 16, level.getMaxBuildHeight(), box.maxZ() + 16);
        BlockPos center = box.getCenter();
        BlockPos pivot = new BlockPos(center.getX(), box.minY(), center.getZ());
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setDecorationSeed(seed, box.minX(), box.minZ());
        int failed = 0;
        try {
            for (StructurePiece piece : pieces) {
                pl.checkTime();
                BlockPos c = piece.getBoundingBox().getCenter();
                try {
                    piece.postProcess(pl, level.structureManager(), gen, random, clip, new ChunkPos(c), pivot);
                } catch (PreviewLevel.Abort a) {
                    throw a;
                } catch (RuntimeException | LinkageError e) {
                    if (failed++ == 0) {
                        LOGGER.debug("structworkshop: preview piece {} failed", piece.getType(), e);
                    }
                }
            }
        } catch (PreviewLevel.Abort a) {
            if (a.timeout) {
                return Result.of(Status.TIMEOUT);
            }
            return Result.outline(boxSize, pieces.size());
        }
        return build(pl.cells(), pieces.size(), failed, lim);
    }

    private static long volume(Vec3i s) {
        return (long) s.getX() * s.getY() * s.getZ();
    }

    private static Result build(Long2ObjectMap<BlockState> cells, int pieces, int failed, Limits lim) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (Long2ObjectMap.Entry<BlockState> e : cells.long2ObjectEntrySet()) {
            if (!shown(e.getValue())) {
                continue;
            }
            p.set(BlockPos.getX(e.getLongKey()), BlockPos.getY(e.getLongKey()), BlockPos.getZ(e.getLongKey()));
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        if (minX == Integer.MAX_VALUE) {
            return new Result(Status.EMPTY, null, null, "", null, pieces, failed);
        }
        Vec3i size = new Vec3i(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
        if (volume(size) > lim.maxVolume()) {
            return Result.outline(size, pieces);
        }
        SwTemplate.Builder b = SwTemplate.builder(size);
        for (Long2ObjectMap.Entry<BlockState> e : cells.long2ObjectEntrySet()) {
            if (shown(e.getValue())) {
                long k = e.getLongKey();
                b.set(BlockPos.getX(k) - minX, BlockPos.getY(k) - minY, BlockPos.getZ(k) - minZ, e.getValue());
            }
        }
        return written(b.build(), pieces, failed);
    }

    private static boolean shown(BlockState s) {
        return !s.isAir() && !s.is(Blocks.STRUCTURE_VOID) && !s.is(Blocks.JIGSAW);
    }

    private static Result written(SwTemplate t, int pieces, int failed) {
        try {
            SwTemplateIO.Written w = SwTemplateIO.write(t);
            return new Result(Status.OK, t.withHash(w.hash()), w.gzip(), w.hash(), t.size(), pieces, failed);
        } catch (IOException e) {
            LOGGER.warn("structworkshop: could not encode a preview template", e);
            return Result.of(Status.ERROR);
        }
    }

    // ---- 单个模板（内容页选中的小块） ----

    public static Result template(MinecraftServer server, ResourceLocation id) {
        try {
            TemplateReader.Raw raw = TemplateReader.read(server, id);
            if (raw == null) {
                return Result.of(Status.NOT_FOUND);
            }
            SwTemplate t = NbtImporter.parse(raw.tag(), true, "").template();
            if (t.nonAirCount() == 0) {
                return Result.of(Status.EMPTY);
            }
            return written(t, 1, 0);
        } catch (TemplateReader.TooLarge e) {
            return Result.of(Status.OUTLINE);
        } catch (IOException | NbtImporter.ImportException | RuntimeException e) {
            LOGGER.warn("structworkshop: could not build a preview for template {}: {}", id, e.toString());
            return Result.of(Status.ERROR);
        }
    }
}
