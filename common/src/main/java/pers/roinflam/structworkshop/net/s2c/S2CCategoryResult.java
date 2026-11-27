package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.net.NetIo;

/**
 * 分类表操作的回包（设计 15.5 第 38 号）：key 是结果的键（{@code EXISTS} 时是撞上的那个），
 * moved / failed 是改成了、没改成的结构个数。表本身的变化另由 {@link S2CCategories} 推送，排在这个包前面。
 */
public record S2CCategoryResult(int reqId, CategoryStatus status, String key, int moved, int failed) {
    public static final int MAX_CHARS = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(key, MAX_CHARS);
        buf.writeVarInt(moved);
        buf.writeVarInt(failed);
    }

    public static S2CCategoryResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        CategoryStatus status = NetIo.readEnum(buf, CategoryStatus.class);
        String key = buf.readUtf(MAX_CHARS);
        int moved = buf.readVarInt();
        return new S2CCategoryResult(reqId, status, key, moved, buf.readVarInt());
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onCategoryResult(this);
        }
    }
}
