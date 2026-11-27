package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;

/**
 * 自己写的多行输入框（设计 10.5），不包原版 MultiLineEditBox：它的 AbstractScrollWidget 用 GUI 坐标裁剪，
 * 在缩放 pose 下文字区会被裁错位。外框同 SwTextField；按宽度折行；光标、选区、Ctrl+A / C / V / X、Home / End、
 * 上下行移动照 EditBox 的写法；超过 maxLength 的输入截掉。高度在 minLines 到 maxLines 行之间随内容长，再多就在框里滚动，
 * 滚动手感和 SwScrollView 一样（同一套 ScrollState），裁剪走 UiCanvas。
 * {@link #setValue} 同 SwTextField：只改内容、不回调。
 */
public class SwTextArea extends SwWidget {
    private static final float PAD_X = UiTheme.S3;
    private static final float PAD_Y = UiTheme.S2 + 1f;

    private final Component hint;
    private final int maxLength;
    private final Consumer<String> onChange;
    private final TextEditModel model;
    private int minLines = 2;
    private int maxLines = 8;
    private final ScrollState st = new ScrollState();

    /** 排版结果：每行 [start, end) 在原文里的位置。 */
    private final List<int[]> lines = new ArrayList<>();
    private String laidOutText;
    private float laidOutWidth = -1f;
    private int laidOutScale = -1;
    /** 上下键移动时记住的横坐标。 */
    private float goalX = -1f;
    private boolean selecting;
    private long lastClickNs;
    private int lastCaretForScroll = -1;

    public SwTextArea(Component hint, int maxLength, Consumer<String> onChange) {
        super(hint);
        this.hint = hint;
        this.maxLength = maxLength;
        this.onChange = onChange;
        this.model = new TextEditModel(maxLength, true);
    }

    public String value() {
        return model.value();
    }

    public void setValue(String v) {
        model.set(v == null ? "" : v);
        st.scrollTo(0f, false);
    }

    public SwTextArea minLines(int n) {
        this.minLines = Math.max(1, n);
        return this;
    }

    public SwTextArea maxLines(int n) {
        this.maxLines = Math.max(1, n);
        return this;
    }

    public Component hint() {
        return hint;
    }

    // ================================================================ 排版

    /** 纸上的多行输入（原型 .notes：每 10 一条淡线，字在线上，最少两行）。 */
    private static boolean lined() {
        return Ui.skin().linedTextArea();
    }

    private static float padX() {
        return lined() ? 0f : PAD_X;
    }

    private static float padY() {
        return lined() ? 0f : PAD_Y;
    }

    private static final float LINED_H = 10f;

    private float textWidth(float w) {
        return Math.max(8f, w - 2f * padX() - (lined() ? 0f : 4f));
    }

    private void layout(float width) {
        String v = model.value();
        int s = UiCanvas.current().s();
        if (v.equals(laidOutText) && width == laidOutWidth && s == laidOutScale) {
            return;
        }
        laidOutText = v;
        laidOutWidth = width;
        laidOutScale = s;
        lines.clear();
        int fontPx = Math.max(1, (int) (width / UiText.fontUnit(TextRole.BODY)));
        Minecraft.getInstance().font.getSplitter().splitLines(v, fontPx, Style.EMPTY, true,
                (style, start, end) -> lines.add(new int[] {start, end}));
        if (lines.isEmpty() || v.endsWith("\n")) {
            lines.add(new int[] {v.length(), v.length()});
        }
    }

    /** 光标位置在哪一行：取起点 ≤ pos 的最后一行。 */
    private int lineOf(int pos) {
        int ans = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i)[0] <= pos) {
                ans = i;
            } else {
                break;
            }
        }
        return ans;
    }

    /** 一行里不算末尾换行 / 空格的可见结尾。 */
    private int visibleEnd(int line) {
        int[] l = lines.get(line);
        String v = model.value();
        int e = l[1];
        while (e > l[0] && (v.charAt(e - 1) == '\n')) {
            e--;
        }
        return e;
    }

    private float lh() {
        return lined() ? LINED_H : UiText.lineHeight(TextRole.BODY);
    }

    private float viewHeight(int lineCount) {
        int shown = Math.max(minLines, Math.min(maxLines, lineCount));
        return shown * lh() + 2f * padY();
    }

    @Override
    public float preferredHeight(float width) {
        layout(textWidth(width));
        return viewHeight(lines.size());
    }

    private float xInLine(int line, int pos) {
        int[] l = lines.get(line);
        String v = model.value();
        int p = Math.max(l[0], Math.min(pos, visibleEnd(line)));
        return UiText.width(v.substring(l[0], p), TextRole.BODY);
    }

    private int posAt(double mx, double my) {
        float top = fy() + padY() - st.pos();
        int line = (int) Math.floor((my - top) / lh());
        line = Math.max(0, Math.min(lines.size() - 1, line));
        return posInLine(line, (float) (mx - (fx() + padX())));
    }

    private int posInLine(int line, float x) {
        int[] l = lines.get(line);
        String seg = model.value().substring(l[0], visibleEnd(line));
        return l[0] + UiText.indexAtWidth(seg, x, TextRole.BODY);
    }

    // ================================================================ 状态

    @Override
    public boolean focusable() {
        return visible && active;
    }

    @Override
    public boolean consumesEscapeAsBlur() {
        return true;
    }

    @Override
    public void setFocused(boolean focused) {
        boolean was = isFocused();
        super.setFocused(focused);
        if (focused && !was) {
            model.touch();
        }
        if (!focused) {
            selecting = false;
        }
    }

    @Override
    protected Cursor hoverCursor(float mx, float my) {
        return active ? Cursor.IBEAM : null;
    }

    @Override
    public boolean capturesDrag() {
        return true;
    }

    // ================================================================ 鼠标

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        layout(textWidth(fw()));
        if (st.onBar(mx, my, fx(), fy(), fw(), fh())) {
            st.pressBar(my, fy(), fh(), contentHeight());
            pressed = true;
            return true;
        }
        long now = System.nanoTime();
        boolean dbl = now - lastClickNs < 300_000_000L;
        lastClickNs = now;
        int pos = posAt(mx, my);
        if (dbl) {
            model.selectWordAt(pos);
            selecting = false;
        } else {
            model.moveTo(pos, Screen.hasShiftDown() && isFocused());
            selecting = true;
        }
        goalX = -1f;
        return true;
    }

    @Override
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        if (pressed) {
            st.dragBar(my, fy(), fh(), contentHeight());
            return true;
        }
        if (selecting) {
            model.moveTo(posAt(mx, my), true);
            return true;
        }
        return false;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        if (pressed) {
            pressed = false;
            st.releaseBar();
        }
        selecting = false;
        return true;
    }

    @Override
    protected boolean onScroll(double mx, double my, double delta) {
        if (!st.scrollable()) {
            return false;
        }
        st.wheel((float) (-delta * ScrollState.wheelStep(lh())));
        return true;
    }

    private float contentHeight() {
        return lines.size() * lh() + 2f * padY();
    }

    // ================================================================ 键盘

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !active) {
            return false;
        }
        layout(textWidth(fw()));
        boolean shift = Screen.hasShiftDown();
        boolean ctrl = Screen.hasControlDown();
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            int line = lineOf(model.cursor());
            if (goalX < 0f) {
                goalX = xInLine(line, model.cursor());
            }
            int target = line + (key == GLFW.GLFW_KEY_UP ? -1 : 1);
            if (target < 0) {
                model.moveTo(0, shift);
            } else if (target >= lines.size()) {
                model.moveTo(model.value().length(), shift);
            } else {
                model.moveTo(posInLine(target, goalX), shift);
            }
            return true;
        }
        goalX = -1f;
        if ((key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_END) && !ctrl) {
            int line = lineOf(model.cursor());
            model.moveTo(key == GLFW.GLFW_KEY_HOME ? lines.get(line)[0] : visibleEnd(line), shift);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (readOnly()) {
                return true;
            }
            if (model.insert("\n")) {
                onChange.accept(model.value());
            }
            return true;
        }
        if (readOnly() && !SwTextField.isReadOnlySafe(key)) {
            return SwTextField.isEditKey(key);
        }
        int r = model.key(key);
        if (r == 2) {
            onChange.accept(model.value());
        }
        return r != 0;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        goalX = -1f;
        if (model.typed(c)) {
            onChange.accept(model.value());
        }
        return true;
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        boolean focus = focusedLook() && active;
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        layout(textWidth(w));
        float lh = lh();
        st.setMax(contentHeight() - h);
        st.update();
        // 光标动了就把它滚进可视范围
        if (focus && model.cursor() != lastCaretForScroll) {
            lastCaretForScroll = model.cursor();
            int line = lineOf(model.cursor());
            float top = padY() + line * lh;
            float t = st.target();
            if (top < t + padY()) {
                st.scrollTo(top - padY(), true);
            } else if (top + lh > t + h - padY()) {
                st.scrollTo(top + lh - h + padY(), true);
            }
        }
        try (UiBatch b = UiBatch.begin(g)) {
            PartState ps = partState(hover, 0f).withFocused(focus).withError(error() != null);
            if (lined()) {
                // 线跟着内容滚：第 k 行的线在这一行的最底下一像素
                float top0 = y - st.pos();
                int k0 = Math.max(0, (int) Math.floor((y - top0) / lh));
                for (int k = k0; top0 + k * lh < y + h; k++) {
                    float ly = b.snap(top0 + k * lh + lh - 1f);
                    if (ly >= y && ly < y + h) {
                        b.quad(b.snap(x), ly, b.snap(x + w), ly + 1f, Ui.palette().divider());
                    }
                }
            } else {
                Ui.paint(b, Part.INPUT, ps, x, y, w, h);
                Ui.paint(b, Part.INPUT_EDGE, ps, x, y, w, h);
            }
        }
        UiCanvas cv = UiCanvas.current();
        float inset = lined() ? 0f : 1f;
        cv.pushScissor(g, x + inset, y + inset, w - 2f * inset, h - 2f * inset);
        try (UiBatch b = UiBatch.begin(g)) {
            String v = model.value();
            float tx = x + padX();
            float top = y + padY() - st.pos();
            float gh = UiText.glyphHeight(TextRole.BODY);
            boolean dim = readOnly() || !active;
            if (v.isEmpty() && (!focus || dim)) {
                b.text(hint, tx, top + (lh - gh) / 2f, TextRole.BODY, Ui.text(Tone.HINT));
            }
            int first = Math.max(0, (int) Math.floor((y - top) / lh) - 1);
            int last = Math.min(lines.size() - 1, (int) Math.ceil((y + h - top) / lh) + 1);
            int ss = model.selStart();
            int se = model.selEnd();
            for (int i = first; i <= last; i++) {
                int[] l = lines.get(i);
                float ly = b.snap(top + i * lh + (lh - gh) / 2f);
                if (focus && model.hasSelection() && se > l[0] && ss < Math.max(l[1], l[0] + 1)) {
                    float a0 = xInLine(i, Math.max(ss, l[0]));
                    float a1 = se > visibleEnd(i) && i < lines.size() - 1 ? xInLine(i, visibleEnd(i)) + 3f
                            : xInLine(i, Math.min(se, visibleEnd(i)));
                    b.quad(b.snap(tx + a0), ly - 1f, b.snap(tx + a1), ly + gh + 1f,
                            UiTheme.withAlpha(Ui.palette().accent(), 0.38f));
                }
                int ve = visibleEnd(i);
                if (ve > l[0]) {
                    b.text(Component.literal(v.substring(l[0], ve)), tx, ly, TextRole.BODY,
                            Ui.text(dim ? Tone.SECONDARY : Tone.PRIMARY));
                }
            }
            if (focus && !dim && model.caretVisible()) {
                int line = lineOf(model.cursor());
                float cx = b.snap(tx + xInLine(line, model.cursor()));
                float cy = b.snap(top + line * lh + (lh - gh) / 2f);
                b.quad(cx, cy - 1f, cx + b.px(), cy + gh + 1f, Ui.text(Tone.PRIMARY));
            }
        } finally {
            cv.popScissor(g);
        }
        if (st.scrollable()) {
            try (UiBatch b = UiBatch.begin(g)) {
                st.drawBar(b, x, y + 2f, w - 1f, h - 4f, contentHeight(),
                        contains(mx, my) && st.onBar(mx, my, x, y, w, h));
            }
        }
    }
}
