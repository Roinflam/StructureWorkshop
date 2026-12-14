package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.Wire;

public record S2CLibraryList(int reqId, long revision, int page, int pages, List<EntrySummary> entries) {
    public static final int MAX_ENTRIES = 400;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeVarLong(revision);
        buf.writeVarInt(page);
        buf.writeVarInt(pages);
        Wire.writeList(buf, entries, MAX_ENTRIES, (b, e) -> e.write(b));
    }

    public static S2CLibraryList read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        long revision = buf.readVarLong();
        int page = buf.readVarInt();
        int pages = buf.readVarInt();
        return new S2CLibraryList(reqId, revision, page, pages, Wire.readList(buf, MAX_ENTRIES, EntrySummary::read));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onList(this);
        }
    }
}
