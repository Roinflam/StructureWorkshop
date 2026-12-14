package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.core.SwClientConfig;

// 强调色相关的六个值会随配置 ui.accent 变，用 accent() 等方法取；同名大写常量是默认强调色的固定值。
public final class UiTheme {
    private UiTheme() {
    }

    // 描边和分隔线用暖白（FFE2BE）的低透明度，冷白描边压在暖底上会发青
    public static final int SCRIM = 0xA80E0B08;
    public static final int WINDOW_BG = 0xF71B1815;
    public static final int SURFACE_1 = 0xFF221E1A;
    public static final int SURFACE_2 = 0xFF2B2621;
    public static final int SURFACE_3 = 0xFF362F29;
    public static final int SURFACE_WELL = 0xFF13110F;
    public static final int BORDER_SUBTLE = 0x14FFE2BE;
    public static final int BORDER_STRONG = 0x2EFFE2BE;
    public static final int DIVIDER = 0x0FFFE2BE;
    public static final int HOVER_OVERLAY = 0x12FFE2BE;
    public static final int PRESS_OVERLAY = 0x1F000000;
    public static final int MODAL_SCRIM = 0x8C0E0B08;
    public static final int TOOLTIP_BG = 0xF72B2621;

    public static final int TEXT_PRIMARY = 0xFFF0E7DB;
    public static final int TEXT_SECONDARY = 0xFFB9AB98;
    public static final int TEXT_TERTIARY = 0xFF7F7366;
    public static final int TEXT_DISABLED = 0xFF554C43;

    public static final int ACCENT = 0xFFE08A4C;
    public static final int ACCENT_HOVER = 0xFFEDA36B;
    public static final int ACCENT_PRESSED = 0xFFC2702F;
    public static final int ACCENT_SOFT = 0x29E08A4C;
    public static final int ACCENT_RING = 0x73E08A4C;
    public static final int ON_ACCENT = 0xFF2B1608;

    public static final int SUCCESS = 0xFF8FBF5A;
    public static final int SUCCESS_SOFT = 0x248FBF5A;
    public static final int WARNING = 0xFFF2B544;
    public static final int WARNING_SOFT = 0x24F2B544;
    public static final int DANGER = 0xFFE5574B;
    public static final int DANGER_SOFT = 0x24E5574B;
    public static final int DANGER_SOLID = 0xFFC23A2E;
    public static final int DANGER_SOLID_HOVER = 0xFFD14A3D;
    public static final int INFO = 0xFF6FA8DC;

    public static final int[] RARITY = {0xFFA8A095, 0xFF8FBF5A, 0xFF6FA8DC, 0xFFB591E0, 0xFFF2B544, 0xFFF0705E};

    public static final int SEL_P1 = 0xFF6FC3E8;
    public static final int SEL_P2 = 0xFFF2C14E;
    public static final int SEL_EDGE = ACCENT;
    public static final int AXIS_X = 0xFFE5574B;
    public static final int AXIS_Y = 0xFF8FBF5A;
    public static final int AXIS_Z = 0xFF6FA8DC;

    public static final int AMBER = 0xFFF2B544;
    public static final int HIGHLIGHT = 0xFFF5C98C;
    public static final int ACCENT_DEEP = 0xFFC2702F;
    public static final int ACCENT_TEXT = 0xFFF4B583;
    public static final int ACCENT_BORDER = 0x8CE08A4C;
    public static final int DANGER_TEXT = 0xFFF3A49B;
    public static final int DANGER_RING = 0x2EE5574B;
    public static final int BLUEPRINT = 0xFF18222E;
    public static final int BLUEPRINT_LINE = 0xFF3B5A78;
    public static final int BLUEPRINT_INK = 0xFF6FA8DC;
    public static final int BLUEPRINT_GRID_MINOR = 0x1C6FA8DC;
    public static final int BLUEPRINT_GRID_MAJOR = 0x386FA8DC;
    public static final int BLUEPRINT_BORDER = 0x296FA8DC;
    public static final int WOOD = 0xFF7A5636;
    public static final int KNOB = 0xFFFFF3E6;
    public static final int KNOB_OFF = 0xFFCDBFAE;
    public static final int PILL_ON_PREVIEW = 0x9E101418;

    public static final int S1 = 2, S2 = 4, S3 = 6, S4 = 8, S5 = 12, S6 = 16, S7 = 20, S8 = 24;
    public static final int R_XS = 2, R_SM = 3, R_MD = 4, R_LG = 6, R_XL = 8;
    public static final int H_SM = 14, H_MD = 18, H_LG = 22;
    public static final int ICON = 10, ICON_SMALL = 8;

    public static final int FAST = 90, BASE = 160, SLOW = 240, PAGE = 280;

    public static final int Z_BASE = 0, Z_STICKY = 50, Z_POPOVER = 300, Z_MODAL_SCRIM = 490, Z_MODAL = 500,
            Z_TOOLTIP = 700, Z_TOAST = 900;

    public record Shadow(float blur, float dy, float alpha) {
    }

    public static final Shadow SHADOW_WINDOW = new Shadow(16f, 4f, 0.45f);
    public static final Shadow SHADOW_POPOVER = new Shadow(10f, 3f, 0.45f);
    public static final Shadow SHADOW_KNOB = new Shadow(3f, 1f, 0.35f);

    private static volatile int curAccent = ACCENT;
    private static volatile int curHover = ACCENT_HOVER;
    private static volatile int curPressed = ACCENT_PRESSED;
    private static volatile int curSoft = ACCENT_SOFT;
    private static volatile int curRing = ACCENT_RING;
    private static volatile int curOn = ON_ACCENT;

    public static int accent() {
        int[] o = themed();
        return o != null ? o[0] : curAccent;
    }

    public static int accentHover() {
        int[] o = themed();
        return o != null ? o[1] : curHover;
    }

    public static int accentPressed() {
        int[] o = themed();
        return o != null ? o[2] : curPressed;
    }

    public static int accentSoft() {
        int[] o = themed();
        return o != null ? o[3] : curSoft;
    }

    public static int accentRing() {
        int[] o = themed();
        return o != null ? o[4] : curRing;
    }

    public static int onAccent() {
        int[] o = themed();
        return o != null ? o[5] : curOn;
    }

    // 工坊和三套原版风主题照常量；月夜像素换成自己的配色，跟着天色变。
    // 控件里直接画底色的地方用这几个，不用 SURFACE_* 常量。
    public static int surface1() {
        return surface(SURFACE_1, 0);
    }

    public static int surface2() {
        return surface(SURFACE_2, 1);
    }

    public static int surface3() {
        return surface(SURFACE_3, 2);
    }

    public static int surfaceWell() {
        return surface(SURFACE_WELL, 3);
    }

    private static int surface(int fallback, int i) {
        var skin = pers.roinflam.structworkshop.client.ui.theme.Skins.current();
        if (skin.decor() != pers.roinflam.structworkshop.client.ui.theme.Decor.PIXEL) {
            return fallback;
        }
        var p = skin.palette();
        return switch (i) {
            case 0 -> p.surface1();
            case 1 -> p.surface2();
            case 2 -> p.surface3();
            default -> p.well();
        };
    }

    private static int[] themed() {
        return pers.roinflam.structworkshop.client.ui.theme.Skins.current().accentSet();
    }

    public static final int DEFAULT_ACCENT_RGB = 0xE08A4C;
    // 配置文件里留着这个值的，多半是旧版本自动写进去的默认值而不是玩家自己挑的，当成「没改过」处理
    private static final int LEGACY_DEFAULT_RGB = 0x2DD4BF;

    // HOVER / PRESSED 在 HSL 里亮度 +12% / −8%，SOFT 16%、RING 45% 透明度，ON_ACCENT 按亮度在深棕和白之间二选一
    public static void reloadAccent() {
        int rgb = DEFAULT_ACCENT_RGB;
        try {
            String text = SwClientConfig.UI_ACCENT.get();
            if (text != null && text.length() == 7 && text.charAt(0) == '#') {
                rgb = Integer.parseInt(text.substring(1), 16) & 0xFFFFFF;
            }
        } catch (RuntimeException e) {
            rgb = DEFAULT_ACCENT_RGB;
        }
        int[] c = deriveAccent(rgb);
        curAccent = c[0];
        curHover = c[1];
        curPressed = c[2];
        curSoft = c[3];
        curRing = c[4];
        curOn = c[5];
    }

    // 默认色（以及旧版默认值）直接返回调好的那组，其它颜色按 HSL 推。纯算术，GameTest 里能测。
    public static int[] deriveAccent(int rgb) {
        rgb &= 0xFFFFFF;
        if (rgb == DEFAULT_ACCENT_RGB || rgb == LEGACY_DEFAULT_RGB) {
            return new int[] {ACCENT, ACCENT_HOVER, ACCENT_PRESSED, ACCENT_SOFT, ACCENT_RING, ON_ACCENT};
        }
        float[] hsl = rgbToHsl(rgb);
        int hover = 0xFF000000 | hslToRgb(hsl[0], hsl[1], Math.min(1f, hsl[2] + 0.12f));
        int pressed = 0xFF000000 | hslToRgb(hsl[0], hsl[1], Math.max(0f, hsl[2] - 0.08f));
        float luma = (0.2126f * ((rgb >> 16) & 0xFF) + 0.7152f * ((rgb >> 8) & 0xFF) + 0.0722f * (rgb & 0xFF)) / 255f;
        int on = luma > 0.55f ? ON_ACCENT : 0xFFFFFFFF;
        return new int[] {0xFF000000 | rgb, hover, pressed, (0x29 << 24) | rgb, (0x73 << 24) | rgb, on};
    }

    public static int withAlpha(int argb, float mul) {
        if (mul == 1f) {
            return argb;
        }
        int a = Math.min(255, Math.round((argb >>> 24) * Math.max(0f, mul)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static int lerp(int from, int to, float t) {
        float u = t <= 0f ? 0f : Math.min(1f, t);
        int a = Math.round(((from >>> 24) & 0xFF) + ((((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * u));
        int r = Math.round(((from >> 16) & 0xFF) + ((((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * u));
        int g = Math.round(((from >> 8) & 0xFF) + ((((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * u));
        int b = Math.round((from & 0xFF) + (((to & 0xFF) - (from & 0xFF)) * u));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int over(int base, int overlay) {
        float a = ((overlay >>> 24) & 0xFF) / 255f;
        int mixed = lerp(base, overlay | 0xFF000000, a);
        return (base & 0xFF000000) | (mixed & 0xFFFFFF);
    }

    private static float[] rgbToHsl(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255f;
        float g = ((rgb >> 8) & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float l = (max + min) / 2f;
        float h = 0f;
        float s = 0f;
        float d = max - min;
        if (d > 1e-6f) {
            s = l > 0.5f ? d / (2f - max - min) : d / (max + min);
            if (max == r) {
                h = (g - b) / d + (g < b ? 6f : 0f);
            } else if (max == g) {
                h = (b - r) / d + 2f;
            } else {
                h = (r - g) / d + 4f;
            }
            h /= 6f;
        }
        return new float[] {h, s, l};
    }

    private static int hslToRgb(float h, float s, float l) {
        float r;
        float g;
        float b;
        if (s <= 1e-6f) {
            r = l;
            g = l;
            b = l;
        } else {
            float q = l < 0.5f ? l * (1f + s) : l + s - l * s;
            float p = 2f * l - q;
            r = hue(p, q, h + 1f / 3f);
            g = hue(p, q, h);
            b = hue(p, q, h - 1f / 3f);
        }
        return (Math.round(r * 255f) << 16) | (Math.round(g * 255f) << 8) | Math.round(b * 255f);
    }

    private static float hue(float p, float q, float t) {
        float x = t;
        if (x < 0f) {
            x += 1f;
        }
        if (x > 1f) {
            x -= 1f;
        }
        if (x < 1f / 6f) {
            return p + (q - p) * 6f * x;
        }
        if (x < 0.5f) {
            return q;
        }
        if (x < 2f / 3f) {
            return p + (q - p) * (2f / 3f - x) * 6f;
        }
        return p;
    }
}
