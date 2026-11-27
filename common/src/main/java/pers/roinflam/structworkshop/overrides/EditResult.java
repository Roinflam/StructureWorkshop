package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonObject;
import java.util.List;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeEditStatus;

/** 提交一份改动的结果。current 只在 CONFLICT 时带上，是服务端这条记录现在的样子。 */
public record EditResult(NativeEditStatus status, long newRev, List<FieldError> errors, List<String> conflictPaths,
                         @Nullable JsonObject current, List<String> restartPaths) {
    public static final EditResult UNAVAILABLE = of(NativeEditStatus.UNAVAILABLE);

    public EditResult {
        errors = List.copyOf(errors);
        conflictPaths = List.copyOf(conflictPaths);
        current = current == null ? null : current.deepCopy();
        restartPaths = List.copyOf(restartPaths);
    }

    public static EditResult ok(long rev, List<String> restartPaths) {
        return new EditResult(NativeEditStatus.OK, rev, List.of(), List.of(), null, restartPaths);
    }

    public static EditResult of(NativeEditStatus s) {
        return new EditResult(s, 0L, List.of(), List.of(), null, List.of());
    }
}
