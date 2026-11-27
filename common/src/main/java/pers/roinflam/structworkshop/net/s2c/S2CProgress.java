package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.Phase;
import pers.roinflam.structworkshop.net.NetIo;

/** 长任务的进度；任务没结束前回调一直保留。 */
public record S2CProgress(int reqId, Phase phase, float fraction, Component detail) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(phase);
        buf.writeFloat(fraction);
        NetIo.writeComponent(buf, detail);
    }

    public static S2CProgress read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        Phase phase = NetIo.readEnum(buf, Phase.class);
        float fraction = buf.readFloat();
        return new S2CProgress(reqId, phase, fraction, NetIo.readComponent(buf));
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onProgress(this);
        }
    }
}
