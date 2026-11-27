package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.DoubleConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 图册的刻度尺 + 数字横线 + 单位：尺子 101 宽、一像素 1%（对数刻度的参数按对数换算），每 10 一短格、每 50 一长格，
 * 已选那段底线描黑，红色小三角是指针，拖着时变黑；后面隔 4 一条数字横线（宽 = 两个边界值里字最宽的 + 4，最窄 24），
 * 再隔 3 写单位。拖尺子时横线里的数跟着走，横线里写数回车或点别处，指针跳过去。
 */
final class BookRuler extends Box {
    static final float TRACK_W = 104f, NUM_GAP = 4f, UNIT_GAP = 3f;

    private final double min;
    private final double max;
    private final boolean log;
    private final boolean integer;
    @Nullable
    private final Component unit;
    private final DoubleConsumer onCommit;
    private final Track track = new Track();
    private final SwNumberField field;
    private final float rulerDy;
    private final float fieldDy;
    private double value;

    /** rulerDy / fieldDy：尺子框、横线框离行顶多少（简易页 14 高的行是 2 / 0，专业页参数行 1 / 1）。 */
    BookRuler(double min, double max, boolean log, boolean integer, @Nullable Component unit, float rulerDy,
            float fieldDy, DoubleConsumer onCommit) {
        this.min = min;
        this.max = max;
        this.log = log;
        this.integer = integer;
        this.unit = unit;
        this.rulerDy = rulerDy;
        this.fieldDy = fieldDy;
        this.onCommit = onCommit;
        this.value = min;
        field = new SwNumberField(min, max, 1, integer, null, v -> {
            value = v;
            onCommit.accept(v);
        }).bare(true);
        add(track);
        add(field);
        minus = add(stepper("-", -5));
        plus = add(stepper("+", 5));
    }

    private final Paint minus;
    private final Paint plus;
    private boolean roomy;

    /** 纸够宽时尺子两头的蓝色「-」「+」：占 9 宽、字左留 2，一次挪 5 格。 */
    private Paint stepper(String t, int dir) {
        Component label = Component.literal(t);
        return new Paint(w -> BookPaper.OPT_H, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                boolean on = track.interactive();
                b.text(label, (float) Math.floor(x) + 2f, (float) Math.floor(y) + 3f, TextRole.BODY,
                        Ui.text(!on ? Tone.DISABLED : hov ? Tone.LINK_HOVER : Tone.LINK));
            }
        }).onClick(() -> {
            if (!track.interactive()) {
                return;
            }
            double v = fromPos(Math.max(0, Math.min(100, toPos(value) + dir)));
            if (v != value) {
                value = v;
                field.setValue(v, false);
                onCommit.accept(v);
            }
        });
    }

    void setValue(double v) {
        value = Math.max(min, Math.min(max, v));
        field.setValue(value, false);
    }

    double value() {
        return value;
    }

    @Override
    public SwWidget readOnly(boolean v) {
        track.readOnly(v);
        field.readOnly(v);
        return super.readOnly(v);
    }

    @Override
    public SwWidget enabled(boolean v) {
        track.enabled(v);
        field.enabled(v);
        return super.enabled(v);
    }

    private float numW() {
        float a = BookPaper.width(Component.literal(field.formatValue(min)));
        float b = BookPaper.width(Component.literal(field.formatValue(max)));
        return Math.max(20f, Math.max(a, b)) + 4f;
    }

    private float narrowW() {
        return TRACK_W + NUM_GAP + numW() + (unit == null ? 0f : UNIT_GAP + BookPaper.width(unit));
    }

    /** 原型：放得下「-」「+」（两个 9 宽 + 「+」前隔 4）才带。 */
    private float roomyW() {
        return narrowW() + 22f;
    }

    @Override
    public float preferredWidth() {
        return narrowW();
    }

    @Override
    public float preferredHeight(float width) {
        return BookPaper.OPT_H;
    }

    @Override
    protected void layout() {
        float x = (float) Math.floor(fx());
        float y = (float) Math.floor(fy());
        roomy = fw() >= roomyW();
        minus.visible = roomy;
        plus.visible = roomy;
        float tx = roomy ? x + 9f : x;
        minus.bounds(x, y, 9f, BookPaper.OPT_H);
        track.bounds(tx, y, TRACK_W, BookPaper.OPT_H);
        plus.bounds(tx + TRACK_W + 4f, y, 9f, BookPaper.OPT_H);
        field.bounds(fieldX(), y + fieldDy, numW(), 12f);
    }

    private float fieldX() {
        return (float) Math.floor(fx()) + (roomy ? 9f + TRACK_W + 4f + 9f : TRACK_W) + NUM_GAP;
    }

    @Override
    protected void drawFront(GuiGraphics g, float mx, float my, float pt) {
        if (unit == null) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            float ux = fieldX() + numW() + UNIT_GAP;
            b.text(unit, ux, (float) Math.floor(fy()) + 3f, TextRole.BODY, Ui.text(Tone.SECONDARY));
        }
    }

    private int toPos(double v) {
        double t = log ? Math.log(v / min) / Math.log(max / min) : (v - min) / (max - min);
        return (int) Math.max(0, Math.min(100, Math.round(t * 100.0)));
    }

    private double fromPos(int p) {
        double t = p / 100.0;
        double v = log ? min * Math.exp(t * Math.log(max / min)) : min + t * (max - min);
        if (integer) {
            v = Math.rint(v);
        }
        return Math.max(min, Math.min(max, v));
    }

    private final class Track extends SwWidget {
        private boolean dragging;
        private double startValue;

        Track() {
            super(Component.empty());
        }

        private float rx() {
            return (float) Math.floor(fx()) + 3f;
        }

        private void pick(double mx) {
            int p = (int) Math.max(0, Math.min(100, Math.floor(mx - rx())));
            double v = fromPos(p);
            if (v != value) {
                value = v;
                field.setValue(v, false);
            }
        }

        @Override
        public float preferredHeight(float width) {
            return BookPaper.OPT_H;
        }

        @Override
        @Nullable
        protected Cursor hoverCursor(float mx, float my) {
            return interactive() ? Cursor.HAND : null;
        }

        @Override
        protected boolean onMouseDown(double mx, double my, int button) {
            if (button != 0) {
                return false;
            }
            dragging = true;
            startValue = value;
            pick(mx);
            return true;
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
            if (dragging) {
                dragging = false;
                if (value != startValue) {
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
                if (value != startValue) {
                    onCommit.accept(value);
                }
            }
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            boolean off = !interactive() && !readOnly();
            int c = off ? BookSkin.PALE : BookSkin.SEPIA;
            float x = rx();
            float y = (float) Math.floor(fy()) + rulerDy;
            int p = toPos(value);
            try (UiBatch b = UiBatch.begin(g)) {
                float base = y + 10f;
                b.quad(x, base, x + 101f, base + 1f, c);
                for (int i = 0; i <= 100; i += 10) {
                    float len = i % 50 == 0 ? 5f : 3f;
                    b.quad(x + i, base - len + 1f, x + i + 1f, base, c);
                }
                if (!off) {
                    b.quad(x, base, x + p + 1f, base + 1f, BookSkin.INK);
                }
                int pc = off ? BookSkin.PALE : dragging ? BookSkin.INK : BookSkin.RED;
                float px = x + p - 2f;
                for (int row = 0; row < 3; row++) {
                    b.quad(px + row, y + 2f + row, px + 5f - row, y + 3f + row, pc);
                }
            }
        }
    }
}
