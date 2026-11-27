package pers.roinflam.structworkshop.data;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Vec3i;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 列表里一行要的摘要（不含全部参数），flags 是下面这些位的或。
 * FIXED_STALE：固定坐标 / 环形的落点是按旧参数选的（参数改过，记下的落点没跟着变），可以「重新选址」。
 * scale 为 -1 是跟随统一倍率；origin 是 template:<模板ID> / structure:<结构ID>，空串是普通结构。
 */
public record EntrySummary(String id, String name, String category, List<String> tags, String author, boolean enabled,
                           Vec3i size, int blocks, int blockEntities, int entities, String hash, PlacementMode mode,
                           int spacing, int separation, float chance, List<ResourceLocation> dims, int flags,
                           long modified, int revision, long created, int ringsCount, float scale, String origin) {
    public static final int TEMPLATE_MISSING = 1, TEMPLATE_BROKEN = 2, JSON_BROKEN = 4, TOO_BIG_NATURAL = 8,
            NO_BIOME_MATCH = 16, NEWER_FORMAT = 32, NEW_IMPORT = 64, HAS_WARNINGS = 128, MISSING_BLOCKS = 256,
            FIXED_STALE = 512;

    public static final int MAX_TAGS = 8, MAX_DIMS = 32, MAX_ORIGIN = 300;

    /** 从条目生成摘要；文本和列表按网络上限截断，免得手写的超长文件把编码弄炸。 */
    public static EntrySummary of(StructureEntry e, int flags) {
        List<String> tags = new ArrayList<>();
        for (String t : e.meta().tags()) {
            if (tags.size() >= MAX_TAGS) {
                break;
            }
            tags.add(cut(t, 16));
        }
        List<ResourceLocation> dims = e.where().dimensions().size() > MAX_DIMS
                ? e.where().dimensions().subList(0, MAX_DIMS) : e.where().dimensions();
        StructureEntry.TemplateInfo t = e.template();
        return new EntrySummary(cut(e.id(), 64), cut(e.meta().name(), 64), cut(e.meta().category(), 32),
                List.copyOf(tags), cut(e.meta().author(), 32), e.enabled(), t.size(), t.blocks(), t.blockEntities(),
                t.entities(), cut(t.hash(), 16), e.placement().mode(), e.placement().spacing(),
                e.placement().separation(), e.placement().chance(), List.copyOf(dims), flags,
                e.meta().modified().toEpochMilli(), e.revision(), e.meta().created().toEpochMilli(),
                e.placement().rings().count(), e.placement().scale(), wireOrigin(e.origin().wire()));
    }

    // 400 条一页按每条 2.3 KB 左右算的，origin 带 300 个中文会超 1 MB；正常的 origin 是资源 ID，本来就是 ASCII
    private static String wireOrigin(String s) {
        if (s.length() > MAX_ORIGIN) {
            return "";
        }
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 0x7f) {
                return "";
            }
        }
        return s;
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(id, 64);
        buf.writeUtf(name, 64);
        buf.writeUtf(category, 32);
        Wire.writeUtfList(buf, tags, MAX_TAGS, 16);
        buf.writeUtf(author, 32);
        buf.writeBoolean(enabled);
        buf.writeVarInt(size.getX());
        buf.writeVarInt(size.getY());
        buf.writeVarInt(size.getZ());
        buf.writeVarInt(blocks);
        buf.writeVarInt(blockEntities);
        buf.writeVarInt(entities);
        buf.writeUtf(hash, 16);
        buf.writeEnum(mode);
        buf.writeVarInt(spacing);
        buf.writeVarInt(separation);
        buf.writeFloat(chance);
        Wire.writeList(buf, dims, MAX_DIMS, FriendlyByteBuf::writeResourceLocation);
        buf.writeVarInt(flags);
        buf.writeVarLong(modified);
        buf.writeVarInt(revision);
        buf.writeVarLong(created);
        buf.writeVarInt(ringsCount);
        buf.writeFloat(scale);
        buf.writeUtf(origin, MAX_ORIGIN);
    }

    public static EntrySummary read(FriendlyByteBuf buf) {
        String id = buf.readUtf(64);
        String name = buf.readUtf(64);
        String category = buf.readUtf(32);
        List<String> tags = Wire.readUtfList(buf, MAX_TAGS, 16);
        String author = buf.readUtf(32);
        boolean enabled = buf.readBoolean();
        Vec3i size = new Vec3i(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        int blocks = buf.readVarInt();
        int blockEntities = buf.readVarInt();
        int entities = buf.readVarInt();
        String hash = buf.readUtf(16);
        PlacementMode mode = Wire.readEnum(buf, PlacementMode.class);
        int spacing = buf.readVarInt();
        int separation = buf.readVarInt();
        float chance = buf.readFloat();
        List<ResourceLocation> dims = Wire.readList(buf, MAX_DIMS, FriendlyByteBuf::readResourceLocation);
        int flags = buf.readVarInt();
        long modified = buf.readVarLong();
        int revision = buf.readVarInt();
        long created = buf.readVarLong();
        int ringsCount = buf.readVarInt();
        float scale = buf.readFloat();
        String origin = buf.readUtf(MAX_ORIGIN);
        return new EntrySummary(id, name, category, tags, author, enabled, size, blocks, blockEntities, entities, hash,
                mode, spacing, separation, chance, dims, flags, modified, revision, created, ringsCount, scale, origin);
    }
}
