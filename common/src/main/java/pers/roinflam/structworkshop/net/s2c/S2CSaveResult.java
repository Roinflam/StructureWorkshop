package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

public record S2CSaveResult(int reqId, SaveStatus status, String id, String suggestedId,
                            List<FieldError> errors) {
    public static final int MAX_ID = 64;
    public static final int MAX_ERRORS = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(id, MAX_ID);
        buf.writeUtf(suggestedId, MAX_ID);
        Wire.writeList(buf, NetIo.capped(errors, MAX_ERRORS), MAX_ERRORS, (b, e) -> e.write(b));
    }

    public static S2CSaveResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        SaveStatus status = NetIo.readEnum(buf, SaveStatus.class);
        String id = buf.readUtf(MAX_ID);
        String suggestedId = buf.readUtf(MAX_ID);
        return new S2CSaveResult(reqId, status, id, suggestedId, Wire.readList(buf, MAX_ERRORS, FieldError::read));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onSaveResult(this);
        }
    }
}
