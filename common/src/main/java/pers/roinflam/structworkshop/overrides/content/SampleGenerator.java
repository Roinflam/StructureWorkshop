package pers.roinflam.structworkshop.overrides.content;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.CommandStrip;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.RegionCapturer;
import pers.roinflam.structworkshop.template.EntityCoords;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.TemplateMeta;

/**
 * 「在我面前生成一座」：和原版 /place structure 同样的两步把结构放进世界，再存成库里的条目。
 * /place 只放结构自己的方块、包围盒里的地形原样留着，直接框选会把地形一起存进去；所以放之前把包围盒里
 * 每格记下来，放完逐格比，没变的格子存成空位。
 */
public final class SampleGenerator {
    // 放在玩家朝向前方这么远的地方，起点区块就不会是玩家脚下那个
    private static final int AHEAD = 16;
    // 整列记下来最多这么多格（约 16 MB 的引用），再大就只记包围盒上下 COLUMN_MARGIN 格
    private static final long FULL_COLUMN_CELLS = 4_000_000L;
    private static final int COLUMN_MARGIN = 64;
    // 放置和前后两遍逐格比对都在主线程上一次做完，每人同时只许一座，做完还要隔一会儿才能再来
    private static final long COOLDOWN_MS = 10_000L;
    // 关服时没跑完的那一座回调不会再来，过了这么久就不再算它在跑
    private static final long STALE_MS = 300_000L;
    private static final Map<UUID, Long> RUNNING = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> FINISHED = new ConcurrentHashMap<>();

    private SampleGenerator() {
    }

    public record Sampled(NativeActionStatus status, @Nullable SwTemplate template, @Nullable BoundingBox box,
                          String key, Object[] args) {
        static Sampled fail(NativeActionStatus status, String key, Object... args) {
            return new Sampled(status, null, null, key, args);
        }
    }

    public static CompletableFuture<ContentResult> generate(Library lib, ServerPlayer player, ResourceLocation id) {
        // 取到的样品会存成库里的新条目，和别处新建条目一样要编辑权限
        if (!SwPermissions.has(player, Perm.EDIT)) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.DENIED, "denied"));
        }
        ServerLevel level = player.serverLevel();
        Optional<Holder.Reference<Structure>> h = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolder(ResourceKey.create(Registries.STRUCTURE, id));
        if (h.isEmpty()) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.NOT_FOUND, "structure_not_found",
                    id.toString()));
        }
        if (id.getNamespace().equals(SwIds.MODID)) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "own_structure",
                    id.toString()));
        }
        UUID uuid = player.getUUID();
        long now = Util.getMillis();
        Long started = RUNNING.get(uuid);
        if (started != null && now - started < STALE_MS) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.BLOCKED, "sample_busy"));
        }
        Long finished = FINISHED.get(uuid);
        if (finished != null && now - finished < COOLDOWN_MS) {
            long wait = (COOLDOWN_MS - (now - finished) + 999) / 1000;
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.BLOCKED, "sample_cooldown",
                    String.valueOf(wait)));
        }
        RUNNING.put(uuid, now);
        BlockPos at = player.blockPosition().relative(player.getDirection(), AHEAD);
        String by = player.getGameProfile().getName();
        Holder<Structure> structure = h.get();
        // 拼出整座结构（拼图展开）只读注册表和噪声，原版世界生成本来就在工作线程上做；放进世界回主线程
        return CompletableFuture.supplyAsync(() -> start(level, structure, at), Util.backgroundExecutor())
                .thenComposeAsync(start -> adopt(lib, level, uuid, id, by, sample(level, start, by)), lib.main())
                .whenComplete((r, err) -> {
                    RUNNING.remove(uuid);
                    FINISHED.put(uuid, Util.getMillis());
                });
    }

    private static CompletableFuture<ContentResult> adopt(Library lib, ServerLevel level, UUID uuid,
                                                          ResourceLocation id, String by, Sampled s) {
        if (s.template() == null) {
            return TemplateSubstitution.done(ContentResult.fail(s.status(), s.key(), s.args()));
        }
        BoundingBox box = s.box();
        StructureEntry.Origin origin = new StructureEntry.Origin(StructureEntry.Origin.KIND_STRUCTURE, id.toString(),
                Vec3i.ZERO);
        return AdoptService.create(lib, s.template(), null, origin, id.getPath().replace('/', '_'), null, by)
                .thenApply(r -> {
                    if (!r.ok()) {
                        return r;
                    }
                    lib.selections().put(uuid, new SelectionBox(level.dimension(),
                            new BlockPos(box.minX(), box.minY(), box.minZ()),
                            new BlockPos(box.maxX(), box.maxY(), box.maxZ())));
                    ServerPlayer p = level.getServer().getPlayerList().getPlayer(uuid);
                    if (p != null) {
                        lib.selections().sync(p);
                    }
                    return r.withLine(ContentResult.tr("sampled", id.toString(), r.entryId(),
                            box.minX() + ", " + box.minY() + ", " + box.minZ()));
                });
    }

    /** 主线程上调；世界里放出来的那一座留着。 */
    public static Sampled sample(ServerLevel level, Holder<Structure> structure, BlockPos at, String author) {
        return sample(level, start(level, structure, at), author);
    }

    private static StructureStart start(ServerLevel level, Holder<Structure> structure, BlockPos at) {
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        return structure.value().generate(level.registryAccess(), gen, gen.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), new ChunkPos(at), 0,
                level, b -> true);
    }

    private static Sampled sample(ServerLevel level, StructureStart start, String author) {
        ChunkGenerator gen = level.getChunkSource().getGenerator();
        if (!start.isValid()) {
            return Sampled.fail(NativeActionStatus.ERROR, "sample_failed");
        }
        BoundingBox box = start.getBoundingBox();
        int sx = box.getXSpan(), sy = box.getYSpan(), sz = box.getZSpan();
        int maxAxis = SwConfig.SELECTION_MAX_AXIS.get();
        long maxVol = SwConfig.SELECTION_MAX_VOLUME.get();
        if (sx > maxAxis || sy > maxAxis || sz > maxAxis || (long) sx * sy * sz > maxVol) {
            return Sampled.fail(NativeActionStatus.TOO_BIG, "sample_too_big", sx + "×" + sy + "×" + sz,
                    String.valueOf(maxAxis));
        }
        ChunkPos c0 = new ChunkPos(box.minX() >> 4, box.minZ() >> 4);
        ChunkPos c1 = new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4);
        for (ChunkPos c : (Iterable<ChunkPos>) ChunkPos.rangeClosed(c0, c1)::iterator) {
            if (!level.isLoaded(c.getWorldPosition())) {
                return Sampled.fail(NativeActionStatus.UNLOADED, "sample_unloaded");
            }
        }
        // 神殿、沼泽小屋这类放的时候才按地面高度把自己挪上挪下，放之前的包围盒高度不准：
        // 先记下这片范围整列的方块（太大就只记上下各 COLUMN_MARGIN 格），放完按实际变了的格子定范围
        int y0, y1;
        if ((long) sx * sz * (level.getMaxBuildHeight() - level.getMinBuildHeight()) <= FULL_COLUMN_CELLS) {
            y0 = level.getMinBuildHeight();
            y1 = level.getMaxBuildHeight() - 1;
        } else {
            y0 = Math.max(level.getMinBuildHeight(), box.minY() - COLUMN_MARGIN);
            y1 = Math.min(level.getMaxBuildHeight() - 1, box.maxY() + COLUMN_MARGIN);
        }
        int ry = y1 - y0 + 1;
        BlockState[] before = new BlockState[sx * ry * sz];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 0; y < ry; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    before[(y * sz + z) * sx + x] = level.getBlockState(m.set(box.minX() + x, y0 + y,
                            box.minZ() + z));
                }
            }
        }
        AABB region = new AABB(box.minX(), y0, box.minZ(), box.maxX() + 1, y1 + 1, box.maxZ() + 1);
        Set<UUID> oldEntities = new HashSet<>();
        for (Entity e : level.getEntities((Entity) null, region, e -> true)) {
            oldEntities.add(e.getUUID());
        }
        for (ChunkPos c : (Iterable<ChunkPos>) ChunkPos.rangeClosed(c0, c1)::iterator) {
            start.placeInChunk(level, level.structureManager(), gen, level.getRandom(),
                    new BoundingBox(c.getMinBlockX(), level.getMinBuildHeight(), c.getMinBlockZ(), c.getMaxBlockX(),
                            level.getMaxBuildHeight(), c.getMaxBlockZ()), c);
        }
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int y = 0; y < ry; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    m.set(box.minX() + x, y0 + y, box.minZ() + z);
                    if (placed(level, m, before[(y * sz + z) * sx + x], level.getBlockState(m))) {
                        minY = Math.min(minY, y0 + y);
                        maxY = Math.max(maxY, y0 + y);
                    }
                }
            }
        }
        if (minY > maxY) {
            return Sampled.fail(NativeActionStatus.ERROR, "sample_empty");
        }
        // 水平范围照原来的包围盒（piece 放的时候只上下挪），高度取实际变了的那几层
        box = new BoundingBox(box.minX(), minY, box.minZ(), box.maxX(), maxY, box.maxZ());
        sy = maxY - minY + 1;
        if (sy > maxAxis || (long) sx * sy * sz > maxVol) {
            return Sampled.fail(NativeActionStatus.TOO_BIG, "sample_too_big", sx + "×" + sy + "×" + sz,
                    String.valueOf(maxAxis));
        }
        int dy = minY - y0;
        AABB aabb = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
        boolean strip = SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(sx, sy, sz));
        long changed = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    m.set(box.minX() + x, box.minY() + y, box.minZ() + z);
                    BlockState now = level.getBlockState(m);
                    if (!placed(level, m, before[((y + dy) * sz + z) * sx + x], now)) {
                        continue;
                    }
                    changed++;
                    b.set(x, y, z, now);
                    if (now.hasBlockEntity()) {
                        BlockEntity be = level.getBlockEntity(m);
                        if (be != null) {
                            CompoundTag tag = be.saveWithId(level.registryAccess());
                            tag.remove("x");
                            tag.remove("y");
                            tag.remove("z");
                            if (strip) {
                                CommandStrip.cleanBlockEntity(tag);
                            }
                            b.blockEntity(x, y, z, tag);
                        }
                    }
                }
            }
        }
        Vec3 origin = new Vec3(box.minX(), box.minY(), box.minZ());
        BlockPos min = new BlockPos(box.minX(), box.minY(), box.minZ());
        String dim = level.dimension().location().toString();
        int maxEntities = SwConfig.CAPTURE_MAX_ENTITIES.get();
        int taken = 0;
        for (Entity e : level.getEntities((Entity) null, aabb,
                e -> !oldEntities.contains(e.getUUID()) && RegionCapturer.accept(e, EntityFilter.ALL_NON_PLAYER))) {
            if (taken >= maxEntities) {
                break;
            }
            CompoundTag tag = new CompoundTag();
            if (!e.save(tag)) {
                continue;
            }
            if (strip) {
                if (CommandStrip.isCommandEntity(tag)) {
                    continue;
                }
                CommandStrip.cleanEntity(tag);
            }
            tag.remove("UUID");
            tag.remove("Brain");
            EntityCoords.toRelative(tag, box, dim);
            b.entity(new SwTemplate.EntityInfo(e.position().subtract(origin), e.blockPosition().subtract(min), tag));
            taken++;
        }
        b.meta(new TemplateMeta(author, Instant.now(), level.dimension().location(), min, List.of()));
        return new Sampled(NativeActionStatus.OK, b.build(), box, "", new Object[0]);
    }

    // 在世界里放会顺带更新邻格形状：雪层被换掉后下面的草方块 snowy 翻掉、原地的栅栏和箱子跟着连上。
    // 方块没换、新状态正好是原状态按现在的邻格重算出来的，算地形自己的变化，不算结构放的
    private static boolean placed(ServerLevel level, BlockPos pos, BlockState before, BlockState now) {
        if (now == before) {
            return false;
        }
        return !now.is(before.getBlock())
                || Block.updateFromNeighbourShapes(before, level, pos.immutable()) != now;
    }
}
