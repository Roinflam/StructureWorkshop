package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.PlaceOutcome;

public record S2CPlaceResult(int reqId, PlaceOutcome outcome) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        outcome.write(buf);
    }

    public static S2CPlaceResult read(FriendlyByteBuf buf) {
        return new S2CPlaceResult(buf.readVarInt(), PlaceOutcome.read(buf));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onPlaceResult(this);
        }
    }
}
