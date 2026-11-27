package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/** 要某个结构的容器清单（设计 15.3「容器清单」、15.5 第 39 号），回 {@link pers.roinflam.structworkshop.net.s2c.S2CContainers}。 */
public record C2SContainers(int reqId, String id) {
    public static final int MAX_ID = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
    }

    public static C2SContainers read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        return new C2SContainers(reqId, buf.readUtf(MAX_ID));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
