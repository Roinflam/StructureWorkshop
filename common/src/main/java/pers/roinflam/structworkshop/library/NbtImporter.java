package pers.roinflam.structworkshop.library;

import com.mojang.serialization.Dynamic;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;
import pers.roinflam.structworkshop.template.TemplateMeta;

/**
 * 原版结构 .nbt 导入（设计 6.6）：数据包、结构方块存的、存档 generated 里的都是这个格式。
 * 先整体过一遍 DataFixer 升级，再自己解析调色板、方块、实体；多套调色板取第 0 套。
 * size 内没写到的位置是空位（原版模板里空气是显式写出来的，语义一致）。命令方块在这里剥掉。
 */
public final class NbtImporter {
    /** 读文件时的 NBT 限额，防坏文件把内存吃光。 */
    public static final long NBT_LIMIT = 256L << 20;

    /** 导入失败：key 是不带前缀的语言键。 */
    public static final class ImportException extends Exception {
        public final String key;
        public final String[] args;

        public ImportException(String key, String... args) {
            super(key);
            this.key = key;
            this.args = args;
        }
    }

    /** 导入结果：模板、剥掉了几个命令方块、提示（比如「有多套调色板，只取了第一套」）。 */
    public record Imported(SwTemplate template, int strippedCommandBlocks, List<String> notes) {
    }

    private NbtImporter() {
    }

    public static int currentDataVersion() {
        return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
    }

    /** 读 NBT 文件：先按 gzip 读，不是 gzip 再按未压缩读。 */
    public static CompoundTag readTag(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            return NbtIo.read(new DataInputStream(in), SwTemplateIO.accounter(NBT_LIMIT));
        } catch (java.util.zip.ZipException notGzip) {
            try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
                return NbtIo.read(new DataInputStream(in), SwTemplateIO.accounter(NBT_LIMIT));
            }
        }
    }

    public static Imported read(Path file, boolean stripCommandBlocks, String author)
            throws IOException, ImportException {
        return parse(readTag(file), stripCommandBlocks, author);
    }

    public static Imported parse(CompoundTag root, boolean stripCommandBlocks, String author) throws ImportException {
        int dv = NbtUtils.getDataVersion(root, 500);
        if (dv > currentDataVersion()) {
            throw new ImportException("msg.import_newer", String.valueOf(dv), String.valueOf(currentDataVersion()));
        }
        CompoundTag tag = dv < currentDataVersion()
                ? DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), root, dv) : root;
        ListTag size = tag.getList("size", Tag.TAG_INT);
        if (size.size() != 3) {
            throw new ImportException("msg.import_bad_file", "size");
        }
        int sx = size.getInt(0), sy = size.getInt(1), sz = size.getInt(2);
        checkSize(sx, sy, sz);
        List<String> notes = new ArrayList<>();
        ListTag palette;
        if (tag.contains("palettes", Tag.TAG_LIST)) {
            ListTag palettes = tag.getList("palettes", Tag.TAG_LIST);
            if (palettes.isEmpty()) {
                throw new ImportException("msg.import_bad_file", "palettes");
            }
            palette = palettes.getList(0);
            if (palettes.size() > 1) {
                notes.add("msg.import_multi_palette");
            }
        } else {
            palette = tag.getList("palette", Tag.TAG_COMPOUND);
        }
        PaletteSlot[] slots = new PaletteSlot[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            slots[i] = slot(palette.getCompound(i));
        }
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(sx, sy, sz));
        int stripped = 0;
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag bt = blocks.getCompound(i);
            ListTag pos = bt.getList("pos", Tag.TAG_INT);
            int state = bt.getInt("state");
            if (pos.size() != 3 || state < 0 || state >= slots.length) {
                continue;
            }
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) {
                continue;
            }
            stripped += place(b, x, y, z, slots[state], bt.contains("nbt", Tag.TAG_COMPOUND)
                    ? bt.getCompound("nbt") : null, stripCommandBlocks);
        }
        ListTag ents = tag.getList("entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < ents.size(); i++) {
            CompoundTag et = ents.getCompound(i);
            ListTag p = et.getList("pos", Tag.TAG_DOUBLE);
            ListTag bp = et.getList("blockPos", Tag.TAG_INT);
            if (p.size() != 3 || !et.contains("nbt", Tag.TAG_COMPOUND)) {
                continue;
            }
            CompoundTag body = et.getCompound("nbt").copy();
            if (stripCommandBlocks) {
                if (CommandStrip.isCommandEntity(body)) {
                    stripped++;
                    continue;
                }
                CommandStrip.cleanEntity(body);
            }
            Vec3 v = new Vec3(p.getDouble(0), p.getDouble(1), p.getDouble(2));
            BlockPos blockPos = bp.size() == 3 ? new BlockPos(bp.getInt(0), bp.getInt(1), bp.getInt(2))
                    : BlockPos.containing(v);
            b.entity(new SwTemplate.EntityInfo(v, blockPos, body));
        }
        b.meta(new TemplateMeta(author, Instant.now(), ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"),
                BlockPos.ZERO, List.of()));
        return new Imported(b.build(), stripped, notes);
    }

    static void checkSize(int sx, int sy, int sz) throws ImportException {
        int max = pers.roinflam.structworkshop.core.SwConfig.SELECTION_MAX_AXIS.get();
        long maxVol = pers.roinflam.structworkshop.core.SwConfig.SELECTION_MAX_VOLUME.get();
        if (sx < 1 || sy < 1 || sz < 1) {
            throw new ImportException("msg.import_bad_file", "size");
        }
        if (sx > max || sy > max || sz > max || (long) sx * sy * sz > maxVol) {
            throw new ImportException("msg.sel_too_big", sx + "×" + sy + "×" + sz, String.valueOf(max));
        }
    }

    /** 调色板的一项：认得的方块给出状态，认不得的留着原始条目（放置时当空位、预览画占位）。 */
    record PaletteSlot(BlockState state, CompoundTag raw, boolean missing) {
    }

    static PaletteSlot slot(CompoundTag entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry.getString("Name"));
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
            return new PaletteSlot(null, entry.copy(), true);
        }
        // 先确认方块存在再读：readBlockState 遇到不认识的方块会返回空气，会把地形挖空
        return new PaletteSlot(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), entry), entry, false);
    }

    /** 放一格；命令方块按开关换成空气并丢掉方块实体。返回剥掉了几个（0 或 1）。 */
    static int place(SwTemplate.Builder b, int x, int y, int z, PaletteSlot s, CompoundTag nbt, boolean stripCmd) {
        if (s.missing()) {
            b.setMissing(x, y, z, s.raw());
            return 0;
        }
        if (stripCmd && RegionCapturer.isCommandBlock(s.state())) {
            b.set(x, y, z, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            return 1;
        }
        b.set(x, y, z, s.state());
        if (nbt != null && s.state().hasBlockEntity()) {
            CompoundTag copy = nbt.copy();
            copy.remove("x");
            copy.remove("y");
            copy.remove("z");
            if (stripCmd) {
                CommandStrip.cleanBlockEntity(copy);
            }
            b.blockEntity(x, y, z, copy);
        }
        return 0;
    }

    /** 单独升级一个调色板条目 / 方块实体 / 实体（.schem 的旧版本用）。 */
    static CompoundTag fix(com.mojang.datafixers.DSL.TypeReference type, CompoundTag tag, int from) {
        int to = currentDataVersion();
        if (from >= to) {
            return tag;
        }
        Tag out = DataFixers.getDataFixer().update(type, new Dynamic<>(NbtOps.INSTANCE, tag), from, to).getValue();
        return out instanceof CompoundTag c ? c : tag;
    }

    static CompoundTag fixState(CompoundTag tag, int from) {
        return fix(References.BLOCK_STATE, tag, from);
    }
}
