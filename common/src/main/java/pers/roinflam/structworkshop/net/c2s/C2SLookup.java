package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 打开选择器时请求候选项（战利品表、结构集、导入文件、回收站、分类）。 */
public record C2SLookup(int reqId, LookupKind kind) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(kind);
    }

    public static C2SLookup read(FriendlyByteBuf buf) {
        return new C2SLookup(buf.readVarInt(), NetIo.readEnum(buf, LookupKind.class));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
