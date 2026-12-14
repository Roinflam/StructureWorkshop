package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.net.NetIo;

public record S2CRequestFailed(int reqId, ReqError error, Component message) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(error);
        NetIo.writeComponent(buf, message);
    }

    public static S2CRequestFailed read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        ReqError error = NetIo.readEnum(buf, ReqError.class);
        return new S2CRequestFailed(reqId, error, NetIo.readComponent(buf));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onRequestFailed(this);
        }
    }
}
