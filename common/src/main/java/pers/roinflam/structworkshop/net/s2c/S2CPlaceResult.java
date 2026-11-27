package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.PlaceOutcome;

/** 回 C2STestPlace / C2SUndo：试放或撤销的结果。经 ClientRequests 回到发起方（测试区或试放虚影）。 */
public record S2CPlaceResult(int reqId, PlaceOutcome outcome) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        outcome.write(buf);
    }

    public static S2CPlaceResult read(FriendlyByteBuf buf) {
        return new S2CPlaceResult(buf.readVarInt(), PlaceOutcome.read(buf));
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onPlaceResult(this);
        }
    }
}
