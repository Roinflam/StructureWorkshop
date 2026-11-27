package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/** 选中一个结构时请求它的完整参数，回 S2CEntryDetail。 */
public record C2SEntryRequest(int reqId, String id) {
    public static final int MAX_ID = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
    }

    public static C2SEntryRequest read(FriendlyByteBuf buf) {
        return new C2SEntryRequest(buf.readVarInt(), buf.readUtf(MAX_ID));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
