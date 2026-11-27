package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.function.Predicate;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * 输入框的编辑逻辑：文字、光标、选区、剪贴板，单行和多行共用（单行不收换行）。
 * 按键的行为照原版 EditBox 的写法：←→ 移动（Shift 选、Ctrl 按词）、Home / End、Backspace / Delete（Ctrl 按词）、
 * Ctrl+A / C / V / X；多行另有 ↑↓ 由外面按排版换算成位置后调 {@link #moveTo}。
 *
 * <p>没直接用 EditBox 来画字：它画字带阴影，和界面「文字不加阴影」的规矩冲突，光标、选区也只能画在整数 GUI 坐标上。
 * 字和光标由输入框自己按 UiText 的物理像素对齐画，这里只管数据。
 */
final class TextEditModel {
    private String value = "";
    private int cursor;
    private int anchor;
    private int maxLength;
    private final boolean multiline;
    private Predicate<String> filter = s -> true;
    /** 光标上次动的时间，闪烁从这里重新起算（打字时光标常亮）。 */
    private long blinkStartNs = System.nanoTime();

    TextEditModel(int maxLength, boolean multiline) {
        this.maxLength = Math.max(1, maxLength);
        this.multiline = multiline;
    }

    String value() {
        return value;
    }

    int cursor() {
        return cursor;
    }

    int anchor() {
        return anchor;
    }

    int selStart() {
        return Math.min(cursor, anchor);
    }

    int selEnd() {
        return Math.max(cursor, anchor);
    }

    boolean hasSelection() {
        return cursor != anchor;
    }

    void setMaxLength(int n) {
        maxLength = Math.max(1, n);
        if (value.length() > maxLength) {
            value = value.substring(0, maxLength);
            clampCursor();
        }
    }

    void setFilter(Predicate<String> f) {
        this.filter = f == null ? s -> true : f;
    }

    /** 直接设值（不过滤），光标放到末尾。 */
    void set(String v) {
        String s = v == null ? "" : v;
        if (!multiline) {
            s = s.replace('\n', ' ');
        }
        if (s.length() > maxLength) {
            s = s.substring(0, maxLength);
        }
        value = s;
        cursor = s.length();
        anchor = cursor;
        touch();
    }

    /** 光标是不是在亮的那半个周期（半周期由主题给，工坊 500 ms 一亮一灭）。 */
    boolean caretVisible() {
        long ms = (System.nanoTime() - blinkStartNs) / 1_000_000L;
        long half = Math.max(1, Ui.motion().caretBlinkMs());
        return LayoutMath.reduceMotion() || (ms / half) % 2L == 0L;
    }

    void touch() {
        blinkStartNs = System.nanoTime();
    }

    private void clampCursor() {
        cursor = Math.max(0, Math.min(value.length(), cursor));
        anchor = Math.max(0, Math.min(value.length(), anchor));
    }

    void moveTo(int pos, boolean select) {
        cursor = Math.max(0, Math.min(value.length(), pos));
        if (!select) {
            anchor = cursor;
        }
        touch();
    }

    void selectAll() {
        anchor = 0;
        cursor = value.length();
        touch();
    }

    /** 选中光标所在的词（双击用）。 */
    void selectWordAt(int pos) {
        int p = Math.max(0, Math.min(value.length(), pos));
        anchor = StringSplitter.getWordPosition(value, -1, Math.min(value.length(), p + 1), false);
        if (anchor > p) {
            anchor = p;
        }
        cursor = StringSplitter.getWordPosition(value, 1, p, false);
        touch();
    }

    String selected() {
        return value.substring(selStart(), selEnd());
    }

    /** 在光标处插入文字（替换选区）；过滤非法字符、按 maxLength 截断、整串过一遍 filter。返回是否改了值。 */
    boolean insert(String text) {
        StringBuilder clean = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r') {
                continue;
            }
            if (c == '\n') {
                clean.append(multiline ? '\n' : ' ');
            } else if (c == '\t') {
                clean.append(' ');
            } else if (SharedConstants.isAllowedChatCharacter(c)) {
                clean.append(c);
            }
        }
        int s = selStart();
        int e = selEnd();
        int room = maxLength - (value.length() - (e - s));
        if (room <= 0 && clean.length() > 0 && s == e) {
            return false;
        }
        String ins = clean.length() > room ? clean.substring(0, Math.max(0, room)) : clean.toString();
        // 截断时别把补充平面字符（两个 char）劈成两半
        if (!ins.isEmpty() && Character.isHighSurrogate(ins.charAt(ins.length() - 1))) {
            ins = ins.substring(0, ins.length() - 1);
        }
        String next = value.substring(0, s) + ins + value.substring(e);
        if (!filter.test(next)) {
            return false;
        }
        boolean changed = !next.equals(value);
        value = next;
        cursor = s + ins.length();
        anchor = cursor;
        touch();
        return changed;
    }

    /** 删除：有选区删选区，否则按 dir（−1 往前、+1 往后）删一个字或（word）一个词。 */
    boolean delete(int dir, boolean word) {
        if (hasSelection()) {
            return insert("");
        }
        int to;
        if (word) {
            to = StringSplitter.getWordPosition(value, dir, cursor, true);
        } else {
            to = cursor + dir;
            if (dir < 0 && to > 0 && Character.isLowSurrogate(value.charAt(to)) && Character.isHighSurrogate(
                    value.charAt(to - 1))) {
                to--;
            } else if (dir > 0 && to < value.length() && Character.isLowSurrogate(value.charAt(to))) {
                to++;
            }
        }
        to = Math.max(0, Math.min(value.length(), to));
        if (to == cursor) {
            return false;
        }
        int a = Math.min(to, cursor);
        int b = Math.max(to, cursor);
        String next = value.substring(0, a) + value.substring(b);
        if (!filter.test(next)) {
            return false;
        }
        value = next;
        cursor = a;
        anchor = a;
        touch();
        return true;
    }

    /**
     * 处理编辑类按键。返回 0 = 没处理，1 = 处理了（光标 / 选区动了），2 = 处理了而且文字变了。
     * Home / End 在多行里是行首行尾，由外面先处理；这里的 Home / End 是整段的开头结尾。
     */
    int key(int key) {
        boolean shift = Screen.hasShiftDown();
        boolean ctrl = Screen.hasControlDown();
        if (Screen.isSelectAll(key)) {
            selectAll();
            return 1;
        }
        if (Screen.isCopy(key)) {
            Minecraft.getInstance().keyboardHandler.setClipboard(selected());
            return 1;
        }
        if (Screen.isPaste(key)) {
            return insert(Minecraft.getInstance().keyboardHandler.getClipboard()) ? 2 : 1;
        }
        if (Screen.isCut(key)) {
            Minecraft.getInstance().keyboardHandler.setClipboard(selected());
            return insert("") ? 2 : 1;
        }
        switch (key) {
            case GLFW.GLFW_KEY_BACKSPACE:
                return delete(-1, ctrl) ? 2 : 1;
            case GLFW.GLFW_KEY_DELETE:
                return delete(1, ctrl) ? 2 : 1;
            case GLFW.GLFW_KEY_LEFT: {
                if (hasSelection() && !shift) {
                    moveTo(selStart(), false);
                } else {
                    int to = ctrl ? StringSplitter.getWordPosition(value, -1, cursor, true) : step(-1);
                    moveTo(to, shift);
                }
                return 1;
            }
            case GLFW.GLFW_KEY_RIGHT: {
                if (hasSelection() && !shift) {
                    moveTo(selEnd(), false);
                } else {
                    int to = ctrl ? StringSplitter.getWordPosition(value, 1, cursor, true) : step(1);
                    moveTo(to, shift);
                }
                return 1;
            }
            case GLFW.GLFW_KEY_HOME:
                moveTo(0, shift);
                return 1;
            case GLFW.GLFW_KEY_END:
                moveTo(value.length(), shift);
                return 1;
            default:
                return 0;
        }
    }

    private int step(int dir) {
        int to = cursor + dir;
        if (to > 0 && to < value.length() && Character.isLowSurrogate(value.charAt(to))
                && Character.isHighSurrogate(value.charAt(to - 1))) {
            to += dir;
        }
        return Math.max(0, Math.min(value.length(), to));
    }

    /** 打一个字。 */
    boolean typed(char c) {
        if (!SharedConstants.isAllowedChatCharacter(c)) {
            return false;
        }
        return insert(Character.toString(c));
    }
}
