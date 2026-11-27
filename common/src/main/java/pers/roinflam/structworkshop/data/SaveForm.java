package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 保存对话框提交的表单（C2SSaveRequest 带着它）。
 * 列表条数按「最长样本编码后仍小于 32767 字节」定：标签 8 个、忽略方块 32 项、维度 32 个、群系 32 项。
 */
public record SaveForm(String id, String name, String description, String category, List<String> tags, CaptureAir air,
                       EntityFilter entities, List<String> ignore, boolean stripStructureBlocks, int sink,
                       ConflictPolicy conflict, boolean generate, Rarity rarity, SimplePlace place,
                       List<ResourceLocation> dims, List<String> biomes) {
    public static final int MAX_TAGS = 8, MAX_IGNORE = 32, MAX_DIMS = 32, MAX_BIOMES = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(id, 64);
        buf.writeUtf(name, 64);
        buf.writeUtf(description, 256);
        buf.writeUtf(category, 32);
        Wire.writeUtfList(buf, tags, MAX_TAGS, 16);
        buf.writeEnum(air);
        buf.writeEnum(entities);
        Wire.writeUtfList(buf, ignore, MAX_IGNORE, 128);
        buf.writeBoolean(stripStructureBlocks);
        buf.writeVarInt(sink);
        buf.writeEnum(conflict);
        buf.writeBoolean(generate);
        buf.writeEnum(rarity);
        buf.writeEnum(place);
        Wire.writeList(buf, dims, MAX_DIMS, FriendlyByteBuf::writeResourceLocation);
        Wire.writeUtfList(buf, biomes, MAX_BIOMES, 128);
    }

    public static SaveForm read(FriendlyByteBuf buf) {
        String id = buf.readUtf(64);
        String name = buf.readUtf(64);
        String description = buf.readUtf(256);
        String category = buf.readUtf(32);
        List<String> tags = Wire.readUtfList(buf, MAX_TAGS, 16);
        CaptureAir air = Wire.readEnum(buf, CaptureAir.class);
        EntityFilter entities = Wire.readEnum(buf, EntityFilter.class);
        List<String> ignore = Wire.readUtfList(buf, MAX_IGNORE, 128);
        boolean strip = buf.readBoolean();
        int sink = buf.readVarInt();
        ConflictPolicy conflict = Wire.readEnum(buf, ConflictPolicy.class);
        boolean generate = buf.readBoolean();
        Rarity rarity = Wire.readEnum(buf, Rarity.class);
        SimplePlace place = Wire.readEnum(buf, SimplePlace.class);
        List<ResourceLocation> dims = Wire.readList(buf, MAX_DIMS, FriendlyByteBuf::readResourceLocation);
        List<String> biomes = Wire.readUtfList(buf, MAX_BIOMES, 128);
        return new SaveForm(id, name, description, category, tags, air, entities, ignore, strip, sink, conflict,
                generate, rarity, place, dims, biomes);
    }

    /** 换一个分类键（服务端规范化分类名用）。 */
    public SaveForm withCategory(String c) {
        return new SaveForm(id, name, description, c, tags, air, entities, ignore, stripStructureBlocks, sink, conflict,
                generate, rarity, place, dims, biomes);
    }
}
