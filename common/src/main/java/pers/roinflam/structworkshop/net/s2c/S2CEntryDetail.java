package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/** 回 C2SEntryRequest：一个结构的完整参数（JSON 文本）、版本号、状态位和校验问题。 */
public record S2CEntryDetail(int reqId, String id, int revision, String json, int flags,
                             List<FieldError> errors) {
    public static final int MAX_ID = 64, MAX_JSON_CHARS = 262144;
    /** 校验问题最多带 32 条，多的写端直接截掉（包总长要压在 1 MB 以内）。 */
    public static final int MAX_ERRORS = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
        buf.writeVarInt(revision);
        buf.writeUtf(json, MAX_JSON_CHARS);
        buf.writeVarInt(flags);
        Wire.writeList(buf, NetIo.capped(errors, MAX_ERRORS), MAX_ERRORS, (b, e) -> e.write(b));
    }

    public static S2CEntryDetail read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        String id = buf.readUtf(MAX_ID);
        int revision = buf.readVarInt();
        String json = buf.readUtf(MAX_JSON_CHARS);
        int flags = buf.readVarInt();
        return new S2CEntryDetail(reqId, id, revision, json, flags, Wire.readList(buf, MAX_ERRORS, FieldError::read));
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onEntryDetail(this);
        }
    }
}
