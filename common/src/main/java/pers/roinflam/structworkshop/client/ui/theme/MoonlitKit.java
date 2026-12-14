package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.*;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.c;

// 坐标一律取整到界面像素。控件库和屏幕里只在 on() 时调这里
public final class MoonlitKit {
    public static final float SHEET_HEAD = 16f;

    private MoonlitKit() {
    }

    public static boolean on() {
        return Skins.current().decor() == Decor.PIXEL;
    }

    static int shade(int col, float k) {
        return UiTheme.lerp(col, 0xFF000000 | (col & 0xFF000000), k) | (col & 0xFF000000);
    }

    static int lit(int col, float k) {
        return UiTheme.lerp(col, 0xFFFFFFFF, k) | (col & 0xFF000000);
    }

    static float fl(float v) {
        return (float) Math.floor(v);
    }

    static void rect(UiBatch b, float x, float y, float w, float h, int argb) {
        if (w > 0f && h > 0f && (argb >>> 24) != 0) {
            b.quad(x, y, x + w, y + h, argb);
        }
    }

    // fill 为 0 时不填底，hi / lo 为 0 时不画里圈
    public static void bevel(UiBatch b, float x0, float y0, float w0, float h0, int fill, int edge, int hi, int lo,
                             int cut, boolean inset) {
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x, h = fl(y0 + h0) - y;
        if (w < 2f || h < 2f) {
            rect(b, x, y, w, h, fill != 0 ? fill : edge);
            return;
        }
        cut = Math.max(0, Math.min(cut, (int) Math.min((w - 2f) / 2f, (h - 2f) / 2f)));
        if (fill != 0) {
            rect(b, x + 1f, y + 1f, w - 2f, h - 2f, fill);
        }
        for (int i = 0; i < cut; i++) {
            rect(b, x + cut - i, y + i, 1f, 1f, edge);
            rect(b, x + w - 1f - cut + i, y + i, 1f, 1f, edge);
            rect(b, x + cut - i, y + h - 1f - i, 1f, 1f, edge);
            rect(b, x + w - 1f - cut + i, y + h - 1f - i, 1f, 1f, edge);
        }
        rect(b, x + cut + 1f, y, w - 2f * cut - 2f, 1f, edge);
        rect(b, x + cut + 1f, y + h - 1f, w - 2f * cut - 2f, 1f, edge);
        rect(b, x, y + cut + 1f, 1f, h - 2f * cut - 2f, edge);
        rect(b, x + w - 1f, y + cut + 1f, 1f, h - 2f * cut - 2f, edge);
        int a = inset ? lo : hi;
        int d = inset ? hi : lo;
        if (h >= 4f && w >= 4f) {
            int k = Math.max(1, cut);
            rect(b, x + k, y + 1f, w - 2f * k, 1f, a);
            rect(b, x + 1f, y + k, 1f, h - 2f * k, a);
            rect(b, x + k, y + h - 2f, w - 2f * k, 1f, d);
            rect(b, x + w - 2f, y + k, 1f, h - 2f * k, d);
        }
    }

    public static void outline(UiBatch b, float x0, float y0, float w0, float h0, int cut, int edge) {
        if (cut > 0) {
            bevel(b, x0, y0, w0, h0, 0, edge, 0, 0, cut, false);
            return;
        }
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x, h = fl(y0 + h0) - y;
        rect(b, x, y, w, 1f, edge);
        rect(b, x, y + h - 1f, w, 1f, edge);
        rect(b, x, y + 1f, 1f, h - 2f, edge);
        rect(b, x + w - 1f, y + 1f, 1f, h - 2f, edge);
    }

    public static void block(UiBatch b, float x0, float y0, float w0, float h0, int cut, int fill) {
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x, h = fl(y0 + h0) - y;
        if (w <= 0f || h <= 0f) {
            return;
        }
        cut = Math.max(0, Math.min(cut, (int) Math.min(w / 2f, h / 2f) - 1));
        for (int i = 0; i < cut; i++) {
            rect(b, x + cut - i, y + i, w - 2f * (cut - i), 1f, fill);
            rect(b, x + cut - i, y + h - 1f - i, w - 2f * (cut - i), 1f, fill);
        }
        rect(b, x, y + cut, w, h - 2f * cut, fill);
    }

    public static void dotted(UiBatch b, float x0, float y, float w, int col, int step) {
        float x = fl(x0), yy = fl(y);
        for (int i = 0; i < (int) w; i += step) {
            rect(b, x + i, yy, 1f, 1f, col);
        }
    }

    public static void dottedV(UiBatch b, float x, float y0, float h, int col, int step) {
        float xx = fl(x), y = fl(y0);
        for (int i = 0; i < (int) h; i += step) {
            rect(b, xx, y + i, 1f, 1f, col);
        }
    }

    public static void rivet(UiBatch b, float x0, float y0) {
        float x = fl(x0), y = fl(y0);
        rect(b, x + 1f, y + 1f, 3f, 3f, UiTheme.withAlpha(c(SHADOW), 0.6f));
        rect(b, x, y, 3f, 3f, c(LINE2));
        rect(b, x, y, 1f, 1f, c(BRIGHT));
        rect(b, x + 2f, y + 2f, 1f, 1f, shade(c(LINE2), 0.45f));
    }

    public static void gem(UiBatch b, float cx0, float cy0, int col) {
        float cx = fl(cx0), cy = fl(cy0);
        int o = shade(col, 0.45f), h = lit(col, 0.6f);
        rect(b, cx, cy - 2f, 1f, 1f, o);
        rect(b, cx - 1f, cy - 1f, 1f, 1f, o);
        rect(b, cx, cy - 1f, 1f, 1f, h);
        rect(b, cx + 1f, cy - 1f, 1f, 1f, col);
        rect(b, cx - 2f, cy, 1f, 1f, o);
        rect(b, cx - 1f, cy, 1f, 1f, h);
        rect(b, cx, cy, 2f, 1f, col);
        rect(b, cx + 2f, cy, 1f, 1f, o);
        rect(b, cx - 1f, cy + 1f, 1f, 1f, o);
        rect(b, cx, cy + 1f, 2f, 1f, col);
        rect(b, cx, cy + 2f, 1f, 1f, o);
    }

    public static final float GEM_ADVANCE = 9f;

    public static void tag(UiBatch b, float x, float y, float w, float h, int col) {
        int panel = c(PANEL);
        col |= 0xFF000000;
        bevel(b, x, y, w, h, UiTheme.lerp(col, panel, 0.78f), shade(col, 0.35f), UiTheme.lerp(col, panel, 0.55f),
                UiTheme.lerp(col, panel, 0.9f), 2, false);
    }

    public static int tagText(int col) {
        return lit(col | 0xFF000000, 0.1f);
    }

    public static void card(UiBatch b, float x, float y, float w, float h) {
        int fill = c(BTN);
        bevel(b, x, y, w, h, fill, c(LO), c(HI), shade(fill, 0.3f), 2, false);
        rect(b, fl(x) + 3f, fl(y), fl(x + w) - fl(x) - 6f, 1f, c(LINE));
    }

    public static void well(UiBatch b, float x, float y, float w, float h, int edge) {
        int well = c(WELL);
        bevel(b, x, y, w, h, well, edge, c(LO), UiTheme.lerp(well, c(LINE), 0.4f), 1, true);
    }

    public static void blocks(UiBatch b, float x0, float y0, float w0, float frac, int col) {
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x;
        well(b, x, y, w, 6f, c(LINE));
        float end = x + 2f + Math.round((w - 4f) * Math.max(0f, Math.min(1f, frac)));
        for (float bx = x + 2f; bx < end - 1f; bx += 3f) {
            rect(b, bx, y + 2f, 2f, 2f, col);
        }
    }

    public static void sheet(UiBatch b, float x0, float y0, float w0, float h0, int seed, Component head) {
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x, h = fl(y0 + h0) - y;
        if (!paper(b, x, y, w, h, seed, c(PANEL))) {
            return;
        }
        int fill = c(PANEL);
        int edge = c(LINE);
        if (head != null && h > 40f) {
            rect(b, x + 2f, y + 2f, w - 4f, 13f, UiTheme.lerp(fill, c(HI), 0.45f));
            dotted(b, x + 3f, y + 15f, w - 6f, edge, 2);
            b.textEllipsized(head, x + 16f, y + 4f, w - 32f, TextRole.BODY, c(TEXT2));
        }
        if (w > 30f) {
            rivet(b, x + 5f, y + 5f);
            rivet(b, x + w - 8f, y + 5f);
            // 左下贴着底栏的字，只在比底栏更低的地方钉
            if (h > 60f) {
                rivet(b, x + 2f, y + h - 5f);
            }
        }
    }

    public static boolean paper(UiBatch b, float x, float y, float w, float h, int seed, int fill) {
        if (w < 12f || h < 12f) {
            rect(b, x, y, w, h, fill);
            return false;
        }
        int edge = c(LINE);
        rect(b, x + 3f, y + 3f, w, h, UiTheme.withAlpha(c(SHADOW), 0.6f));
        bevel(b, x, y, w, h, fill, c(LO), c(HI), shade(fill, 0.3f), 3, false);
        for (int i = 1; i < 3; i++) {
            rect(b, x + 3f - i + 1f, y + i, 1f, 1f, edge);
            rect(b, x + w - 4f + i - 1f, y + i, 1f, 1f, edge);
        }
        rect(b, x + 4f, y, w - 8f, 1f, edge);
        MoonlitGrain.paint(b, x + 2f, y + 2f, w - 4f, h - 4f, seed, fill);
        if (w > 40f && h > 40f) {
            int n = 9;
            int desk = c(BG);
            for (int i = 0; i < n; i++) {
                rect(b, x + w - n + i, y + h - 1f - i, n - i, 1f, desk);
            }
            for (int i = 0; i < n; i++) {
                rect(b, x + w - n + i, y + h - n + i, 1f, n - i, UiTheme.lerp(fill, c(HI), 0.8f - i * 0.05f));
                rect(b, x + w - n + i, y + h - 1f - i, 1f, 1f, edge);
            }
            rect(b, x + w - n, y + h - n - 1f, n, 1f, c(LO));
        }
        return true;
    }

    // 底色比纸深一档，压在纸上才分得出来
    public static void slip(UiBatch b, float x0, float y0, float w0, float h0, int cut, int edge) {
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x, h = fl(y0 + h0) - y;
        int fill = c(MODAL);
        block(b, x + 2f, y + 2f, w, h, cut, UiTheme.withAlpha(c(SHADOW), 0.6f));
        bevel(b, x, y, w, h, fill, c(LO), c(HI), shade(fill, 0.3f), cut, false);
        if (w > 2f * cut + 4f) {
            rect(b, x + cut + 1f, y, w - 2f * cut - 2f, 1f, edge);
        }
    }

    public static void rule(UiBatch b, float x, float y, float w) {
        dotted(b, x, y, w, c(LINE), 2);
    }

    public static void ribbon(UiBatch b, float x0, float y0, float w0, float h0, int fill, int edge, boolean notch) {
        float x = fl(x0), y = fl(y0), w = fl(x0 + w0) - x, h = fl(y0 + h0) - y;
        if (w <= 0f || h <= 0f) {
            return;
        }
        int mid = (int) w / 2;
        int body = notch ? (int) h - 4 : (int) h;
        rect(b, x, y, w, body, fill);
        if (notch) {
            for (int j = body; j < h; j++) {
                int d = j - body + 1;
                rect(b, x, y + j, mid - d, 1f, fill);
                rect(b, x + mid + d, y + j, w - mid - d, 1f, fill);
                rect(b, x + mid - d, y + j, 1f, 1f, edge);
                rect(b, x + mid + d - 1f, y + j, 1f, 1f, edge);
            }
        }
        rect(b, x, y, 1f, body, edge);
        rect(b, x + w - 1f, y, 1f, body, edge);
        if (w > 3f) {
            rect(b, x + 1f, y, 1f, body - 1f, lit(fill, 0.18f));
            rect(b, x + w - 2f, y, 1f, body - 1f, shade(fill, 0.3f));
        }
    }

    public static void rowRibbon(UiBatch b, float x, float y, float w, float h) {
        // 只有 3 格宽，套 ribbon 的深色边就只剩 1 格亮色，直接画实心条
        int a = c(ACCENT);
        rect(b, fl(x), fl(y), fl(w), fl(h), a);
        rect(b, fl(x), fl(y), fl(w), 1f, lit(a, 0.35f));
        rect(b, fl(x), fl(y) + fl(h) - 1f, fl(w), 1f, shade(a, 0.3f));
    }

    public static void bookmark(UiBatch b, float x, float y, float w, float h, boolean on, float hover) {
        int fill = on ? c(SEL) : UiTheme.lerp(c(BTN), c(HOVER), hover);
        int edge = on ? c(ACCENT) : c(LINE);
        rect(b, fl(x) + 2f, fl(y), fl(w), fl(h), UiTheme.withAlpha(c(SHADOW), 0.55f));
        ribbon(b, x, y, w, h, fill, edge, true);
        rect(b, fl(x) + 3f, fl(y), fl(w) - 6f, 1f, c(LO));
    }

    public static void folderTab(UiBatch b, float x0, float base, float w0, boolean on, float hover) {
        float x = fl(x0), w = fl(x0 + w0) - x, by = fl(base);
        if (on) {
            float top = by - 16f;
            rect(b, x + 1f, top + 1f, w - 2f, 17f, c(PANEL));
            for (int i = 0; i < 2; i++) {
                rect(b, x + 2f - i, top + i, 1f, 1f, c(ACCENT));
                rect(b, x + w - 3f + i, top + i, 1f, 1f, c(ACCENT));
            }
            rect(b, x + 3f, top, w - 6f, 1f, c(ACCENT));
            rect(b, x + 3f, top + 1f, w - 6f, 1f, c(BRIGHT));
            rect(b, x, top + 2f, 1f, 15f, c(LINE));
            rect(b, x + w - 1f, top + 2f, 1f, 15f, c(LINE));
            return;
        }
        int fill = UiTheme.lerp(c(BTN), c(HOVER), hover);
        bevel(b, x, by - 13f, w, 14f, fill, c(LO), c(HI), shade(c(BTN), 0.3f), 2, false);
        rect(b, x + 3f, by - 13f, w - 6f, 1f, c(LINE));
        rect(b, x, by, w, 1f, c(LINE));
    }

    public static void tabBase(UiBatch b, float x, float base, float w) {
        rect(b, fl(x), fl(base), fl(w), 1f, c(LINE));
    }

    public static int tabText(boolean on, boolean hover) {
        return on ? c(BRIGHT) : hover ? c(TEXT) : c(TEXT2);
    }

    public static int bookmarkText(boolean on, boolean hover) {
        return on ? c(BRIGHT) : hover ? c(TEXT) : c(TEXT2);
    }

    public static void sectionRule(UiBatch b, float x, float y, float x1) {
        if (x1 > x) {
            dotted(b, x, y, x1 - x, c(LINE), 2);
        }
    }

    public static int accent() {
        return c(ACCENT);
    }

    public static int warm() {
        return c(WARM);
    }

    public static int text2() {
        return c(TEXT2);
    }

    static float width(Component t) {
        return UiText.width(t, TextRole.BODY);
    }
}
