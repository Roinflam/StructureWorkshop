package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/** 回 C2SNativeAction。lines 是差异或警告，多了写前截掉。 */
public record S2CNativeActionResult(int reqId, NativeActionStatus status, String entryId, List<Component> lines,
                                    int done, int failed) {
    public static final int MAX_ENTRY = 64, MAX_LINES = 32;

    public S2CNativeActionResult {
        lines = List.copyOf(lines);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(entryId, MAX_ENTRY);
        Wire.writeList(buf, NetIo.capped(lines, MAX_LINES), MAX_LINES, NetIo::writeComponent);
        buf.writeVarInt(done);
        buf.writeVarInt(failed);
    }

    public static S2CNativeActionResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        NativeActionStatus status = NetIo.readEnum(buf, NativeActionStatus.class);
        String entryId = buf.readUtf(MAX_ENTRY);
        List<Component> lines = Wire.readList(buf, MAX_LINES, NetIo::readComponent);
        int done = buf.readVarInt();
        return new S2CNativeActionResult(reqId, status, entryId, lines, done, buf.readVarInt());
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onNativeActionResult(this);
        }
    }
}
