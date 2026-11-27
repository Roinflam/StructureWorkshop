package pers.roinflam.structworkshop.client.ui.theme;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.core.SwClientConfig;

/**
 * 当前界面主题。配置 ui.theme 读进来、热改时换；还没做好的主题退回工坊（{@link #of}），
 * 所以配置写的是某套没做好的、实际用的可以是工坊：{@link #requested()} 是配置要的，{@link #current()} 是在用的。
 *
 * <p>换主题时在调 {@link #apply} 的那个线程上通知监听者。只在渲染线程上调 apply：配置热改由 UiKitModule
 * 排回渲染线程再调，免得一帧画到一半换了主题。界面怎么跟着重建在 {@code kit.ThemeSwitcher}。
 *
 * <p>配置热改（玩家手改配置文件）时界面上开着弹窗就先不换，记成 {@link #pending()}，等弹窗都关了再换
 * （{@link #applyPending}），免得正在填的弹窗被关掉。在主题对话框里选的不走这条：对话框先关自己再换。
 */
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

    /** 配置里写的主题（可能还没做好，实际在用的看 {@link #current()}）。 */
    public static UiThemeId requested() {
        return requested;
    }

    /** 配置热改要换、但因为开着弹窗还没换的主题；没有是 null。 */
    @Nullable
    public static UiThemeId pending() {
        return pending;
    }

    /** 这个主题做好了没有：没做好的在主题列表里灰掉，选了也退回工坊。只看 {@link #of}，新主题只在那里登记。 */
    public static boolean implemented(UiThemeId id) {
        return id != null && of(id).id() == id;
    }

    /** 主题的实现；没做好的退回工坊。新做好一套主题就在这里加一个分支。 */
    public static UiSkin of(UiThemeId id) {
        UiSkin test = TEST_SKINS.get(id);
        if (test != null) {
            return test;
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

    /**
     * 换成 id 对应的主题，清掉待换的。配置要的主题没变就什么都不做、返回 false（自己写配置引起的那次热重载走到这里）；
     * 变了返回 true（实际在用的皮肤可能没变，比如两套都退回工坊，界面照样重建一次，代价很小）。
     * 实际在用的皮肤变了才通知监听者。
     */
    public static boolean apply(@Nullable UiThemeId id) {
        UiThemeId want = id == null ? UiThemeId.WORKSHOP : id;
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

    /**
     * 配置热改读到 id。和配置要的相同：清掉待换的、返回 false。开着弹窗：记成待换、返回 false。
     * 否则当场 {@link #apply}，返回它的结果（true = 调用方要重建界面）。
     */
    public static boolean offerFromConfig(@Nullable UiThemeId id, boolean modalOpen) {
        UiThemeId want = id == null ? UiThemeId.WORKSHOP : id;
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

    /** 每帧开头调：有待换的、弹窗也都关了，就换上并返回 true（调用方重建界面）。 */
    public static boolean applyPending(boolean modalOpen) {
        UiThemeId p = pending;
        if (p == null || modalOpen) {
            return false;
        }
        return apply(p);
    }

    /** 读配置 ui.theme；配置没加载（专用服、GameTest）时用默认值。 */
    public static UiThemeId configured() {
        try {
            return SwClientConfig.UI_THEME.get();
        } catch (RuntimeException e) {
            return UiThemeId.WORKSHOP;
        }
    }

    /** 按配置 ui.theme 换（启动时，还没有界面）。 */
    public static void reloadFromConfig() {
        apply(configured());
    }

    public static void addListener(Runnable r) {
        LISTENERS.add(r);
    }

    public static void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    /**
     * 只给 GameTest 用：让 {@link #of} 对某个主题返回一套假皮肤（只有工坊一套真皮肤时测换主题），skin 为 null 撤掉。
     * 撤掉时如果正用着它，退回配置要的那套。
     */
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
