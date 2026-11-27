package pers.roinflam.structworkshop.net.s2c;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/** 回 C2SNativeEdit。restartPaths 是这次改动里要重启后才生效的路径。 */
public record S2CNativeEditResult(int reqId, NativeEditStatus status, NativeKind kind, ResourceLocation id,
                                  long newRev, List<FieldError> errors, List<String> conflictPaths,
                                  @Nullable String currentJson, List<String> restartPaths, String by, long at) {
    public static final int MAX_JSON_CHARS = S2CEditResult.MAX_JSON_CHARS, MAX_BY = S2CEditResult.MAX_BY;
    public static final int MAX_ERRORS = S2CEditResult.MAX_ERRORS;
    public static final int MAX_CONFLICT_PATHS = S2CEditResult.MAX_CONFLICT_PATHS,
            MAX_PATH_CHARS = S2CEditResult.MAX_PATH_CHARS;
    public static final int MAX_RESTART_PATHS = 64, MAX_RESTART_CHARS = 64;

    public S2CNativeEditResult {
        errors = List.copyOf(errors);
        conflictPaths = List.copyOf(conflictPaths);
        restartPaths = List.copyOf(restartPaths);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeEnum(kind);
        buf.writeResourceLocation(id);
        buf.writeVarLong(newRev);
        Wire.writeList(buf, NetIo.capped(errors, MAX_ERRORS), MAX_ERRORS, (b, e) -> e.write(b));
        Wire.writeUtfList(buf, NetIo.capped(conflictPaths, MAX_CONFLICT_PATHS), MAX_CONFLICT_PATHS,
                MAX_PATH_CHARS);
        buf.writeNullable(currentJson, (b, s) -> b.writeUtf(s, MAX_JSON_CHARS));
        Wire.writeUtfList(buf, NetIo.capped(restartPaths, MAX_RESTART_PATHS), MAX_RESTART_PATHS,
                MAX_RESTART_CHARS);
        buf.writeUtf(by, MAX_BY);
        buf.writeVarLong(at);
    }

    public static S2CNativeEditResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        NativeEditStatus status = NetIo.readEnum(buf, NativeEditStatus.class);
        NativeKind kind = NetIo.readEnum(buf, NativeKind.class);
        ResourceLocation id = buf.readResourceLocation();
        long newRev = buf.readVarLong();
        List<FieldError> errors = Wire.readList(buf, MAX_ERRORS, FieldError::read);
        List<String> conflictPaths = Wire.readUtfList(buf, MAX_CONFLICT_PATHS, MAX_PATH_CHARS);
        String currentJson = buf.readNullable(b -> b.readUtf(MAX_JSON_CHARS));
        List<String> restartPaths = Wire.readUtfList(buf, MAX_RESTART_PATHS, MAX_RESTART_CHARS);
        String by = buf.readUtf(MAX_BY);
        return new S2CNativeEditResult(reqId, status, kind, id, newRev, errors, conflictPaths, currentJson,
                restartPaths, by, buf.readVarLong());
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onNativeEditResult(this);
        }
    }
}
