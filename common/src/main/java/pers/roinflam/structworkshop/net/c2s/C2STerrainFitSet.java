package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/** 改地形贴合的开关。不带 reqId：没权限或没变化时服务端只给发送者回一个 S2CTerrainFitState。 */
public record C2STerrainFitSet(byte what, boolean value) {
    public static final byte WHAT_ENABLED = 0;

    public void write(FriendlyByteBuf buf) {
        buf.writeByte(what);
        buf.writeBoolean(value);
    }

    public static C2STerrainFitSet read(FriendlyByteBuf buf) {
        byte what = buf.readByte();
        return new C2STerrainFitSet(what, buf.readBoolean());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
