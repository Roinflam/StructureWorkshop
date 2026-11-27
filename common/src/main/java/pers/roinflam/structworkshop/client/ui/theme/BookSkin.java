package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

import java.util.List;

/**
 * 图册主题（书与笔，原型 ui2/5）：原版 book.png 的书页、widgets.png 的按钮，纸上只有四种笔迹（黑墨、褪色墨、
 * 蓝墨水的可点文字、红墨水的选中和危险），纸上的字一律不带阴影，只有书下按钮和提示框里的字带。取值照规格 3.1。
 * 各部件的画法在 {@link BookPaint}。
 */
public final class BookSkin implements UiSkin {
    public static final BookSkin INSTANCE = new BookSkin();

    public static final int INK = 0xFF000000, SEPIA = 0xFF94745A, PALE = 0xFFCCB998, HINT = 0xFFB09A7C,
            RULE = 0xFFD1BFA1, WELL = 0xFFF1E2B8, PAPER = 0xFFFFFAEE, RED = 0xFFB02E26, BLUE = 0xFF0000AA,
            AMBER = 0xFFBB6016, ORANGE = 0xFFF9801D;
    /** 原版暗化：上 75%、下 82% 的 #101010。 */
    public static final int SCRIM_TOP = 0xC0101010, SCRIM_BOTTOM = 0xD0101010;
    /** 书下按钮的字：普通白、按下 #FFFFA0、禁用灰（不带阴影）、危险 §c 红；阴影由原版字体按 ×0.25 自己算。 */
    public static final int BUTTON_TEXT = 0xFFFFFFFF, BUTTON_PRESSED = 0xFFFFFFA0, BUTTON_DISABLED = 0xFFA0A0A0,
            BUTTON_DANGER = 0xFFFF5555;
    public static final int TOOLTIP_FOOT = 0xFFAAAAAA;

    static final List<Integer> RARITY = List.of(0xFF9D9D97, 0xFF5E7C16, 0xFF169C9C, 0xFF3C44AA, 0xFF8932B8,
            0xFFFED83D);

    private static final Palette PALETTE = new Palette(
            SCRIM_TOP, PAPER, PAPER, WELL, WELL, WELL, SCRIM_TOP, SCRIM_TOP,
            SEPIA, INK, RULE,
            RED, RED, RED, 0x00000000, RED, INK,
            INK, ORANGE, RED, 0x00000000, BLUE,
            RARITY,
            ORANGE, RED,
            PAPER, WELL, WELL, SEPIA,
            // 规格要贴图主题给 1；可 kit 里的控件还没改成禁用时取铅笔灰，先靠半透明分开
            0.5f);

    private static final Metrics METRICS = new Metrics(
            20, 10, 20, 6, 98,
            12,
            12, 12, 24,
            25, 13, 1,
            26, 26, 20,
            14, 12,
            14, 26,
            12, 3,
            3, 6, 10,
            12, 16, 12,
            2, 4, 7,
            66, 20, 14,
            42,
            13,
            190, 18, 3200,
            200, 4,
            0,
            0,
            BookDialog.BODY_TOP - BookDialog.BODY_GAP - BookLayout.PAD_TOP,
            BookLayout.BUTTON_H + 6);

    private static final Motion MOTION = new Motion(false, 0, 0, 0, 0, 300, false, Motion.ToastMotion.NONE);

    private BookSkin() {
    }

    @Override
    public UiThemeId id() {
        return UiThemeId.BOOK;
    }

    @Override
    public Palette palette() {
        return PALETTE;
    }

    @Override
    public Metrics metrics() {
        return METRICS;
    }

    @Override
    public Motion motion() {
        return MOTION;
    }

    @Override
    public LayoutStrategy libraryLayout() {
        return BookLayout.INSTANCE;
    }

    @Override
    public DialogStrategy dialogLayout() {
        return BookDialog.INSTANCE;
    }

    @Override
    public Decor decor() {
        return Decor.NONE;
    }

    @Override
    public TextStyle text(Tone tone, Surface on) {
        return switch (on) {
            case BUTTON -> button(tone);
            case TOOLTIP -> switch (tone) {
                case SECONDARY, HINT, DISABLED, SELECTED_DISABLED -> TextStyle.shadowed(TOOLTIP_FOOT);
                default -> TextStyle.shadowed(BUTTON_TEXT);
            };
            default -> TextStyle.plain(paper(tone));
        };
    }

    /** 纸上（含纸条、提示条、书的外框上）的字：都不带阴影。 */
    static int paper(Tone tone) {
        return switch (tone) {
            // 选中靠红圈表示，圈里的字仍是黑墨
            case PRIMARY, TITLE, VALUE, SUCCESS, LINK_HOVER, LINK_PRESSED, SELECTED -> INK;
            case SECONDARY -> SEPIA;
            case HINT -> HINT;
            case DISABLED, SELECTED_DISABLED -> PALE;
            case LINK -> BLUE;
            case ACCENT, DANGER, DANGER_SOFT, ON_DANGER -> RED;
            case WARNING -> AMBER;
            case ON_ACCENT -> PAPER;
        };
    }

    /** 书下按钮上的字：白字带阴影，按下 #FFFFA0，禁用灰字无阴影，危险红字。链接样式的小按钮不走这里。 */
    static TextStyle button(Tone tone) {
        return switch (tone) {
            case DISABLED, SELECTED_DISABLED -> TextStyle.plain(BUTTON_DISABLED);
            case DANGER, DANGER_SOFT, ON_DANGER -> TextStyle.shadowed(BUTTON_DANGER);
            case LINK_PRESSED -> TextStyle.shadowed(BUTTON_PRESSED);
            default -> TextStyle.shadowed(BUTTON_TEXT);
        };
    }

    /** 名字后面的改名笔尖 7×7。 */
    public static void pen(UiBatch b, float x, float y, int color) {
        BookPaint.mask(b, pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks.PEN, new int[]{color}, x, y);
    }

    /** 纸条里当前项前面的黑勾 11×10（和方框里的勾同一张）。 */
    public static void tick(UiBatch b, float x, float y) {
        BookPaint.mask(b, pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks.TICK, new int[]{INK}, x, y);
    }

    /** 铅笔线滚动条：能滚就一直画（1 像素淡线滑道 + 3 宽滑块），不淡出。 */
    @Override
    public float fixedScrollbar() {
        return 3f;
    }

    @Override
    public boolean linedTextArea() {
        return true;
    }

    @Override
    public boolean circledSegments() {
        return true;
    }

    @Override
    public boolean inlineParamRows() {
        return true;
    }

    @Override
    public boolean inkChips() {
        return true;
    }

    /** 纸上没有按钮：比书下按钮（20）矮的一律画成可点文字（蓝字 + 下划线）。 */
    @Override
    public boolean linkButton(Variant v, float h) {
        return v == Variant.LINK || h < BookLayout.BUTTON_H;
    }

    /** 标题和正文一样大：所有字级都是一个字体像素合 s 个物理像素。 */
    @Override
    public int textScale(TextRole role, int s) {
        return Math.max(1, s);
    }

    @Override
    public void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        BookPaint.paint(b, part, v, st, x, y, w, h);
    }

    @Override
    public void paintFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        BookPaint.focus(b, part, x, y, w, h);
    }
}
