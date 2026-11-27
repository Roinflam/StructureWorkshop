package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.data.Limits;

/** 登录、权限位变化（每 40 刻比对）、配置重载时下发：协议版本、客户端要知道的上限、权限位、是不是专用服。 */
public record S2CHello(String protocol, Limits limits, int permBits, boolean dedicated) {
    public static final int MAX_PROTOCOL = 8;

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(protocol, MAX_PROTOCOL);
        limits.write(buf);
        buf.writeVarInt(permBits);
        buf.writeBoolean(dedicated);
    }

    public static S2CHello read(FriendlyByteBuf buf) {
        String protocol = buf.readUtf(MAX_PROTOCOL);
        Limits limits = Limits.read(buf);
        int permBits = buf.readVarInt();
        return new S2CHello(protocol, limits, permBits, buf.readBoolean());
    }

    /** 客户端收到：记进登录信息。 */
    public void handle() {
        ClientSession.onHello(this);
    }
}
