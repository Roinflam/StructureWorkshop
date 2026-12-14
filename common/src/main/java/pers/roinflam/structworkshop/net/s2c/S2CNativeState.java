package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.NativeGlobal;

// 不带 reqId；partial 表示定位要重启后才准。
public record S2CNativeState(boolean available, byte reasonCode, boolean partial, long revision, NativeGlobal global,
                             int edited, int disabled) {
    public static final byte REASON_NONE = 0;

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(available);
        buf.writeByte(reasonCode);
        buf.writeBoolean(partial);
        buf.writeVarLong(revision);
        global.write(buf);
        buf.writeVarInt(edited);
        buf.writeVarInt(disabled);
    }

    public static S2CNativeState read(FriendlyByteBuf buf) {
        boolean available = buf.readBoolean();
        byte reasonCode = buf.readByte();
        boolean partial = buf.readBoolean();
        long revision = buf.readVarLong();
        NativeGlobal global = NativeGlobal.read(buf);
        int edited = buf.readVarInt();
        return new S2CNativeState(available, reasonCode, partial, revision, global, edited, buf.readVarInt());
    }

    public void handle() {
        SwClientServices.library().onNativeState(this);
    }
}
