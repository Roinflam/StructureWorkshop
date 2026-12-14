package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;

public record S2CTerrainFitState(boolean enabled, boolean available, byte reasonCode) {
    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(enabled);
        buf.writeBoolean(available);
        buf.writeByte(reasonCode);
    }

    public static S2CTerrainFitState read(FriendlyByteBuf buf) {
        boolean enabled = buf.readBoolean();
        boolean available = buf.readBoolean();
        return new S2CTerrainFitState(enabled, available, buf.readByte());
    }

    public void handle() {
        SwClientServices.library().onTerrainFitState(this);
    }
}
