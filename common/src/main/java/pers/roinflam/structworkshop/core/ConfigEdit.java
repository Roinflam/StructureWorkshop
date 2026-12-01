package pers.roinflam.structworkshop.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * 配置界面保存 structworkshop-common.toml：改内存里的值、写回文件，再照 /sw reload 重读一遍，
 * 各模块的热改处理照常跑。变化列表在写之前自己记，重读时内存和文件已经一样，它报不出来。
 */
public final class ConfigEdit {
    private ConfigEdit() {
    }

    /**
     * 有服务器（单人、局域网房主）时在服务器主线程上调，reload 为 true；
     * 标题界面没有服务器，只写文件不重读，进世界时照常读。
     */
    public static ConfigReload.Outcome applyCommon(Map<List<String>, Object> values, boolean reload) {
        List<ConfigReload.Change> changes = new ArrayList<>();
        for (Map.Entry<List<String>, Object> e : values.entrySet()) {
            Object node = SwConfig.SPEC.getValues().get(e.getKey());
            if (!(node instanceof ForgeConfigSpec.ConfigValue<?> cv)) {
                continue;
            }
            Object before = cv.get();
            if (Objects.equals(before, e.getValue())) {
                continue;
            }
            set(cv, e.getValue());
            String key = String.join(".", e.getKey());
            changes.add(new ConfigReload.Change(key, String.valueOf(before), String.valueOf(e.getValue()),
                    ConfigReload.RESTART_KEYS.contains(key)));
        }
        if (changes.isEmpty()) {
            return new ConfigReload.Outcome("structworkshop-common.toml", List.of(), false, null, false);
        }
        SwConfig.SPEC.save();
        if (!reload) {
            return new ConfigReload.Outcome("structworkshop-common.toml", changes, false, null, false);
        }
        ConfigReload.Outcome o = ConfigReload.reload();
        if (!o.ok()) {
            return o;
        }
        return new ConfigReload.Outcome(o.file(), changes, o.corrected(), null, false);
    }

    @SuppressWarnings("unchecked")
    private static <T> void set(ForgeConfigSpec.ConfigValue<T> cv, Object value) {
        cv.set((T) value);
    }
}
