package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

import java.util.List;

// 纸上只有四种笔迹（黑墨、褪色墨、蓝墨水的可点文字、红墨水的选中和危险），纸上的字一律不带阴影，只有书下按钮和提示框里的字带
public final class BookSkin implements UiSkin {
    public static final BookSkin INSTANCE = new BookSkin();

    public static final int INK = 0xFF000000, SEPIA = 0xFF94745A, PALE = 0xFFCCB998, HINT = 0xFFB09A7C,
            RULE = 0xFFD1BFA1, WELL = 0xFFF1E2B8, PAPER = 0xFFFFFAEE, RED = 0xFFB02E26, BLUE = 0xFF0000AA,
            AMBER = 0xFFBB6016, ORANGE = 0xFFF9801D;
    public static final int SCRIM_TOP = 0xC0101010, SCRIM_BOTTOM = 0xD0101010;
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

    static TextStyle button(Tone tone) {
        return switch (tone) {
            case DISABLED, SELECTED_DISABLED -> TextStyle.plain(BUTTON_DISABLED);
            case DANGER, DANGER_SOFT, ON_DANGER -> TextStyle.shadowed(BUTTON_DANGER);
            case LINK_PRESSED -> TextStyle.shadowed(BUTTON_PRESSED);
            default -> TextStyle.shadowed(BUTTON_TEXT);
        };
    }

    public static void pen(UiBatch b, float x, float y, int color) {
        BookPaint.mask(b, pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks.PEN, new int[]{color}, x, y);
    }

    public static void tick(UiBatch b, float x, float y) {
        BookPaint.mask(b, pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks.TICK, new int[]{INK}, x, y);
    }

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

    @Override
    public boolean linkButton(Variant v, float h) {
        return v == Variant.LINK || h < BookLayout.BUTTON_H;
    }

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
