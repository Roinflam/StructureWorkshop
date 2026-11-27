package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** 改动表里有记录、但游戏里已经没有这个结构 / 集了（模组卸掉了）。 */
public record OrphanInfo(NativeKind kind, ResourceLocation id) {
    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(kind);
        buf.writeResourceLocation(id);
    }

    public static OrphanInfo read(FriendlyByteBuf buf) {
        NativeKind kind = Wire.readEnum(buf, NativeKind.class);
        return new OrphanInfo(kind, buf.readResourceLocation());
    }
}
