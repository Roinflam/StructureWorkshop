package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/** 回 C2SEntryEdit / C2SEntryAction / C2SBatchEdit：结果状态、新版本号、校验问题、冲突的路径；OK / MERGED / CONFLICT 时带当前最新的 JSON。 */
public record S2CEditResult(int reqId, EditStatus status, String id, int newRevision, List<FieldError> errors,
                            List<String> conflictPaths, @Nullable String currentJson, String by, long at) {
    public static final int MAX_ID = 64, MAX_JSON_CHARS = 262144, MAX_BY = 32;
    public static final int MAX_CONFLICT_PATHS = 32, MAX_PATH_CHARS = 128;
    /** 校验问题、冲突路径多的写端直接截掉（包总长要压在 1 MB 以内）。 */
    public static final int MAX_ERRORS = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(id, MAX_ID);
        buf.writeVarInt(newRevision);
        Wire.writeList(buf, NetIo.capped(errors, MAX_ERRORS), MAX_ERRORS, (b, e) -> e.write(b));
        Wire.writeUtfList(buf, NetIo.capped(conflictPaths, MAX_CONFLICT_PATHS), MAX_CONFLICT_PATHS,
                MAX_PATH_CHARS);
        buf.writeNullable(currentJson, (b, s) -> b.writeUtf(s, MAX_JSON_CHARS));
        buf.writeUtf(by, MAX_BY);
        buf.writeVarLong(at);
    }

    public static S2CEditResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        EditStatus status = NetIo.readEnum(buf, EditStatus.class);
        String id = buf.readUtf(MAX_ID);
        int newRevision = buf.readVarInt();
        List<FieldError> errors = Wire.readList(buf, MAX_ERRORS, FieldError::read);
        List<String> conflictPaths = Wire.readUtfList(buf, MAX_CONFLICT_PATHS, MAX_PATH_CHARS);
        String currentJson = buf.readNullable(b -> b.readUtf(MAX_JSON_CHARS));
        String by = buf.readUtf(MAX_BY);
        return new S2CEditResult(reqId, status, id, newRevision, errors, conflictPaths, currentJson, by,
                buf.readVarLong());
    }

    /** 客户端收到：先交给登记了回调的发起方，没人认领才交给接收接口。 */
    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onEditResult(this);
        }
    }
}
