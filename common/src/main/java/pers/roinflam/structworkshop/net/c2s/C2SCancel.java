package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/** 取消一个进行中的定位 / 估算 / 传输。 */
public record C2SCancel(int reqId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
    }

    public static C2SCancel read(FriendlyByteBuf buf) {
        return new C2SCancel(buf.readVarInt());
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
