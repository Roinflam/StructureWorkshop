package pers.roinflam.structworkshop.core;

import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.platform.Platform;

// 做过的记在 config/structworkshop/client-migrations.txt，一行一项。
// 客户端配置第一次载入后、开任何界面之前调。
public final class ClientMigrations {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String FILE_NAME = "client-migrations.txt";
    public static final String MOONLIT_DEFAULT = "theme-moonlit-default";

    private ClientMigrations() {
    }

    // 默认主题换成月夜像素以前，配置文件第一次生成就写进了 theme = WORKSHOP，没记录玩家是否亲自选过；
    // 所以没迁移过、还是 WORKSHOP 的一律换成新默认，选过别的主题的不动。
    public static UiThemeId migrateTheme(UiThemeId configured, boolean done) {
        return !done && configured == UiThemeId.WORKSHOP ? UiThemeId.DEFAULT : configured;
    }

    public static void run() {
        Path file;
        List<String> done;
        try {
            file = Platform.get().configDir().resolve(SwIds.MODID).resolve(FILE_NAME);
            done = Files.exists(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : new ArrayList<>();
        } catch (Exception e) {
            LOGGER.warn("could not read {}, skipping client migrations", FILE_NAME, e);
            return;
        }
        if (done.contains(MOONLIT_DEFAULT)) {
            return;
        }
        try {
            UiThemeId was = SwClientConfig.UI_THEME.get();
            UiThemeId now = migrateTheme(was, false);
            if (now != was) {
                SwClientConfig.UI_THEME.set(now);
                SwClientConfig.SPEC.save();
                LOGGER.info("ui.theme {} -> {} (new default theme)", was, now);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("could not migrate ui.theme", e);
            return;
        }
        List<String> out = new ArrayList<>(done);
        out.add(MOONLIT_DEFAULT);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, out, StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("could not write {}", file, e);
        }
    }
}
