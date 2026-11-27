package pers.roinflam.structworkshop.library;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 导出（设计 6.6）：原版结构 .nbt（含空气，空位不写；给结构方块和数据包用）和 Sponge .schem v2（给创世神用）。
 * 输出都是 gzip 压缩的 NBT 字节，由调用方在 IO 线程上写盘。
 */
public final class Exporters {
    private Exporters() {
    }

    public static byte[] gzip(CompoundTag tag) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag, out);
        return out.toByteArray();
    }

    private static ListTag ints(int... v) {
        ListTag l = new ListTag();
        for (int i : v) {
            l.add(IntTag.valueOf(i));
        }
        return l;
    }

    private static ListTag doubles(double... v) {
        ListTag l = new ListTag();
        for (double d : v) {
            l.add(DoubleTag.valueOf(d));
        }
        return l;
    }

    /**
     * 调色板项：认得的写方块状态，认不得的写原始条目（Name + Properties，设计 15.4「导出」），
     * 对方装了那个模组就是完整的方块，没装就在他那边导入时再处理。
     */
    private static CompoundTag paletteEntry(SwTemplate t, int i) {
        CompoundTag raw = t.missingEntry(i);
        if (raw != null) {
            return raw;
        }
        return NbtUtils.writeBlockState(t.state(i));
    }

    /** 缺失方块在 .schem 调色板里的键：名字[属性=值,…]，属性按键名排序；没有属性就是名字本身。 */
    static String schemKey(SwTemplate t, int i) {
        CompoundTag raw = t.missingEntry(i);
        String name = t.rawName(i);
        if (raw == null || !raw.contains("Properties", Tag.TAG_COMPOUND)) {
            return name;
        }
        CompoundTag props = raw.getCompound("Properties");
        if (props.isEmpty()) {
            return name;
        }
        StringBuilder sb = new StringBuilder(name).append('[');
        boolean first = true;
        for (String k : new java.util.TreeSet<>(props.getAllKeys())) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(k).append('=').append(props.getString(k));
        }
        return sb.append(']').toString();
    }

    /** 原版结构格式。空位不写；调色板 0 号（空位）不进调色板。 */
    public static CompoundTag toNbt(SwTemplate t) {
        CompoundTag root = new CompoundTag();
        int n = t.paletteSize();
        int[] remap = new int[n];
        ListTag palette = new ListTag();
        for (int i = 1; i < n; i++) {
            remap[i] = palette.size();
            palette.add(paletteEntry(t, i));
        }
        ListTag blocks = new ListTag();
        int sx = t.sizeX(), sy = t.sizeY(), sz = t.sizeZ();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int p = t.indexAt(x, y, z);
                    if (p == SwTemplate.VOID) {
                        continue;
                    }
                    CompoundTag b = new CompoundTag();
                    b.put("pos", ints(x, y, z));
                    b.putInt("state", remap[p]);
                    CompoundTag be = t.blockEntityAt(t.linear(x, y, z));
                    if (be != null) {
                        b.put("nbt", be.copy());
                    }
                    blocks.add(b);
                }
            }
        }
        ListTag entities = new ListTag();
        for (SwTemplate.EntityInfo e : t.entities()) {
            CompoundTag c = new CompoundTag();
            c.put("pos", doubles(e.pos().x, e.pos().y, e.pos().z));
            c.put("blockPos", ints(e.blockPos().getX(), e.blockPos().getY(), e.blockPos().getZ()));
            c.put("nbt", e.nbt().copy());
            entities.add(c);
        }
        root.put("size", ints(sx, sy, sz));
        root.put("palette", palette);
        root.put("blocks", blocks);
        root.put("entities", entities);
        return NbtUtils.addCurrentDataVersion(root);
    }

    /** Sponge .schem v2。空位写成空气（.schem 没有「空位」这个概念）。 */
    public static CompoundTag toSchem(SwTemplate t) {
        int sx = t.sizeX(), sy = t.sizeY(), sz = t.sizeZ();
        Map<String, Integer> pal = new LinkedHashMap<>();
        int n = t.paletteSize();
        int[] remap = new int[n];
        for (int i = 0; i < n; i++) {
            String key;
            if (i == SwTemplate.VOID) {
                key = BlockStateParser.serialize(Blocks.AIR.defaultBlockState());
            } else if (t.missing(i)) {
                key = schemKey(t, i);
            } else {
                key = BlockStateParser.serialize(t.state(i));
            }
            remap[i] = pal.computeIfAbsent(key, k -> pal.size());
        }
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        ListTag bes = new ListTag();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int v = remap[t.indexAt(x, y, z)];
                    while ((v & ~0x7f) != 0) {
                        data.write((v & 0x7f) | 0x80);
                        v >>>= 7;
                    }
                    data.write(v);
                }
            }
        }
        Int2ObjectMap<CompoundTag> map = t.blockEntities();
        for (Int2ObjectMap.Entry<CompoundTag> e : map.int2ObjectEntrySet()) {
            int lin = e.getIntKey();
            int x = lin % sx, z = (lin / sx) % sz, y = lin / (sx * sz);
            CompoundTag c = e.getValue().copy();
            String id = c.getString("id");
            c.remove("id");
            c.putIntArray("Pos", new int[]{x, y, z});
            c.putString("Id", id);
            bes.add(c);
        }
        ListTag ents = new ListTag();
        for (SwTemplate.EntityInfo e : t.entities()) {
            CompoundTag c = e.nbt().copy();
            String id = c.getString("id");
            c.remove("id");
            c.put("Pos", doubles(e.pos().x, e.pos().y, e.pos().z));
            c.putString("Id", id);
            ents.add(c);
        }
        CompoundTag palette = new CompoundTag();
        pal.forEach(palette::putInt);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", NbtImporter.currentDataVersion());
        root.putShort("Width", (short) sx);
        root.putShort("Height", (short) sy);
        root.putShort("Length", (short) sz);
        root.putInt("PaletteMax", pal.size());
        root.put("Palette", palette);
        root.putByteArray("BlockData", data.toByteArray());
        root.put("BlockEntities", bes);
        root.put("Entities", ents);
        root.putIntArray("Offset", new int[]{0, 0, 0});
        return root;
    }

    /** 空位以外的格子是不是和另一个模板逐格相同（导出再导入的测试用）。 */
    public static boolean sameBlocks(SwTemplate a, SwTemplate b) {
        if (!a.size().equals(b.size())) {
            return false;
        }
        for (int y = 0; y < a.sizeY(); y++) {
            for (int z = 0; z < a.sizeZ(); z++) {
                for (int x = 0; x < a.sizeX(); x++) {
                    BlockState sa = a.indexAt(x, y, z) == SwTemplate.VOID ? null : a.stateAt(x, y, z);
                    BlockState sb = b.indexAt(x, y, z) == SwTemplate.VOID ? null : b.stateAt(x, y, z);
                    if (sa != sb) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
