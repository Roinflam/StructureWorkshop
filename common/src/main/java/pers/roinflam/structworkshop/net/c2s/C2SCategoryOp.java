package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.net.NetIo;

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

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
