package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.Util;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.*;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.c;

// 这些地方没有来源页签，天色停在最后一次开结构库时的那一页（没开过是暮色），切到一半关掉的接着走完
public final class MoonlitChrome {
    private MoonlitChrome() {
    }

    public static void settle() {
        MoonlitSky.settle(Util.getMillis(), LayoutMath.reduceMotion());
    }

    public static void card(UiBatch b, float x0, float y0, float w0, float h0) {
        float x = MoonlitKit.fl(x0), y = MoonlitKit.fl(y0);
        float w = MoonlitKit.fl(x0 + w0) - x, h = MoonlitKit.fl(y0 + h0) - y;
        int fill = c(PANEL);
        MoonlitKit.block(b, x + 2f, y + 2f, w, h, 2, UiTheme.withAlpha(c(SHADOW), 0.6f));
        MoonlitKit.bevel(b, x, y, w, h, fill, c(LO), c(HI), MoonlitKit.shade(fill, 0.3f), 2, false);
        MoonlitGrain.paint(b, x + 2f, y + 2f, w - 4f, h - 4f, 7, fill);
        MoonlitKit.rect(b, x + 3f, y, w - 6f, 1f, c(LINE));
    }

    public static void keyCap(UiBatch b, float x0, float y0, float w0, float h0) {
        float x = MoonlitKit.fl(x0), y = MoonlitKit.fl(y0);
        float w = MoonlitKit.fl(x0 + w0) - x, h = MoonlitKit.fl(y0 + h0) - y;
        int fill = c(BTN);
        MoonlitKit.bevel(b, x, y, w, h, fill, c(LO), c(HI), MoonlitKit.shade(fill, 0.35f), 1, false);
    }

    public static void rule(UiBatch b, float x, float y, float w) {
        MoonlitKit.rule(b, x, y, w);
    }

    public static void gem(UiBatch b, float cx, float cy) {
        MoonlitKit.gem(b, cx, cy, c(LINE2));
    }

    public static void toast(UiBatch b, float x, float y, float w, float h) {
        MoonlitKit.slip(b, x, y, w, h, 2, c(LINE2));
        MoonlitKit.rect(b, MoonlitKit.fl(x) + 2f, MoonlitKit.fl(y) + 3f, 2f,
                MoonlitKit.fl(y + h) - MoonlitKit.fl(y) - 6f, c(ACCENT));
    }
}
