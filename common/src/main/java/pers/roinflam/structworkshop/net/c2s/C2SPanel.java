package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/** 打开 / 关闭结构库面板（服务端据此订阅或退订库变更推送）。 */
public record C2SPanel(boolean open) {
    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(open);
    }

    public static C2SPanel read(FriendlyByteBuf buf) {
        return new C2SPanel(buf.readBoolean());
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
