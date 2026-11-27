package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/** 回 C2SSaveRequest：保存结果；名字被占用时 suggestedId 给一个可用的。 */
public record S2CSaveResult(int reqId, SaveStatus status, String id, String suggestedId,
                            List<FieldError> errors) {
    public static final int MAX_ID = 64;
    /** 校验问题多的写端直接截掉。 */
    public static final int MAX_ERRORS = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(id, MAX_ID);
        buf.writeUtf(suggestedId, MAX_ID);
        Wire.writeList(buf, NetIo.capped(errors, MAX_ERRORS), MAX_ERRORS, (b, e) -> e.write(b));
    }

    public static S2CSaveResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        SaveStatus status = NetIo.readEnum(buf, SaveStatus.class);
        String id = buf.readUtf(MAX_ID);
        String suggestedId = buf.readUtf(MAX_ID);
        return new S2CSaveResult(reqId, status, id, suggestedId, Wire.readList(buf, MAX_ERRORS, FieldError::read));
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onSaveResult(this);
        }
    }
}
