package pers.roinflam.structworkshop.platform;

import java.util.List;
import javax.annotation.Nullable;

/** error 不为 null 时没有换上新内容，其余字段为空；badSyntax 区分「文件写坏了」和读不到文件这类别的原因。 */
public record ConfigReloadResult(String file, List<Change> changes, boolean corrected, @Nullable String error,
                                 boolean badSyntax) {
    public boolean ok() {
        return error == null;
    }

    /** key 是「节.键」。 */
    public record Change(String key, String before, String after, boolean needsRestart) {
    }
}
