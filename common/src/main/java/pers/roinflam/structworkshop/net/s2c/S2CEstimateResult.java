package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.EstimateResult;

/** 回 C2SEstimate：分布估算的结果。进行中每 250 毫秒一次，result.done 为真是最后一次。 */
public record S2CEstimateResult(int reqId, EstimateResult result) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        result.write(buf);
    }

    public static S2CEstimateResult read(FriendlyByteBuf buf) {
        return new S2CEstimateResult(buf.readVarInt(), EstimateResult.read(buf));
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onEstimate(this);
        }
    }
}
