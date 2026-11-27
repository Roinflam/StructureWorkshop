package pers.roinflam.structworkshop.template;

import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.DSL;
import com.mojang.serialization.Dynamic;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import javax.annotation.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * .swt 模板文件的读写：gzip 压缩的 NBT，调色板 + 位压缩索引（设计 4.3）。
 *
 * <p>哈希是解压后整段 NBT 字节的 SHA-1 取前 64 位，写成 16 位小写十六进制。只在写出时算一次，
 * 之后谁也不重写这个文件，所以哈希永远和文件对得上。
 */
public final class SwTemplateIO {
    /** 读取时解压后的字节上限，防坏文件。 */
    private static final long MAX_INFLATED = 2048L << 20;
    /** 体积上限，等于配置里 selection.maxVolume 的最大值。 */
    private static final long MAX_VOLUME = 1_073_741_824L;

    private SwTemplateIO() {
    }

    public record Written(byte[] gzip, String hash) {
    }

    public static Written write(SwTemplate t) throws IOException {
        CompoundTag root = new CompoundTag();
        root.putInt("SwFormat", SwIds.TEMPLATE_FORMAT);
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        root.putIntArray("Size", new int[]{t.sizeX(), t.sizeY(), t.sizeZ()});

        ListTag palette = new ListTag();
        for (int i = 0; i < t.paletteSize(); i++) {
            palette.add(t.paletteEntry(i));
        }
        root.put("Palette", palette);
        root.put("Blocks", new LongArrayTag(t.rawBlocks().clone()));

        ListTag bes = new ListTag();
        int[] keys = t.blockEntities().keySet().toIntArray();
        Arrays.sort(keys);
        for (int lin : keys) {
            int x = lin % t.sizeX();
            int z = (lin / t.sizeX()) % t.sizeZ();
            int y = lin / (t.sizeX() * t.sizeZ());
            CompoundTag e = new CompoundTag();
            e.putIntArray("Pos", new int[]{x, y, z});
            e.put("Nbt", t.blockEntityAt(lin).copy());
            bes.add(e);
        }
        root.put("BlockEntities", bes);

        ListTag ents = new ListTag();
        for (SwTemplate.EntityInfo info : t.entities()) {
            CompoundTag e = new CompoundTag();
            ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(info.pos().x));
            pos.add(DoubleTag.valueOf(info.pos().y));
            pos.add(DoubleTag.valueOf(info.pos().z));
            e.put("Pos", pos);
            e.putIntArray("BlockPos", new int[]{info.blockPos().getX(), info.blockPos().getY(), info.blockPos().getZ()});
            e.put("Nbt", info.nbt().copy());
            ents.add(e);
        }
        root.put("Entities", ents);

        TemplateMeta m = t.meta();
        CompoundTag meta = new CompoundTag();
        meta.putString("Author", m.author());
        meta.putLong("Created", m.created().toEpochMilli());
        CompoundTag source = new CompoundTag();
        source.putString("Dim", m.sourceDim().toString());
        source.putIntArray("Min", new int[]{m.sourceMin().getX(), m.sourceMin().getY(), m.sourceMin().getZ()});
        meta.put("Source", source);
        meta.putLong("NonAir", t.nonAirCount());
        ListTag missing = new ListTag();
        for (String n : m.missingBlocks()) {
            missing.add(StringTag.valueOf(n));
        }
        meta.put("MissingBlocks", missing);
        root.put("Meta", meta);

        ByteArrayOutputStream raw = new ByteArrayOutputStream(Math.max(1024, t.rawBlocks().length * 8 + 4096));
        try (DataOutputStream out = new DataOutputStream(raw)) {
            NbtIo.write(root, out);
        }
        byte[] bytes = raw.toByteArray();
        String hash = hashBytes(bytes);
        ByteArrayOutputStream gz = new ByteArrayOutputStream(bytes.length / 2 + 64);
        try (GZIPOutputStream g = new GZIPOutputStream(gz)) {
            g.write(bytes);
        }
        return new Written(gz.toByteArray(), hash);
    }

    public static SwTemplate read(Path file) throws IOException {
        return read(Files.readAllBytes(file));
    }

    /** 读模板：版本比当前新就拒绝，旧的走 DataFixer 升级；调色板里不认识的方块标 missing，不会变成空气。 */
    public static SwTemplate read(byte[] gzip) throws IOException {
        return read(gzip, null);
    }

    /** 同 {@link #read(byte[])}，顺带交出文件里写的 DataVersion（没写或不是数字时给 -1），升级前取。 */
    public static SwTemplate read(byte[] gzip, @Nullable IntConsumer dataVersion) throws IOException {
        byte[] bytes = inflate(gzip);
        String hash = hashBytes(bytes);
        CompoundTag root;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            root = NbtIo.read(in, accounter(MAX_INFLATED));
        }
        if (dataVersion != null) {
            dataVersion.accept(root.contains("DataVersion", Tag.TAG_ANY_NUMERIC) ? root.getInt("DataVersion") : -1);
        }
        try {
            return parse(root, hash);
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("bad template: " + e.getMessage(), e);
        }
    }

    /** 只解压、读出 NBT，不建模板（探测缺失方块只看调色板和方块数据，见设计 15.9 的 3-14）。 */
    public static CompoundTag readRoot(byte[] gzip) throws IOException {
        byte[] bytes = inflate(gzip);
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            return NbtIo.read(in, accounter(MAX_INFLATED));
        } catch (RuntimeException e) {
            throw new IOException("bad template: " + e.getMessage(), e);
        }
    }

    /**
     * 读 NBT 用的计量器，超过 limit 字节就抛错。自己计数而不是 {@code new NbtAccounter(limit)}：
     * 有的模组（如 kineticcore 的网络限制）会把所有非「不限」的计量器上限改成几 MB，大模板就读不回来了。
     */
    public static NbtAccounter accounter(long limit) {
        return new NbtAccounter(0L, 512) {
            private long used;

            @Override
            public void accountBytes(long bytes) {
                used += bytes;
                if (used > limit) {
                    throw new TooLargeException(limit);
                }
            }
        };
    }

    public static final class TooLargeException extends RuntimeException {
        public final long limit;

        public TooLargeException(long limit) {
            super("NBT larger than " + limit + " bytes");
            this.limit = limit;
        }
    }

    /** 解压后字节的 SHA-1 前 64 位，16 位小写十六进制。 */
    public static String hashOf(byte[] gzip) throws IOException {
        return hashBytes(inflate(gzip));
    }

    private static byte[] inflate(byte[] gzip) throws IOException {
        try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(gzip))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, gzip.length * 2));
            byte[] buf = new byte[65536];
            long total = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_INFLATED) {
                    throw new IOException("template too large after decompression");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static String hashBytes(byte[] bytes) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(bytes);
            StringBuilder sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(Character.forDigit((d[i] >> 4) & 15, 16)).append(Character.forDigit(d[i] & 15, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- 解析 ----

    private static SwTemplate parse(CompoundTag root, String hash) throws IOException {
        if (!root.contains("SwFormat", Tag.TAG_ANY_NUMERIC) || root.getInt("SwFormat") > SwIds.TEMPLATE_FORMAT
                || root.getInt("SwFormat") < 1) {
            throw new IOException("unsupported template format");
        }
        int current = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        int dataVersion = root.contains("DataVersion", Tag.TAG_ANY_NUMERIC) ? root.getInt("DataVersion") : current;
        if (dataVersion > current) {
            throw new IOException("template was written by a newer game version (" + dataVersion + ")");
        }
        int[] sz = root.getIntArray("Size");
        if (sz.length != 3 || sz[0] < 1 || sz[1] < 1 || sz[2] < 1
                || (long) sz[0] * sz[1] * sz[2] > MAX_VOLUME) {
            throw new IOException("bad template size");
        }
        Vec3i size = new Vec3i(sz[0], sz[1], sz[2]);
        int volume = sz[0] * sz[1] * sz[2];
        DataFixer fixer = DataFixers.getDataFixer();

        ListTag paletteTag = root.getList("Palette", Tag.TAG_COMPOUND);
        int n = paletteTag.size();
        if (n < 1) {
            throw new IOException("empty palette");
        }
        BlockState[] states = new BlockState[n];
        String[] names = new String[n];
        CompoundTag[] missingEntries = new CompoundTag[n];
        boolean[] missing = new boolean[n];
        LinkedHashSet<String> missingNames = new LinkedHashSet<>();
        states[0] = Blocks.STRUCTURE_VOID.defaultBlockState();
        names[0] = "minecraft:structure_void";
        for (int i = 1; i < n; i++) {
            CompoundTag entry = fix(fixer, References.BLOCK_STATE, paletteTag.getCompound(i), dataVersion, current);
            String name = entry.getString("Name");
            ResourceLocation rl = ResourceLocation.tryParse(name);
            names[i] = name;
            if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) {
                states[i] = Blocks.STRUCTURE_VOID.defaultBlockState();
                missingEntries[i] = entry;
                missing[i] = true;
                missingNames.add(name);
            } else {
                states[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry);
            }
        }

        int bits = Math.max(1, Mth.ceillog2(n));
        SimpleBitStorage blocks;
        try {
            blocks = new SimpleBitStorage(bits, volume, root.getLongArray("Blocks"));
        } catch (SimpleBitStorage.InitializationException e) {
            throw new IOException("bad block data: " + e.getMessage(), e);
        }

        Int2ObjectMap<CompoundTag> blockEntities = new Int2ObjectOpenHashMap<>();
        for (Tag raw : root.getList("BlockEntities", Tag.TAG_COMPOUND)) {
            CompoundTag be = (CompoundTag) raw;
            int[] pos = be.getIntArray("Pos");
            if (pos.length != 3 || pos[0] < 0 || pos[1] < 0 || pos[2] < 0 || pos[0] >= sz[0] || pos[1] >= sz[1]
                    || pos[2] >= sz[2]) {
                throw new IOException("block entity outside template");
            }
            CompoundTag nbt = fix(fixer, References.BLOCK_ENTITY, be.getCompound("Nbt"), dataVersion, current);
            blockEntities.put((pos[1] * sz[2] + pos[2]) * sz[0] + pos[0], nbt);
        }

        List<SwTemplate.EntityInfo> entities = new ArrayList<>();
        for (Tag raw : root.getList("Entities", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) raw;
            ListTag p = e.getList("Pos", Tag.TAG_DOUBLE);
            int[] bp = e.getIntArray("BlockPos");
            if (p.size() != 3 || bp.length != 3) {
                throw new IOException("bad entity position");
            }
            CompoundTag raw0 = e.getCompound("Nbt");
            if (dataVersion < EntityCoords.POS_FORMAT_VERSION && current >= EntityCoords.POS_FORMAT_VERSION) {
                EntityCoords.upgradeMarks(raw0);
            }
            // ENTITY_TREE 才会连乘客一起升级（ENTITY 不进 Passengers），原版读结构模板也是这么做的
            CompoundTag nbt = fix(fixer, References.ENTITY_TREE, raw0, dataVersion, current);
            entities.add(new SwTemplate.EntityInfo(new Vec3(p.getDouble(0), p.getDouble(1), p.getDouble(2)),
                    new BlockPos(bp[0], bp[1], bp[2]), nbt));
        }

        TemplateMeta meta = readMeta(root.getCompound("Meta"), missingNames);
        return SwTemplate.assemble(size, states, names, missingEntries, missing, blocks, blockEntities, entities, meta,
                hash);
    }

    private static TemplateMeta readMeta(CompoundTag m, LinkedHashSet<String> missingNames) {
        CompoundTag src = m.getCompound("Source");
        ResourceLocation dim = ResourceLocation.tryParse(src.getString("Dim"));
        int[] min = src.getIntArray("Min");
        BlockPos minPos = min.length == 3 ? new BlockPos(min[0], min[1], min[2]) : BlockPos.ZERO;
        return new TemplateMeta(m.getString("Author"), Instant.ofEpochMilli(m.getLong("Created")),
                dim != null ? dim : ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"), minPos, List.copyOf(missingNames));
    }

    private static CompoundTag fix(DataFixer fixer, DSL.TypeReference type, CompoundTag tag, int from, int to) {
        if (from >= to) {
            return tag;
        }
        Tag fixed = fixer.update(type, new Dynamic<>(NbtOps.INSTANCE, tag), from, to).getValue();
        return fixed instanceof CompoundTag c ? c : tag;
    }
}
