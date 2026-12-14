package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.*;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.c;

public final class MoonlitSkin implements UiSkin {
    public static final MoonlitSkin INSTANCE = new MoonlitSkin();

    private static final Motion MOTION = new Motion(true, UiTheme.FAST, UiTheme.BASE, UiTheme.SLOW, UiTheme.PAGE,
            500, true, Motion.ToastMotion.FADE_SLIDE);

    private final int[] accent = new int[6];
    private float accentAt = -1f;
    private Palette palette;
    private float paletteAt = -1f;

    private MoonlitSkin() {
    }

    @Override
    public UiThemeId id() {
        return UiThemeId.MOONLIT;
    }

    @Override
    public Palette palette() {
        float lt = MoonlitSky.light();
        Palette p = palette;
        if (p == null || paletteAt != lt) {
            p = build();
            palette = p;
            paletteAt = lt;
        }
        return p;
    }

    private static Palette build() {
        int accent = c(ACCENT);
        return new Palette(
                UiTheme.withAlpha(c(BG), 0.82f), c(BG), c(PANEL), c(BTN), c(HOVER), c(WELL),
                UiTheme.withAlpha(c(BG), 0.82f), UiTheme.withAlpha(c(SHADOW), 0.6f),
                c(LINE), c(LINE2), c(DIVIDER),
                accent, c(BRIGHT), c(LINE2), UiTheme.withAlpha(accent, 0.18f), UiTheme.withAlpha(accent, 0.55f),
                c(BRIGHT),
                c(SUCCESS), c(WARM), c(DANGER), UiTheme.withAlpha(c(DANGER), 0.16f), c(LINE2),
                java.util.Arrays.stream(UiTheme.RARITY).boxed().toList(),
                c(WARM), c(DANGER),
                0xFF1B2A5E, 0x3A6F8FE0, 0x5A6F8FE0, 0xFF3550A0,
                1f);
    }

    @Override
    public int[] accentSet() {
        float lt = MoonlitSky.light();
        if (accentAt != lt) {
            int a = c(ACCENT);
            accent[0] = a;
            accent[1] = c(BRIGHT);
            accent[2] = c(LINE2);
            accent[3] = UiTheme.withAlpha(a, 0.18f);
            accent[4] = UiTheme.withAlpha(a, 0.55f);
            accent[5] = c(BRIGHT);
            accentAt = lt;
        }
        return accent;
    }

    /** 琥珀、绿两色同时是稀有度色，不换，免得稀有度字和牌子对不上。 */
    @Override
    public int ink(int argb) {
        int k = switch (argb & 0xFFFFFF) {
            case 0xF0E7DB -> c(TEXT);
            case 0xB9AB98 -> c(TEXT2);
            case 0x7F7366, 0x554C43 -> c(TEXT3);
            case 0xE08A4C, 0xC2702F -> c(ACCENT);
            case 0xEDA36B, 0xF4B583, 0xF5C98C -> c(BRIGHT);
            case 0xE5574B, 0xC23A2E -> c(DANGER);
            case 0xF3A49B -> c(DANGER_TEXT);
            default -> 0;
        };
        return k == 0 ? argb : (argb & 0xFF000000) | (k & 0xFFFFFF);
    }

    @Override
    public int footerText() {
        return c(TEXT2);
    }

    @Override
    public int footerRule() {
        return c(DIVIDER);
    }

    @Override
    public Metrics metrics() {
        return WorkshopSkin.INSTANCE.metrics();
    }

    @Override
    public Motion motion() {
        return MOTION;
    }

    @Override
    public LayoutStrategy libraryLayout() {
        return MoonlitLayout.INSTANCE;
    }

    @Override
    public DialogStrategy dialogLayout() {
        return WorkshopDialog.INSTANCE;
    }

    @Override
    public Decor decor() {
        return Decor.PIXEL;
    }

    @Override
    public TextStyle text(Tone tone, Surface on) {
        int col = switch (tone) {
            case PRIMARY -> c(TEXT);
            case TITLE -> c(BRIGHT);
            case SECONDARY -> c(TEXT2);
            case HINT -> UiTheme.lerp(c(TEXT3), c(TEXT2), 0.35f);
            case DISABLED, SELECTED_DISABLED -> c(TEXT3);
            case LINK -> c(ACCENT);
            case LINK_HOVER -> c(BRIGHT);
            case LINK_PRESSED -> c(LINE2);
            case ACCENT -> c(ACCENT);
            case SELECTED, ON_ACCENT, ON_DANGER, VALUE -> c(BRIGHT);
            case DANGER -> c(DANGER);
            case DANGER_SOFT -> c(DANGER_TEXT);
            case WARNING -> c(WARM);
            case SUCCESS -> c(SUCCESS);
        };
        // 标题压在窗景的天空上，带一层深色阴影才压得住亮处
        return on == Surface.CHROME && tone == Tone.TITLE ? TextStyle.shadowed(col) : TextStyle.plain(col);
    }

    @Override
    public int textScale(TextRole role, int s) {
        return LayoutMath.textScale(role, s);
    }

    @Override
    public void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        MoonlitPaint.paint(b, part, v, st, x, y, w, h);
    }

    @Override
    public void paintFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        MoonlitPaint.focus(b, part, x, y, w, h);
    }

    @Override
    public float stepCell() {
        return 11f;
    }

    @Override
    public float stepGap() {
        return 3f;
    }

    @Override
    public void paintStep(UiBatch b, int i, PartState st, float x, float y, float size) {
        MoonlitPaint.stepCell(b, i, st, x, y, size);
    }

    @Override
    public boolean icon(UiBatch b, pers.roinflam.structworkshop.client.ui.kit.UiIcon icon, float x, float y,
                        float size, int argb) {
        return MoonlitIcons.paint(b, icon, x, y, size, argb);
    }

    public static void compass(UiBatch b, Rect p) {
        if (p.w() < 80f || p.h() < 60f) {
            return;
        }
        // N 的右边离右上角括号（臂长 10）至少空 3
        float cx = (float) Math.floor(p.right() - 27f);
        float cy = (float) Math.floor(p.y() + 18f);
        int ink = 0xFF8FA8E8;
        MoonlitPaint.rect(b, cx, cy - 5f, 1f, 11f, ink);
        MoonlitPaint.rect(b, cx - 4f, cy, 9f, 1f, ink);
        MoonlitPaint.rect(b, cx - 1f, cy - 7f, 3f, 2f, 0xFFFFC14D);
        b.text(Component.literal("N"), cx + 4f, cy - 10f, TextRole.CAPTION, ink);
    }

    @Override
    public void libraryBackdrop(UiBatch b, float uiW, float uiH, LibraryLayout l, boolean natives) {
        MoonlitSky.update(Util.getMillis(), natives, LayoutMath.reduceMotion());
        MoonlitSky.paint(b, uiW, uiH);
        Rect t = l.slot(LibraryLayout.Slot.TITLE);
        if (t.isEmpty() || MoonlitSky.artHeight(uiH) < 88) {
            return;
        }
        Component sub = Component.literal("Structure Workshop");
        float sx = t.x() + 20f;
        float sy = t.bottom() + 4f;
        int col = MoonlitColors.mix(0xFFFFBE7E, 0xFF9FE8FF);
        b.text(sub, sx, sy, TextRole.CAPTION, TextStyle.shadowed(col));
        float lx = (float) Math.ceil(sx + UiText.width(sub, TextRole.CAPTION) + 6f);
        float ly = (float) Math.floor(sy + UiText.glyphHeight(TextRole.CAPTION) / 2f);
        MoonlitPaint.rect(b, lx, ly, 26f, 1f, col);
        MoonlitPaint.diamond(b, lx + 30f, ly, 2, col);
    }
}
