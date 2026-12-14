package pers.roinflam.structworkshop.client.ui.kit;

import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

// setIndex(-1) 表示都不选（自定义）：只画档位点、没有滑块。
public class SwStepSlider extends SwWidget {
    private static final float PLAIN_KNOB_W = 8f;
    private static final float LEGEND_GAP = 3f;

    private float legendGap() {
        return plain() ? 2f : LEGEND_GAP;
    }
    private final List<Component> labels;
    private final int[] colors;
    private final IntConsumer onChange;
    private int index;
    private final Anim knobX;
    private boolean dragging;
    private int dragStartIndex;
    @Nullable
    private Component caption;

    public SwStepSlider(List<Component> labels, int[] colors, int index, IntConsumer onChange) {
        super(Component.empty());
        this.labels = List.copyOf(labels);
        this.colors = colors;
        this.onChange = onChange;
        this.index = clamp(index);
        this.knobX = new Anim(Math.max(0, this.index));
    }

    public int index() {
        return index;
    }

    public void setIndex(int index, boolean notify) {
        int old = this.index;
        this.index = clamp(index);
        if (this.index >= 0) {
            if (old < 0) {
                knobX.snapTo(this.index);
            } else {
                knobX.animateTo(this.index, Ui.motion().base(), Easing.OUT_CUBIC);
            }
        }
        if (notify) {
            onChange.accept(this.index);
        }
    }

    private boolean cellName = true;

    public SwStepSlider cellName(boolean v) {
        this.cellName = v;
        return this;
    }

    public SwStepSlider captioned(Component caption) {
        this.caption = caption;
        return this;
    }

    private boolean plain() {
        return caption != null && Ui.skin().plainControls() && Ui.skin().stepCell() <= 0f;
    }

    private int clamp(int i) {
        return Math.max(-1, Math.min(labels.size() - 1, i));
    }

    private int colorOf(int i) {
        if (colors == null || colors.length == 0) {
            return Ui.palette().accent();
        }
        return colors[Math.max(0, Math.min(colors.length - 1, i))];
    }

    private float inset() {
        if (plain()) {
            return PLAIN_KNOB_W / 2f;
        }
        return Math.max(8f,Math.min(22f, fw() / Math.max(2, labels.size()) / 2f));
    }

    private float trackX() {
        return fx() + inset();
    }

    private float trackW() {
        return Math.max(1f, fw() - 2f * inset());
    }

    private float xOfIndex(float i) {
        int n = labels.size();
        return n <= 1 ? trackX() + trackW() / 2f : trackX() + trackW() * i / (n - 1);
    }

    private float trackY() {
        return fy() + 7f;
    }

    @Override
    public float preferredHeight(float width) {
        if (Ui.skin().stepCell() > 0f) {
            return Ui.skin().stepCell();
        }
        if (plain()) {
            return trackH() + legendGap() + UiText.lineHeight(TextRole.BODY);
        }
        return 14f +UiText.lineHeight(TextRole.BODY) + 2f;
    }

    private float cellX(int i) {
        return (float) Math.floor(fx()) + i * (Ui.skin().stepCell() + Ui.skin().stepGap());
    }

    private int cellAt(double mx) {
        float step = Ui.skin().stepCell() + Ui.skin().stepGap();
        int i = (int) Math.floor((mx - Math.floor(fx())) / step);
        return Math.max(0, Math.min(labels.size() - 1, i));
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

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        dragging = true;
        dragStartIndex = index;
        pick(mx);
        return true;
    }

    private void pick(double mx) {
        int i = Ui.skin().stepCell() > 0f ? cellAt(mx)
                : LayoutMath.stepIndexAt((float) mx, trackX(), trackW(), labels.size());
        if (i != index) {
            setIndex(i, true);
        }
    }

    @Override
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        if (dragging) {
            pick(mx);
        }
        return true;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        if (dragging && index != dragStartIndex) {
            playClickSound();
        }
        dragging = false;
        return true;
    }

    @Override
    public void cancelPress() {
        super.cancelPress();
        dragging = false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        int n = labels.size();
        int next;
        switch (key) {
            case GLFW.GLFW_KEY_LEFT:
            case GLFW.GLFW_KEY_DOWN:
                next = index < 0 ? 0 : Math.max(0, index - 1);
                break;
            case GLFW.GLFW_KEY_RIGHT:
            case GLFW.GLFW_KEY_UP:
                next = index < 0 ? n - 1 : Math.min(n - 1, index + 1);
                break;
            case GLFW.GLFW_KEY_HOME:
                next = 0;
                break;
            case GLFW.GLFW_KEY_END:
                next = n - 1;
                break;
            default:
                return false;
        }
        if (next != index) {
            setIndex(next, true);
        }
        return true;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        int n = labels.size();
        if (n == 0) {
            return;
        }
        if (Ui.skin().stepCell() > 0f) {
            drawCells(g, mx, my);
            return;
        }
        if (plain()) {
            drawPlain(g, mx);
            return;
        }
        float ty = trackY();
        try (UiBatch b = UiBatch.begin(g)) {
            float th = 4f;
            float y0 = b.snap(ty - th / 2f);
            float x0 = xOfIndex(0);
            float x1 = xOfIndex(n - 1);
            UiDraw.roundRect(b, x0 - th / 2f, y0, x1 - x0 + th, th, th / 2f, UiTheme.withAlpha(colorOf(0), 0.38f));
            for (int i = 0; i < n - 1; i++) {
                float a = xOfIndex(i);
                float c = xOfIndex(i + 1);
                int ca = UiTheme.withAlpha(colorOf(i), 0.38f);
                int cc = UiTheme.withAlpha(colorOf(i + 1), 0.38f);
                b.tri(a, y0, ca, a, y0 + th, ca, c, y0 + th, cc);
                b.tri(a, y0, ca, c, y0 + th, cc, c, y0, cc);
            }
            for (int i = 0; i < n; i++) {
                float cx = xOfIndex(i);
                Ui.paint(b, Part.STEP_NODE, PartState.NORMAL.withTint(colorOf(i)), cx - 3.5f, ty - 3.5f, 7f, 7f);
            }
            if (index >= 0) {
                float kx = xOfIndex(knobX.value());
                int col = colorOf(index);
                float r = 5f + (isHovered || dragging ? 0.6f * Math.max(hover, dragging ? 1f : 0f) : 0f);
                PartState ks = partState(hover, dragging ? 1f : 0f).withSelected(true).withTint(col);
                Ui.paint(b, Part.STEP_NODE, ks, kx - r, ty - r, 2f * r, 2f * r);
            }
            float ly = ty + 7f;
            for (int i = 0; i < n; i++) {
                Component l = labels.get(i);
                boolean cur = i == index;
                TextRole role = cur ? TextRole.BODY : TextRole.CAPTION;
                float w = UiText.width(l, role);
                float cx = xOfIndex(i);
                float lx = Math.max(fx(), Math.min(fx() + fw() - w, cx - w / 2f));
                b.text(l, lx, cur ? ly : ly + 1f, role, cur ? colorOf(i) : Ui.text(Tone.HINT));
            }
        }
    }

    private static float trackH() {
        return Ui.metrics().inputH();
    }

    private void drawPlain(GuiGraphics g, float mx) {
        int n = labels.size();
        boolean live = interactive();
        try (UiBatch b = UiBatch.begin(g)) {
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            float w = (float) Math.floor(fw());
            float t = index < 0 || n <= 1 ? 0f : knobX.value() / (n - 1);
            Component cur = index >= 0 ? labels.get(index) : Component.literal("-");
            PartState ks = PartState.of(isHovered, dragging, isHovered ? 1f : 0f, 0f, !live, showFocusRing(), false);
            SwSlider.paintCaptionedTrack(b, x, y, w, trackH(), t, ks,
                    Component.translatable("structworkshop.classic.slider", caption, cur), live);
            float col = w / n;
            float ly = y + trackH() + legendGap();
            for (int i = 0; i < n; i++) {
                Component l = labels.get(i);
                float lw = UiText.width(l, TextRole.BODY);
                float lx = (float) Math.floor(x + col * i + (col - lw) / 2f);
                int c = live ? colorOf(i) : Ui.text(Tone.DISABLED);
                b.text(l, lx, ly, TextRole.BODY, c);
                if (i == index) {
                    float uy = ly + UiText.glyphHeight(TextRole.BODY);
                    b.quad(lx, uy, lx + lw, uy + 1f, c);
                }
            }
        }
    }

    private void drawCells(GuiGraphics g, float mx, float my) {
        float size = Ui.skin().stepCell();
        int n = labels.size();
        boolean live = interactive();
        int hov = live && isHovered ? cellAt(mx) : -1;
        float y = (float) Math.floor(fy());
        try (UiBatch b = UiBatch.begin(g)) {
            Opacity.push(live ? 1f : 0.5f);
            try {
                for (int i = 0; i < n; i++) {
                    PartState st = PartState.of(i == hov, dragging && i == hov, i == hov ? 1f : 0f, 0f, !live, false,
                            i == index);
                    Ui.skin().paintStep(b, i, st, cellX(i), y, size);
                }
            } finally {
                Opacity.pop();
            }
            if (index >= 0 && cellName) {
                float lx = cellX(n - 1) + size + 6f;
                float room = fx() + fw() - lx;
                Component l = labels.get(index);
                if (room >= UiText.width(l, TextRole.BODY)) {
                    b.text(l, lx, UiText.centerY(y, size, TextRole.BODY), TextRole.BODY,
                            Ui.style(live ? Tone.PRIMARY : Tone.DISABLED, pers.roinflam.structworkshop.client.ui.theme.Surface.BASE));
                }
            }
        }
        if (hov >= 0 && screen() != null) {
            screen().offerTooltip("step" + hov, SwTooltip.of(labels.get(hov)), cellX(hov), y, size, size);
        }
    }
}
