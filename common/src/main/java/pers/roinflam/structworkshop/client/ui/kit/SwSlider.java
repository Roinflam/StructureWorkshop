package pers.roinflam.structworkshop.client.ui.kit;

import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 单端滑条（设计 10.5）：轨道高 4，深井底，已选部分是铜暗→铜→琥珀的渐变；奶白滑块直径 10（悬停 12）外加 2 物理像素铜圈，
 * 拖动时外面再套一圈直径 18 的铜色柔光、上方浮数值气泡。吸附点 ≤ 12 个时轨道下画小刻度，6 界面像素内吸附，Shift 拖动不吸附。
 * ←→ 一步、Shift 十步、Home / End；滚轮只在有焦点时生效。拖动中实时回调 onChange，松手才 onCommit（只记一条改动）。
 * 对数刻度 v = min·(max/min)^t。可在右侧接一个 SwNumberField。
 */
public class SwSlider extends SwWidget {
    public enum Scale { LINEAR, LOG }

    private static final float FIELD_W = 64f;
    private static final float TRACK_H = 4f;
    private static final float PLAIN_KNOB_W = 8f;

    private final double min;
    private final double max;
    private final Scale scale;
    private final double step;
    private final double[] snapPoints;
    private final DoubleFunction<Component> formatter;
    private final DoubleConsumer onChange;
    private final DoubleConsumer onCommit;
    private double value;
    @Nullable
    private Component unit;
    private boolean integer;
    private boolean numberField;
    @Nullable
    private SwNumberField field;
    @Nullable
    private Component caption;

    private boolean dragging;
    private double dragStartValue;
    private final Smooth knobGrow = new Smooth(45f, 0f);
    private final Smooth halo = new Smooth(45f, 0f);

    public SwSlider(double min, double max, double value, Scale scale, double step, double[] snapPoints,
                    DoubleFunction<Component> formatter, DoubleConsumer onChange, DoubleConsumer onCommit) {
        super(Component.empty());
        this.min = min;
        this.max = max;
        this.value = Math.max(min, Math.min(max, value));
        this.scale = scale;
        this.step = step;
        this.snapPoints = snapPoints == null ? new double[0] : snapPoints;
        this.formatter = formatter;
        this.onChange = onChange;
        this.onCommit = onCommit;
    }

    public double value() {
        return value;
    }

    public void setValue(double v, boolean notify) {
        this.value = Math.max(min, Math.min(max, v));
        if (field != null) {
            field.setValue(value, false);
        }
        if (notify) {
            onChange.accept(value);
            onCommit.accept(value);
        }
    }

    /** 右侧接数字框（unit 是单位文字，integer 为真时只收整数）。 */
    public SwSlider withNumberField(@Nullable Component unit, boolean integer) {
        this.numberField = true;
        this.unit = unit;
        this.integer = integer;
        if (field != null) {
            disown(field);
        }
        field = new SwNumberField(min, max, step > 0 ? step : (integer ? 1 : 0.01), integer, unit, v -> {
            double before = value;
            value = v;
            if (v != before) {
                onChange.accept(v);
                onCommit.accept(v);
            }
        });
        field.setValue(value, false);
        field.plainBox(bar);
        adopt(field);
        return this;
    }

    public Component format(double v) {
        return formatter.apply(v);
    }

    /** 原版选项滑条那样把「标签: 值」写在条上；只在 plainControls 的主题下生效，别的主题照旧由外面的行写标签。 */
    public SwSlider captioned(Component caption) {
        this.caption = caption;
        return this;
    }

    /** 标签为空时条上只写值和单位（标签已在行上面写过，专业页这样用）；原版风的数字框不写单位，单位只在这里出现。 */
    private Component trackText() {
        if (!caption.getString().isEmpty()) {
            return Component.translatable("structworkshop.classic.slider", caption, format(value));
        }
        String v = format(value).getString();
        if (unit == null || v.endsWith(unit.getString())) {
            return Component.literal(v);
        }
        return Component.literal(v + " " + unit.getString());
    }

    /** 当前主题是否把标签和值画在条上。 */
    public boolean captionOnTrack() {
        return caption != null && Ui.skin().plainControls();
    }

    /** 右侧的数字框（没接时为 null）。 */
    @Nullable
    public SwNumberField numberField() {
        return field;
    }

    @Override
    public List<SwWidget> swChildren() {
        return field == null ? List.of() : List.of(field);
    }

    // ================================================================ 几何

    // 条上写字时照原版：把手 8 宽，中心在 x + 4 + t * (宽 - 8)
    private float trackX() {
        if (bar) {
            return (float) Math.floor(fx()) + PLAIN_KNOB_W / 2f;
        }
        return fx() + (captionOnTrack() ? PLAIN_KNOB_W / 2f : 6f);
    }

    private float trackW() {
        if (bar) {
            return barW() - PLAIN_KNOB_W;
        }
        if (captionOnTrack()) {
            return Math.max(4f, plainW() - PLAIN_KNOB_W);
        }
        float right = field != null ? fieldW() + fieldGap() : 0f;
        return Math.max(4f, fw() - 12f - right);
    }

    private float plainW() {
        return (float) Math.floor(fw() - (field != null ? fieldW() + fieldGap() : 0f));
    }

    /** 数字框宽：64 只够放下按钮和四位数，带单位（「区块」「格」）时再加上单位的宽度，不然数字会被挤成省略号。 */
    private float fieldW() {
        if (bar || Ui.skin().plainControls()) {
            return SwNumberField.PLAIN_W;
        }
        return unit == null ? FIELD_W : FIELD_W + UiText.width(unit, TextRole.CAPTION) + UiTheme.S2;
    }

    private float fieldGap() {
        return bar || Ui.skin().plainControls() ? 4f : UiTheme.S3;
    }

    private boolean bar;

    /**
     * 进度主题的滑条：20 高暗条、蓝色填充、8 宽金框把手（左边 = x + t × (宽 − 8)），条宽 48～200；
     * 后面隔 4 是 44 宽的纯数字框，单位隔 4 写在框外。
     */
    public SwSlider barTrack(boolean v) {
        this.bar = v;
        if (field != null) {
            field.plainBox(v);
        }
        return this;
    }

    private float unitW() {
        return unit == null ? 0f : (float) Math.ceil(UiText.width(unit, TextRole.BODY)) + 4f;
    }

    private float barW() {
        float room = (float) Math.floor(fw()) - (field != null ? fieldW() + fieldGap() + unitW() : 0f);
        return Math.max(48f, Math.min(room, 200f));
    }

    private boolean log() {
        return scale == Scale.LOG;
    }

    private float knobX() {
        return trackX() + (float) LayoutMath.sliderFraction(value, min, max, log()) * trackW();
    }

    private double valueAt(double mx, boolean snap) {
        double t = (mx - trackX()) / trackW();
        double v = LayoutMath.sliderValue(t, min, max, log());
        v = LayoutMath.quantize(v, step, min, max);
        if (snap && snapPoints.length > 0) {
            int i = LayoutMath.snapIndex(v, snapPoints, min, max, log(), trackW(), 6f);
            if (i >= 0) {
                v = snapPoints[i];
            }
        }
        if (integer) {
            v = Math.rint(v);
        }
        return Math.max(min, Math.min(max, v));
    }

    @Override
    public SwWidget bounds(float x, float y, float w, float h) {
        super.bounds(x, y, w, h);
        if (field != null) {
            float fw = fieldW();
            float fh = Ui.metrics().inputH();
            float fx0 = bar ? (float) Math.floor(x) + barW() + fieldGap() : x + w - fw;
            field.bounds(fx0, y + (h - fh) / 2f, fw, fh);
        }
        return this;
    }

    @Override
    public float preferredHeight(float width) {
        return Ui.metrics().inputH();
    }

    @Override
    public boolean focusable() {
        return interactive();
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        return interactive() ? Cursor.HAND : null;
    }

    // ================================================================ 事件

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0 || mx > trackX() + trackW() + 8f) {
            return true;
        }
        dragging = true;
        dragStartValue = value;
        update(valueAt(mx, !Screen.hasShiftDown()));
        return true;
    }

    @Override
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        if (dragging) {
            update(valueAt(mx, !Screen.hasShiftDown()));
        }
        return true;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        if (dragging) {
            dragging = false;
            if (value != dragStartValue) {
                onCommit.accept(value);
            }
        }
        return true;
    }

    @Override
    public void cancelPress() {
        super.cancelPress();
        if (dragging) {
            dragging = false;
            if (value != dragStartValue) {
                onCommit.accept(value);
            }
        }
    }

    private void update(double v) {
        if (v != value) {
            value = v;
            if (field != null) {
                field.setValue(v, false);
            }
            onChange.accept(v);
        }
    }

    private void stepBy(int dir) {
        double s = step > 0 ? step : (max - min) / 100.0;
        double next;
        if (log() && step <= 0) {
            double t = LayoutMath.sliderFraction(value, min, max, true) + dir * 0.01;
            next = LayoutMath.sliderValue(t, min, max, true);
        } else {
            next = LayoutMath.quantize(value + dir * s, step, min, max);
        }
        commitKey(next);
    }

    private void commitKey(double v) {
        double c = Math.max(min, Math.min(max, integer ? Math.rint(v) : v));
        if (c != value) {
            update(c);
            onCommit.accept(c);
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        int mult = Screen.hasShiftDown() ? 10 : 1;
        switch (key) {
            case GLFW.GLFW_KEY_LEFT:
            case GLFW.GLFW_KEY_DOWN:
                stepBy(-mult);
                return true;
            case GLFW.GLFW_KEY_RIGHT:
            case GLFW.GLFW_KEY_UP:
                stepBy(mult);
                return true;
            case GLFW.GLFW_KEY_HOME:
                commitKey(min);
                return true;
            case GLFW.GLFW_KEY_END:
                commitKey(max);
                return true;
            default:
                return false;
        }
    }

    @Override
    protected boolean onScroll(double mx, double my, double delta) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        stepBy(delta > 0 ? 1 : -1);
        return true;
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        if (captionOnTrack()) {
            drawPlain(g, mx, my, pt);
            return;
        }
        if (bar) {
            drawBar(g, mx, my, pt);
            return;
        }
        hoverAmount();
        boolean overTrack = isHovered && mx <= trackX() + trackW() + 8f;
        float grow = knobGrow.update(overTrack || dragging ? 1f : 0f);
        float glow = halo.update(dragging ? 1f : 0f);
        float tx = trackX();
        float tw = trackW();
        float cy = fy() + fh() / 2f;
        try (UiBatch b = UiBatch.begin(g)) {
            float ty = b.snap(cy - TRACK_H / 2f);
            float frac = (float) LayoutMath.sliderFraction(value, min, max, log());
            Ui.paint(b, Part.SLIDER_TRACK, PartState.NORMAL, tx, ty, tw, TRACK_H);
            Ui.paint(b, Part.SLIDER_FILL, PartState.NORMAL.withSelectT(frac), tx, ty, tw, TRACK_H);
            float kx = knobX();
            if (snapPoints.length > 0 && snapPoints.length <= 12) {
                int tick = Ui.text(Tone.HINT);
                for (double p : snapPoints) {
                    float px = b.snap(tx + (float) LayoutMath.sliderFraction(p, min, max, log()) * tw);
                    b.quad(px, ty + TRACK_H + 2f, px + b.px(), ty + TRACK_H + 4f, tick);
                }
            }
            float d = 10f + 2f * grow;
            PartState ks = PartState.of(overTrack, dragging, grow, glow, !active, showFocusRing(), false);
            Ui.paint(b, Part.SLIDER_HANDLE, ks, kx - d / 2f, cy - d / 2f, d, d);
            if (dragging) {
                drawBubble(b, format(value), kx, cy - d / 2f - 3f);
            }
        }
        if (field != null) {
            field.renderSw(g, mx, my, pt);
        }
    }

    private void drawBar(GuiGraphics g, float mx, float my, float pt) {
        boolean over = isHovered && mx <= fx() + barW();
        try (UiBatch b = UiBatch.begin(g)) {
            float x = (float) Math.floor(fx());
            float h = 20f;
            float y = (float) Math.floor(fy() + (fh() - h) / 2f);
            float w = barW();
            float t = (float) LayoutMath.sliderFraction(value, min, max, log());
            float k = Math.round((w - PLAIN_KNOB_W) * t);
            Ui.paint(b, Part.SLIDER_TRACK, PartState.of(over, false, over ? 1f : 0f, 0f, !active, false, false),
                    x, y, w, h);
            if (active && k > 2f) {
                b.quad(x + 2f, y + 2f, x + k, y + h - 2f, 0xFF0F5F7C);
                b.quad(x + 2f, y + 2f, x + k, y + 3f, 0xFF1D8FB8);
                b.quad(x + 2f, y + h - 3f, x + k, y + h - 2f, 0xFF08384A);
            }
            Ui.paint(b, Part.SLIDER_HANDLE, PartState.of(over, dragging, over ? 1f : 0f, 0f, !active, showFocusRing(),
                    false), x + k, y, PLAIN_KNOB_W, h);
            if (unit != null && field != null) {
                b.text(unit, x + w + fieldGap() + fieldW() + 4f, y + 6f, TextRole.BODY,
                        Ui.text(active ? Tone.SECONDARY : Tone.DISABLED));
            }
        }
        if (field != null) {
            field.renderSw(g, mx, my, pt);
        }
    }

    private void drawPlain(GuiGraphics g, float mx, float my, float pt) {
        boolean overTrack = isHovered && mx <= fx() + plainW();
        try (UiBatch b = UiBatch.begin(g)) {
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            float w = plainW();
            float h = (float) Math.floor(fh());
            paintCaptionedTrack(b, x, y, w, h, (float) LayoutMath.sliderFraction(value, min, max, log()),
                    PartState.of(overTrack, dragging, overTrack ? 1f : 0f, 0f, !active, showFocusRing(), false),
                    trackText(), active);
        }
        if (field != null) {
            field.renderSw(g, mx, my, pt);
        }
    }

    /** 原版选项滑条：底条、8 宽把手（左边 = x + t * (宽 - 8)），字居中盖在条上，放不下时截短。分档滑条也用这一套。 */
    static void paintCaptionedTrack(UiBatch b, float x, float y, float w, float h, float t, PartState knob,
                                    Component text, boolean live) {
        Ui.paint(b, Part.SLIDER_TRACK, PartState.NORMAL.withFocused(knob.focused()), x, y, w, h);
        float kx = (float) Math.floor(x + t * (w - PLAIN_KNOB_W));
        Ui.paint(b, Part.SLIDER_HANDLE, knob, kx, y, PLAIN_KNOB_W, h);
        int color = Ui.text(live ? Tone.PRIMARY : Tone.DISABLED);
        float room = w - 2f * PLAIN_KNOB_W;
        float tw = UiText.width(text, TextRole.BODY);
        float ty = (float) Math.floor(UiText.centerY(y, h, TextRole.BODY));
        if (tw <= room) {
            b.text(text, (float) Math.floor(x + (w - tw) / 2f), ty, TextRole.BODY, color);
        } else {
            b.textEllipsized(text, x + PLAIN_KNOB_W, ty, room, TextRole.BODY, color);
        }
    }

    /** 数值气泡：小胶囊（底交给主题），底边中点在 (cx, bottom)。 */
    static void drawBubble(UiBatch b, Component text, float cx, float bottom) {
        float tw = UiText.width(text, TextRole.CAPTION);
        float h = UiText.glyphHeight(TextRole.CAPTION) + 4f;
        float w = tw + 8f;
        float x = b.snap(cx - w / 2f);
        float y = b.snap(bottom - h);
        Ui.paint(b, Part.VALUE_BUBBLE, PartState.NORMAL, x, y, w, h);
        b.text(text, x + 4f, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION, Ui.text(Tone.VALUE, Surface.POPUP));
    }
}
