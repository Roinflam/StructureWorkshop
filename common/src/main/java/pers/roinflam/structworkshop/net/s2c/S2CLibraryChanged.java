package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.Wire;

// 单个包装不下的变化由服务端拆成几个包。
public record S2CLibraryChanged(long revision, List<EntrySummary> upserted, List<String> removed,
                                List<RenamePair> renamed) {
    public static final int MAX_UPSERTED = 256, MAX_REMOVED = 512, MAX_RENAMED = 128, MAX_ID_CHARS = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarLong(revision);
        Wire.writeList(buf, upserted, MAX_UPSERTED, (b, e) -> e.write(b));
        Wire.writeUtfList(buf, removed, MAX_REMOVED, MAX_ID_CHARS);
        Wire.writeList(buf, renamed, MAX_RENAMED, (b, r) -> r.write(b));
    }

    public static S2CLibraryChanged read(FriendlyByteBuf buf) {
        long revision = buf.readVarLong();
        List<EntrySummary> upserted = Wire.readList(buf, MAX_UPSERTED, EntrySummary::read);
        List<String> removed = Wire.readUtfList(buf, MAX_REMOVED, MAX_ID_CHARS);
        return new S2CLibraryChanged(revision, upserted, removed, Wire.readList(buf, MAX_RENAMED, RenamePair::read));
    }

    public void handle() {
        SwClientServices.library().onChanged(this);
    }
}
