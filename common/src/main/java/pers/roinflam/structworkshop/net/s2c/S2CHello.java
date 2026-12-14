package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.data.Limits;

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

    public void handle() {
        ClientSession.onHello(this);
    }
}
