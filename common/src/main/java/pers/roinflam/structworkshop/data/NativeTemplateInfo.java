package pers.roinflam.structworkshop.data;

import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 模板列表里的一行。pools 是被几个池引用，pool 是这份清单按哪个池列出它的；weight 是在 pool 里的权重，
 * -1 = 不在池里（varint 写负数占 5 字节，不碍事）。entry 是拿进库后的条目 ID，空 = 还没拿进库。
 * 和 StructureEntry.TemplateInfo 撞名，所以带 Native 前缀。
 */
public record NativeTemplateInfo(ResourceLocation id, int sizeX, int sizeY, int sizeZ, int jigsaws, int markers,
                                 int pools, @Nullable ResourceLocation pool, int weight, String entry,
                                 TemplateState state) {
    public static final int MAX_ENTRY = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeVarInt(sizeX);
        buf.writeVarInt(sizeY);
        buf.writeVarInt(sizeZ);
        buf.writeVarInt(jigsaws);
        buf.writeVarInt(markers);
        buf.writeVarInt(pools);
        buf.writeNullable(pool, FriendlyByteBuf::writeResourceLocation);
        buf.writeVarInt(weight);
        buf.writeUtf(entry, MAX_ENTRY);
        buf.writeEnum(state);
    }

    public static NativeTemplateInfo read(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        int sizeX = buf.readVarInt();
        int sizeY = buf.readVarInt();
        int sizeZ = buf.readVarInt();
        int jigsaws = buf.readVarInt();
        int markers = buf.readVarInt();
        int pools = buf.readVarInt();
        ResourceLocation pool = buf.readNullable(FriendlyByteBuf::readResourceLocation);
        int weight = buf.readVarInt();
        String entry = buf.readUtf(MAX_ENTRY);
        return new NativeTemplateInfo(id, sizeX, sizeY, sizeZ, jigsaws, markers, pools, pool, weight, entry,
                Wire.readEnum(buf, TemplateState.class));
    }
}
