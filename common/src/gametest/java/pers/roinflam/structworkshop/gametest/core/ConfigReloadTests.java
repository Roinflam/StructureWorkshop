package pers.roinflam.structworkshop.gametest.core;

import java.lang.reflect.Field;
import java.util.Objects;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.core.ConfigReload;
import pers.roinflam.structworkshop.core.StartupConfig;

/** /sw reload 顺带重读 structworkshop-common.toml。 */
public final class ConfigReloadTests {
    private ConfigReloadTests() {
    }

    // 文件没动过时重读一遍：读得出、没有一项变化、不补正（不能把配置读丢或改掉）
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

    // 启动配置按行读，前 11 种写法的结果是以前用 night-config 读出来的，不能变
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
        // 写法、期望值；null 表示整份读不懂（调用方按默认值 true）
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
}
