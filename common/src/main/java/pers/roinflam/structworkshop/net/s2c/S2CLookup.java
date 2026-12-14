package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

public record S2CLookup(int reqId, LookupKind kind, List<LookupEntry> entries) {
    // 战利品表这类候选项可能上千；超过这个数写端抛异常，服务端要先截断。
    public static final int MAX_ENTRIES = 6000;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(kind);
        Wire.writeList(buf, entries, MAX_ENTRIES, (b, e) -> e.write(b));
    }

    public static S2CLookup read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        LookupKind kind = NetIo.readEnum(buf, LookupKind.class);
        return new S2CLookup(reqId, kind, Wire.readList(buf, MAX_ENTRIES, LookupEntry::read));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onLookup(this);
        }
    }
}
