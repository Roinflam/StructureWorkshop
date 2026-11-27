package pers.roinflam.structworkshop.platform.fabric;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import fuzs.forgeconfigapiport.api.config.v2.ModConfigEvents;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ConfigFileTypeHandler;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.ConfigReload;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ConfigReloadResult;
import pers.roinflam.structworkshop.platform.PlatformConfig;

/**
 * 照内嵌配置库（Forge Config API Port 8）自己的文件监视线程的做法读一遍、补正、清缓存，再发一次它的 reloading 回调，
 * 各模块原有的热改处理照常跑。和 Forge 版逐步对应，只是事件换成配置库的回调。
 */
public final class FabricPlatformConfig implements PlatformConfig {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public ConfigReloadResult reloadCommon() {
        ModConfig cfg = find();
        if (cfg == null || !(cfg.getConfigData() instanceof CommentedFileConfig file)) {
            return new ConfigReloadResult("structworkshop-common.toml", List.of(), false, "not loaded", false);
        }
        Path path = file.getNioPath();
        String name = path.getFileName().toString();
        // 配置库的监视线程可能已经把写坏的文件改回了默认值，这时下面读到的就是改过的，先把这件事报出来
        FabricConfigBackups.check();
        // 先单独解析一遍：读坏了的话 load() 会把内存里的配置清掉一半，这里先挡下来，当前设置保持不变
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            TomlFormat.instance().createParser().parse(r);
        } catch (Exception e) {
            LOGGER.warn("structworkshop: cannot read {}: {}", path, e.toString());
            return new ConfigReloadResult(name, List.of(), false,
                    e.getMessage() != null ? e.getMessage() : e.toString(), e instanceof ParsingException);
        }
        Map<String, Object> before = values();
        boolean corrected = false;
        synchronized (file) {
            file.load();
            if (!SwConfig.SPEC.isCorrect(file)) {
                ConfigFileTypeHandler.backUpConfig(file);
                SwConfig.SPEC.correct(file);
                file.save();
                corrected = true;
                FabricConfigBackups.accept(path);
            }
        }
        SwConfig.SPEC.afterReload();
        ModConfigEvents.reloading(SwIds.MODID).invoker().onModConfigReloading(cfg);
        Map<String, Object> after = values();
        List<ConfigReloadResult.Change> changes = new ArrayList<>();
        for (Map.Entry<String, Object> e : after.entrySet()) {
            Object old = before.get(e.getKey());
            if (!Objects.equals(old, e.getValue())) {
                changes.add(new ConfigReloadResult.Change(e.getKey(), String.valueOf(old), String.valueOf(e.getValue()),
                        ConfigReload.RESTART_KEYS.contains(e.getKey())));
            }
        }
        LOGGER.info("structworkshop: reloaded {} by command, {} value(s) changed{}", name, changes.size(),
                corrected ? ", file corrected" : "");
        return new ConfigReloadResult(name, changes, corrected, null, false);
    }

    private static @Nullable ModConfig find() {
        Set<ModConfig> set = ConfigTracker.INSTANCE.configSets().get(ModConfig.Type.COMMON);
        if (set == null) {
            return null;
        }
        synchronized (set) {
            for (ModConfig c : set) {
                if (c.getSpec() == SwConfig.SPEC) {
                    return c;
                }
            }
        }
        return null;
    }

    /** 每个键现在的值，键是「节.键」。 */
    private static Map<String, Object> values() {
        Map<String, Object> out = new LinkedHashMap<>();
        walk(SwConfig.SPEC.getValues(), "", out);
        return out;
    }

    private static void walk(UnmodifiableConfig c, String prefix, Map<String, Object> out) {
        for (UnmodifiableConfig.Entry e : c.entrySet()) {
            Object v = e.getValue();
            String key = prefix + e.getKey();
            if (v instanceof UnmodifiableConfig sub) {
                walk(sub, key + ".", out);
            } else if (v instanceof ForgeConfigSpec.ConfigValue<?> cv) {
                out.put(key, cv.get());
            }
        }
    }
}
