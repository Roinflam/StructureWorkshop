package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.Wire;

// items 顺序先 y、再 z、再 x；total 不含方块缺失的格。
public record S2CContainers(int reqId, String id, String hash, int total, List<ContainerInfo> items) {
    public static final int MAX_ITEMS = 1024;
    public static final int MAX_ID = 64, MAX_HASH = 16;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
        buf.writeUtf(hash, MAX_HASH);
        buf.writeVarInt(total);
        Wire.writeList(buf, items, MAX_ITEMS, (b, c) -> c.write(b));
    }

    public static S2CContainers read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        String id = buf.readUtf(MAX_ID);
        String hash = buf.readUtf(MAX_HASH);
        int total = buf.readVarInt();
        return new S2CContainers(reqId, id, hash, total, Wire.readList(buf, MAX_ITEMS, ContainerInfo::read));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onContainers(this);
        }
    }
}
