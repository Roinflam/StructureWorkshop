package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.SwClientConfig;

/**
 * 换主题时界面要做的事（规格 6.4）：换皮肤、重建开着的模组界面（状态留在界面对象和 Prefs 里，滚动位置由界面自己带过去）、
 * 写配置。只在渲染线程上调。判定（相同不换、开着弹窗先记着）在 {@link Skins} 里，纯逻辑、GameTest 能测。
 */
public final class ThemeSwitcher {
    private static final Logger LOGGER = LogUtils.getLogger();

    private ThemeSwitcher() {
    }

    /**
     * 主题对话框里选定（对话框已经先关了自己）或客户端命令：当场换、重建当前界面、写进配置。
     * 写配置会引起一次热重载，读到的和现在要的相同，什么都不做。
     */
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

    /**
     * 配置热改（已排回渲染线程）：没开模组界面就只换主题；开着且没弹窗就当场重建；有弹窗（或开着保存框这类表单界面）
     * 等关了再换。
     */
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
