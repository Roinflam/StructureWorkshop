package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.SwClientConfig;

// 只在渲染线程上调。判定（相同不换、开着弹窗先记着）在 Skins 里，纯逻辑、GameTest 能测。
public final class ThemeSwitcher {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ThemeSwitcher() {
    }

    // 写配置会引起一次热重载，读到的和现在要的相同，什么都不做。
    public static void choose(UiThemeId id) {
        if (Skins.apply(id)) {
            LOGGER.debug("ui.theme chosen: {}", id);
            rebuildCurrent();
        }
        try {
            if (SwClientConfig.UI_THEME.get() != id) {
                SwClientConfig.UI_THEME.set(id);
                SwClientConfig.SPEC.save();
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Could not save ui.theme = {}", id, e);
        }
    }

    public static void onConfigReload() {
        SwScreen s = Minecraft.getInstance().screen instanceof SwScreen sw ? sw : null;
        boolean modal = s != null && s.holdsThemeSwitch();
        boolean changed = Skins.offerFromConfig(Skins.configured(), modal);
        LOGGER.debug("ui.theme reloaded: requested={} pending={} rebuilt={}", Skins.requested(), Skins.pending(),
                changed && s != null);
        if (changed && s != null) {
            s.rebuildForTheme();
        }
    }

    static void logPendingApplied() {
        LOGGER.debug("ui.theme pending applied after modals closed: {}", Skins.requested());
    }

    private static void rebuildCurrent() {
        if (Minecraft.getInstance().screen instanceof SwScreen s) {
            s.rebuildForTheme();
        }
    }
}
