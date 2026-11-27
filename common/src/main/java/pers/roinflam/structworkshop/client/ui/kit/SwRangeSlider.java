package pers.roinflam.structworkshop.client.ui.kit;

import java.util.function.BiConsumer;
import java.util.function.DoubleFunction;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

/**
 * 双端滑条（设计 10.5，规则同 SwSlider）：两个滑块，按下时抓离得近的那个，两端不交叉；中间那段是铜色渐变。
 * 右侧写「下限 – 上限」，拖动时滑块上方浮数值气泡；松手才 onCommit。键盘：←→ 动当前那一端（最近拖过的那端，
 * 默认下限），[ / ] 在下限、上限之间切换。
 */
public class SwRangeSlider extends SwWidget {
    private static final float TRACK_H = 4f;
    private static final float LABEL_W = 64f;

    private final double min;
    private final double max;
    private final double step;
    private final DoubleFunction<Component> formatter;
    private final BiConsumer<Double, Double> onCommit;
    private double lo;
    private double hi;

    /** 正在拖哪一端：−1 下限、1 上限、0 没拖。 */
    private int dragging;
    /** 键盘操作的是哪一端。 */
    private int keyEnd = -1;
    private double startLo;
    private double startHi;

    public SwRangeSlider(double min, double max, double lo, double hi, double step,
                         DoubleFunction<Component> formatter, BiConsumer<Double, Double> onCommit) {
        super(Component.empty());
        this.min = min;
        this.max = max;
        this.step = step;
        this.formatter = formatter;
        this.onCommit = onCommit;
        setRange(lo, hi, false);
    }

    public double lo() {
        return lo;
    }

    public double hi() {
        return hi;
    }

    /** 两端夹进 [min, max]，并保证 lo ≤ hi。 */
    public void setRange(double lo, double hi, boolean notify) {
        double a = Math.max(min, Math.min(max, lo));
        double b = Math.max(min, Math.min(max, hi));
        this.lo = Math.min(a, b);
        this.hi = Math.max(a, b);
        if (notify) {
            onCommit.accept(this.lo, this.hi);
        }
    }

    public Component format(double v) {
        return formatter.apply(v);
    }

    // ================================================================ 几何

    private float trackX() {
        return fx() + 6f;
    }

    private float trackW() {
        return Math.max(4f, fw() - 12f - LABEL_W - UiTheme.S3);
    }

    private float xOf(double v) {
        return trackX() + (float) LayoutMath.sliderFraction(v, min, max, false) * trackW();
    }

    private double valueAt(double mx) {
        double v = LayoutMath.sliderValue((mx - trackX()) / trackW(), min, max, false);
        return LayoutMath.quantize(v, step, min, max);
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
        double v = valueAt(mx);
        float dl = Math.abs((float) mx - xOf(lo));
        float dh = Math.abs((float) mx - xOf(hi));
        // 两个滑块叠在一起时，往哪边拖就抓哪个：先按位置猜，拖动时再纠正
        dragging = dl < dh || (dl == dh && v < lo) ? -1 : 1;
        keyEnd = dragging;
        startLo = lo;
        startHi = hi;
        moveEnd(v);
        return true;
    }

    private void moveEnd(double v) {
        if (dragging < 0) {
            if (v > hi) {
                dragging = 1;
                lo = hi;
                hi = v;
            } else {
                lo = v;
            }
        } else if (dragging > 0) {
            if (v < lo) {
                dragging = -1;
                hi = lo;
                lo = v;
            } else {
                hi = v;
            }
        }
    }

    @Override
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        if (dragging != 0) {
            moveEnd(valueAt(mx));
        }
        return true;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        finishDrag();
        return true;
    }

    @Override
    public void cancelPress() {
        super.cancelPress();
        finishDrag();
    }

    private void finishDrag() {
        if (dragging != 0) {
            keyEnd = dragging;
            dragging = 0;
            if (lo != startLo || hi != startHi) {
                onCommit.accept(lo, hi);
            }
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        double s = step > 0 ? step : (max - min) / 100.0;
        double mult = Screen.hasShiftDown() ? 10 : 1;
        double before = keyEnd < 0 ? lo : hi;
        double next;
        switch (key) {
            case GLFW.GLFW_KEY_LEFT_BRACKET:
                keyEnd = -1;
                return true;
            case GLFW.GLFW_KEY_RIGHT_BRACKET:
                keyEnd = 1;
                return true;
            case GLFW.GLFW_KEY_LEFT:
            case GLFW.GLFW_KEY_DOWN:
                next = before - s * mult;
                break;
            case GLFW.GLFW_KEY_RIGHT:
            case GLFW.GLFW_KEY_UP:
                next = before + s * mult;
                break;
            case GLFW.GLFW_KEY_HOME:
                next = keyEnd < 0 ? min : lo;
                break;
            case GLFW.GLFW_KEY_END:
                next = keyEnd < 0 ? hi : max;
                break;
            default:
                return false;
        }
        next = LayoutMath.quantize(next, step, min, max);
        if (keyEnd < 0) {
            next = Math.min(next, hi);
            if (next != lo) {
                lo = next;
                onCommit.accept(lo, hi);
            }
        } else {
            next = Math.max(next, lo);
            if (next != hi) {
                hi = next;
                onCommit.accept(lo, hi);
            }
        }
        return true;
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        hoverAmount();
        float tx = trackX();
        float tw = trackW();
        float cy = fy() + fh() / 2f;
        try (UiBatch b = UiBatch.begin(g)) {
            float ty = b.snap(cy - TRACK_H / 2f);
            Ui.paint(b, Part.SLIDER_TRACK, PartState.NORMAL, tx, ty, tw, TRACK_H);
            float xl = xOf(lo);
            float xh = xOf(hi);
            Ui.paint(b, Part.SLIDER_FILL, Variant.SECONDARY, PartState.NORMAL, xl, ty, xh - xl, TRACK_H);
            for (int end = -1; end <= 1; end += 2) {
                float kx = end < 0 ? xl : xh;
                boolean active = dragging == end;
                boolean near = isHovered && Math.abs(mx - kx) < 8f;
                float d = 10f + (active || near ? 2f : 0f);
                PartState ks = PartState.of(near, active, near ? 1f : 0f, active ? 1f : 0f, !this.active,
                        showFocusRing() && keyEnd == end, false);
                Ui.paint(b, Part.SLIDER_HANDLE, Variant.SECONDARY, ks, kx - d / 2f, cy - d / 2f, d, d);
                if (active) {
                    SwSlider.drawBubble(b, format(end < 0 ? lo : hi), kx, cy - d / 2f - 3f);
                }
            }
            Component label = Component.translatable("structworkshop.ui.range", format(lo), format(hi));
            float lx = fx() + fw() - LABEL_W;
            b.textEllipsized(label, lx, UiText.centerY(fy(), fh(), TextRole.BODY), LABEL_W, TextRole.BODY,
                    Ui.text(Tone.SECONDARY));
        }
    }
}
