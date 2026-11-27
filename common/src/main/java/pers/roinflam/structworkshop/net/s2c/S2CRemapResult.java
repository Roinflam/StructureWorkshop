package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/**
 * 回 {@link pers.roinflam.structworkshop.net.c2s.C2SRemapApply}（设计 15.5 第 44 号）。status 不是 OK 时什么都没做、
 * items 为空；INVALID_RULE 时 badRule 是哪个缺失方块的规则不行（JSON 读不懂时为空）。items 和去重后的 names
 * 一一对应；replacedKinds / voidedKinds 是这一批里实际换掉、清空的缺失方块种数（同一种在几个文件里只算一次）。
 */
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

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onRemapResult(this);
        }
    }
}
