package pers.roinflam.structworkshop.worldgen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Clearable;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EntityMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.library.RegionCapturer;
import pers.roinflam.structworkshop.template.EntityCoords;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 把一个 piece 落进一块区域（设计 5.6 第 2~8 步）。自然生成（postProcess，区域 = 本区块框）和试放（PlaceJob 按区块分片）
 * 用同一份代码，只有 flags 不同。
 * <p>
 * 只改传进来的区域，不改 piece 的任何字段（原版 TemplateStructurePiece 会改 placeSettings 和 boundingBox，并发放置时不安全）。
 * 所有随机都由 (placementSeed, 模板格子序号, 用途) 算出，和区块处理顺序无关：跨区块的结构分几次放和一次放完结果一样。
 * 完整度不用原版 BlockRotProcessor（它的随机取决于区块处理顺序，还每个方块分配一个对象）。
 */
public final class Placer {
    /** 世界生成时的 flags。 */
    public static final int FLAGS_WORLDGEN = Block.UPDATE_CLIENTS;
    /** 实时放置（试放、撤销）：通知客户端、不做邻居形状更新、不掉落。 */
    public static final int FLAGS_LIVE = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    public static final int MAX_RIDER_DEPTH = 8;

    private Placer() {
    }

    /** 这一次放了多少：结构方块、清掉的头顶方块、地基、实体。 */
    public record Stats(int blocks, int cleared, int foundation, int entities) {
        public static final Stats NONE = new Stats(0, 0, 0, 0);
    }

    /**
     * 撤销快照的记录点：每写一格之前调 before、写完调 after，两次和这次写入在同一个调用里，中间插不进别人的改动。
     * 边缘形状更新改到的格也走这里。
     */
    public interface Recorder {
        void before(BlockPos pos);

        /** 边缘形状更新改这一格之前调，代替 before。 */
        default void beforeShape(BlockPos pos) {
            before(pos);
        }

        void after(BlockPos pos);
    }

    /**
     * 要被换掉的方块实体先清空：原版容器走 Clearable；没实现 Clearable 的（多是模组容器，东西放在物品能力里，
     * onRemove 里自己掉出来）方块换掉时先把方块实体拿走，onRemove 就取不到它，不会掉一地再被快照还原一份。
     */
    static void clearForReplace(WorldGenLevel level, BlockPos pos, BlockState cur, BlockState next) {
        if (!cur.hasBlockEntity()) {
            return;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return;
        }
        if (be instanceof Clearable) {
            emptyContainer(be);
            return;
        }
        if (!cur.is(next.getBlock()) && level instanceof net.minecraft.world.level.Level l) {
            l.removeBlockEntity(pos);
        }
    }

    /**
     * 清空容器方块实体。1.21 起 clearContent 不再先抽战利品表，还没打开过的战利品箱清空后表还挂着，
     * 方块一换掉 onRemove 取物品时才抽，抽出来的东西掉一地，所以先把表摘掉。
     */
    public static void emptyContainer(@Nullable BlockEntity be) {
        if (be instanceof RandomizableContainer rc) {
            rc.setLootTable(null);
        }
        Clearable.tryClear(be);
    }

    public static Stats place(SwTemplate t, PieceData d, WorldGenLevel level, BoundingBox area, int flags,
                              @Nullable Consumer<Entity> spawned) {
        return place(t, d, level, area, flags, spawned, null);
    }

    /** piece 盒与区域的交集；不相交返回 null。 */
    @Nullable
    public static BoundingBox clip(BoundingBox a, BoundingBox b) {
        int minX = Math.max(a.minX(), b.minX());
        int minY = Math.max(a.minY(), b.minY());
        int minZ = Math.max(a.minZ(), b.minZ());
        int maxX = Math.min(a.maxX(), b.maxX());
        int maxY = Math.min(a.maxY(), b.maxY());
        int maxZ = Math.min(a.maxZ(), b.maxZ());
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            return null;
        }
        return new BoundingBox(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /** "minecraft:stone" 或 "#minecraft:logs"；认不出的永远不匹配。 */
    public static Predicate<BlockState> matcher(String spec) {
        boolean tag = spec.startsWith("#");
        ResourceLocation rl = ResourceLocation.tryParse(tag ? spec.substring(1) : spec);
        if (rl == null) {
            return s -> false;
        }
        if (tag) {
            TagKey<Block> key = TagKey.create(Registries.BLOCK, rl);
            return s -> s.is(key);
        }
        if (!BuiltInRegistries.BLOCK.containsKey(rl)) {
            return s -> false;
        }
        Block b = BuiltInRegistries.BLOCK.get(rl);
        return s -> s.is(b);
    }

    /**
     * @param area    可以改的范围：自然生成是本区块框（Y 是整个可写高度），试放是一个区块柱
     * @param spawned 新放下的实体（含乘客）回调，试放记撤销用；可为 null
     */
    public static Stats place(SwTemplate t, PieceData d, WorldGenLevel level, BoundingBox area, int flags,
                              @Nullable Consumer<Entity> spawned, @Nullable Recorder rec) {
        BoundingBox box = d.box();
        BoundingBox clip = clip(box, area);
        if (clip == null) {
            return Stats.NONE;
        }
        boolean live = (flags & Block.UPDATE_KNOWN_SHAPE) != 0;
        int sx = t.sizeX();
        int sz = t.sizeZ();
        Rotation rot = d.rotation();
        Mirror mir = d.mirror();
        BlockPos origin = d.origin();
        long seed = d.seed();
        StructureEntry.BlockRules rules = d.blocks();
        StructureEntry.TerrainRules terrain = d.terrain();

        // ---- 调色板预处理（和事后清树共用一份判定）----
        PaletteRules pr = new PaletteRules(t, d);
        BlockState[] pal = pr.pal;
        Map<BlockPos, StructureEntry.LootOverride> overrides = d.loot().byPos();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] loc = new int[2];
        int cleared = 0;
        int founded = 0;
        int written = 0;

        // ---- 3 清理头顶 ----
        ClearMode clearMode = terrain.clear().mode();
        int clearH = terrain.clear().height();
        if (clearMode != ClearMode.NONE && clearH > 0) {
            for (int wz = clip.minZ(); wz <= clip.maxZ(); wz++) {
                for (int wx = clip.minX(); wx <= clip.maxX(); wx++) {
                    Transforms.inverse(wx - origin.getX(), wz - origin.getZ(), sx, sz, rot, mir, loc);
                    int cm = t.colMax(loc[0], loc[1]);
                    if (cm < 0) {
                        continue;
                    }
                    int top = origin.getY() + cm;
                    int to = Math.min(top + clearH, area.maxY());
                    for (int y = top + 1; y <= to; y++) {
                        BlockState s = level.getBlockState(pos.set(wx, y, wz));
                        boolean clear = clearMode == ClearMode.ALL ? !s.isAir() && !s.is(Blocks.BEDROCK)
                                : VegetationRules.isVegetation(s);
                        if (clear) {
                            if (rec != null) {
                                rec.before(pos);
                            }
                            try {
                                clearForReplace(level, pos, s, Blocks.AIR.defaultBlockState());
                                level.setBlock(live ? pos.immutable() : pos, Blocks.AIR.defaultBlockState(), flags);
                            } finally {
                                if (rec != null) {
                                    rec.after(pos);
                                }
                            }
                            cleared++;
                        }
                    }
                }
            }
        }

        // ---- 4 方块 ----
        boolean soft = rules.overwrite() == OverwriteMode.SOFT;
        PlaceAir airMode = rules.air();
        BitSetDiscreteVoxelShape shape = new BitSetDiscreteVoxelShape(clip.getXSpan(), clip.getYSpan(),
                clip.getZSpan());
        for (int wy = clip.minY(); wy <= clip.maxY(); wy++) {
            int ly = wy - origin.getY();
            for (int wz = clip.minZ(); wz <= clip.maxZ(); wz++) {
                for (int wx = clip.minX(); wx <= clip.maxX(); wx++) {
                    Transforms.inverse(wx - origin.getX(), wz - origin.getZ(), sx, sz, rot, mir, loc);
                    int lin = t.linear(loc[0], ly, loc[1]);
                    int idx = t.indexAt(lin);
                    if (pr.skip(idx)) {
                        continue;
                    }
                    pos.set(wx, wy, wz);
                    BlockState cur = level.getBlockState(pos);
                    if (pr.air(idx)) {
                        if (airMode == PlaceAir.KEEP || cur.isAir()) {
                            continue;
                        }
                        if (airMode == PlaceAir.KEEP_FLUIDS && !cur.getFluidState().isEmpty()) {
                            continue;
                        }
                        if (rec != null) {
                            rec.before(pos);
                        }
                        try {
                            clearForReplace(level, pos, cur, pal[idx]);
                            if (level.setBlock(live ? pos.immutable() : pos, pal[idx], flags)) {
                                shape.fill(wx - clip.minX(), wy - clip.minY(), wz - clip.minZ());
                                written++;
                            }
                        } finally {
                            if (rec != null) {
                                rec.after(pos);
                            }
                        }
                        continue;
                    }
                    if (soft && !(cur.isAir() || cur.is(BlockTags.REPLACEABLE) || cur.getBlock() instanceof LiquidBlock)) {
                        continue;
                    }
                    CompoundTag beTag = t.blockEntityAt(lin);
                    BlockState st = pr.resolve(lin, idx, beTag != null);
                    if (st == null) {
                        continue;
                    }
                    st = pr.waterlogged(st, cur);
                    BlockPos at = live || st.hasBlockEntity() || cur.hasBlockEntity() ? pos.immutable() : pos;
                    if (rec != null) {
                        rec.before(at);
                    }
                    // 写到一半抛出也要记下这格现在的样子：缺了放置后的样子，撤销会把还在原地的原物当成被人动过、整份进剩余快照
                    try {
                        if (beTag != null) {
                            clearForReplace(level, at, cur, Blocks.BARRIER.defaultBlockState());
                            // 照原版 placeInWorld：先放屏障把旧方块实体请走，再放真方块
                            level.setBlock(at, Blocks.BARRIER.defaultBlockState(), 20);
                        } else {
                            clearForReplace(level, at, cur, st);
                        }
                        if (!level.setBlock(at, st, flags)) {
                            continue;
                        }
                        shape.fill(wx - clip.minX(), wy - clip.minY(), wz - clip.minZ());
                        written++;
                        if (beTag != null) {
                            BlockEntity be = level.getBlockEntity(at);
                            if (be != null && dataFits(be, beTag, st, pal[idx])) {
                                loadBlockEntity(be, beTag.copy(), d.loot(), overrides,
                                        new BlockPos(loc[0], ly, loc[1]), Mix.mix(seed, lin, Mix.C_LOOT),
                                        level.registryAccess());
                                if (live) {
                                    be.setChanged();
                                }
                            }
                        }
                    } finally {
                        if (rec != null) {
                            rec.after(at);
                        }
                    }
                }
            }
        }

        // ---- 5 地基 ----
        FoundationMode fmode = terrain.foundation().mode();
        if (fmode != FoundationMode.NONE) {
            int depth = Math.max(0, terrain.foundation().maxDepth());
            int limit = Math.max(d.groundDelta(), 0);
            BlockState fixedBlock = null;
            if (fmode == FoundationMode.BLOCK) {
                ResourceLocation id = terrain.foundation().block();
                Block b = BuiltInRegistries.BLOCK.containsKey(id) ? BuiltInRegistries.BLOCK.get(id) : Blocks.COBBLESTONE;
                fixedBlock = b.defaultBlockState();
                if (fixedBlock.isAir() || fixedBlock.hasBlockEntity()) {
                    fixedBlock = Blocks.COBBLESTONE.defaultBlockState();
                }
            }
            int[] fill = new int[depth];
            for (int wz = clip.minZ(); wz <= clip.maxZ(); wz++) {
                for (int wx = clip.minX(); wx <= clip.maxX(); wx++) {
                    Transforms.inverse(wx - origin.getX(), wz - origin.getZ(), sx, sz, rot, mir, loc);
                    int cmin = t.colMin(loc[0], loc[1]);
                    if (cmin < 0 || cmin > limit) {
                        continue;
                    }
                    int bottom = origin.getY() + cmin;
                    int count = 0;
                    BlockState ground = null;
                    for (int y = bottom - 1; y >= Math.max(bottom - depth, area.minY()); y--) {
                        BlockState s = level.getBlockState(pos.set(wx, y, wz));
                        if (s.blocksMotion() && !s.canBeReplaced()) {
                            ground = s;
                            break;
                        }
                        fill[count++] = y;
                    }
                    if (ground == null || count == 0) {
                        continue;
                    }
                    BlockState material = switch (fmode) {
                        case TERRAIN -> terrainMaterial(ground);
                        case STRUCTURE -> structureMaterial(pal[t.indexAt(loc[0], cmin, loc[1])], t.missing(
                                t.indexAt(loc[0], cmin, loc[1])));
                        default -> fixedBlock;
                    };
                    for (int i = 0; i < count; i++) {
                        pos.set(wx, fill[i], wz);
                        BlockState s = level.getBlockState(pos);
                        if (rec != null) {
                            rec.before(pos);
                        }
                        try {
                            clearForReplace(level, pos, s, material);
                            level.setBlock(live ? pos.immutable() : pos, material, flags);
                        } finally {
                            if (rec != null) {
                                rec.after(pos);
                            }
                        }
                        founded++;
                    }
                }
            }
        }

        // ---- 6 边缘形状 ----
        if (written > 0) {
            if (rec == null) {
                StructureTemplate.updateShapeAtEdge(level, flags, shape, clip.minX(), clip.minY(), clip.minZ());
            } else {
                updateShapeAtEdge(level, flags, shape, clip.minX(), clip.minY(), clip.minZ(), rec);
            }
        }

        // ---- 7 实体 ----
        int entities = 0;
        EntityMode emode = d.entities().mode();
        if (emode != EntityMode.NONE && !t.entities().isEmpty()) {
            double[] v = new double[2];
            int[] rl = new int[2];
            String dim = level.getLevel().dimension().location().toString();
            // 实体 NBT 里记成相对坐标的家 / 蜂巢等（6.2 第 5 步）：和方块同一套变换
            EntityCoords.Mapper toWorld = xyz -> {
                Transforms.forward(xyz[0], xyz[2], sx, sz, rot, mir, rl);
                xyz[0] = origin.getX() + rl[0];
                xyz[1] = origin.getY() + xyz[1];
                xyz[2] = origin.getZ() + rl[1];
            };
            for (SwTemplate.EntityInfo info : t.entities()) {
                Transforms.forward(info.blockPos().getX(), info.blockPos().getZ(), sx, sz, rot, mir, loc);
                int bx = origin.getX() + loc[0];
                int by = origin.getY() + info.blockPos().getY();
                int bz = origin.getZ() + loc[1];
                if (!clip.isInside(bx, by, bz)) {
                    continue;
                }
                Transforms.forwardVec(info.pos().x, info.pos().z, sx, sz, rot, mir, v);
                Vec3 at = new Vec3(origin.getX() + v[0], origin.getY() + info.pos().y, origin.getZ() + v[1]);
                Entity e = spawnEntity(level, info.nbt(), at, rot, mir, emode == EntityMode.REFRESH,
                        d.entities().persistent(), toWorld, dim);
                if (e != null) {
                    entities++;
                    if (spawned != null) {
                        e.getSelfAndPassengers().forEach(spawned);
                    }
                }
            }
        }
        return new Stats(written, cleared, founded, entities);
    }

    /**
     * 原样摆出（编辑用，设计 17.6）：不跑完整度、老化、替换、忽略规则，不清头顶、不补地基，空气一律写成空气，
     * 方块实体的 NBT 原样载入（不抽战利品），模板里的空位放结构空位方块，拼图方块和结构方块照放。
     * 这样摆出来的东西再框选抓回去，和原模板逐格一样。实体照放，不重新初始化，标成不消失。
     */
    public static Stats placeRaw(SwTemplate t, PieceData d, WorldGenLevel level, BoundingBox area, int flags,
                                 @Nullable Consumer<Entity> spawned, @Nullable Recorder rec) {
        BoundingBox clip = clip(d.box(), area);
        if (clip == null) {
            return Stats.NONE;
        }
        boolean live = (flags & Block.UPDATE_KNOWN_SHAPE) != 0;
        int sx = t.sizeX();
        int sz = t.sizeZ();
        Rotation rot = d.rotation();
        Mirror mir = d.mirror();
        BlockPos origin = d.origin();
        BlockState[] pal = t.palette(rot, mir);
        BlockState voidState = Blocks.STRUCTURE_VOID.defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int[] loc = new int[2];
        int written = 0;
        BitSetDiscreteVoxelShape shape = new BitSetDiscreteVoxelShape(clip.getXSpan(), clip.getYSpan(),
                clip.getZSpan());
        for (int wy = clip.minY(); wy <= clip.maxY(); wy++) {
            int ly = wy - origin.getY();
            for (int wz = clip.minZ(); wz <= clip.maxZ(); wz++) {
                for (int wx = clip.minX(); wx <= clip.maxX(); wx++) {
                    Transforms.inverse(wx - origin.getX(), wz - origin.getZ(), sx, sz, rot, mir, loc);
                    int lin = t.linear(loc[0], ly, loc[1]);
                    int idx = t.indexAt(lin);
                    BlockState st;
                    if (idx == SwTemplate.VOID || t.state(idx).is(Blocks.STRUCTURE_VOID)) {
                        st = voidState;
                    } else if (t.missing(idx)) {
                        // 缺模组的方块放不出来，那一格留着原样
                        continue;
                    } else {
                        st = pal[idx];
                    }
                    pos.set(wx, wy, wz);
                    BlockState cur = level.getBlockState(pos);
                    CompoundTag beTag = st == voidState ? null : t.blockEntityAt(lin);
                    if (cur == st && beTag == null && !cur.hasBlockEntity()) {
                        continue;
                    }
                    BlockPos at = pos.immutable();
                    if (rec != null) {
                        rec.before(at);
                    }
                    try {
                        if (beTag != null) {
                            clearForReplace(level, at, cur, Blocks.BARRIER.defaultBlockState());
                            level.setBlock(at, Blocks.BARRIER.defaultBlockState(), 20);
                        } else {
                            clearForReplace(level, at, cur, st);
                        }
                        if (level.setBlock(at, st, flags)) {
                            shape.fill(wx - clip.minX(), wy - clip.minY(), wz - clip.minZ());
                            written++;
                            if (beTag != null) {
                                BlockEntity be = level.getBlockEntity(at);
                                if (be != null) {
                                    be.loadWithComponents(beTag.copy(), level.registryAccess());
                                    if (live) {
                                        be.setChanged();
                                    }
                                }
                            }
                        }
                    } finally {
                        if (rec != null) {
                            rec.after(at);
                        }
                    }
                }
            }
        }
        if (written > 0) {
            if (rec == null) {
                StructureTemplate.updateShapeAtEdge(level, flags, shape, clip.minX(), clip.minY(), clip.minZ());
            } else {
                updateShapeAtEdge(level, flags, shape, clip.minX(), clip.minY(), clip.minZ(), rec);
            }
        }
        int entities = 0;
        if (!t.entities().isEmpty()) {
            double[] v = new double[2];
            int[] rl = new int[2];
            String dim = level.getLevel().dimension().location().toString();
            EntityCoords.Mapper toWorld = xyz -> {
                Transforms.forward(xyz[0], xyz[2], sx, sz, rot, mir, rl);
                xyz[0] = origin.getX() + rl[0];
                xyz[1] = origin.getY() + xyz[1];
                xyz[2] = origin.getZ() + rl[1];
            };
            for (SwTemplate.EntityInfo info : t.entities()) {
                Transforms.forward(info.blockPos().getX(), info.blockPos().getZ(), sx, sz, rot, mir, loc);
                int bx = origin.getX() + loc[0];
                int by = origin.getY() + info.blockPos().getY();
                int bz = origin.getZ() + loc[1];
                if (!clip.isInside(bx, by, bz)) {
                    continue;
                }
                Transforms.forwardVec(info.pos().x, info.pos().z, sx, sz, rot, mir, v);
                Vec3 at = new Vec3(origin.getX() + v[0], origin.getY() + info.pos().y, origin.getZ() + v[1]);
                Entity e = spawnEntity(level, info.nbt(), at, rot, mir, false, true, toWorld, dim);
                if (e != null) {
                    entities++;
                    if (spawned != null) {
                        e.getSelfAndPassengers().forEach(spawned);
                    }
                }
            }
        }
        return new Stats(written, 0, 0, entities);
    }

    /** 照抄 StructureTemplate.updateShapeAtEdge，只是每次改方块前后报给 rec。 */
    private static void updateShapeAtEdge(WorldGenLevel level, int flags, BitSetDiscreteVoxelShape shape, int x, int y,
                                          int z, Recorder rec) {
        shape.forAllFaces((dir, fx, fy, fz) -> {
            BlockPos a = new BlockPos(x + fx, y + fy, z + fz);
            BlockPos b = a.relative(dir);
            BlockState sa = level.getBlockState(a);
            BlockState sb = level.getBlockState(b);
            BlockState na = sa.updateShape(dir, sb, level, a, b);
            if (sa != na) {
                rec.beforeShape(a);
                try {
                    edgeSet(level, a, sa, na, flags & -2);
                } finally {
                    rec.after(a);
                }
            }
            BlockState nb = sb.updateShape(dir.getOpposite(), na, level, b, a);
            if (sb != nb) {
                rec.beforeShape(b);
                try {
                    edgeSet(level, b, sb, nb, flags & -2);
                } finally {
                    rec.after(b);
                }
            }
        });
    }

    // 形状更新把方块换成了别的（挂墙的容器没了支撑之类）：先清掉方块实体，不然 onRemove 把东西掉一地，撤销又从快照还原一份
    private static void edgeSet(WorldGenLevel level, BlockPos p, BlockState from, BlockState to, int flags) {
        if (!to.is(from.getBlock())) {
            clearForReplace(level, p, from, to);
        }
        level.setBlock(p, to, flags);
    }

    /**
     * 方块实体照原版：load 一份拷贝，load 之前按这个容器的有效模式改 NBT（设计 15.3）。有单设看单设，没有跟整体。
     * 能用战利品表的容器：keep 保留原内容、有表的补一个确定性的种子；table 去掉物品改用战利品表；empty 去掉物品和表。
     * 只有物品的容器（熔炉、书架、模组机器……）：整体设置管不到，只有单设成 empty 时去掉物品，别的都原样。
     */
    static void loadBlockEntity(BlockEntity be, CompoundTag nbt, StructureEntry.LootRules loot,
                                Map<BlockPos, StructureEntry.LootOverride> overrides, BlockPos local, long lootSeed,
                                HolderLookup.Provider registries) {
        StructureEntry.LootOverride o = overrides.get(local);
        LootMode mode = loot.modeFor(o);
        // 按接口判：1.21 的装饰陶罐能带战利品表，但不继承 RandomizableContainerBlockEntity
        if (be instanceof RandomizableContainer container) {
            switch (mode) {
                case KEEP -> {
                    if (nbt.contains(RandomizableContainer.LOOT_TABLE_TAG)) {
                        nbt.putLong(RandomizableContainer.LOOT_TABLE_SEED_TAG, lootSeed);
                    }
                    be.loadWithComponents(nbt, registries);
                }
                case TABLE -> {
                    stripLoot(nbt);
                    be.loadWithComponents(nbt, registries);
                    container.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, loot.tableFor(o)), lootSeed);
                }
                default -> {
                    stripLoot(nbt);
                    be.loadWithComponents(nbt, registries);
                }
            }
            return;
        }
        if (o != null && o.mode() == LootMode.EMPTY) {
            nbt.remove("Items");
        }
        be.loadWithComponents(nbt, registries);
    }

    /**
     * 替换规则换了方块时，原数据只在方块实体类型没变时载入（橡木告示牌换白桦告示牌照留）；
     * 类型变了还照载，告示牌上的 Command 之类的键就会进到命令方块这种新方块实体里。
     */
    static boolean dataFits(BlockEntity be, CompoundTag tag, BlockState placed, BlockState template) {
        if (placed.getBlock() == template.getBlock()) {
            return true;
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
        return id != null && id.equals(BlockEntityType.getKey(be.getType()));
    }

    private static void stripLoot(CompoundTag nbt) {
        nbt.remove("Items");
        // 装饰陶罐的物品存在 item 键
        nbt.remove("item");
        nbt.remove(RandomizableContainer.LOOT_TABLE_TAG);
        nbt.remove(RandomizableContainer.LOOT_TABLE_SEED_TAG);
    }

    /** 地基取当地地面：草 / 灰化土 / 菌丝 / 土径 → 泥土，沙 → 砂岩，红沙 → 红砂岩，其它会下落的 → 石头，其余照原块。 */
    static BlockState terrainMaterial(BlockState ground) {
        Block b = ground.getBlock();
        if (b == Blocks.GRASS_BLOCK || b == Blocks.PODZOL || b == Blocks.MYCELIUM || b == Blocks.DIRT_PATH) {
            return Blocks.DIRT.defaultBlockState();
        }
        if (b == Blocks.SAND) {
            return Blocks.SANDSTONE.defaultBlockState();
        }
        if (b == Blocks.RED_SAND) {
            return Blocks.RED_SANDSTONE.defaultBlockState();
        }
        if (b instanceof FallingBlock) {
            return Blocks.STONE.defaultBlockState();
        }
        BlockState s = b.defaultBlockState();
        return s.hasBlockEntity() ? Blocks.STONE.defaultBlockState() : s;
    }

    /** 地基用这一列最底下的结构方块；不是完整实心的（台阶、栅栏、空气……）换圆石。 */
    static BlockState structureMaterial(BlockState bottom, boolean missing) {
        if (missing || bottom.isAir() || bottom.hasBlockEntity() || bottom.is(Blocks.STRUCTURE_VOID)
                || !bottom.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
            return Blocks.COBBLESTONE.defaultBlockState();
        }
        if (bottom.hasProperty(BlockStateProperties.WATERLOGGED)) {
            bottom = bottom.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        return bottom;
    }

    /** 照原版 StructureTemplate.addEntitiesToWorld：去掉 UUID、转朝向，refresh 时重新初始化。 */
    @Nullable
    private static Entity spawnEntity(WorldGenLevel level, CompoundTag src, Vec3 at, Rotation rot, Mirror mir,
                                      boolean refresh, boolean persistent, EntityCoords.Mapper toWorld,
                                      String dim) {
        CompoundTag nbt = src.copy();
        EntityCoords.toWorld(nbt, toWorld, dim);
        resetRider(nbt, at, 0);
        Entity e;
        try {
            // 原版模板用的 EntityType.create 不读 Passengers，骑着的生物会丢；这里连乘客一起读
            boolean[] root = {true};
            e = EntityType.loadEntityRecursive(nbt, level.getLevel(), x -> {
                if (root[0]) {
                    root[0] = false;
                    return x;
                }
                // 抓取时只按规则筛了根实体，骑着的掉落物、刷怪笼刷出的怪之类这里补筛，连它上面的乘客一起不放
                return RegionCapturer.acceptRider(x) ? x : null;
            });
        } catch (Exception ex) {
            return null;
        }
        if (e == null) {
            return null;
        }
        for (Entity part : e.getSelfAndPassengers().toList()) {
            float yaw = part.rotate(rot);
            yaw += part.mirror(mir) - part.getYRot();
            part.moveTo(at.x, at.y, at.z, yaw, part.getXRot());
            if (part instanceof Mob mob) {
                // 乘客跑 finalizeSpawn 可能另找坐骑或自己再生一只骑乘（小僵尸骑鸡），只给根实体跑
                if (refresh && part == e) {
                    mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(at)),
                            MobSpawnType.STRUCTURE, null);
                }
                if (persistent) {
                    mob.setPersistenceRequired();
                }
            }
        }
        level.addFreshEntityWithPassengers(e);
        return e;
    }

    /**
     * 乘客的 Pos 还是抓取时的世界坐标，先放到载具这里（载具 tick 时会摆正）；UUID 全去掉，同一结构放两次不撞号。
     * 超过层数的乘客整个删掉：loadEntityRecursive 不限层，留着就会带着原来的 UUID 放出去。
     */
    private static void resetRider(CompoundTag nbt, Vec3 at, int depth) {
        ListTag p = new ListTag();
        p.add(DoubleTag.valueOf(at.x));
        p.add(DoubleTag.valueOf(at.y));
        p.add(DoubleTag.valueOf(at.z));
        nbt.put("Pos", p);
        nbt.remove("UUID");
        if (depth >= MAX_RIDER_DEPTH) {
            nbt.remove("Passengers");
        } else if (nbt.contains("Passengers", Tag.TAG_LIST)) {
            ListTag riders = nbt.getList("Passengers", Tag.TAG_COMPOUND);
            for (int i = 0; i < riders.size(); i++) {
                resetRider(riders.getCompound(i), at, depth + 1);
            }
        }
    }
}
