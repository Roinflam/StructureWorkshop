package pers.roinflam.structworkshop.client.ui.kit;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * 系统鼠标指针（设计 10.2）：GLFW 标准光标第一次用时 glfwCreateStandardCursor 建好留着；
 * 只在形状变了时调 glfwSetCursor。界面关掉时 {@link #reset()} 设回 0（系统默认箭头）。只在渲染线程用。
 */
final class Cursors {
    private static final Map<Cursor, Long> HANDLES = new EnumMap<>(Cursor.class);
    private static Cursor applied = Cursor.DEFAULT;

    private Cursors() {
    }

    static void apply(Cursor cursor) {
        if (cursor == applied) {
            return;
        }
        applied = cursor;
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (cursor == Cursor.DEFAULT) {
            GLFW.glfwSetCursor(window, 0L);
            return;
        }
        long handle = HANDLES.computeIfAbsent(cursor, c -> GLFW.glfwCreateStandardCursor(shape(c)));
        GLFW.glfwSetCursor(window, handle);
    }

    static void reset() {
        applied = Cursor.DEFAULT;
        GLFW.glfwSetCursor(Minecraft.getInstance().getWindow().getWindow(), 0L);
    }

    static Cursor applied() {
        return applied;
    }

    private static int shape(Cursor c) {
        switch (c) {
            case HAND:
                return GLFW.GLFW_HAND_CURSOR;
            case IBEAM:
                return GLFW.GLFW_IBEAM_CURSOR;
            case HRESIZE:
                return GLFW.GLFW_HRESIZE_CURSOR;
            case CROSSHAIR:
                return GLFW.GLFW_CROSSHAIR_CURSOR;
            default:
                return GLFW.GLFW_ARROW_CURSOR;
        }
    }
}
