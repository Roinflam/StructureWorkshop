package pers.roinflam.structworkshop.gametest.core;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.common.ModConfigSpec;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.ConfigEdit;
import pers.roinflam.structworkshop.core.ConfigReload;
import pers.roinflam.structworkshop.core.StartupConfig;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwConfig;

public final class ConfigReloadTests {
    private ConfigReloadTests() {
    }

    @GameTest(template = "empty")
    public static void reloadUnchangedFile(GameTestHelper helper) {
        ConfigReload.Outcome o = ConfigReload.reload();
        if (!o.ok()) {
            throw new GameTestAssertException("读不出配置：" + o.error());
        }
        if (!o.changes().isEmpty()) {
            throw new GameTestAssertException("文件没改，却报了变化：" + o.changes());
        }
        if (!o.file().equals("structworkshop-common.toml")) {
            throw new GameTestAssertException("文件名不对：" + o.file());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void reloadInMemoryConfig(GameTestHelper helper) {
        boolean before = SwConfig.WORLDGEN_LOG_PLACEMENTS.get();
        try {
            // common 编译期拿不到完整的配置库 API，ModConfigs 要反射取。
            Class<?> configs = Class.forName("net.neoforged.fml.config.ModConfigs");
            Object cfg = ((Map<?, ?>) configs.getMethod("getFileMap").invoke(null)).get("structworkshop-common.toml");
            var fullPath = cfg.getClass().getMethod("getFullPath");
            Path path = (Path) fullPath.invoke(cfg);
            byte[] disk = Files.readAllBytes(path);
            Class.forName("net.neoforged.fml.config.ConfigTracker")
                    .getMethod("acceptSyncedConfig", cfg.getClass(), byte[].class).invoke(null, cfg, disk);
            SwConfig.WORLDGEN_LOG_PLACEMENTS.set(!before);
            ConfigReload.Outcome o = ConfigReload.reload();
            if (!o.ok() || SwConfig.WORLDGEN_LOG_PLACEMENTS.get() != before
                    || o.changes().stream().noneMatch(c -> c.key().equals("worldgen.logPlacements"))) {
                throw new GameTestAssertException("未从文件恢复设置：" + o);
            }
            if (!path.equals(fullPath.invoke(cfg)) || !Arrays.equals(disk, Files.readAllBytes(path))) {
                throw new GameTestAssertException("重载改变了配置路径或文件内容");
            }
            ConfigReload.Outcome again = ConfigReload.reload();
            if (!again.ok() || !again.changes().isEmpty()) {
                throw new GameTestAssertException("第二次重载结果不对：" + again);
            }
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new GameTestAssertException("无法切换内存配置：" + e);
        }
        helper.succeed();
    }

    // 前 11 种写法的期望值是 night-config 读出来的结果，不能变。
    @GameTest(template = "empty")
    public static void startupConfigMatchesTomlReading(GameTestHelper helper) {
        String defaultText;
        try {
            Field f = StartupConfig.class.getDeclaredField("DEFAULT_TEXT");
            f.setAccessible(true);
            defaultText = (String) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new GameTestAssertException("取不到默认文本：" + e);
        }
        // null 表示整份读不懂，调用方按默认值 true。
        Object[][] cases = {
                {"default", defaultText, true},
                {"false", "registerWandItem = false\n", false},
                {"true", "registerWandItem = true\n", true},
                {"empty", "", true},
                {"missing_key", "otherKey = 1\n", true},
                {"string_FALSE", "registerWandItem = \"FALSE\"\n", false},
                {"string_yes", "registerWandItem = \"yes\"\n", true},
                {"int", "registerWandItem = 0\n", true},
                {"in_table", "[startup]\nregisterWandItem = false\n", true},
                {"broken", "registerWandItem = = false\n", null},
                {"duplicate", "registerWandItem = false\nregisterWandItem = true\n", null},
                {"crlf_comment", "# x\r\nregisterWandItem = false # off\r\n", false},
                {"bare_FALSE", "registerWandItem = FALSE\n", null},
                {"array_after", "registerWandItem = false\nlist = [\n  \"a\", # c\n  \"b\"\n]\n", false},
        };
        for (Object[] c : cases) {
            Boolean got;
            try {
                got = StartupConfig.readRegisterWandItem((String) c[1]);
            } catch (IllegalArgumentException e) {
                got = null;
            }
            if (!Objects.equals(got, c[2])) {
                throw new GameTestAssertException(c[0] + "：期望 " + c[2] + "，读到 " + got);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void configScreenSaveMatchesReload(GameTestHelper helper) {
        boolean before = SwConfig.WORLDGEN_LOG_PLACEMENTS.get();
        List<String> path = List.of("worldgen", "logPlacements");
        try {
            ConfigReload.Outcome o = ConfigEdit.applyCommon(Map.of(path, !before), true);
            if (!o.ok() || o.changes().size() != 1) {
                throw new GameTestAssertException("保存结果不对：" + o);
            }
            ConfigReload.Change ch = o.changes().get(0);
            if (!ch.key().equals("worldgen.logPlacements") || !ch.after().equals(String.valueOf(!before)) || ch.needsRestart()) {
                throw new GameTestAssertException("变化记录不对：" + ch);
            }
            if (SwConfig.WORLDGEN_LOG_PLACEMENTS.get() == before) {
                throw new GameTestAssertException("重读后值又变回去了，文件没写进去");
            }
            if (!ConfigEdit.applyCommon(Map.of(path, !before), true).changes().isEmpty()) {
                throw new GameTestAssertException("值没变却报了变化");
            }
        } finally {
            ConfigEdit.applyCommon(Map.of(path, before), true);
        }
        if (SwConfig.WORLDGEN_LOG_PLACEMENTS.get() != before) {
            throw new GameTestAssertException("没能改回原值");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void startupConfigWrite(GameTestHelper helper) {
        Object[][] cases = {
                {"empty", "", false},
                {"replace", "# head\nregisterWandItem = true # keep\nother = 1\n", false},
                {"crlf", "registerWandItem = false\r\n", true},
                {"missing", "# only comment\n", false},
                {"before_table", "x = 1\n[t]\nregisterWandItem = true\n", false},
                {"broken", "registerWandItem = = true\n", false},
        };
        for (Object[] c : cases) {
            String in = (String) c[1];
            boolean v = (Boolean) c[2];
            String out = StartupConfig.withRegisterWandItem(in, v);
            if (StartupConfig.readRegisterWandItem(out) != v) {
                throw new GameTestAssertException(c[0] + "：写回后读到的不是 " + v + "：" + out);
            }
            if (c[0].equals("replace") && !(out.contains("# head") && out.contains("# keep") && out.contains("other = 1"))) {
                throw new GameTestAssertException("replace：别的行或注释丢了：" + out);
            }
            if (c[0].equals("crlf") && out.contains("\n") && !out.contains("\r\n")) {
                throw new GameTestAssertException("crlf：换行被改了");
            }
            if (c[0].equals("before_table") && !out.contains("[t]\nregisterWandItem = true")) {
                throw new GameTestAssertException("before_table：表里的同名键不该动：" + out);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void configScreenLangComplete(GameTestHelper helper) {
        List<String> keys = new ArrayList<>();
        collectKeys(SwClientConfig.SPEC.getSpec(), "structworkshop.config.client", keys);
        collectKeys(SwConfig.SPEC.getSpec(), "structworkshop.config.common", keys);
        keys.add("structworkshop.config.startup." + StartupConfig.KEY);
        keys.add("structworkshop.config.startup." + StartupConfig.KEY + ".tooltip");
        if (keys.size() < 130) {
            throw new GameTestAssertException("配置项少得不对：" + keys.size());
        }
        for (String lang : List.of("zh_cn", "en_us")) {
            JsonObject json = lang(lang);
            List<String> missing = keys.stream().filter(k -> !json.has(k)).toList();
            if (!missing.isEmpty()) {
                throw new GameTestAssertException(lang + " 缺 " + missing.size() + " 个键：" + missing);
            }
        }
        helper.succeed();
    }

    private static void collectKeys(UnmodifiableConfig spec, String prefix, List<String> out) {
        for (Map.Entry<String, Object> e : spec.valueMap().entrySet()) {
            String key = prefix + "." + e.getKey();
            if (e.getValue() instanceof UnmodifiableConfig sub) {
                out.add(key);
                collectKeys(sub, key, out);
            } else if (e.getValue() instanceof ModConfigSpec.ValueSpec vs) {
                out.add(key);
                out.add(key + ".tooltip");
                if (vs.getDefault() instanceof Enum<?> def && !(def instanceof UiThemeId)) {
                    for (Object c : def.getDeclaringClass().getEnumConstants()) {
                        out.add(key + "." + ((Enum<?>) c).name().toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
    }

    private static JsonObject lang(String name) {
        String res = "/assets/structworkshop/lang/" + name + ".json";
        try (InputStream in = ConfigReloadTests.class.getResourceAsStream(res)) {
            if (in == null) {
                throw new GameTestAssertException("找不到 " + res);
            }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("读不了 " + res + "：" + e);
        }
    }
}
