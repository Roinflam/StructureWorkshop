package pers.roinflam.structworkshop.client.ui.theme;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.core.SwClientConfig;

// 配置写的主题可以是没做好的，实际用的退回工坊：requested() 是配置要的，current() 是在用的。
// apply 只在渲染线程上调，配置热改由 UiKitModule 排回渲染线程，免得一帧画到一半换了主题。
// 热改时界面上开着弹窗就先不换，记成 pending()，弹窗都关了再换，免得正在填的弹窗被关掉；主题对话框里选的不走这条。
public final class Skins {
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Map<UiThemeId, UiSkin> TEST_SKINS = new EnumMap<>(UiThemeId.class);
    private static volatile UiThemeId requested = UiThemeId.WORKSHOP;
    private static volatile UiSkin current = WorkshopSkin.INSTANCE;
    @Nullable
    private static volatile UiThemeId pending;

    private Skins() {
    }

    public static UiSkin current() {
        return current;
    }

    public static UiThemeId requested() {
        return requested;
    }

    @Nullable
    public static UiThemeId pending() {
        return pending;
    }

    public static boolean implemented(UiThemeId id) {
        return id != null && of(id).id() == id;
    }

    public static UiSkin of(UiThemeId id) {
        UiSkin test = TEST_SKINS.get(id);
        if (test != null) {
            return test;
        }
        if (id == UiThemeId.MOONLIT) {
            return MoonlitSkin.INSTANCE;
        }
        if (id == UiThemeId.ADVANCEMENT) {
            return AdvancementSkin.INSTANCE;
        }
        if (id == UiThemeId.CLASSIC) {
            return ClassicSkin.INSTANCE;
        }
        if (id == UiThemeId.BOOK) {
            return BookSkin.INSTANCE;
        }
        return WorkshopSkin.INSTANCE;
    }

    public static boolean apply(@Nullable UiThemeId id) {
        UiThemeId want = id == null ? UiThemeId.DEFAULT : id;
        pending = null;
        if (want == requested && of(want) == current) {
            return false;
        }
        requested = want;
        UiSkin next = of(want);
        UiSkin prev = current;
        current = next;
        if (next != prev) {
            for (Runnable r : LISTENERS) {
                r.run();
            }
        }
        return true;
    }

    public static boolean offerFromConfig(@Nullable UiThemeId id, boolean modalOpen) {
        UiThemeId want = id == null ? UiThemeId.DEFAULT : id;
        if (want == requested) {
            pending = null;
            return false;
        }
        if (modalOpen) {
            pending = want;
            return false;
        }
        return apply(want);
    }

    public static boolean applyPending(boolean modalOpen) {
        UiThemeId p = pending;
        if (p == null || modalOpen) {
            return false;
        }
        return apply(p);
    }

    // 配置没加载（专用服、GameTest）时用默认值
    public static UiThemeId configured() {
        try {
            return SwClientConfig.UI_THEME.get();
        } catch (RuntimeException e) {
            return UiThemeId.DEFAULT;
        }
    }

    public static void reloadFromConfig() {
        apply(configured());
    }

    public static void addListener(Runnable r) {
        LISTENERS.add(r);
    }

    public static void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    // 只有工坊一套真皮肤，测换主题要靠假皮肤
    public static void overrideForTest(UiThemeId id, @Nullable UiSkin skin) {
        if (skin == null) {
            TEST_SKINS.remove(id);
        } else {
            TEST_SKINS.put(id, skin);
        }
        if (skin == null && current.id() == id && current != WorkshopSkin.INSTANCE) {
            current = of(requested);
        }
    }
}
