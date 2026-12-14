package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.LocateStatus;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

public record S2CLocateResult(int reqId, LocateStatus status, List<LocateHit> hits) {
    public static final int MAX_HITS = 256;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        Wire.writeList(buf, hits, MAX_HITS, (b, h) -> h.write(b));
    }

    public static S2CLocateResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        LocateStatus status = NetIo.readEnum(buf, LocateStatus.class);
        return new S2CLocateResult(reqId, status, Wire.readList(buf, MAX_HITS, LocateHit::read));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onLocateResult(this);
        }
    }
}
