package pers.roinflam.structworkshop.platform.fabric;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.Lock;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.ConfigReload;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ConfigReloadResult;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.platform.PlatformConfig;

/**
 * 内嵌配置库（Forge Config API Port 21）照搬了 NeoForge 的 ConfigTracker，重读和 NeoForge 版一样走它的 loadConfig
 * （读档、补正并备份、套用、发 reloading 回调）。它不公开，这里反射调它，各模块原有的热改处理照常跑。
 */
public final class FabricPlatformConfig implements PlatformConfig {
    private static final Logger LOGGER = LogUtils.getLogger();
    @Nullable
    private static volatile ModConfig common;

    public static void setCommon(ModConfig config) {
        common = config;
    }

    @Override
    public ConfigReloadResult reloadCommon() {
        ModConfig cfg = ModConfigs.getFileMap().getOrDefault("structworkshop-common.toml", common);
        if (cfg == null || cfg.getType() != ModConfig.Type.COMMON || !SwIds.MODID.equals(cfg.getModId())) {
            return new ConfigReloadResult("structworkshop-common.toml", List.of(), false, "COMMON config not registered", false);
        }
        Path path;
        try {
            path = cfg.getFullPath();
        } catch (IllegalStateException e) {
            // 内存配置没有文件路径。只重读本模组登记的通用配置，仍由加载器校验和绑定。
            path = Platform.get().configDir().resolve(cfg.getFileName());
        }
        String name = path.getFileName().toString();
        // 配置库的监视线程可能已经把写坏的文件改回了默认值，这时下面读到的就是改过的，先把这件事报出来
        FabricConfigBackups.check();
        // 先单独解析一遍：配置库读坏了的文件会备份后删掉、按默认值重建，这里先挡下来，当前设置保持不变
        CommentedConfig parsed;
        try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            parsed = TomlFormat.instance().createParser().parse(r);
        } catch (Exception e) {
            LOGGER.warn("structworkshop: cannot read {}: {}", path, e.toString());
            return new ConfigReloadResult(name, List.of(), false,
                    e.getMessage() != null ? e.getMessage() : e.toString(), e instanceof ParsingException);
        }
        boolean corrected = !SwConfig.SPEC.isCorrect(parsed);
        Map<String, Object> before = values();
        try {
            load(cfg, path);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e instanceof InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : e;
            LOGGER.warn("structworkshop: reloading {} failed", path, cause);
            return new ConfigReloadResult(name, List.of(), false,
                    cause.getMessage() != null ? cause.getMessage() : cause.toString(), false);
        }
        if (corrected) {
            FabricConfigBackups.accept(path);
        }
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

    private static void load(ModConfig cfg, Path path) throws ReflectiveOperationException {
        Method m = ConfigTracker.class.getDeclaredMethod("loadConfig", ModConfig.class, Path.class, Consumer.class);
        m.setAccessible(true);
        Consumer<ModConfig> event = c -> NeoForgeModConfigEvents.reloading(c.getModId()).invoker()
                .onModConfigReloading(c);
        // 和监视线程一样持着这份配置的锁，免得和它同时读写文件
        Field lockField = ModConfig.class.getDeclaredField("lock");
        lockField.setAccessible(true);
        Lock lock = (Lock) lockField.get(cfg);
        lock.lock();
        try {
            m.invoke(null, cfg, path, event);
        } finally {
            lock.unlock();
        }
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
            } else if (v instanceof ModConfigSpec.ConfigValue<?> cv) {
                out.put(key, SwConfig.SPEC.isLoaded() ? cv.get() : cv.getDefault());
            }
        }
    }
}
