package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.EstimateResult;

// 进行中每 250 毫秒发一次，result.done 为真是最后一次。
public record S2CEstimateResult(int reqId, EstimateResult result) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        result.write(buf);
    }

    public static S2CEstimateResult read(FriendlyByteBuf buf) {
        return new S2CEstimateResult(buf.readVarInt(), EstimateResult.read(buf));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onEstimate(this);
        }
    }
}
