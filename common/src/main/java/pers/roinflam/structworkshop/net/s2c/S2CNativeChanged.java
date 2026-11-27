package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.Wire;

/** 推给订阅者：只带变了的几条摘要，不带 reqId；超过上限由发送方拆成几个包。 */
public record S2CNativeChanged(long revision, List<NativeSetSummary> sets, List<NativeStructureSummary> structures,
                               List<OrphanInfo> orphansRemoved) {
    public static final int MAX_SETS = 200, MAX_STRUCTURES = 400, MAX_ORPHANS = 256;

    public S2CNativeChanged {
        sets = List.copyOf(sets);
        structures = List.copyOf(structures);
        orphansRemoved = List.copyOf(orphansRemoved);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarLong(revision);
        Wire.writeList(buf, sets, MAX_SETS, (b, x) -> x.write(b));
        Wire.writeList(buf, structures, MAX_STRUCTURES, (b, x) -> x.write(b));
        Wire.writeList(buf, orphansRemoved, MAX_ORPHANS, (b, x) -> x.write(b));
    }

    public static S2CNativeChanged read(FriendlyByteBuf buf) {
        long revision = buf.readVarLong();
        List<NativeSetSummary> sets = Wire.readList(buf, MAX_SETS, NativeSetSummary::read);
        List<NativeStructureSummary> structures = Wire.readList(buf, MAX_STRUCTURES, NativeStructureSummary::read);
        return new S2CNativeChanged(revision, sets, structures, Wire.readList(buf, MAX_ORPHANS, OrphanInfo::read));
    }

    public void handle() {
        SwClientServices.library().onNativeChanged(this);
    }
}
