package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

/**
 * 工坊主题：代码自绘的暖色界面，取值全部来自 {@link UiTheme} 的常量（强调色那六个随 ui.accent 变）。
 *
 * <p>各部件的画法在 {@link WorkshopPaint}（从各控件原来的 draw() 里原样搬过来）。
 */
public final class WorkshopSkin implements UiSkin {
    public static final WorkshopSkin INSTANCE = new WorkshopSkin();

    /** 实心危险按钮上的近白字（SwButton 画危险实心按钮时用的同一个值）。 */
    static final int ON_DANGER_TEXT = 0xFFFFEDE8;

    /** 小字和禁用字：UiTheme 的 TEXT_TERTIARY / TEXT_DISABLED 在 SURFACE_3 上只有 2.9:1 / 1.6:1，这两档提亮到 3.5:1 / 2.1:1 以上。 */
    static final int HINT_TEXT = 0xFF8F8273;
    static final int DISABLED_TEXT = 0xFF6A6056;

    private static final Metrics METRICS = new Metrics(
            UiTheme.H_MD, UiTheme.H_SM, UiTheme.H_LG, UiTheme.S4, 48,
            16,
            UiTheme.H_MD, UiTheme.H_MD, 92,
            20, 0, UiTheme.S6,
            32, 22, 24,
            18, 14,
            22, 30,
            20, UiTheme.S2,
            3, 8, 24,
            UiTheme.S4, UiTheme.S5, UiTheme.S4,
            UiTheme.S2, UiTheme.S3, UiTheme.S4,
            0, 14, 32,
            0,
            (int) LibraryLayout.APPLY_H,
            0, 18, 4000,
            180, UiTheme.S4,
            UiTheme.R_MD,
            1,
            28, 34);

    private static final Motion MOTION = new Motion(true, UiTheme.FAST, UiTheme.BASE, UiTheme.SLOW, UiTheme.PAGE,
            500, true, Motion.ToastMotion.FADE_SLIDE);

    /** 强调色变了才重建；读写都是整条引用，不用加锁。 */
    private volatile Palette palette;

    private WorkshopSkin() {
    }

    @Override
    public UiThemeId id() {
        return UiThemeId.WORKSHOP;
    }

    @Override
    public Palette palette() {
        Palette p = palette;
        int accent = UiTheme.accent();
        // 六个强调色由同一个 RGB 推出来，强调色本身相同，另外五个也相同
        if (p == null || p.accent() != accent) {
            p = build();
            palette = p;
        }
        return p;
    }

    private static Palette build() {
        return new Palette(
                UiTheme.SCRIM, UiTheme.WINDOW_BG, UiTheme.SURFACE_1, UiTheme.SURFACE_2, UiTheme.SURFACE_3,
                UiTheme.SURFACE_WELL, UiTheme.SCRIM, UiTheme.MODAL_SCRIM,
                UiTheme.BORDER_SUBTLE, UiTheme.BORDER_STRONG, UiTheme.DIVIDER,
                UiTheme.accent(), UiTheme.accentHover(), UiTheme.accentPressed(), UiTheme.accentSoft(),
                UiTheme.ACCENT_BORDER, UiTheme.accentRing(),
                UiTheme.SUCCESS, UiTheme.WARNING, UiTheme.DANGER, UiTheme.DANGER_SOFT, UiTheme.INFO,
                java.util.Arrays.stream(UiTheme.RARITY).boxed().toList(),
                UiTheme.AMBER, UiTheme.DANGER,
                UiTheme.BLUEPRINT, UiTheme.BLUEPRINT_GRID_MINOR, UiTheme.BLUEPRINT_GRID_MAJOR,
                UiTheme.BLUEPRINT_BORDER,
                0.5f);
    }

    @Override
    public int footerText() {
        return HINT_TEXT;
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
        return WorkshopLayout.INSTANCE;
    }

    @Override
    public DialogStrategy dialogLayout() {
        return WorkshopDialog.INSTANCE;
    }

    @Override
    public Decor decor() {
        return Decor.FULL;
    }

    /**
     * 工坊的字都不带阴影，底不影响颜色。DANGER 是实色红（出错说明、危险描边按钮的字），DANGER_SOFT 是浅红
     * UiTheme.DANGER_TEXT（危险菜单项、排除项、出错提示），ON_DANGER 是实心危险按钮上的近白字。
     */
    @Override
    public TextStyle text(Tone tone, Surface on) {
        int c = switch (tone) {
            case PRIMARY, TITLE -> UiTheme.TEXT_PRIMARY;
            case SECONDARY -> UiTheme.TEXT_SECONDARY;
            case HINT -> HINT_TEXT;
            case DISABLED, SELECTED_DISABLED -> DISABLED_TEXT;
            case LINK -> UiTheme.accent();
            case LINK_HOVER -> UiTheme.accentHover();
            case LINK_PRESSED -> UiTheme.accentPressed();
            case ACCENT, SELECTED -> UiTheme.ACCENT_TEXT;
            case ON_ACCENT -> UiTheme.onAccent();
            case DANGER -> UiTheme.DANGER;
            case DANGER_SOFT -> UiTheme.DANGER_TEXT;
            case ON_DANGER -> ON_DANGER_TEXT;
            case WARNING -> UiTheme.WARNING;
            case SUCCESS -> UiTheme.SUCCESS;
            case VALUE -> UiTheme.HIGHLIGHT;
        };
        return TextStyle.plain(c);
    }

    @Override
    public int textScale(TextRole role, int s) {
        return LayoutMath.textScale(role, s);
    }

    @Override
    public void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        WorkshopPaint.paint(b, part, v, st, x, y, w, h);
    }

    @Override
    public void paintFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        WorkshopPaint.focus(b, part, x, y, w, h);
    }
}
