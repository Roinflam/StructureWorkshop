package pers.roinflam.structworkshop.core;

import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.platform.ConfigReloadResult;
import pers.roinflam.structworkshop.platform.PlatformConfig;

/**
 * 手动重读 structworkshop-common.toml（/sw reload）。Forge 1.20.1 的配置文件监视（night-config 3.6.4）收到 count &gt; 1 的
 * 修改事件就跳过，而记事本、脚本这类「整个文件重写」的保存在 Windows 上恰好是先截断再写入、合成一条 count = 2，
 * 所以手改配置经常不会自动生效。怎么重读各加载器写法不同，在 {@link PlatformConfig#reloadCommon()} 里。
 */
public final class ConfigReload {
    /** 改了要重启服务器才生效的键（见 SwConfig 里各自的说明）。 */
    public static final Set<String> RESTART_KEYS = Set.of("natives.enabled", "command.alias");

    public record Change(String key, String before, String after, boolean needsRestart) {
    }

    /** error 不为 null 时没有换上新内容，别的字段都是空的；badSyntax 区分「文件写坏了」和读不到文件这类别的原因。 */
    public record Outcome(String file, List<Change> changes, boolean corrected, @Nullable String error,
                          boolean badSyntax) {
        public boolean ok() {
            return error == null;
        }
    }

    private ConfigReload() {
    }

    /** 主线程上调。 */
    public static Outcome reload() {
        ConfigReloadResult r = PlatformConfig.get().reloadCommon();
        return new Outcome(r.file(),
                r.changes().stream().map(c -> new Change(c.key(), c.before(), c.after(), c.needsRestart())).toList(),
                r.corrected(), r.error(), r.badSyntax());
    }
}
