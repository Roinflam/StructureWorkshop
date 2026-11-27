package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * 参数行（设计 10.1 / 10.5）：标签 + 控件 + 「?」说明 + 错误行 + 脚注 + 「↺ 恢复默认」。
 * 所在栏宽 ≥ 300 时左标签（40%）右控件（SIDE），更窄时标签在上（STACKED）。行高舒适 32 / 紧凑 22。
 * 「?」是 8×8 的 HELP 图标，悬停变铜色、说明锚在图标上方；错误行是红字带图标，和控件左边对齐；
 * 「↺」只在给了 onReset（也就是改过默认值）时亮成铜色、可点，没改过时按 {@link #showResetSlot} 画一个暗的占位或不画。
 * 控件是 SwNumberField 时，标签自动成为它的拖动把手（横向拖标签改值）。
 */
public class FieldRow extends SwWidget {
    public enum Layout { AUTO, SIDE, STACKED }

    private static final float RESET_W = 14f;

    private final Component label;
    private final SwWidget control;
    private Layout layout = Layout.AUTO;
    @Nullable
    private Component footnote;
    @Nullable
    private Runnable onReset;
    private boolean resetSlot;
    private boolean compact;
    private boolean stackWhenPlain;

    public FieldRow(Component label, SwWidget control) {
        super(label);
        this.label = label;
        this.control = control;
        adopt(control);
        if (control instanceof SwNumberField nf) {
            nf.dragHandle(this);
        }
    }

    public FieldRow layout(Layout l) {
        this.layout = l;
        return this;
    }

    /** 原版风主题下不管多宽都标签在上、控件占满一行，「?」和恢复默认挪到标签行右端（专业页的参数行）。 */
    public FieldRow stackWhenPlain(boolean v) {
        this.stackWhenPlain = v;
        return this;
    }

    @Override
    public FieldRow help(@Nullable Component help) {
        super.help(help);
        return this;
    }

    @Override
    public FieldRow error(@Nullable Component error) {
        super.error(error);
        control.error(error);
        return this;
    }

    public FieldRow footnote(@Nullable Component footnote) {
        this.footnote = footnote;
        return this;
    }

    /** 「↺ 恢复默认」：给了就表示当前值和默认不同，图标亮成铜色、点了调它；null 表示已是默认。 */
    public FieldRow onReset(@Nullable Runnable reset) {
        this.onReset = reset;
        return this;
    }

    /** 没改过默认值时也留一个暗的「↺」占位（专业页每行都有，列才对得齐）。 */
    public FieldRow showResetSlot(boolean v) {
        this.resetSlot = v;
        return this;
    }

    private boolean pro;

    /**
     * 进度主题专业页的版式：标签列 76（行宽 ≥ 330 时 88）后隔 6 是控件，最右 18 宽一列放恢复默认，
     * 只在改过时出 14 方钮。标签字离行顶 6（和 20 高控件的字同一行），后面隔 2 是灰问号。
     */
    public FieldRow proColumns(boolean v) {
        this.pro = v;
        if (control instanceof SwNumberField nf) {
            nf.plainBox(v);
        }
        return this;
    }

    /** 紧凑密度（行高 22）。 */
    public FieldRow compact(boolean v) {
        this.compact = v;
        return this;
    }

    @Nullable
    private SwWidget after;
    private float afterW;
    private float afterH;
    private float afterDy;

    /** 一行排法时跟在控件（和单位）后面隔 4 的小东西，如种子后面的骰子；别的排法不画。 */
    public FieldRow after(SwWidget w, float width, float height, float dy) {
        this.after = w;
        this.afterW = width;
        this.afterH = height;
        this.afterDy = dy;
        adopt(w);
        return this;
    }

    public Component label() {
        return label;
    }

    public SwWidget control() {
        return control;
    }

    @Override
    public List<SwWidget> swChildren() {
        return after == null ? List.of(control) : List.of(control, after);
    }

    /** 当前宽度下实际用的版式（AUTO 已解析成 SIDE 或 STACKED）。 */
    public Layout resolvedLayout(float width) {
        if (layout != Layout.AUTO) {
            return layout;
        }
        if (stackWhenPlain && Ui.skin().plainControls()) {
            return Layout.STACKED;
        }
        return width >= 300f ? Layout.SIDE : Layout.STACKED;
    }

    @Override
    void attachScreen(@Nullable SwScreen screen) {
        super.attachScreen(screen);
        control.attachScreen(screen);
        if (after != null) {
            after.attachScreen(screen);
        }
    }

    // ================================================================ 进度主题专业页

    private static final float PRO_GAP = 6f, PRO_TAIL = 18f, PRO_RESET = 14f, PRO_LINE = 10f, PRO_TEXT_DY = 6f;

    private static float proLabelW(float w) {
        // 400 往上只有占满整列的统一设置页，标签列放宽到能放下十四个汉字加「?」
        return w >= 400f ? 140f : w >= 330f ? 88f : 76f;
    }

    private static float proControlW(float w) {
        return Math.max(0f, (float) Math.floor(w) - proLabelW(w) - PRO_GAP - PRO_TAIL);
    }

    /** 控件实际占的宽：数字框按最大值的位数（字宽 + 14，44～80），下拉最宽 128，别的占满控件列。 */
    private float proBoxW(float w) {
        float cw = proControlW(w);
        if (control instanceof SwNumberField nf) {
            float t = (float) Math.ceil(UiText.width(Component.literal(nf.formatValue(nf.max())), TextRole.BODY));
            return Math.min(cw, Math.min(80f, Math.max(44f, t + 14f)));
        }
        if (control instanceof SwDropdown<?>) {
            return Math.min(cw, 128f);
        }
        return cw;
    }

    // 标签列放不下就折行，不截短；右边 8 留给「?」
    private List<FormattedCharSequence> proLabelLines(float w) {
        return UiText.wrapBalanced(label, Math.max(1f, proLabelW(w) - 8f), TextRole.BODY);
    }

    private float proMainH(float w) {
        float labelH = PRO_TEXT_DY + 8f + (proLabelLines(w).size() - 1) * PRO_LINE;
        return Math.max(labelH, proControlDy() + control.preferredHeight(proBoxW(w)));
    }

    // 纯文字的值和左边标签落在同一条文字线上，不按 20 高的控件顶对齐
    private float proControlDy() {
        return control instanceof SwLabel ? PRO_TEXT_DY : 0f;
    }

    private float proExtrasH(float w) {
        float tw = Math.max(1f, proControlW(w) + PRO_TAIL);
        float h = 0f;
        if (error() != null) {
            h += UiText.wrap(error(), tw, TextRole.BODY).size() * PRO_LINE;
        }
        if (footnote != null) {
            h += UiText.wrap(footnote, tw, TextRole.BODY).size() * PRO_LINE;
        }
        return h > 0f ? h + 2f : 0f;
    }

    private float proLabelTextW() {
        float m = 0f;
        for (FormattedCharSequence l : proLabelLines(fw())) {
            m = Math.max(m, (float) Math.ceil(UiText.width(l, TextRole.BODY)));
        }
        return m;
    }

    private void proBounds(float x, float y, float w) {
        float x0 = (float) Math.floor(x);
        float y0 = (float) Math.floor(y);
        float bw = proBoxW(w);
        control.bounds(x0 + proLabelW(w) + PRO_GAP, y0 + proControlDy(), bw, control.preferredHeight(bw));
        if (after != null) {
            after.visible = true;
            float ax = (float) Math.ceil(control.fx() + control.fw()) + 4f;
            if (control instanceof SwNumberField nf && nf.unit() != null) {
                ax += 4f + (float) Math.ceil(UiText.width(nf.unit(), TextRole.BODY));
            }
            after.bounds(ax, y0 + afterDy, afterW, afterH);
        }
    }

    private void drawPro(GuiGraphics g, float mx, float my, float pt) {
        SwScreen s = screen();
        float x = (float) Math.floor(fx());
        float y = (float) Math.floor(fy());
        float[] hr = help() != null ? helpRect() : null;
        boolean overHelp = hr != null && isHovered && in(hr, mx, my);
        float[] rr = onReset != null ? resetRect() : null;
        boolean overReset = rr != null && isHovered && in(rr, mx, my);
        try (UiBatch b = UiBatch.begin(g)) {
            List<FormattedCharSequence> ls = proLabelLines(fw());
            float ly = y + PRO_TEXT_DY;
            for (FormattedCharSequence l : ls) {
                b.text(l, x, ly, TextRole.BODY, Ui.text(control.enabled() ? Tone.SECONDARY : Tone.DISABLED));
                ly += PRO_LINE;
            }
            if (help() != null && !ls.isEmpty()) {
                float lastW = (float) Math.ceil(UiText.width(ls.get(ls.size() - 1), TextRole.BODY));
                pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.QUESTION.paint(b,
                        x + lastW + 2f, ly - PRO_LINE);
            }
            if (rr != null) {
                Ui.paint(b, Part.ROW_ACTION, PartState.of(overReset, pressed && overReset, overReset ? 1f : 0f, 0f,
                        false, false, false), rr[0], rr[1], rr[2], rr[3]);
                pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.RESET.paint(b, rr[0] + 3f,
                        rr[1] + 3f);
            }
            if (control instanceof SwNumberField nf && nf.unit() != null) {
                b.text(nf.unit(), (float) Math.ceil(control.fx() + control.fw()) + 4f, y + PRO_TEXT_DY, TextRole.BODY,
                        Ui.text(control.enabled() ? Tone.SECONDARY : Tone.DISABLED));
            }
            float ey = y + proMainH(fw()) + 2f;
            float ex = x + proLabelW(fw()) + PRO_GAP;
            float tw = Math.max(1f, proControlW(fw()) + PRO_TAIL);
            if (error() != null) {
                for (FormattedCharSequence l : UiText.wrap(error(), tw, TextRole.BODY)) {
                    b.text(l, ex, ey, TextRole.BODY, Ui.text(Tone.DANGER));
                    ey += PRO_LINE;
                }
            }
            if (footnote != null) {
                for (FormattedCharSequence l : UiText.wrap(footnote, tw, TextRole.BODY)) {
                    b.text(l, ex, ey, TextRole.BODY, Ui.text(Tone.HINT));
                    ey += PRO_LINE;
                }
            }
        }
        if (s != null && overHelp) {
            s.offerTooltip(help(), new SwTooltip(label, help(), null), hr[0], hr[1], hr[2], hr[3]);
        } else if (s != null && overReset) {
            s.offerTooltip(onReset, SwTooltip.of(Component.translatable("structworkshop.ui.reset_default")));
        }
        control.renderSw(g, mx, my, pt);
        if (after != null) {
            after.renderSw(g, mx, my, pt);
        }
    }

    // ================================================================ 排版

    /**
     * 一行排法（图册）：参数名列宽 paramLabelW，字顶下 3、右留 3、放不下折行（行距 10）；控件在中间，比 14 矮的上下居中；
     * 尾列宽 paramTailW：左留 4 一个「?」，改过默认值时再隔 3 一个 7×7 的恢复默认箭头。错误和脚注写在下面，缩进到控件列。
     */
    private static boolean inline() {
        return Ui.skin().inlineParamRows();
    }

    private static float inLabelW() {
        return Ui.metrics().paramLabelW();
    }

    private static float inTailW() {
        return Ui.metrics().paramTailW();
    }

    private static final float IN_ROW = 14f, IN_LINE = 10f;

    private List<FormattedCharSequence> inLabelLines() {
        return UiText.wrap(label, Math.max(1f, inLabelW() - 3f), TextRole.BODY);
    }

    private float inControlW(float w) {
        return Math.max(0f, w - inLabelW() - inTailW());
    }

    /** 圈字一排在纸上是 14 高；别的控件按自己的高。 */
    private float inControlH(float cw) {
        return control instanceof SwSegmented<?> ? IN_ROW : control.preferredHeight(cw);
    }

    private float inMainH(float w) {
        float ch = inControlH(inControlW(w));
        float dy = ch < IN_ROW ? (float) Math.floor((IN_ROW - ch) / 2f) : 0f;
        return Math.max(Math.max(IN_ROW, 2f + inLabelLines().size() * IN_LINE), dy + ch);
    }

    private float inExtrasH(float w) {
        float tw = Math.max(1f, w - inLabelW());
        float h = 0f;
        if (error() != null) {
            h += UiText.wrap(error(), tw, TextRole.BODY).size() * IN_LINE;
        }
        if (footnote != null) {
            h += UiText.wrap(footnote, tw, TextRole.BODY).size() * IN_LINE;
        }
        return h;
    }

    private boolean hasReset() {
        return onReset != null || resetSlot;
    }

    private float rowH() {
        return compact ? 22f : 32f;
    }

    private float labelLineH(float w) {
        return UiText.lineHeight(TextRole.BODY) + (plainStacked(w) ? 1f : UiTheme.S1);
    }

    /** 原版风上下叠：标签 10 高紧贴控件，控件下面不留空，行距交给外面的块距。 */
    private boolean plainStacked() {
        return plainStacked(fw());
    }

    private boolean plainStacked(float w) {
        return Ui.skin().plainControls() && resolvedLayout(w) == Layout.STACKED;
    }

    private float controlWidth(float w) {
        if (plainTail(w)) {
            return w;
        }
        float cw = resolvedLayout(w) == Layout.SIDE ? w - w * 0.4f - UiTheme.S3 : w;
        return Math.max(0f, cw - (hasReset() ? RESET_W + UiTheme.S2 : 0f));
    }

    private float extrasHeight(float w) {
        float h = 0f;
        float textW = resolvedLayout(w) == Layout.SIDE ? w * 0.6f : w;
        if (error() != null) {
            h += UiText.wrap(error(), textW - UiTheme.ICON_SMALL - UiTheme.S1, TextRole.CAPTION).size()
                    * UiText.lineHeight(TextRole.CAPTION) + UiTheme.S1;
        }
        if (footnote != null) {
            h += UiText.wrap(footnote, textW, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION)
                    + UiTheme.S1;
        }
        return h;
    }

    private float mainHeight(float w) {
        if (inline()) {
            return inMainH(w);
        }
        float controlH = control.preferredHeight(controlWidth(w));
        if (resolvedLayout(w) == Layout.SIDE) {
            return Math.max(controlH + (compact ? 4f : 8f), rowH());
        }
        return labelLineH(w) + controlH + (plainStacked(w) ? 0f : compact ? 2f : 4f);
    }

    @Override
    public SwWidget bounds(float x, float y, float w, float h) {
        super.bounds(x, y, w, h);
        if (pro) {
            proBounds(x, y, w);
            return this;
        }
        if (control instanceof SwNumberField nf) {
            nf.bare(inline());
        }
        if (inline()) {
            float icw = inControlW(w);
            float ich = inControlH(icw);
            float dy = ich < IN_ROW ? (float) Math.floor((IN_ROW - ich) / 2f) : 0f;
            if (control instanceof SwNumberField nf) {
                icw = Math.min(icw, nf.bareWidth());
            }
            control.bounds((float) Math.floor(x) + inLabelW(), (float) Math.floor(y) + dy, icw, ich);
            if (after != null) {
                after.visible = true;
                float ax = (float) Math.ceil(control.fx() + control.fw()) + 4f;
                if (control instanceof SwNumberField nf && nf.unit() != null) {
                    ax += 3f + (float) Math.ceil(UiText.width(nf.unit(), TextRole.BODY));
                }
                after.bounds(ax, (float) Math.floor(y) + afterDy, afterW, afterH);
            }
            return this;
        }
        if (after != null) {
            after.visible = false;
        }
        float cw = controlWidth(w);
        float ch = control.preferredHeight(cw);
        float main = mainHeight(w);
        if (resolvedLayout(w) == Layout.SIDE) {
            float cx = x + w * 0.4f + UiTheme.S3;
            control.bounds(cx, y + (main - ch) / 2f, cw, ch);
        } else {
            control.bounds(x, y + labelLineH(w), cw, ch);
        }
        return this;
    }

    @Override
    public float preferredHeight(float width) {
        if (pro) {
            return proMainH(width) + proExtrasH(width);
        }
        if (inline()) {
            return inMainH(width) + inExtrasH(width);
        }
        return mainHeight(width) + extrasHeight(width);
    }

    // ================================================================ 标签拖动区、「?」、「↺」的位置

    private float labelX() {
        return fx();
    }

    private float labelY() {
        if (resolvedLayout(fw()) == Layout.SIDE) {
            return UiText.centerY(fy(), mainHeight(fw()), TextRole.BODY);
        }
        return fy();
    }

    /** 「?」和恢复默认写在标签行右端：? 宽 6 贴右边，恢复默认 7×7 在它左边隔 3。 */
    private boolean plainTail(float w) {
        return stackWhenPlain && plainStacked(w);
    }

    private float labelMaxW() {
        if (plainTail(fw())) {
            return fw() - (help() != null ? 9f : 0f) - (hasReset() ? 10f : 0f);
        }
        float base = resolvedLayout(fw()) == Layout.SIDE ? fw() * 0.4f : fw();
        return base - (help() != null ? UiTheme.ICON_SMALL + UiTheme.S2 : 0f);
    }

    private float[] helpRect() {
        if (pro) {
            // 标签和问号整块都出说明
            return new float[] {(float) Math.floor(fx()), (float) Math.floor(fy()) + PRO_TEXT_DY - 1f,
                    proLabelTextW() + 8f, proLabelLines(fw()).size() * PRO_LINE};
        }
        if (plainTail(fw())) {
            return new float[] {(float) Math.floor(fx() + fw()) - 6f, (float) Math.floor(fy()), 6f, 10f};
        }
        if (inline()) {
            return new float[] {(float) Math.floor(fx() + fw()) - inTailW() + 4f, (float) Math.floor(fy()) + 2f, 6f,
                    10f};
        }
        float lw = Math.min(UiText.width(label, TextRole.BODY), labelMaxW());
        float hx = labelX() + lw + UiTheme.S1 + 1f;
        float hy = labelY() + (UiText.glyphHeight(TextRole.BODY) - UiTheme.ICON_SMALL) / 2f;
        return new float[] {hx, hy, UiTheme.ICON_SMALL, UiTheme.ICON_SMALL};
    }

    private float[] resetRect() {
        if (pro) {
            return new float[] {(float) Math.floor(fx() + fw()) - PRO_RESET, (float) Math.floor(fy()) + 3f, PRO_RESET,
                    PRO_RESET};
        }
        if (plainTail(fw())) {
            float right = (float) Math.floor(fx() + fw()) - (help() != null ? 9f : 0f);
            return new float[] {right - 7f, (float) Math.floor(fy()) + 1f, 7f, 7f};
        }
        if (inline()) {
            return new float[] {(float) Math.floor(fx() + fw()) - inTailW() + 13f, (float) Math.floor(fy()) + 3f, 7f,
                    7f};
        }
        float main = mainHeight(fw());
        float rx = fx() + fw() - RESET_W;
        float ry = resolvedLayout(fw()) == Layout.SIDE ? fy() + (main - RESET_W) / 2f
                : control.fy() + (control.fh() - RESET_W) / 2f;
        return new float[] {rx, ry, RESET_W, RESET_W};
    }

    private static boolean in(float[] r, double mx, double my) {
        return mx >= r[0] - 1f && my >= r[1] - 1f && mx < r[0] + r[2] + 1f && my < r[1] + r[3] + 1f;
    }

    @Override
    protected boolean inDragZone(double mx, double my) {
        if (inline() || pro) {
            return false;
        }
        float lw = Math.min(UiText.width(label, TextRole.BODY), labelMaxW());
        float ly = labelY();
        return mx >= labelX() && mx < labelX() + lw + 2f && my >= ly - 3f
                && my < ly + UiText.glyphHeight(TextRole.BODY) + 3f;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button == 0 && onReset != null && in(resetRect(), mx, my)) {
            pressed = true;
            return true;
        }
        return false;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        if (pressed) {
            pressed = false;
            if (onReset != null && in(resetRect(), mx, my) && interactive()) {
                playClickSound();
                onReset.run();
            }
            return true;
        }
        return false;
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        if (!interactive()) {
            return null;
        }
        if (onReset != null && in(resetRect(), mx, my)) {
            return Cursor.HAND;
        }
        return super.hoverCursor(mx, my);
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        if (pro) {
            drawPro(g, mx, my, pt);
            return;
        }
        if (inline()) {
            drawInline(g, mx, my, pt);
            return;
        }
        if (plainTail(fw())) {
            drawPlainTail(g, mx, my, pt);
            return;
        }
        boolean side = resolvedLayout(fw()) == Layout.SIDE;
        SwScreen s = screen();
        float[] hr = help() != null ? helpRect() : null;
        boolean overHelp = hr != null && isHovered && in(hr, mx, my);
        float[] rr = hasReset() ? resetRect() : null;
        boolean overReset = rr != null && onReset != null && isHovered && in(rr, mx, my);
        try (UiBatch b = UiBatch.begin(g)) {
            boolean dragZone = dragTarget != null && isHovered && inDragZone(mx, my);
            // 原版风的标签是 #A0A0A0，和那套的禁用字同色
            b.textEllipsized(label, labelX(), labelY(), labelMaxW(), TextRole.BODY,
                    Ui.text(dragZone ? Tone.PRIMARY : plainStacked() ? Tone.DISABLED : Tone.SECONDARY));
            if (hr != null) {
                b.icon(UiIcon.HELP, hr[0], hr[1], hr[2], Ui.text(overHelp ? Tone.LINK : Tone.HINT));
            }
            if (rr != null) {
                int c = Ui.text(onReset == null ? Tone.DISABLED : overReset ? Tone.LINK_HOVER : Tone.LINK);
                Ui.paint(b, Part.ROW_ACTION, PartState.of(overReset, false, overReset ? 1f : 0f, 0f,
                        onReset == null, false, false), rr[0], rr[1], rr[2], rr[3]);
                b.icon(UiIcon.UNDO, rr[0] + (rr[2] - UiTheme.ICON) / 2f, rr[1] + (rr[3] - UiTheme.ICON) / 2f,
                        UiTheme.ICON, c);
            }
            float ey = fy() + mainHeight(fw());
            float ex = side ? fx() + fw() * 0.4f + UiTheme.S3 : fx();
            float tw = side ? fw() * 0.6f - UiTheme.S3 : fw();
            if (error() != null) {
                List<FormattedCharSequence> lines = UiText.wrap(error(), tw - UiTheme.ICON_SMALL - UiTheme.S1,
                        TextRole.CAPTION);
                b.icon(UiIcon.ERROR, ex, ey + (UiText.lineHeight(TextRole.CAPTION) - UiTheme.ICON_SMALL) / 2f - 1f,
                        UiTheme.ICON_SMALL, Ui.text(Tone.DANGER));
                b.lines(lines, ex + UiTheme.ICON_SMALL + UiTheme.S1, ey, TextRole.CAPTION, Ui.text(Tone.DANGER));
                ey += lines.size() * UiText.lineHeight(TextRole.CAPTION) + UiTheme.S1;
            }
            if (footnote != null) {
                b.lines(UiText.wrap(footnote, tw, TextRole.CAPTION), ex, ey, TextRole.CAPTION, Ui.text(Tone.HINT));
            }
        }
        if (s != null && overHelp) {
            s.offerTooltip(help(), new SwTooltip(label, help(), null), hr[0], hr[1], hr[2], hr[3]);
        } else if (s != null && overReset) {
            s.offerTooltip(onReset, SwTooltip.of(Component.translatable("structworkshop.ui.reset_default")));
        }
        control.renderSw(g, mx, my, pt);
    }

    private static final String[] RESET_MASK = {"#.###..", "##...#.", "###...#", "......#", "#.....#", ".#...#.",
            "..###.."};

    private void drawPlainTail(GuiGraphics g, float mx, float my, float pt) {
        SwScreen s = screen();
        float x = (float) Math.floor(fx());
        float y = (float) Math.floor(fy());
        float[] hr = help() != null ? helpRect() : null;
        boolean overHelp = hr != null && isHovered && in(hr, mx, my);
        float[] rr = onReset != null ? resetRect() : null;
        boolean overReset = rr != null && isHovered && in(rr, mx, my);
        try (UiBatch b = UiBatch.begin(g)) {
            boolean dragZone = dragTarget != null && isHovered && inDragZone(mx, my);
            b.textEllipsized(label, x, y, labelMaxW(), TextRole.BODY,
                    Ui.text(dragZone ? Tone.PRIMARY : Tone.DISABLED));
            if (hr != null) {
                b.text(Component.literal("?"), hr[0], y, TextRole.BODY,
                        Ui.text(overHelp ? Tone.PRIMARY : Tone.DISABLED));
            }
            if (rr != null) {
                int c = Ui.text(overReset ? Tone.LINK_HOVER : Tone.LINK);
                for (int row = 0; row < RESET_MASK.length; row++) {
                    for (int col = 0; col < RESET_MASK[row].length(); col++) {
                        if (RESET_MASK[row].charAt(col) == '#') {
                            b.quad(rr[0] + col, rr[1] + row, rr[0] + col + 1f, rr[1] + row + 1f, c);
                        }
                    }
                }
            }
            float ey = fy() + mainHeight(fw());
            float tw = fw();
            if (error() != null) {
                List<FormattedCharSequence> lines = UiText.wrap(error(), tw, TextRole.CAPTION);
                b.lines(lines, x, ey, TextRole.CAPTION, Ui.text(Tone.DANGER));
                ey += lines.size() * UiText.lineHeight(TextRole.CAPTION) + UiTheme.S1;
            }
            if (footnote != null) {
                b.lines(UiText.wrap(footnote, tw, TextRole.CAPTION), x, ey, TextRole.CAPTION, Ui.text(Tone.HINT));
            }
        }
        if (s != null && overHelp) {
            s.offerTooltip(help(), new SwTooltip(label, help(), null), hr[0], hr[1], hr[2], hr[3]);
        } else if (s != null && overReset) {
            s.offerTooltip(onReset, SwTooltip.of(Component.translatable("structworkshop.ui.reset_default")));
        }
        control.renderSw(g, mx, my, pt);
    }

    private void drawInline(GuiGraphics g, float mx, float my, float pt) {
        SwScreen s = screen();
        float x = (float) Math.floor(fx());
        float y = (float) Math.floor(fy());
        float[] hr = help() != null ? helpRect() : null;
        boolean overHelp = hr != null && isHovered && in(hr, mx, my);
        float[] rr = onReset != null ? resetRect() : null;
        boolean overReset = rr != null && isHovered && in(rr, mx, my);
        try (UiBatch b = UiBatch.begin(g)) {
            int lc = Ui.text(control.enabled() ? Tone.SECONDARY : Tone.DISABLED);
            float ly = y + 3f;
            for (FormattedCharSequence l : inLabelLines()) {
                b.text(l, x, ly, TextRole.BODY, lc);
                ly += IN_LINE;
            }
            if (hr != null) {
                b.text(Component.literal("?"), hr[0], y + 3f, TextRole.BODY,
                        Ui.text(overHelp ? Tone.PRIMARY : Tone.SECONDARY));
            }
            if (rr != null) {
                int c = Ui.text(overReset ? Tone.LINK_HOVER : Tone.LINK);
                for (int row = 0; row < RESET_MASK.length; row++) {
                    for (int col = 0; col < RESET_MASK[row].length(); col++) {
                        if (RESET_MASK[row].charAt(col) == '#') {
                            b.quad(rr[0] + col, rr[1] + row, rr[0] + col + 1f, rr[1] + row + 1f, c);
                        }
                    }
                }
            }
            if (control instanceof SwNumberField nf && nf.unit() != null) {
                b.text(nf.unit(), (float) Math.ceil(control.fx() + control.fw()) + 3f, y + 3f, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
            float ey = y + inMainH(fw());
            float ex = x + inLabelW();
            float tw = Math.max(1f, fw() - inLabelW());
            if (error() != null) {
                for (FormattedCharSequence l : UiText.wrap(error(), tw, TextRole.BODY)) {
                    b.text(l, ex, ey + 1f, TextRole.BODY, Ui.text(Tone.DANGER));
                    ey += IN_LINE;
                }
            }
            if (footnote != null) {
                for (FormattedCharSequence l : UiText.wrap(footnote, tw, TextRole.BODY)) {
                    b.text(l, ex, ey + 1f, TextRole.BODY, Ui.text(Tone.HINT));
                    ey += IN_LINE;
                }
            }
        }
        if (s != null && overHelp) {
            s.offerTooltip(help(), new SwTooltip(label, help(), null), hr[0], hr[1], hr[2], hr[3]);
        } else if (s != null && overReset) {
            s.offerTooltip(onReset, SwTooltip.of(Component.translatable("structworkshop.ui.reset_default")));
        }
        control.renderSw(g, mx, my, pt);
        if (after != null) {
            after.renderSw(g, mx, my, pt);
        }
    }
}
