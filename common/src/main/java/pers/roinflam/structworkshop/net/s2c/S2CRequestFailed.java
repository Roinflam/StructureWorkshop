package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.net.NetIo;

/** 带 reqId 的请求被限流、处理时出异常、或没有对应的专门回包时回这个，让客户端结束等待。 */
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

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onRequestFailed(this);
        }
    }
}
