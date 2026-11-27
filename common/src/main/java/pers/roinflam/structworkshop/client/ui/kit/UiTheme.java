package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.core.SwClientConfig;

/**
 * 设计规范（设计 10.4）：调色、间距、圆角、控件高、阴影、动效时长、z 分层。
 * 配色是「工坊暖色」：暖灰炭底、铜色强调、琥珀警告、图纸蓝信息；结构、间距、尺寸、状态规则照 10.4。
 * 强调色相关的六个值会随配置 ui.accent 变，用 {@link #accent()} 等方法取；同名大写常量是默认强调色的固定值。
 */
public final class UiTheme {
    private UiTheme() {
    }

    // ---- 调色（ARGB）----
    // 「工坊暖色」：暖灰炭 / 石板底，铜色强调，琥珀警告，图纸蓝信息。描边和分隔线用暖白（FFE2BE）的低透明度，
    // 冷白描边压在暖底上会发青。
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

    /** 稀有度档位色：很常见 ... 传说。 */
    public static final int[] RARITY = {0xFFA8A095, 0xFF8FBF5A, 0xFF6FA8DC, 0xFFB591E0, 0xFFF2B544, 0xFFF0705E};

    public static final int SEL_P1 = 0xFF6FC3E8;
    public static final int SEL_P2 = 0xFFF2C14E;
    public static final int SEL_EDGE = ACCENT;
    public static final int AXIS_X = 0xFFE5574B;
    public static final int AXIS_Y = 0xFF8FBF5A;
    public static final int AXIS_Z = 0xFF6FA8DC;

    // ---- 工坊暖色的补充色 ----
    /** 琥珀：警告、未应用改动的提示条、品牌线中段。 */
    public static final int AMBER = 0xFFF2B544;
    /** 数值高亮（正文里要点出来的数字）。 */
    public static final int HIGHLIGHT = 0xFFF5C98C;
    /** 铜暗：主按钮渐变下沿、品牌线两端。 */
    public static final int ACCENT_DEEP = 0xFFC2702F;
    /** 铜色柔和底上的字（选中的分段、菜单当前项、选中 chip）。 */
    public static final int ACCENT_TEXT = 0xFFF4B583;
    /** 选中卡片、选中 chip 的铜描边（55%）。 */
    public static final int ACCENT_BORDER = 0x8CE08A4C;
    /** 出错柔和底上的字。 */
    public static final int DANGER_TEXT = 0xFFF3A49B;
    /** 出错描边外的淡光圈。 */
    public static final int DANGER_RING = 0x2EE5574B;
    /** 图纸：底、网格线、墨色（信息蓝）。 */
    public static final int BLUEPRINT = 0xFF18222E;
    public static final int BLUEPRINT_LINE = 0xFF3B5A78;
    public static final int BLUEPRINT_INK = 0xFF6FA8DC;
    /** 图纸上的细网格 / 粗网格 / 外框。 */
    public static final int BLUEPRINT_GRID_MINOR = 0x1C6FA8DC;
    public static final int BLUEPRINT_GRID_MAJOR = 0x386FA8DC;
    public static final int BLUEPRINT_BORDER = 0x296FA8DC;
    /** 木色：缩略图占位的底。木纹贴图本身按白色顶点色画，不用它着色。 */
    public static final int WOOD = 0xFF7A5636;
    /** 开关滑块、滑条滑块的奶白。 */
    public static final int KNOB = 0xFFFFF3E6;
    /** 关着的开关滑块。 */
    public static final int KNOB_OFF = 0xFFCDBFAE;
    /** 压在 3D 预览上的文字垫的半透明胶囊底。 */
    public static final int PILL_ON_PREVIEW = 0x9E101418;

    // ---- 间距 / 圆角 / 控件高 / 图标格（界面像素）----
    public static final int S1 = 2, S2 = 4, S3 = 6, S4 = 8, S5 = 12, S6 = 16, S7 = 20, S8 = 24;
    public static final int R_XS = 2, R_SM = 3, R_MD = 4, R_LG = 6, R_XL = 8;
    public static final int H_SM = 14, H_MD = 18, H_LG = 22;
    public static final int ICON = 10, ICON_SMALL = 8;

    // ---- 动效时长（毫秒）----
    public static final int FAST = 90, BASE = 160, SLOW = 240, PAGE = 280;

    // ---- z 分层 ----
    public static final int Z_BASE = 0, Z_STICKY = 50, Z_POPOVER = 300, Z_MODAL_SCRIM = 490, Z_MODAL = 500,
            Z_TOOLTIP = 700, Z_TOAST = 900;

    /** 阴影参数：模糊半径、下移量（界面像素）、起始透明度（0..1）。 */
    public record Shadow(float blur, float dy, float alpha) {
    }

    public static final Shadow SHADOW_WINDOW = new Shadow(16f, 4f, 0.45f);
    public static final Shadow SHADOW_POPOVER = new Shadow(10f, 3f, 0.45f);
    public static final Shadow SHADOW_KNOB = new Shadow(3f, 1f, 0.35f);

    // ---- 随配置变化的强调色 ----
    private static volatile int curAccent = ACCENT;
    private static volatile int curHover = ACCENT_HOVER;
    private static volatile int curPressed = ACCENT_PRESSED;
    private static volatile int curSoft = ACCENT_SOFT;
    private static volatile int curRing = ACCENT_RING;
    private static volatile int curOn = ON_ACCENT;

    public static int accent() {
        return curAccent;
    }

    public static int accentHover() {
        return curHover;
    }

    public static int accentPressed() {
        return curPressed;
    }

    public static int accentSoft() {
        return curSoft;
    }

    public static int accentRing() {
        return curRing;
    }

    public static int onAccent() {
        return curOn;
    }

    /** 默认强调色（铜）的 RGB。 */
    public static final int DEFAULT_ACCENT_RGB = 0xE08A4C;
    /**
     * 早先的默认强调色（青绿）。配置文件里留着这个值的，多半是旧版本自动写进去的默认值而不是玩家自己挑的，
     * 当成「没改过」处理，用现在的铜色。
     */
    private static final int LEGACY_DEFAULT_RGB = 0x2DD4BF;

    /**
     * 读 ui.accent 重算六个强调色：HOVER / PRESSED 在 HSL 里亮度 +12% / −8%，SOFT 16%、RING 45% 透明度，
     * ON_ACCENT 按亮度在深棕和白之间二选一。配置没加载或写得不对时回到默认色。
     */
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

    /**
     * 从一个强调色（RGB）推出六个值：{强调、悬停、按下、柔和底、焦点环、强调色上的字}。
     * 默认色（以及旧版默认值）直接返回设计稿里调好的那组，其它颜色按 HSL 推。纯算术，GameTest 里能测。
     */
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

    /** 把颜色的透明度乘上 mul（大于 1 时加深，最多到不透明）。 */
    public static int withAlpha(int argb, float mul) {
        if (mul == 1f) {
            return argb;
        }
        int a = Math.min(255, Math.round((argb >>> 24) * Math.max(0f, mul)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** 两个 ARGB 颜色按 t（0..1）逐通道插值。 */
    public static int lerp(int from, int to, float t) {
        float u = t <= 0f ? 0f : Math.min(1f, t);
        int a = Math.round(((from >>> 24) & 0xFF) + ((((to >>> 24) & 0xFF) - ((from >>> 24) & 0xFF)) * u));
        int r = Math.round(((from >> 16) & 0xFF) + ((((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * u));
        int g = Math.round(((from >> 8) & 0xFF) + ((((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * u));
        int b = Math.round((from & 0xFF) + (((to & 0xFF) - (from & 0xFF)) * u));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 底色上叠一层半透明颜色（普通的 alpha 混合），结果不透明度取底色的。悬停 / 按下叠层用。 */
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
