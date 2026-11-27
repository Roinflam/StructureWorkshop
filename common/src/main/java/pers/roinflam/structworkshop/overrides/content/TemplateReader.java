package pers.roinflam.structworkshop.overrides.content;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.storage.LevelResource;
import pers.roinflam.structworkshop.library.NbtImporter;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 不经过模板管理器读原版格式的模板。管理器取过的模板会一直留在缓存里，翻几个大结构就把平时用不到的全留在内存，
 * 所以清单、比对都自己读文件，读完只留摘要。
 */
public final class TemplateReader {
    private static final String JIGSAW = "minecraft:jigsaw";
    private static final String STRUCTURE_BLOCK = "minecraft:structure_block";

    /**
     * 游戏里的模板（jar、数据包、存档 generated）按 NBT 计量的上限。原版读它们不设上限，这里比导入文件的
     * 256 MB 放宽一档：地牢浮现之时的凯拉要塞主体 keep_kayra_main_0 解压后 45 MB，计量约 378 MB。
     * 没再往上放，是因为扫池子时连没人用的大模板也会读一遍，读的那一下堆上要占差不多这么多。
     */
    public static final long GAME_LIMIT = 512L << 20;

    public enum Source { GENERATED, RESOURCE }

    public record Raw(CompoundTag tag, Source source) {
    }

    public record Jigsaw(BlockPos pos, String orientation, String name, String target, String pool, String joint) {
        public String describe() {
            return pos.getX() + "," + pos.getY() + "," + pos.getZ() + " " + orientation + " " + name + " -> " + target
                    + " @" + pool;
        }
    }

    public record Marker(BlockPos pos, String metadata) {
    }

    public record Summary(Vec3i size, List<Jigsaw> jigsaws, List<Marker> markers) {
        public Summary {
            jigsaws = List.copyOf(jigsaws);
            markers = List.copyOf(markers);
        }

        public Set<ResourceLocation> childPools() {
            Set<ResourceLocation> out = new LinkedHashSet<>();
            for (Jigsaw j : jigsaws) {
                ResourceLocation p = ResourceLocation.tryParse(j.pool());
                if (p != null && !p.getPath().equals("empty")) {
                    out.add(p);
                }
            }
            return out;
        }
    }

    private TemplateReader() {
    }

    public static Path generatedDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.GENERATED_DIR).normalize();
    }

    /** 和管理器自己读 generated 时同一套校验；不合规的 ID 返回 null。 */
    public static @Nullable Path generatedFile(Path generatedDir, ResourceLocation id) {
        if (id.getPath().contains("//") || id.getPath().isEmpty()) {
            return null;
        }
        try {
            // 存档 generated 下仍是复数的 structures/，只有数据包目录改成了单数
            Path p = FileUtil.createPathToResource(generatedDir.resolve(id.getNamespace()).resolve("structures"), id.getPath(), ".nbt");
            if (p.startsWith(generatedDir) && FileUtil.isPathNormalized(p) && FileUtil.isPathPortable(p)) {
                return p;
            }
        } catch (RuntimeException ignored) {
            // ResourceLocationException / InvalidPathException
        }
        return null;
    }

    public static ResourceLocation resourcePath(ResourceLocation id) {
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "structure/" + id.getPath() + ".nbt");
    }

    /** 管理器的读法：先 generated，再数据包和模组 jar。都没有返回 null。 */
    public static @Nullable Raw read(MinecraftServer server, ResourceLocation id) throws IOException {
        Path f = generatedFile(generatedDir(server), id);
        if (f != null) {
            CompoundTag t = readFile(f);
            if (t != null) {
                return new Raw(t, Source.GENERATED);
            }
        }
        CompoundTag t = readResource(server.getResourceManager(), id);
        return t == null ? null : new Raw(t, Source.RESOURCE);
    }

    /** 只读数据包和模组 jar 里的那份：顶替时比对的「原模板」是它，不是存档里自己写过去的。 */
    public static @Nullable CompoundTag readResource(ResourceManager rm, ResourceLocation id) throws IOException {
        Optional<Resource> r = rm.getResource(resourcePath(id));
        if (r.isEmpty()) {
            return null;
        }
        try (InputStream in = r.get().open()) {
            return readStream(in);
        }
    }

    public static @Nullable CompoundTag readFile(Path f) throws IOException {
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(f)) {
            return readStream(in);
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    public static CompoundTag readBytes(byte[] gzip) throws IOException {
        return readStream(new java.io.ByteArrayInputStream(gzip));
    }

    private static CompoundTag readStream(InputStream raw) throws IOException {
        try (InputStream in = new BufferedInputStream(new GZIPInputStream(raw))) {
            return NbtIo.read(new DataInputStream(in), SwTemplateIO.accounter(GAME_LIMIT));
        } catch (SwTemplateIO.TooLargeException e) {
            throw new TooLarge(e.limit);
        } catch (RuntimeException e) {
            throw new IOException("bad template: " + e.getMessage(), e);
        }
    }

    /** 模板超过 {@link #GAME_LIMIT}。 */
    public static final class TooLarge extends IOException {
        public final long limit;

        public TooLarge(long limit) {
            super("template larger than " + (limit >> 20) + " MB in memory");
            this.limit = limit;
        }
    }

    /** 读失败的原因是模板太大时给出这个异常（包括包在 CompletionException 里的），否则 null。 */
    public static @Nullable TooLarge tooLarge(@Nullable Throwable t) {
        for (int i = 0; t != null && i < 8; i++, t = t.getCause()) {
            if (t instanceof TooLarge tl) {
                return tl;
            }
        }
        return null;
    }

    /** 按 DataVersion 升到当前版本；没有版本号的当 500，和管理器一样。 */
    public static CompoundTag upgrade(CompoundTag tag) {
        int dv = NbtUtils.getDataVersion(tag, 500);
        int now = NbtImporter.currentDataVersion();
        return dv < now ? DataFixTypes.STRUCTURE.updateToCurrentVersion(DataFixers.getDataFixer(), tag, dv) : tag;
    }

    public static ListTag palette(CompoundTag tag) {
        if (tag.contains("palettes", Tag.TAG_LIST)) {
            ListTag all = tag.getList("palettes", Tag.TAG_LIST);
            return all.isEmpty() ? new ListTag() : all.getList(0);
        }
        return tag.getList("palette", Tag.TAG_COMPOUND);
    }

    public static Vec3i size(CompoundTag tag) {
        ListTag s = tag.getList("size", Tag.TAG_INT);
        return s.size() == 3 ? new Vec3i(s.getInt(0), s.getInt(1), s.getInt(2)) : Vec3i.ZERO;
    }

    public static @Nullable BlockPos pos(CompoundTag block) {
        ListTag p = block.getList("pos", Tag.TAG_INT);
        return p.size() == 3 ? new BlockPos(p.getInt(0), p.getInt(1), p.getInt(2)) : null;
    }

    /** 每一格的方块 ID 和方块实体（只取第一套调色板）。 */
    public record Cell(String block, CompoundTag props, @Nullable CompoundTag nbt) {
    }

    public static Map<BlockPos, Cell> cells(CompoundTag tag) {
        ListTag palette = palette(tag);
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        Map<BlockPos, Cell> out = new LinkedHashMap<>();
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            BlockPos p = pos(b);
            int s = b.getInt("state");
            if (p == null || s < 0 || s >= palette.size()) {
                continue;
            }
            CompoundTag pe = palette.getCompound(s);
            out.put(p, new Cell(pe.getString("Name"), pe.getCompound("Properties"),
                    b.contains("nbt", Tag.TAG_COMPOUND) ? b.getCompound("nbt") : null));
        }
        return out;
    }

    /** 要先 upgrade：旧版本的拼图方块键名不一样。 */
    public static Summary summarize(CompoundTag tag) {
        List<Jigsaw> jigsaws = new ArrayList<>();
        List<Marker> markers = new ArrayList<>();
        for (Map.Entry<BlockPos, Cell> e : cells(tag).entrySet()) {
            Cell c = e.getValue();
            if (JIGSAW.equals(c.block())) {
                jigsaws.add(jigsaw(e.getKey(), c));
            } else if (STRUCTURE_BLOCK.equals(c.block()) && c.nbt() != null
                    && "DATA".equals(c.nbt().getString("mode"))) {
                markers.add(new Marker(e.getKey(), c.nbt().getString("metadata")));
            }
        }
        return new Summary(size(tag), jigsaws, markers);
    }

    static Jigsaw jigsaw(BlockPos pos, Cell c) {
        String orientation = c.props().getString("orientation");
        CompoundTag n = c.nbt() == null ? new CompoundTag() : c.nbt();
        String joint = n.getString("joint");
        if (joint.isEmpty()) {
            // 没写 joint 时方块实体按朝向取默认：竖直朝向是 rollable，水平的是 aligned
            joint = orientation.startsWith("up_") || orientation.startsWith("down_") ? "rollable" : "aligned";
        }
        return new Jigsaw(pos, orientation, rl(n.getString("name")), rl(n.getString("target")),
                rl(n.getString("pool")), joint);
    }

    private static String rl(String s) {
        ResourceLocation r = ResourceLocation.tryParse(s);
        return r == null ? s : r.toString();
    }
}
