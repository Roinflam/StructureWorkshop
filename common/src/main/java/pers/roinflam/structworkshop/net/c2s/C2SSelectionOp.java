package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.net.NetIo;

/** 滚轮 / 按键调整选区：伸、缩、平移或清除；amount 的范围由服务端查。 */
public record C2SSelectionOp(SelOp op, Direction dir, int amount) {
    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(op);
        buf.writeEnum(dir);
        buf.writeVarInt(amount);
    }

    public static C2SSelectionOp read(FriendlyByteBuf buf) {
        SelOp op = NetIo.readEnum(buf, SelOp.class);
        Direction dir = NetIo.readEnum(buf, Direction.class);
        return new C2SSelectionOp(op, dir, buf.readVarInt());
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
