package pers.roinflam.structworkshop.library;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 探测用的数数（设计 15.4「网络流程」第 1 步、15.9 的 3-14）：只看调色板和方块数据，数每种缺失方块几格、
 * 非空气几格，不建模板、不升级方块实体和实体、不进模板缓存。认不认得一个方块、命令方块剥不剥，和导入器的判法一致。
 */
final class MissingProbe {
    /** 尺寸、非空气格数（缺失方块也算）、每种缺失方块的格数（按调色板里第一次出现的顺序）。 */
    record Count(int sizeX, int sizeY, int sizeZ, long nonAir, Map<String, Long> missing) {
    }

    private enum Slot { EMPTY, SOLID, MISSING }

    private MissingProbe() {
    }

    static Count importFile(Path file, String kind, boolean strip) throws IOException, NbtImporter.ImportException {
        CompoundTag root = NbtImporter.readTag(file);
        return kind.equals("nbt") ? nbt(root, strip) : schem(root, strip);
    }

    static Count swt(Path file) throws IOException {
        CompoundTag root = SwTemplateIO.readRoot(Files.readAllBytes(file));
        if (root.getInt("SwFormat") < 1 || root.getInt("SwFormat") > SwIds.TEMPLATE_FORMAT) {
            throw new IOException("unsupported template format");
        }
        int cur = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        int dv = root.contains("DataVersion", Tag.TAG_ANY_NUMERIC) ? root.getInt("DataVersion") : cur;
        int[] sz = root.getIntArray("Size");
        if (sz.length != 3 || sz[0] < 1 || sz[1] < 1 || sz[2] < 1 || (long) sz[0] * sz[1] * sz[2] > Integer.MAX_VALUE) {
            throw new IOException("bad template size");
        }
        ListTag pal = root.getList("Palette", Tag.TAG_COMPOUND);
        if (pal.isEmpty()) {
            throw new IOException("empty palette");
        }
        int n = pal.size();
        Slot[] slots = new Slot[n];
        String[] names = new String[n];
        slots[0] = Slot.EMPTY;
        for (int i = 1; i < n; i++) {
            CompoundTag e = NbtImporter.fixState(pal.getCompound(i), dv);
            names[i] = e.getString("Name");
            slots[i] = classify(e, false);
        }
        int volume = sz[0] * sz[1] * sz[2];
        SimpleBitStorage blocks;
        try {
            blocks = new SimpleBitStorage(Math.max(1, Mth.ceillog2(n)), volume, root.getLongArray("Blocks"));
        } catch (SimpleBitStorage.InitializationException e) {
            throw new IOException("bad block data: " + e.getMessage(), e);
        }
        long[] perSlot = new long[n];
        for (int i = 0; i < volume; i++) {
            int idx = blocks.get(i);
            if (idx >= n) {
                throw new IOException("palette index out of range: " + idx);
            }
            perSlot[idx]++;
        }
        return tally(sz[0], sz[1], sz[2], slots, names, perSlot);
    }

    static Count nbt(CompoundTag root, boolean strip) throws NbtImporter.ImportException {
        int dv = NbtUtils.getDataVersion(root, 500);
        if (dv > NbtImporter.currentDataVersion()) {
            throw new NbtImporter.ImportException("msg.import_newer", String.valueOf(dv),
                    String.valueOf(NbtImporter.currentDataVersion()));
        }
        ListTag size = root.getList("size", Tag.TAG_INT);
        if (size.size() != 3) {
            throw new NbtImporter.ImportException("msg.import_bad_file", "size");
        }
        int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
        NbtImporter.checkSize(sx, sy, sz);
        ListTag palette;
        if (root.contains("palettes", Tag.TAG_LIST)) {
            ListTag palettes = root.getList("palettes", Tag.TAG_LIST);
            if (palettes.isEmpty()) {
                throw new NbtImporter.ImportException("msg.import_bad_file", "palettes");
            }
            palette = palettes.getList(0);
        } else {
            palette = root.getList("palette", Tag.TAG_COMPOUND);
        }
        int n = palette.size();
        Slot[] slots = new Slot[n];
        String[] names = new String[n];
        for (int i = 0; i < n; i++) {
            CompoundTag e = NbtImporter.fixState(palette.getCompound(i), dv);
            names[i] = e.getString("Name");
            slots[i] = classify(e, strip);
        }
        long[] perSlot = new long[n];
        ListTag blocks = root.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag bt = blocks.getCompound(i);
            ListTag pos = bt.getList("pos", Tag.TAG_INT);
            int state = bt.getInt("state");
            if (pos.size() != 3 || state < 0 || state >= n) {
                continue;
            }
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            if (x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz) {
                perSlot[state]++;
            }
        }
        return tally(sx, sy, sz, slots, names, perSlot);
    }

    static Count schem(CompoundTag root, boolean strip) throws NbtImporter.ImportException {
        boolean v3 = root.contains("Schematic", Tag.TAG_COMPOUND);
        CompoundTag s = v3 ? root.getCompound("Schematic") : root;
        int dv = s.contains("DataVersion", Tag.TAG_ANY_NUMERIC) ? s.getInt("DataVersion") : 1343;
        int cur = NbtImporter.currentDataVersion();
        if (dv > cur) {
            throw new NbtImporter.ImportException("msg.import_newer", String.valueOf(dv), String.valueOf(cur));
        }
        int w = s.getShort("Width") & 0xffff, h = s.getShort("Height") & 0xffff, l = s.getShort("Length") & 0xffff;
        NbtImporter.checkSize(w, h, l);
        CompoundTag paletteTag = v3 ? s.getCompound("Blocks").getCompound("Palette") : s.getCompound("Palette");
        byte[] data = v3 ? s.getCompound("Blocks").getByteArray("Data") : s.getByteArray("BlockData");
        if (paletteTag.isEmpty()) {
            throw new NbtImporter.ImportException("msg.import_bad_file", "Palette");
        }
        Map<Integer, Integer> slotOf = new HashMap<>();
        Slot[] slots = new Slot[paletteTag.size()];
        String[] names = new String[slots.length];
        int k = 0;
        for (String key : paletteTag.getAllKeys()) {
            CompoundTag e = NbtImporter.fixState(SchemImporter.splitState(key), dv);
            names[k] = e.getString("Name");
            slots[k] = classify(e, strip);
            slotOf.put(paletteTag.getInt(key), k++);
        }
        long[] perSlot = new long[slots.length];
        long total = (long) w * h * l;
        long index = 0;
        int i = 0;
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
            index++;
            Integer slot = slotOf.get(value);
            if (slot != null) {
                perSlot[slot]++;
            }
        }
        return tally(w, h, l, slots, names, perSlot);
    }

    /** 和 {@link NbtImporter#slot}、{@link NbtImporter#place} 一样判：认不得的是缺失，空气、结构空位、被剥的命令方块是空。 */
    private static Slot classify(CompoundTag entry, boolean strip) {
        ResourceLocation id = ResourceLocation.tryParse(entry.getString("Name"));
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
            return Slot.MISSING;
        }
        Block b = BuiltInRegistries.BLOCK.get(id);
        if (b == Blocks.STRUCTURE_VOID) {
            return Slot.EMPTY;
        }
        BlockState st = b.defaultBlockState();
        if (st.isAir() || strip && RegionCapturer.isCommandBlock(st)) {
            return Slot.EMPTY;
        }
        return Slot.SOLID;
    }

    private static Count tally(int sx, int sy, int sz, Slot[] slots, String[] names, long[] perSlot) {
        long nonAir = 0;
        Map<String, Long> missing = new LinkedHashMap<>();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == Slot.EMPTY || perSlot[i] == 0) {
                continue;
            }
            nonAir += perSlot[i];
            if (slots[i] == Slot.MISSING) {
                missing.merge(names[i], perSlot[i], Long::sum);
            }
        }
        return new Count(sx, sy, sz, nonAir, missing);
    }
}
