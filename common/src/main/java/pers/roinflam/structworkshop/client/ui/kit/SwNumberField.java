package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.Locale;
import java.util.function.DoubleConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 数字输入框（设计 10.5）：{@code [− |  1234 单位 | +]}，深井底，两侧 −/+ 是 SURFACE_3 的小块。
 * 中间只收数字、「-」、「.」；+/− 按住 400 ms 后连发，间隔 80 → 30 ms；字段的标签可以横向拖动改值
 * （{@link #dragHandle}，每 4 界面像素一步，Shift ×10、Ctrl ×0.1）。输入中超范围描边变红并在下方提示「范围 a–b」，
 * 失焦或回车时夹进范围再提交，空值失焦恢复原值。提交时才回调 onCommit。
 */
public class SwNumberField extends SwWidget {
    private static final float BTN_W = 14f;
    static final float PLAIN_W = 44f;

    private final double step;
    private final boolean integer;
    @Nullable
    private final Component unit;
    private final DoubleConsumer onCommit;
    private double min;
    private double max;
    private double value;
    @Nullable
    private SwWidget dragHandle;
    private boolean bare;

    private final TextEditModel model = new TextEditModel(24, false);
    private boolean editing;
    private float scrollX;
    /** 按住的是哪个按钮：−1 / +1，0 = 没按。 */
    private int held;
    private long heldSinceNs;
    private long lastRepeatNs;
    private boolean heldChanged;
    // 标签拖动
    private double dragStartValue;
    private double dragStartX;
    private boolean dragChanged;

    public SwNumberField(double min, double max, double step, boolean integer, @Nullable Component unit,
                         DoubleConsumer onCommit) {
        super(Component.empty());
        this.min = min;
        this.max = max;
        this.step = step;
        this.integer = integer;
        this.unit = unit;
        this.onCommit = onCommit;
        this.value = Math.max(min, Math.min(max, 0));
        model.setFilter(SwNumberField::looksNumeric);
    }

    public double value() {
        return value;
    }

    public void setValue(double v, boolean notify) {
        double c = Math.max(min, Math.min(max, v));
        this.value = integer ? Math.rint(c) : c;
        if (!editing) {
            model.set(format(value));
        }
        if (notify) {
            onCommit.accept(value);
        }
    }

    /** 改范围后把当前值也夹进新范围（不回调）。 */
    public void setRange(double min, double max) {
        this.min = min;
        this.max = max;
        setValue(value, false);
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    private boolean plainBox;

    /** 不管主题，画成 44 宽的纯数字框（没有加减钮和单位，单位由外面写）。 */
    public SwNumberField plainBox(boolean v) {
        this.plainBox = v;
        return this;
    }

    /** 只画一条横线和数字（没有两端的 −/+，数字靠左写在线上），单位由外面自己写。 */
    public SwNumberField bare(boolean v) {
        this.bare = v;
        return this;
    }

    /** 让这个标签可以横向拖动改值。 */
    public SwNumberField dragHandle(SwWidget label) {
        if (this.dragHandle != null) {
            this.dragHandle.dragTarget = null;
        }
        this.dragHandle = label;
        if (label != null) {
            label.dragTarget = this;
        }
        return this;
    }

    // ================================================================ 文字

    /** 只放行数字、「-」、「.」。 */
    static boolean looksNumeric(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= '0' && c <= '9') && c != '-' && c != '.') {
                return false;
            }
        }
        return true;
    }

    public String formatValue(double v) {
        return format(v);
    }

    @Nullable
    public Component unit() {
        return unit;
    }

    /** 只画横线时的宽：两个边界值里字最宽的 + 4，最窄 24。 */
    public float bareWidth() {
        float a = UiText.width(Component.literal(format(min)), TextRole.BODY);
        float b = UiText.width(Component.literal(format(max)), TextRole.BODY);
        return (float) Math.ceil(Math.max(20f, Math.max(a, b))) + 4f;
    }

    /** 显示用的数字：整数不带小数点；小数按步长的位数，去掉末尾的 0。 */
    String format(double v) {
        if (integer) {
            return Long.toString(Math.round(v));
        }
        int digits = 0;
        double st = step > 0 ? step : 0.01;
        while (digits < 6 && Math.abs(st * Math.pow(10, digits) - Math.rint(st * Math.pow(10, digits))) > 1e-9) {
            digits++;
        }
        digits = Math.max(digits, 1);
        String t = String.format(Locale.ROOT, "%." + digits + "f", v);
        if (t.indexOf('.') >= 0) {
            t = t.replaceAll("0+$", "");
            if (t.endsWith(".")) {
                t = t.substring(0, t.length() - 1);
            }
        }
        return t;
    }

    @Nullable
    private Double parse(String s) {
        if (s.isEmpty() || s.equals("-") || s.equals(".") || s.equals("-.")) {
            return null;
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 正在输入的值超出范围了吗。 */
    private boolean outOfRange() {
        if (!editing) {
            return false;
        }
        Double d = parse(model.value());
        return d != null && (d < min - 1e-9 || d > max + 1e-9);
    }

    private Component rangeText() {
        return Component.translatable("structworkshop.ui.number.range", format(min), format(max));
    }

    /** 结束输入：夹进范围再提交；空值或不像数字就恢复原值。 */
    private void finishEditing() {
        if (!editing) {
            return;
        }
        editing = false;
        Double d = parse(model.value());
        if (d == null) {
            model.set(format(value));
            return;
        }
        double before = value;
        setValue(d, false);
        model.set(format(value));
        if (value != before) {
            onCommit.accept(value);
        }
    }

    private void nudge(int dir, double mult) {
        if (editing) {
            finishEditing();
        }
        double s = step > 0 ? step : 1;
        double next = LayoutMath.quantize(value + dir * s * mult, integer ? Math.max(1, s * mult) : s * mult, min, max);
        if (integer) {
            next = Math.rint(next);
        }
        if (next != value) {
            value = next;
            model.set(format(value));
            heldChanged = true;
        }
    }

    /** 陈列页用：定格成「正在输入 text」的样子（超范围提示要靠它摆出来）。 */
    void demoEditing(String text) {
        editing = true;
        model.set(text);
    }

    // ================================================================ 标签拖动（由 SwWidget 转过来）

    void beginLabelDrag(double mx) {
        finishEditing();
        dragStartValue = value;
        dragStartX = mx;
        dragChanged = false;
    }

    void labelDrag(double mx) {
        double s = step > 0 ? step : 1;
        double mult = Screen.hasShiftDown() ? 10 : Screen.hasControlDown() ? 0.1 : 1;
        int steps = (int) ((mx - dragStartX) / 4.0);
        double raw = dragStartValue + steps * s * mult;
        double next = Math.max(min, Math.min(max, raw));
        next = integer ? Math.rint(next) : LayoutMath.quantize(next, s * Math.min(1, mult), min, max);
        if (next != value) {
            value = next;
            model.set(format(value));
            dragChanged = true;
        }
    }

    void endLabelDrag() {
        if (dragChanged && value != dragStartValue) {
            onCommit.accept(value);
        }
        dragChanged = false;
    }

    // ================================================================ 状态与几何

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
        if (focused && !was && !readOnly()) {
            editing = true;
            model.set(format(value));
            model.selectAll();
        } else if (!focused && was) {
            finishEditing();
        }
    }

    @Override
    public float preferredWidth() {
        return 64f + 2f * BTN_W;
    }

    // 经典菜单照原版：44 宽的纯数字框，没有加减钮和单位，字离左 4
    private boolean plain() {
        return !bare && (plainBox || Ui.skin().plainControls());
    }

    // 原版框字离左 4；进度主题的暗条框照原型离左 6，和单行输入框一样
    private static float plainInset() {
        return Ui.skin().plainControls() ? 4f : 6f;
    }

    private float textLeftAt(float x) {
        return bare ? x : plain() ? x + plainInset() : x + BTN_W + UiTheme.S2;
    }

    @Override
    public float preferredHeight(float width) {
        return Ui.metrics().inputH();
    }

    private int zoneAt(double mx) {
        if (bare || plain()) {
            return 0;
        }
        if (mx < fx() + BTN_W) {
            return -1;
        }
        if (mx >= fx() + fw() - BTN_W) {
            return 1;
        }
        return 0;
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        if (!interactive()) {
            return null;
        }
        return zoneAt(mx) == 0 ? Cursor.IBEAM : Cursor.HAND;
    }

    // ================================================================ 鼠标

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        int z = zoneAt(mx);
        if (z != 0) {
            held = z;
            heldSinceNs = System.nanoTime();
            lastRepeatNs = heldSinceNs;
            heldChanged = false;
            pressed = true;
            nudge(z, Screen.hasShiftDown() ? 10 : 1);
            playClickSound();
            return true;
        }
        if (!editing) {
            return true;
        }
        float tl = textLeftAt(fx());
        model.moveTo(UiText.indexAtWidth(model.value(), (float) (mx - tl + scrollX), TextRole.BODY),
                Screen.hasShiftDown());
        return true;
    }

    @Override
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        return true;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        if (held != 0) {
            held = 0;
            pressed = false;
            if (heldChanged) {
                onCommit.accept(value);
            }
            heldChanged = false;
        }
        return true;
    }

    @Override
    public void cancelPress() {
        super.cancelPress();
        if (held != 0) {
            held = 0;
            if (heldChanged) {
                onCommit.accept(value);
            }
            heldChanged = false;
        }
    }

    @Override
    protected boolean onScroll(double mx, double my, double delta) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        nudge(delta > 0 ? 1 : -1, Screen.hasShiftDown() ? 10 : 1);
        onCommit.accept(value);
        return true;
    }

    // ================================================================ 键盘

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !active) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            finishEditing();
            if (!readOnly()) {
                editing = true;
                model.selectAll();
            }
            return true;
        }
        if (readOnly()) {
            return SwTextField.isEditKey(key);
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
            nudge(key == GLFW.GLFW_KEY_UP ? 1 : -1, Screen.hasShiftDown() ? 10 : 1);
            onCommit.accept(value);
            editing = true;
            model.selectAll();
            return true;
        }
        if (!editing) {
            editing = true;
        }
        return model.key(key) != 0;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        editing = true;
        model.typed(c);
        return true;
    }

    @Override
    public void tickSw() {
        super.tickSw();
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        // 按住 +/− 连发
        if (held != 0 && isHovered) {
            long now = System.nanoTime();
            int interval = LayoutMath.repeatIntervalMs((now - heldSinceNs) / 1_000_000L);
            if (interval > 0 && (now - lastRepeatNs) / 1_000_000L >= interval) {
                lastRepeatNs = now;
                nudge(held, Screen.hasShiftDown() ? 10 : 1);
            }
        }
        float hover = hoverAmount();
        boolean focus = focusedLook() && active;
        boolean bad = outOfRange() || error() != null;
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        int zone = contains(mx, my) && interactive() ? zoneAt(mx) : 99;
        PartState st = partState(hover, 0f).withFocused(focus).withError(bad);
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.INPUT, st, x, y, w, h);
            // 两端的 −/+：减在左、加在右，外侧圆角
            for (int side = -1; side <= 1 && !bare && !plain(); side += 2) {
                float bx = side < 0 ? x : x + w - BTN_W;
                PartState ss = PartState.of(zone == side, held == side, zone == side ? 1f : 0f,
                        held == side ? 1f : 0f, !active, false, false);
                Ui.paint(b, side < 0 ? Part.STEPPER_DEC : Part.STEPPER_INC, ss, bx, y, BTN_W, h);
                boolean atLimit = side < 0 ? value <= min : value >= max;
                int ic = Ui.text(atLimit ? Tone.DISABLED : zone == side ? Tone.PRIMARY : Tone.SECONDARY);
                float is = UiTheme.ICON_SMALL;
                float ix = bx + (BTN_W - is) / 2f;
                float iy = y + (h - is) / 2f;
                if (side < 0) {
                    b.quad(b.snap(ix + 1f), b.snap(y + h / 2f) - b.px(), b.snap(ix + is - 1f),
                            b.snap(y + h / 2f) + b.px(), ic);
                } else {
                    b.icon(UiIcon.PLUS, ix, iy, is, ic);
                }
            }
            Ui.paint(b, Part.INPUT_EDGE, st, x, y, w, h);
        }
        boolean plain = plain();
        float tl = textLeftAt(x);
        float unitW = unit == null || plain ? 0f : UiText.width(unit, TextRole.CAPTION) + UiTheme.S2;
        float tr = bare ? x + w : plain ? x + w - 4f : x + w - BTN_W - UiTheme.S2 - unitW;
        if (editing && focus) {
            scrollX = SwTextField.drawSingleLine(g, model, tl, y, Math.max(0f, tr - tl), h, true, readOnly(), null,
                    scrollX);
        }
        try (UiBatch b = UiBatch.begin(g)) {
            if (!(editing && focus)) {
                // 平时数字靠右，紧挨着单位
                b.textEllipsized(Component.literal(format(value)), bare || plain ? tl : Math.max(tl, tr
                        - UiText.width(format(value), TextRole.BODY)), UiText.centerY(y, h, TextRole.BODY), tr - tl, TextRole.BODY,
                        Ui.text(bad ? Tone.DANGER_SOFT : plain ? Tone.VALUE : Tone.PRIMARY));
            }
            if (unit != null && !bare && !plain) {
                b.text(unit, tr + UiTheme.S2, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                        Ui.text(Tone.HINT));
            }
            if (outOfRange()) {
                // 下方浮一行红字「范围 a–b」
                Component t = rangeText();
                float ty = y + h + UiTheme.S1;
                b.icon(UiIcon.ERROR, x, ty, UiTheme.ICON_SMALL, Ui.text(Tone.DANGER));
                b.text(t, x + UiTheme.ICON_SMALL + UiTheme.S1, ty, TextRole.CAPTION, Ui.text(Tone.DANGER));
            }
        }
    }
}
