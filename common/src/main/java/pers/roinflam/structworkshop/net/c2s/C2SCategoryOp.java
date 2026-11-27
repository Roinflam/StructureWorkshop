package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.net.NetIo;

/**
 * 改分类表（设计 15.2「操作」、15.5 第 36 号）：key 是要操作的分类键，arg 随操作而定（新名字、并到哪、挪到谁前面）。
 * 两个字段都可能带中文，按 UTF-8 字节数限长。
 */
public record C2SCategoryOp(int reqId, CategoryOp op, String key, String arg) {
    public static final int MAX_BYTES = 96;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(op);
        NetIo.writeUtfBytes(buf, key, MAX_BYTES);
        NetIo.writeUtfBytes(buf, arg, MAX_BYTES);
    }

    public static C2SCategoryOp read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        CategoryOp op = NetIo.readEnum(buf, CategoryOp.class);
        String key = NetIo.readUtfBytes(buf, MAX_BYTES);
        return new C2SCategoryOp(reqId, op, key, NetIo.readUtfBytes(buf, MAX_BYTES));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
