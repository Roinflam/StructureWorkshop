package pers.roinflam.structworkshop.client.ui.screen.widget;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

/**
 * 卡片网格：维度卡片、群系卡片（左键选中、右键排除）、「放在」六选一的大卡片。
 * 宽度不够时自动减列；卡片图标是等轴小方块（给颜色）或图集图标。
 */
public class CardGrid<T> extends SwWidget {
    public enum State { NORMAL, SELECTED, EXCLUDED, DISABLED }

    public record Item<T>(T value, Component label, State state, int cubeColor, @Nullable UiIcon icon, int count,
                          @Nullable SwTooltip tooltip, boolean dashed) {
        public static <T> Item<T> cube(T value, Component label, State state, int color, int count) {
            return new Item<>(value, label, state, color, null, count, null, false);
        }

        public static <T> Item<T> icon(T value, Component label, State state, UiIcon icon) {
            return new Item<>(value, label, state, 0, icon, -1, null, false);
        }

        public static <T> Item<T> more(T value, Component label) {
            return new Item<>(value, label, State.NORMAL, 0, null, -1, null, true);
        }

        public Item<T> withTooltip(@Nullable SwTooltip t) {
            return new Item<>(value, label, state, cubeColor, icon, count, t, dashed);
        }
    }

    private static final String MINUS = "−";
    // 原版按钮和复选框都是 20 高；按钮间隔 4 跟页签一排一致
    private static final float PLAIN_H = 20f, PLAIN_GAP = 4f;
    private static final float BOX = 20f, BOX_GAP = 4f, BOX_SPACING = 10f;
    private static final float MORE_MIN_W = 48f, MORE_PAD = 8f;
    private static final float MARK_GAP = 3f;
    private static final int PLAIN_COLS = 3;
    private boolean checkboxRow;

    private List<Item<T>> items = new ArrayList<>();
    private final Consumer<T> onLeft;
    @Nullable
    private final Consumer<T> onRight;
    private float minCardW = 84f;
    private float cardH = 22f;
    private boolean tall;
    private int pressIndex = -1;
    private int pressButton;

    public CardGrid(Consumer<T> onLeft, @Nullable Consumer<T> onRight) {
        super(Component.empty());
        this.onLeft = onLeft;
        this.onRight = onRight;
    }

    public CardGrid<T> minCardWidth(float w) {
        this.minCardW = w;
        return this;
    }

    public CardGrid<T> cardHeight(float h) {
        this.cardH = h;
        return this;
    }

    /** 图标在上、文字在下的大卡片（「放在」）。 */
    public CardGrid<T> tall(boolean v) {
        this.tall = v;
        return this;
    }

    public void setItems(List<Item<T>> items) {
        this.items = List.copyOf(items);
    }

    public List<Item<T>> items() {
        return items;
    }

    /** 一排原版复选框加字（维度），虚线项画成靠右的按钮；只在 plainControls 的主题下生效。 */
    public CardGrid<T> checkboxRow(boolean v) {
        this.checkboxRow = v;
        return this;
    }

    private float plainGap = PLAIN_GAP;

    private boolean plain() {
        return Ui.skin().plainControls();
    }

    private float gap() {
        return plain() ? plainGap : UiTheme.S3;
    }

    /** 原版风按钮之间的空隙（群系 4，「放在」照几选一的 2）；别的主题不看它。 */
    public CardGrid<T> plainGap(float g) {
        this.plainGap = g;
        return this;
    }

    private float cardH() {
        return plain() ? PLAIN_H : cardH;
    }

    private int columns(float w) {
        float gap = gap();
        int cols = Math.max(1, (int) ((w + gap) / (minCardW + gap)));
        // 原版风一排最多三个按钮（群系、「放在」都照原型排三列）
        return plain() ? Math.min(PLAIN_COLS, cols) : cols;
    }

    @Override
    public float preferredHeight(float width) {
        if (plain() && checkboxRow) {
            float[][] rs = flow(0f, 0f, width);
            return rs.length == 0 ? PLAIN_H : rs[rs.length - 1][1] + PLAIN_H;
        }
        int cols = columns(width);
        int rows = Math.max(1, (items.size() + cols - 1) / cols);
        return rows * cardH() + (rows - 1) * gap();
    }

    private float[] rect(int i) {
        if (plain() && checkboxRow) {
            return flow((float) Math.floor(fx()), (float) Math.floor(fy()), (float) Math.floor(fw()))[i];
        }
        int cols = columns(fw());
        float gap = gap();
        if (plain()) {
            // 照页签：等宽取整，余数给最后一列
            float x0 = (float) Math.floor(fx());
            float y0 = (float) Math.floor(fy());
            float cw = (float) Math.floor((Math.floor(fw()) - gap * (cols - 1)) / cols);
            int r = i / cols;
            int c = i % cols;
            float w = c == cols - 1 ? (float) Math.floor(fw()) - c * (cw + gap) : cw;
            return new float[] {x0 + c * (cw + gap), y0 + r * (PLAIN_H + gap), w, PLAIN_H};
        }
        float cw = (fw() - gap * (cols - 1)) / cols;
        int r = i / cols;
        int c = i % cols;
        return new float[] {fx() + c * (cw + gap), fy() + r * (cardH + gap), cw, cardH};
    }

    /** 复选框一排：框 20 + 4 + 字，项间空 BOX_SPACING，放不下换行；虚线项是按钮，靠最后一行右端。 */
    private float[][] flow(float x0, float y0, float w) {
        float[][] out = new float[items.size()][];
        float cx = x0;
        float cy = y0;
        for (int i = 0; i < items.size(); i++) {
            Item<T> it = items.get(i);
            if (it.dashed()) {
                float bw = Math.max(MORE_MIN_W, (float) Math.ceil(UiText.width(it.label(), TextRole.BODY)) + 2 * MORE_PAD);
                if (cx > x0 && cx + bw > x0 + w) {
                    cy += PLAIN_H + PLAIN_GAP;
                }
                out[i] = new float[] {x0 + w - bw, cy, bw, PLAIN_H};
                continue;
            }
            float iw = BOX + BOX_GAP + (float) Math.ceil(UiText.width(it.label(), TextRole.BODY));
            if (cx > x0 && cx + iw > x0 + w) {
                cx = x0;
                cy += PLAIN_H + PLAIN_GAP;
            }
            out[i] = new float[] {cx, cy, iw, PLAIN_H};
            cx += iw + BOX_SPACING;
        }
        return out;
    }

    private int indexAt(double mx, double my) {
        for (int i = 0; i < items.size(); i++) {
            float[] r = rect(i);
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected Cursor hoverCursor(float mx, float my) {
        int i = indexAt(mx, my);
        return i >= 0 && interactive() && items.get(i).state() != State.DISABLED ? Cursor.HAND : null;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0 && (button != 1 || onRight == null)) {
            return false;
        }
        pressIndex = indexAt(mx, my);
        pressButton = button;
        return pressIndex >= 0;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        int i = pressIndex;
        pressIndex = -1;
        if (i < 0 || i >= items.size() || i != indexAt(mx, my) || button != pressButton || !interactive()) {
            return i >= 0;
        }
        Item<T> it = items.get(i);
        if (it.state() == State.DISABLED && !it.dashed()) {
            return true;
        }
        playClickSound();
        if (button == 1 && onRight != null) {
            onRight.accept(it.value());
        } else {
            onLeft.accept(it.value());
        }
        return true;
    }

    @Override
    public boolean focusable() {
        return false;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        int hover = interactive() ? indexAt(mx, my) : -1;
        SwScreen screen = screen();
        if (hover >= 0 && screen != null && items.get(hover).tooltip() != null) {
            screen.offerTooltip(items.get(hover).value(), items.get(hover).tooltip());
        }
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < items.size(); i++) {
                Item<T> it = items.get(i);
                float[] r = rect(i);
                drawCard(b, it, r[0], r[1], r[2], r[3], i == hover);
            }
        }
    }

    /** 原版风：复选框一排画框加字，其余画原版按钮，选上的前面绿勾、排除的红叉，名字和数量同色居中。 */
    private void drawPlain(UiBatch b, Item<T> it, float x, float y, float w, float h, boolean hovered) {
        boolean disabled = it.state() == State.DISABLED;
        boolean selected = it.state() == State.SELECTED;
        boolean excluded = it.state() == State.EXCLUDED;
        if (checkboxRow && !it.dashed()) {
            PartState ps = new PartState(hovered, false, disabled, false, selected, false, false, excluded, false,
                    false, 0f, 0f);
            Ui.paint(b, Part.CHECKBOX, Variant.PRIMARY, ps, x, y, BOX, BOX);
            b.text(it.label(), x + BOX + BOX_GAP, (float) Math.floor(UiText.centerY(y, h, TextRole.BODY)),
                    TextRole.BODY, Ui.text(disabled ? Tone.DISABLED : Tone.PRIMARY));
            return;
        }
        // 能排除的（左键选、右键排除）用绿勾红叉标；只能多选的照几选一，选上的淡黄字加底边线
        boolean marks = onRight != null;
        boolean underline = selected && !marks;
        PartState ps = new PartState(hovered, false, disabled && !it.dashed(), false, underline, false, false, false,
                false, false, 0f, 0f);
        Ui.paint(b, Part.BUTTON, Variant.SECONDARY, ps, x, y, w, h);
        Tone tone = disabled && !it.dashed() ? (underline ? Tone.SELECTED_DISABLED : Tone.DISABLED)
                : underline ? Tone.SELECTED : selected ? Tone.SUCCESS : excluded ? Tone.DANGER
                : hovered ? Tone.LINK_HOVER : Tone.PRIMARY;
        int color = Ui.text(tone);
        Component text = it.count() >= 0 ? Component.empty().append(it.label()).append(" " + it.count()) : it.label();
        float markW = !marks ? 0f : selected ? 9f : excluded ? 7f : 0f;
        float lead = markW > 0 ? markW + MARK_GAP : 0f;
        float room = w - 2 * MORE_PAD - lead;
        float tw = Math.min(room, UiText.width(text, TextRole.BODY));
        float tx = (float) Math.floor(x + (w - lead - tw) / 2f);
        if (markW > 0) {
            pers.roinflam.structworkshop.client.ui.theme.ClassicPaint.mark(b, excluded, tx, y, h);
        }
        b.textEllipsized(text, tx + lead, (float) Math.floor(UiText.centerY(y, h, TextRole.BODY)), room,
                TextRole.BODY, color);
    }

    private void drawCard(UiBatch b, Item<T> it, float x, float y, float w, float h, boolean hovered) {
        boolean disabled = it.state() == State.DISABLED;
        boolean selected = it.state() == State.SELECTED;
        boolean excluded = it.state() == State.EXCLUDED;
        int textColor = Ui.text(disabled ? Tone.DISABLED : Tone.PRIMARY);
        // 选中卡的图标、名字和勾用强调色的悬停档（工坊里比 SELECTED 字色更亮的那个铜色）
        // 整张卡是一个三态勾选框（选中 / 排除 / 没选），虚线卡是「添加」
        PartState ps = new PartState(hovered, false, disabled, false, selected, false, false, excluded, false, false,
                0f, 0f);
        if (plain()) {
            drawPlain(b, it, x, y, w, h, hovered);
            return;
        }
        if (it.dashed()) {
            Ui.paint(b, Part.CHECKBOX, Variant.GHOST, ps, x, y, w, h);
            Component label = it.label();
            float tw = UiText.width(label, TextRole.CAPTION);
            b.text(label, x + (w - tw) / 2f, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                    Ui.text(hovered ? Tone.PRIMARY : Tone.SECONDARY));
            return;
        }
        Ui.paint(b, Part.CHECKBOX, Variant.SECONDARY, ps, x, y, w, h);
        if (tall) {
            float iconS = Math.min(16f, h * 0.4f);
            float iy = y + h * 0.16f;
            if (it.icon() != null) {
                int ic = selected ? Ui.text(Tone.LINK_HOVER) : Ui.text(disabled ? Tone.DISABLED : Tone.SECONDARY);
                b.icon(it.icon(), x + (w - iconS) / 2f, iy, iconS, ic);
            } else if (it.cubeColor() != 0) {
                UiDecor.isoCube(b, x + w / 2f, iy + iconS / 2f + 2f, iconS, it.cubeColor());
            }
            float tw = Math.min(w - 4f, UiText.width(it.label(), TextRole.CAPTION));
            b.textEllipsized(it.label(), x + (w - tw) / 2f, y + h - UiText.lineHeight(TextRole.CAPTION) - 3f,
                    w - 4f, TextRole.CAPTION, selected ? Ui.text(Tone.LINK_HOVER) : textColor);
            return;
        }
        float cx = x + UiTheme.S4;
        if (it.cubeColor() != 0) {
            UiDecor.isoCube(b, cx + 4f, y + h / 2f + 1f, 9f, disabled ? 0xFF4A423A : it.cubeColor());
            cx += 14f;
        } else if (it.icon() != null) {
            b.icon(it.icon(), cx, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON, Ui.text(Tone.SECONDARY));
            cx += UiTheme.ICON + UiTheme.S2;
        }
        if (excluded) {
            b.text(Component.literal(MINUS), cx, UiText.centerY(y, h, TextRole.BODY), TextRole.BODY,
                    Ui.text(Tone.DANGER));
            cx += UiText.width(MINUS + " ", TextRole.BODY);
        }
        float right = x + w - UiTheme.S3;
        if (it.count() >= 0) {
            Component cnt = Component.literal(Integer.toString(it.count()));
            float cw = UiText.width(cnt, TextRole.CAPTION);
            b.text(cnt, right - cw, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                    Ui.text(excluded ? Tone.DANGER : Tone.HINT));
            right -= cw + UiTheme.S2;
        }
        if (selected) {
            b.icon(UiIcon.CHECK, right - UiTheme.ICON_SMALL, y + (h - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL,
                    Ui.text(Tone.LINK_HOVER));
            right -= UiTheme.ICON_SMALL + UiTheme.S2;
        }
        b.textEllipsized(it.label(), cx, UiText.centerY(y, h, TextRole.BODY), Math.max(8f, right - cx),
                TextRole.BODY, excluded ? Ui.text(Tone.DANGER_SOFT) : textColor);
    }
}
