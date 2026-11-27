package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.Wire;

/**
 * 回 {@link pers.roinflam.structworkshop.net.c2s.C2SContainers}（设计 15.5 第 40 号）：hash 是清单对应的模板，
 * total 是模板里实际的容器数（不含方块缺失的格），items 最多列 {@link #MAX_ITEMS} 个，顺序先 y、再 z、再 x。
 */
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

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onContainers(this);
        }
    }
}
