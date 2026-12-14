package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.net.NetIo;

public record S2CTransferAbort(int transferId, Component reason) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(transferId);
        NetIo.writeComponent(buf, reason);
    }

    public static S2CTransferAbort read(FriendlyByteBuf buf) {
        return new S2CTransferAbort(buf.readVarInt(), NetIo.readComponent(buf));
    }

    public void handle() {
        SwClientServices.templates().onAbort(this);
    }
}
