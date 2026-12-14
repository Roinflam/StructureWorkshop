package pers.roinflam.structworkshop.template;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// 调色板 + 位压缩的方块索引（0 号固定是 structure_void，表示空位），不可变，可以在任意线程共享。
// 索引顺序 (y * sizeZ + z) * sizeX + x。
public final class SwTemplate {
    public static final int VOID = 0;

    private final Vec3i size;
    private final int sx, sy, sz;
    private final BlockState[] states;
    private final String[] rawNames;
    /** 认不出的方块保留原始的调色板条目（Name + Properties），重新写出时原样带回去；认得的是 null。 */
    private final CompoundTag[] missingEntries;
    private final boolean[] missing;
    private final SimpleBitStorage blocks;
    private final Int2ObjectMap<CompoundTag> blockEntities;
    private final List<EntityInfo> entities;
    private final int[] colMin, colMax;
    private final long nonVoid, nonAir;
    private final TemplateMeta meta;
    private final String hash;
    private final long estimatedBytes;
    private final ConcurrentHashMap<Integer, BlockState[]> paletteCache;

    public record EntityInfo(Vec3 pos, BlockPos blockPos, CompoundTag nbt) {
    }

    private SwTemplate(Vec3i size, BlockState[] states, String[] rawNames, CompoundTag[] missingEntries,
                       boolean[] missing, SimpleBitStorage blocks, Int2ObjectMap<CompoundTag> blockEntities,
                       List<EntityInfo> entities, TemplateMeta meta, String hash, int[] colMin, int[] colMax,
                       long nonVoid, long nonAir, long estimatedBytes,
                       ConcurrentHashMap<Integer, BlockState[]> paletteCache) {
        this.size = size;
        this.sx = size.getX();
        this.sy = size.getY();
        this.sz = size.getZ();
        this.states = states;
        this.rawNames = rawNames;
        this.missingEntries = missingEntries;
        this.missing = missing;
        this.blocks = blocks;
        this.blockEntities = blockEntities;
        this.entities = entities;
        this.meta = meta;
        this.hash = hash;
        this.colMin = colMin;
        this.colMax = colMax;
        this.nonVoid = nonVoid;
        this.nonAir = nonAir;
        this.estimatedBytes = estimatedBytes;
        this.paletteCache = paletteCache;
    }

    static SwTemplate assemble(Vec3i size, BlockState[] states, String[] rawNames, CompoundTag[] missingEntries,
                               boolean[] missing, SimpleBitStorage blocks, Int2ObjectMap<CompoundTag> blockEntities,
                               List<EntityInfo> entities, TemplateMeta meta, String hash) {
        int sx = size.getX(), sy = size.getY(), sz = size.getZ();
        int[] colMin = new int[sx * sz];
        int[] colMax = new int[sx * sz];
        Arrays.fill(colMin, -1);
        Arrays.fill(colMax, -1);
        boolean[] air = new boolean[states.length];
        for (int i = 0; i < states.length; i++) {
            air[i] = !missing[i] && states[i].isAir();
        }
        long nonVoid = 0, nonAir = 0;
        int i = 0;
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, i++) {
                    int idx = blocks.get(i);
                    if (idx >= states.length) {
                        throw new IllegalArgumentException("palette index out of range: " + idx);
                    }
                    if (idx != VOID) {
                        nonVoid++;
                        if (!air[idx]) {
                            nonAir++;
                        }
                        int c = x + z * sx;
                        if (colMin[c] < 0) {
                            colMin[c] = y;
                        }
                        colMax[c] = y;
                    }
                }
            }
        }
        long bytes = blocks.getRaw().length * 8L + (long) sx * sz * 8L + states.length * 96L;
        for (CompoundTag t : blockEntities.values()) {
            bytes += t.sizeInBytes() + 48;
        }
        for (EntityInfo e : entities) {
            bytes += e.nbt().sizeInBytes() + 96;
        }
        for (CompoundTag t : missingEntries) {
            if (t != null) {
                bytes += t.sizeInBytes();
            }
        }
        return new SwTemplate(size, states, rawNames, missingEntries, missing, blocks, blockEntities,
                List.copyOf(entities), meta, hash, colMin, colMax, nonVoid, nonAir, bytes, new ConcurrentHashMap<>());
    }

    public Vec3i size() {
        return size;
    }

    public int sizeX() {
        return sx;
    }

    public int sizeY() {
        return sy;
    }

    public int sizeZ() {
        return sz;
    }

    public long volume() {
        return (long) sx * sy * sz;
    }

    public int linear(int x, int y, int z) {
        return (y * sz + z) * sx + x;
    }

    public int paletteSize() {
        return states.length;
    }

    /** 调色板项对应的方块状态；认不出的方块这里是 structure_void（放置时当空位）。 */
    public BlockState state(int paletteIndex) {
        return states[paletteIndex];
    }

    public String rawName(int paletteIndex) {
        return rawNames[paletteIndex];
    }

    public boolean missing(int paletteIndex) {
        return missing[paletteIndex];
    }

    public @Nullable CompoundTag missingEntry(int paletteIndex) {
        return missing[paletteIndex] ? missingEntries[paletteIndex].copy() : null;
    }

    public int indexAt(int linear) {
        return blocks.get(linear);
    }

    public int indexAt(int x, int y, int z) {
        return blocks.get(linear(x, y, z));
    }

    public BlockState stateAt(int x, int y, int z) {
        return states[indexAt(x, y, z)];
    }

    /** 只读；要改先 copy()。 */
    public @Nullable CompoundTag blockEntityAt(int linear) {
        return blockEntities.get(linear);
    }

    public Int2ObjectMap<CompoundTag> blockEntities() {
        return Int2ObjectMaps.unmodifiable(blockEntities);
    }

    public List<EntityInfo> entities() {
        return entities;
    }

    public int colMin(int x, int z) {
        return colMin[x + z * sx];
    }

    public int colMax(int x, int z) {
        return colMax[x + z * sx];
    }

    public long nonVoidCount() {
        return nonVoid;
    }

    public long nonAirCount() {
        return nonAir;
    }

    public TemplateMeta meta() {
        return meta;
    }

    public String hash() {
        return hash;
    }

    public long estimatedBytes() {
        return estimatedBytes;
    }

    /** 变换后的调色板（先镜像再旋转，和原版结构放置一致），按组合缓存。 */
    public BlockState[] palette(Rotation rotation, Mirror mirror) {
        return paletteCache.computeIfAbsent(rotation.ordinal() * 3 + mirror.ordinal(), k -> {
            BlockState[] out = new BlockState[states.length];
            for (int i = 0; i < out.length; i++) {
                out[i] = states[i].mirror(mirror).rotate(rotation);
            }
            return out;
        });
    }

    public SwTemplate withHash(String hash) {
        return new SwTemplate(size, states, rawNames, missingEntries, missing, blocks, blockEntities, entities, meta,
                hash, colMin, colMax, nonVoid, nonAir, estimatedBytes, paletteCache);
    }

    CompoundTag paletteEntry(int paletteIndex) {
        if (missing[paletteIndex]) {
            return missingEntries[paletteIndex].copy();
        }
        return NbtUtils.writeBlockState(states[paletteIndex]);
    }

    long[] rawBlocks() {
        return blocks.getRaw();
    }

    int bits() {
        return blocks.getBits();
    }

    public static Builder builder(Vec3i size) {
        return new Builder(size);
    }

    public static final class Builder {
        private final Vec3i size;
        private final int sx, sy, sz;
        private final int[] idx;
        private final Reference2IntOpenHashMap<BlockState> known = new Reference2IntOpenHashMap<>();
        private final Object2IntOpenHashMap<String> unknown = new Object2IntOpenHashMap<>();
        private final List<BlockState> states = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final List<CompoundTag> missingEntries = new ArrayList<>();
        private final List<Boolean> missingFlags = new ArrayList<>();
        private final Int2ObjectMap<CompoundTag> blockEntities = new Int2ObjectOpenHashMap<>();
        private final List<EntityInfo> entities = new ArrayList<>();
        private TemplateMeta meta = TemplateMeta.EMPTY;

        private Builder(Vec3i size) {
            if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1) {
                throw new IllegalArgumentException("bad template size " + size);
            }
            long vol = (long) size.getX() * size.getY() * size.getZ();
            if (vol > Integer.MAX_VALUE - 8) {
                throw new IllegalArgumentException("template too large: " + vol);
            }
            this.size = size;
            this.sx = size.getX();
            this.sy = size.getY();
            this.sz = size.getZ();
            this.idx = new int[(int) vol];
            known.defaultReturnValue(-1);
            unknown.defaultReturnValue(-1);
            addPalette(Blocks.STRUCTURE_VOID.defaultBlockState(), "minecraft:structure_void", null);
        }

        private int addPalette(BlockState state, String name, @Nullable CompoundTag missingEntry) {
            states.add(state);
            names.add(name);
            missingEntries.add(missingEntry);
            missingFlags.add(missingEntry != null);
            return states.size() - 1;
        }

        private int lin(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
                throw new IndexOutOfBoundsException("(" + x + "," + y + "," + z + ") outside " + size);
            }
            return (y * sz + z) * sx + x;
        }

        public Builder set(int x, int y, int z, BlockState state) {
            int at = lin(x, y, z);
            if (state.is(Blocks.STRUCTURE_VOID)) {
                idx[at] = VOID;
                return this;
            }
            int p = known.getInt(state);
            if (p < 0) {
                p = addPalette(state, net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock())
                        .toString(), null);
                known.put(state, p);
            }
            idx[at] = p;
            return this;
        }

        public Builder setMissing(int x, int y, int z, CompoundTag entry) {
            int at = lin(x, y, z);
            String key = entry.toString();
            int p = unknown.getInt(key);
            if (p < 0) {
                p = addPalette(Blocks.STRUCTURE_VOID.defaultBlockState(), entry.getString("Name"), entry.copy());
                unknown.put(key, p);
            }
            idx[at] = p;
            return this;
        }

        public Builder blockEntity(int x, int y, int z, CompoundTag nbt) {
            blockEntities.put(lin(x, y, z), nbt.copy());
            return this;
        }

        public BlockState stateAt(int x, int y, int z) {
            int p = idx[lin(x, y, z)];
            return missingFlags.get(p) ? Blocks.STRUCTURE_VOID.defaultBlockState() : states.get(p);
        }

        public @Nullable CompoundTag blockEntityAt(int x, int y, int z) {
            return blockEntities.get(lin(x, y, z));
        }

        public Builder clear(int x, int y, int z) {
            int at = lin(x, y, z);
            idx[at] = VOID;
            blockEntities.remove(at);
            return this;
        }

        public Builder entity(EntityInfo entity) {
            entities.add(entity);
            return this;
        }

        public Builder meta(TemplateMeta meta) {
            this.meta = meta;
            return this;
        }

        public SwTemplate build() {
            int n = states.size();
            BlockState[] st = states.toArray(new BlockState[0]);
            String[] nm = names.toArray(new String[0]);
            CompoundTag[] me = missingEntries.toArray(new CompoundTag[0]);
            boolean[] mf = new boolean[n];
            LinkedHashSet<String> missingNames = new LinkedHashSet<>();
            for (int i = 0; i < n; i++) {
                mf[i] = missingFlags.get(i);
                if (mf[i]) {
                    missingNames.add(nm[i]);
                }
            }
            SimpleBitStorage storage = new SimpleBitStorage(Math.max(1, Mth.ceillog2(n)), idx.length);
            for (int i = 0; i < idx.length; i++) {
                if (idx[i] != 0) {
                    storage.set(i, idx[i]);
                }
            }
            TemplateMeta m = meta.withMissingBlocks(List.copyOf(missingNames));
            return assemble(size, st, nm, me, mf, storage, new Int2ObjectOpenHashMap<>(blockEntities), entities, m, "");
        }
    }
}
