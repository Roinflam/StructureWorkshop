package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NsLabel;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.Wire;

/** 回 C2SNativeList，一页一个包；namespaces 和 orphans 只有第一页带。 */
public record S2CNativeList(int reqId, long revision, int page, int pages, List<NsLabel> namespaces,
                            List<NativeSetSummary> sets, List<NativeStructureSummary> structures,
                            List<OrphanInfo> orphans) {
    public static final int MAX_NAMESPACES = 512, MAX_SETS = 200, MAX_STRUCTURES = 400, MAX_ORPHANS = 512;

    public S2CNativeList {
        namespaces = List.copyOf(namespaces);
        sets = List.copyOf(sets);
        structures = List.copyOf(structures);
        orphans = List.copyOf(orphans);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeVarLong(revision);
        buf.writeVarInt(page);
        buf.writeVarInt(pages);
        Wire.writeList(buf, namespaces, MAX_NAMESPACES, (b, x) -> x.write(b));
        Wire.writeList(buf, sets, MAX_SETS, (b, x) -> x.write(b));
        Wire.writeList(buf, structures, MAX_STRUCTURES, (b, x) -> x.write(b));
        Wire.writeList(buf, orphans, MAX_ORPHANS, (b, x) -> x.write(b));
    }

    public static S2CNativeList read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        long revision = buf.readVarLong();
        int page = buf.readVarInt();
        int pages = buf.readVarInt();
        List<NsLabel> namespaces = Wire.readList(buf, MAX_NAMESPACES, NsLabel::read);
        List<NativeSetSummary> sets = Wire.readList(buf, MAX_SETS, NativeSetSummary::read);
        List<NativeStructureSummary> structures = Wire.readList(buf, MAX_STRUCTURES, NativeStructureSummary::read);
        List<OrphanInfo> orphans = Wire.readList(buf, MAX_ORPHANS, OrphanInfo::read);
        return new S2CNativeList(reqId, revision, page, pages, namespaces, sets, structures, orphans);
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onNativeList(this);
        }
    }
}
