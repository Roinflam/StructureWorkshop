package pers.roinflam.structworkshop.library;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.TemplateMeta;

/**
 * Sponge .schem（v2、v3）导入（设计 6.6）。根下有 Schematic 子标签的是 v3，否则根本身就是 v2。
 * Width / Height / Length 对应 X / Y / Z；方块数据是 LEB128 无符号 varint，索引 x + z*W + y*W*L。
 * Offset、WEOffset 不管，以最小角为原点。调色板字符串拆成 {Name, Properties}，旧版本走 BLOCK_STATE 升级。
 */
public final class SchemImporter {
    private SchemImporter() {
    }

    public static NbtImporter.Imported read(Path file, boolean stripCommandBlocks, String author)
            throws IOException, NbtImporter.ImportException {
        return parse(NbtImporter.readTag(file), stripCommandBlocks, author);
    }

    public static NbtImporter.Imported parse(CompoundTag root, boolean stripCommandBlocks, String author)
            throws NbtImporter.ImportException {
        boolean v3 = root.contains("Schematic", Tag.TAG_COMPOUND);
        CompoundTag s = v3 ? root.getCompound("Schematic") : root;
        int dv = s.contains("DataVersion", Tag.TAG_ANY_NUMERIC) ? s.getInt("DataVersion") : 1343;
        int cur = NbtImporter.currentDataVersion();
        if (dv > cur) {
            throw new NbtImporter.ImportException("msg.import_newer", String.valueOf(dv), String.valueOf(cur));
        }
        int w = s.getShort("Width") & 0xffff, h = s.getShort("Height") & 0xffff, l = s.getShort("Length") & 0xffff;
        NbtImporter.checkSize(w, h, l);
        CompoundTag paletteTag;
        byte[] data;
        ListTag beList;
        if (v3) {
            CompoundTag blocks = s.getCompound("Blocks");
            paletteTag = blocks.getCompound("Palette");
            data = blocks.getByteArray("Data");
            beList = blocks.getList("BlockEntities", Tag.TAG_COMPOUND);
        } else {
            paletteTag = s.getCompound("Palette");
            data = s.getByteArray("BlockData");
            beList = s.getList("BlockEntities", Tag.TAG_COMPOUND);
        }
        if (paletteTag.isEmpty()) {
            throw new NbtImporter.ImportException("msg.import_bad_file", "Palette");
        }
        Map<Integer, NbtImporter.PaletteSlot> slots = new HashMap<>();
        for (String key : paletteTag.getAllKeys()) {
            CompoundTag entry = NbtImporter.fixState(splitState(key), dv);
            slots.put(paletteTag.getInt(key), NbtImporter.slot(entry));
        }
        Map<Long, CompoundTag> bes = new HashMap<>();
        for (int i = 0; i < beList.size(); i++) {
            CompoundTag bt = beList.getCompound(i);
            int[] pos = bt.getIntArray("Pos");
            if (pos.length != 3) {
                continue;
            }
            CompoundTag body = v3 && bt.contains("Data", Tag.TAG_COMPOUND) ? bt.getCompound("Data").copy() : bt.copy();
            body.remove("Pos");
            body.remove("Id");
            body.remove("Data");
            String id = bt.getString("Id");
            if (id.isEmpty()) {
                id = body.getString("id");
            }
            body.putString("id", id);
            body = NbtImporter.fix(References.BLOCK_ENTITY, body, dv);
            bes.put(BlockPos.asLong(pos[0], pos[1], pos[2]), body);
        }
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(w, h, l));
        int stripped = 0;
        int index = 0;
        int i = 0;
        long total = (long) w * h * l;
        while (i < data.length && index < total) {
            int value = 0;
            int shift = 0;
            while (true) {
                if (i >= data.length) {
                    throw new NbtImporter.ImportException("msg.import_bad_file", "BlockData");
                }
                byte by = data[i++];
                value |= (by & 0x7f) << shift;
                if ((by & 0x80) == 0) {
                    break;
                }
                shift += 7;
                if (shift > 28) {
                    throw new NbtImporter.ImportException("msg.import_bad_file", "BlockData");
                }
            }
            int x = index % w;
            int z = (index / w) % l;
            int y = index / (w * l);
            index++;
            NbtImporter.PaletteSlot slot = slots.get(value);
            if (slot == null) {
                continue;
            }
            stripped += NbtImporter.place(b, x, y, z, slot, bes.get(BlockPos.asLong(x, y, z)), stripCommandBlocks);
        }
        ListTag ents = s.getList("Entities", Tag.TAG_COMPOUND);
        for (int k = 0; k < ents.size(); k++) {
            CompoundTag et = ents.getCompound(k);
            ListTag pos = et.getList("Pos", Tag.TAG_DOUBLE);
            if (pos.size() != 3) {
                continue;
            }
            CompoundTag body = et.contains("Data", Tag.TAG_COMPOUND) ? et.getCompound("Data").copy() : et.copy();
            body.remove("Data");
            String id = et.getString("Id");
            body.remove("Id");
            if (!id.isEmpty()) {
                body.putString("id", id);
            }
            body.remove("UUID");
            body = NbtImporter.fix(References.ENTITY_TREE, body, dv);
            if (stripCommandBlocks) {
                if (CommandStrip.isCommandEntity(body)) {
                    stripped++;
                    continue;
                }
                CommandStrip.cleanEntity(body);
            }
            Vec3 v = new Vec3(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
            b.entity(new SwTemplate.EntityInfo(v, BlockPos.containing(v), body));
        }
        b.meta(new TemplateMeta(author, Instant.now(), ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                BlockPos.ZERO, List.of()));
        return new NbtImporter.Imported(b.build(), stripped, new ArrayList<>());
    }

    /** "ns:id[k=v,k2=v2]" 拆成 {Name, Properties}。 */
    static CompoundTag splitState(String s) {
        CompoundTag out = new CompoundTag();
        int br = s.indexOf('[');
        String name = br < 0 ? s : s.substring(0, br);
        out.putString("Name", name.contains(":") ? name : "minecraft:" + name);
        if (br >= 0 && s.endsWith("]")) {
            CompoundTag props = new CompoundTag();
            for (String kv : s.substring(br + 1, s.length() - 1).split(",")) {
                int eq = kv.indexOf('=');
                if (eq > 0) {
                    props.putString(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim());
                }
            }
            if (!props.isEmpty()) {
                out.put("Properties", props);
            }
        }
        return out;
    }
}
