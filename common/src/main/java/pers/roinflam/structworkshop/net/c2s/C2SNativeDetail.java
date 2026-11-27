package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 要一个游戏内结构 / 集 / 模板池的详情，回 S2CNativeDetail。 */
public record C2SNativeDetail(int reqId, NativeKind kind, ResourceLocation id) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(kind);
        buf.writeResourceLocation(id);
    }

    public static C2SNativeDetail read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        NativeKind kind = NetIo.readEnum(buf, NativeKind.class);
        return new C2SNativeDetail(reqId, kind, buf.readResourceLocation());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
