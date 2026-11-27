package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import org.slf4j.Logger;

/**
 * 输入法开关的对接。IMBlocker（中文整合包常装的「输入法冲突修复」）平时关掉系统输入法，
 * 只给它认识的原版 / 常见模组输入框打开；我们的输入框是自己画的，它认不出来，中文就打不进去。
 * 这里在我们的文字输入框拿到焦点时，把它「当前界面想要输入法」的开关打开，失去焦点时关上。
 * 没装 IMBlocker、或者版本对不上（5.1 之前没有这套接口），什么也不做：原版本来就不拦输入法。
 */
final class ImeBridge {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean resolved;
    private static Object container;
    private static Method setPreferred;
    private static Method getPreferred;

    private ImeBridge() {
    }

    /**
     * 想不想要输入法；和 IMBlocker 那边现在的状态一样就不动。每次都对照它的实际状态，
     * 因为切界面时它会按新界面自己重设，不一定在我们的焦点设好之前还是之后。
     */
    static void want(boolean on) {
        if (!resolve()) {
            return;
        }
        try {
            if ((Boolean) getPreferred.invoke(container) != on) {
                setPreferred.invoke(container, on);
                LOGGER.debug("structworkshop: IME {} through IMBlocker", on ? "on" : "off");
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("structworkshop: cannot switch IME through IMBlocker, giving up", e);
            setPreferred = null;
        }
    }

    private static boolean resolve() {
        if (!resolved) {
            resolved = true;
            try {
                Class<?> c = Class.forName("io.github.reserveword.imblocker.common.gui.FocusContainer");
                container = c.getField("MINECRAFT").get(null);
                setPreferred = c.getMethod("setPreferredState", boolean.class);
                getPreferred = c.getMethod("getPreferredState");
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                setPreferred = null;
            }
        }
        return setPreferred != null;
    }
}
