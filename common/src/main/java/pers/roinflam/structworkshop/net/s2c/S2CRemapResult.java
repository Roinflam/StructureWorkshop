package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

// status 不是 OK 时什么都没做、items 为空；replacedKinds / voidedKinds 里同一种缺失方块在几个文件里只算一次。
public record S2CRemapResult(int reqId, RemapStatus status, String badRule, List<RemapItem> items,
                             int replacedKinds, int voidedKinds) {
    public static final int MAX_ITEMS = 32, MAX_BAD_RULE = 256;

    public S2CRemapResult {
        items = List.copyOf(items);
    }

    public static S2CRemapResult rejected(int reqId, RemapStatus status, String badRule) {
        return new S2CRemapResult(reqId, status, Wire.clip(badRule, MAX_BAD_RULE), List.of(), 0, 0);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(badRule, MAX_BAD_RULE);
        Wire.writeList(buf, items, MAX_ITEMS, (b, i) -> i.write(b));
        buf.writeVarInt(replacedKinds);
        buf.writeVarInt(voidedKinds);
    }

    public static S2CRemapResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        RemapStatus status = NetIo.readEnum(buf, RemapStatus.class);
        String bad = buf.readUtf(MAX_BAD_RULE);
        List<RemapItem> items = Wire.readList(buf, MAX_ITEMS, RemapItem::read);
        return new S2CRemapResult(reqId, status, bad, items, buf.readVarInt(), buf.readVarInt());
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onRemapResult(this);
        }
    }
}
