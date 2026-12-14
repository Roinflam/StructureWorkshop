package pers.roinflam.structworkshop.core;

import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.platform.ConfigReloadResult;
import pers.roinflam.structworkshop.platform.PlatformConfig;

// Forge 1.20.1 的配置文件监视（night-config 3.6.4）收到 count > 1 的修改事件就跳过；
// 记事本、脚本这类整个文件重写的保存在 Windows 上先截断再写入、合成一条 count = 2，所以手改配置经常不会自动生效。
public final class ConfigReload {
    public static final Set<String> RESTART_KEYS = Set.of("natives.enabled", "command.alias");

    public record Change(String key, String before, String after, boolean needsRestart) {
    }

    public record Outcome(String file, List<Change> changes, boolean corrected, @Nullable String error,
                          boolean badSyntax) {
        public boolean ok() {
            return error == null;
        }
    }

    private ConfigReload() {
    }

    public static Outcome reload() {
        ConfigReloadResult r = PlatformConfig.get().reloadCommon();
        return new Outcome(r.file(),
                r.changes().stream().map(c -> new Change(c.key(), c.before(), c.after(), c.needsRestart())).toList(),
                r.corrected(), r.error(), r.badSyntax());
    }
}
