package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.*;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.c;

final class MoonlitPaint {
    private MoonlitPaint() {
    }

    static void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        switch (part) {
            case BUTTON -> button(b, v, st, x, y, w, h);
            case ICON_BUTTON -> iconButton(b, st, x, y, w, h);
            case RADIO -> radio(b, st, x, y, w, h);
            case CHECKBOX -> {
                if (v == Variant.DEFAULT) {
                    checkbox(b, st, x, y, w, h);
                } else {
                    choiceCard(b, v, st, x, y, w, h);
                }
            }
            case TOGGLE -> toggle(b, st, x, y, w, h, v != Variant.SECONDARY);
            case SECTION_BODY -> sectionBody(b, v, st, x, y, w, h);
            case DANGER_ZONE -> {
                rect(b, x, y, w, h, UiTheme.withAlpha(c(DANGER), 0.10f));
                frame(b, x, y, w, h, UiTheme.withAlpha(c(DANGER), 0.6f));
            }
            case APPLY_BAR -> {
                rect(b, x, y, w, 1f, c(DIVIDER));
                float cy = (float) Math.floor(y + h / 2f);
                rect(b, x + UiTheme.S5 - 2f, cy - 2f, 4f, 4f, c(WARM));
            }
            case SEGMENT_TRACK -> MoonlitKit.well(b, x, y, w, h, c(LINE));
            case SEGMENT -> segment(b, st, x, y, w, h);
            case TAB_STRIP -> MoonlitKit.dotted(b, x, (float) Math.floor(y + h) - 1f, w, c(DIVIDER), 2);
            case TAB_INDICATOR -> rect(b, x, (float) Math.floor(y + h) - 2f, w, 2f, c(ACCENT));
            case NOTICE -> {
                int tc = noticeColor(v);
                MoonlitKit.bevel(b, x, y, w, h, c(LO), c(DIVIDER), 0, 0, 1, false);
                rect(b, x + 1f, y + 2f, 2f, h - 4f, tc);
            }
            case INPUT -> {
                int well = c(WELL);
                MoonlitKit.bevel(b, x, y, w, h, well, 0, c(LO), UiTheme.lerp(well, c(LINE), 0.45f), 1, true);
            }
            case INPUT_EDGE -> {
                int e = st.error() ? c(DANGER) : st.focused() ? c(ACCENT)
                        : UiTheme.lerp(c(LINE), c(LINE2), st.hoverT());
                MoonlitKit.outline(b, x, y, w, h, 1, e);
            }
            case STEPPER_DEC, STEPPER_INC -> {
                int bg = st.pressed() ? c(PRESS) : st.hovered() ? c(HOVER) : c(BTN);
                rect(b, x, y, w, h, bg);
                float sx = part == Part.STEPPER_DEC ? x + w - 1f : x;
                rect(b, sx, y, 1f, h, c(LINE));
            }
            case DROPDOWN -> dropdown(b, st, x, y, w, h);
            case POPUP_ITEM -> {
                if (st.hovered()) {
                    rect(b, x, y, w, h, c(HOVER));
                }
            }
            case ROW_ACTION -> {
                if (st.hovered()) {
                    rect(b, x, y, w, h, c(HOVER));
                    frame(b, x, y, w, h, c(LINE));
                }
            }
            case CHIP -> chip(b, v, st, x, y, w, h);
            case SLIDER_TRACK -> {
                float gy = (float) Math.floor(y + (h - 6f) / 2f);
                MoonlitKit.well(b, x, gy, w, 6f, c(LINE));
            }
            case SLIDER_FILL -> {
                float gy = (float) Math.floor(y + (h - 6f) / 2f);
                float fw = v == Variant.SECONDARY ? w : Math.max(0f, st.selectT() * w);
                float x0 = (float) Math.floor(x) + (v == Variant.SECONDARY ? 0f : 2f);
                for (float bx = x0; bx < x + fw - 2f; bx += 3f) {
                    rect(b, bx, gy + 2f, 2f, 2f, c(ACCENT));
                }
            }
            case SLIDER_HANDLE -> sliderHandle(b, st, x, y, w, h);
            case VALUE_BUBBLE -> MoonlitKit.slip(b, x, y, w, h, 1, c(LINE2));
            case STEP_NODE -> stepNode(b, st, x, y, w, h);
            case LIST_ROW -> {
                float rh = (float) Math.floor(y + h) - (float) Math.floor(y);
                if (st.selected()) {
                    rect(b, x, y, w, rh - 1f, c(SEL));
                    rect(b, x + 2f, y, w - 2f, 1f, UiTheme.lerp(c(SEL), c(ACCENT), 0.3f));
                    rect(b, x, y, 2f, rh - 1f, c(ACCENT));
                    if (rh > 14f) {
                        MoonlitKit.rowRibbon(b, x - 4f, y + 4f, 3f, rh - 9f);
                    }
                } else if (st.hovered()) {
                    rect(b, x, y, w, rh - 1f, c(HOVER));
                }
                MoonlitKit.dotted(b, x, (float) Math.floor(y + h) - 1f, w, c(DIVIDER), 2);
            }
            case CATEGORY_ROW -> {
                if (st.selected()) {
                    rect(b, x, y, w, h, c(SEL));
                    rect(b, x + 2f, y, w - 2f, 1f, UiTheme.lerp(c(SEL), c(ACCENT), 0.3f));
                    rect(b, x, y, 2f, h, c(ACCENT));
                    if (h > 10f && v != Variant.SECONDARY) {
                        MoonlitKit.rowRibbon(b, x - 4f, y + 1f, 3f, h - 2f);
                    }
                } else if (st.hovered()) {
                    rect(b, x, y, w, h, c(HOVER));
                }
            }
            case SCROLL_THUMB -> rect(b, x, y, w, h, st.hovered() || st.pressed() ? c(TEXT2) : c(TEXT3));
            case SCREEN_BG -> rect(b, x, y, w, h, v == Variant.SECONDARY ? c(BG) : UiTheme.withAlpha(c(BG), 0.82f));
            case SCRIM -> rect(b, x, y, w, h, UiTheme.withAlpha(c(SHADOW), 0.6f * st.selectT()));
            case WINDOW -> {
                // 结构库铺满整屏，桌面和窗景由 MoonlitSkin.libraryBackdrop 画
            }
            case PANEL -> {
                if (v == Variant.SECONDARY) {
                    MoonlitKit.card(b, x, y, w, h);
                } else {
                    MoonlitKit.sheet(b, x, y, w, h, Math.round(x + y), null);
                }
            }
            case BADGE -> MoonlitKit.bevel(b, x, y, w, h, c(BTN), c(LINE), c(HI), shadeOf(c(BTN)), 2, false);
            case DIALOG -> MoonlitKit.paper(b, x, y, w, h, Math.round(x * 3f + y), c(PANEL));
            case DIALOG_FOOTER -> MoonlitKit.rule(b, x + 12f, y, w - 24f);
            case DIALOG_HEADER -> {
                float ly = (float) Math.floor(y + h) - 1f;
                rect(b, x + 2f, y + 2f, w - 4f, ly - y - 2f, UiTheme.lerp(c(PANEL), c(HI), 0.45f));
                MoonlitKit.rule(b, x + 3f, ly, w - 6f);
                MoonlitKit.gem(b, (float) Math.floor(x + w / 2f), ly, c(LINE2));
            }
            case DIALOG_EDGE -> {
                // 右上角是关闭钮，只钉左边两枚
                MoonlitKit.rivet(b, x + 5f, y + 5f);
                if (h > 60f) {
                    MoonlitKit.rivet(b, x + 2f, y + h - 5f);
                }
            }
            case POPUP -> MoonlitKit.slip(b, x, y, w, h, 2, c(LINE));
            case TOOLTIP -> MoonlitKit.slip(b, x, y, w, h, 1, c(LINE2));
            case TOAST -> {
                MoonlitKit.slip(b, x, y, w, h, 2, c(LINE2));
                rect(b, (float) Math.floor(x) + 2f, (float) Math.floor(y) + 3f, 2f,
                        (float) Math.floor(y + h) - (float) Math.floor(y) - 6f, c(ACCENT));
            }
            case PREVIEW_FRAME -> {
                rect(b, x, y, w, h, Ui.palette().previewBg());
                frame(b, x, y, w, h, Ui.palette().previewBorder());
            }
            default -> {
                // 页签和小标题没有底
            }
        }
    }

    static void focus(UiBatch b, Part part, float x, float y, float w, float h) {
        if (part == Part.TOGGLE) {
            return;
        }
        frame(b, x - 2f, y - 2f, w + 4f, h + 4f, UiTheme.withAlpha(c(BRIGHT), 0.85f));
    }


    static void rect(UiBatch b, float x, float y, float w, float h, int argb) {
        if (w > 0f && h > 0f && (argb >>> 24) != 0) {
            b.quad(x, y, x + w, y + h, argb);
        }
    }

    static void frame(UiBatch b, float x, float y, float w, float h, int argb) {
        rect(b, x, y, w, 1f, argb);
        rect(b, x, y + h - 1f, w, 1f, argb);
        rect(b, x, y + 1f, 1f, h - 2f, argb);
        rect(b, x + w - 1f, y + 1f, 1f, h - 2f, argb);
    }

    static void diamond(UiBatch b, float cx, float cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int k = r - Math.abs(dy);
            rect(b, cx - k, cy + dy, 2 * k + 1, 1f, argb);
        }
    }

    private static void line2(UiBatch b, float x, float y, float w, float h, int argb) {
        float t = Math.min(2f, h);
        rect(b, x, (float) Math.floor(y + (h - t) / 2f), w, t, argb);
    }

    private static void button(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float hover = st.disabled() ? 0f : st.hoverT();
        float press = st.disabled() ? 0f : st.pressT();
        int fill;
        int edge;
        int hi;
        boolean prim = false;
        switch (v) {
            case PRIMARY -> {
                fill = UiTheme.lerp(UiTheme.lerp(c(SEL), c(SEL_HOVER), hover), c(SEL_PRESS), press);
                edge = UiTheme.lerp(c(ACCENT), c(BRIGHT), hover * 0.5f);
                prim = true;
            }
            case GHOST, LINK -> {
                rect(b, x, y, w, h, UiTheme.withAlpha(c(HOVER), Math.max(hover, press)));
                if (press > 0.01f || hover > 0.01f) {
                    frame(b, x, y, w, h, UiTheme.withAlpha(c(LINE2), Math.max(hover, press)));
                }
                return;
            }
            case DANGER_GHOST -> {
                rect(b, x, y, w, h, UiTheme.withAlpha(c(DANGER), 0.16f * Math.max(hover, press)));
                return;
            }
            case DANGER -> {
                fill = UiTheme.lerp(UiTheme.lerp(c(BTN), c(HOVER), hover), c(PRESS), press);
                edge = UiTheme.lerp(c(LO), c(DANGER), 0.35f + 0.4f * Math.max(hover, press));
            }
            default -> {
                fill = UiTheme.lerp(UiTheme.lerp(c(BTN), c(HOVER), hover), c(PRESS), press);
                edge = UiTheme.lerp(c(LO), c(LINE2), Math.max(hover, press) * 0.6f);
            }
        }
        if (st.disabled()) {
            MoonlitKit.bevel(b, x, y, w, h, c(PANEL), c(DIVIDER), 0, 0, 1, false);
            return;
        }
        hi = prim ? UiTheme.lerp(c(ACCENT), c(SEL), 0.35f) : c(HI);
        if (hover > 0f) {
            hi = MoonlitKit.lit(hi, 0.15f * hover);
        }
        bevelButton(b, x, y, w, h, fill, edge, hi, !prim, press > 0.5f);
    }

    static void bevelButton(UiBatch b, float x0, float y0, float w0, float h0, int fill, int edge, int hi,
                            boolean topLine, boolean pressed) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float w = (float) Math.floor(x0 + w0) - x, h = (float) Math.floor(y0 + h0) - y;
        rect(b, x + 1f, y + h, w - 2f, 1f, UiTheme.withAlpha(c(SHADOW), 0.78f));
        MoonlitKit.bevel(b, x, y, w, h, fill, edge, hi, MoonlitKit.shade(fill, 0.35f), 1, pressed);
        if (topLine) {
            rect(b, x + 2f, y, w - 4f, 1f, c(LINE));
        }
        if (!pressed && h >= 12f) {
            rect(b, x + 2f, y + h - 3f, w - 4f, 1f, MoonlitKit.shade(fill, 0.2f));
        }
    }

    private static int shadeOf(int c) {
        return MoonlitKit.shade(c, 0.35f);
    }

    private static void iconButton(UiBatch b, PartState st, float x, float y, float w, float h) {
        float hover = st.hoverT();
        float press = st.pressT();
        if (st.selected()) {
            MoonlitKit.bevel(b, x, y, w, h, c(SEL), c(ACCENT), MoonlitKit.shade(c(SEL), 0.4f),
                    UiTheme.lerp(c(ACCENT), c(SEL), 0.5f), 1, true);
            return;
        }
        // 16 起的是顶栏那种方钮，平时就有底和边；更小的只在悬停时显出来
        if (h >= 16f) {
            int fill = UiTheme.lerp(UiTheme.lerp(c(BTN), c(HOVER), hover), c(PRESS), press);
            bevelButton(b, x, y, w, h, fill, UiTheme.lerp(c(LO), c(LINE2), Math.max(hover, press) * 0.6f),
                    MoonlitKit.lit(c(HI), 0.15f * hover), true, press > 0.5f);
        } else if (hover + press > 0.01f) {
            MoonlitKit.block(b, x, y, w, h, 1, UiTheme.withAlpha(c(HOVER), Math.min(1f, hover + press)));
        }
    }

    private static void radio(UiBatch b, PartState st, float x0, float y0, float w, float h) {
        float s = Math.min(w, h);
        float x = (float) Math.floor(x0 + (w - s) / 2f), y = (float) Math.floor(y0 + (h - s) / 2f);
        int edge = st.selected() ? (st.disabled() ? c(TEXT3) : c(ACCENT)) : st.hovered() ? c(LINE2) : c(LINE);
        rect(b, x + 1f, y + 1f, s - 2f, s - 2f, c(WELL));
        rect(b, x + 2f, y, s - 4f, 1f, edge);
        rect(b, x + 2f, y + s - 1f, s - 4f, 1f, edge);
        rect(b, x, y + 2f, 1f, s - 4f, edge);
        rect(b, x + s - 1f, y + 2f, 1f, s - 4f, edge);
        rect(b, x + 1f, y + 1f, 1f, 1f, edge);
        rect(b, x + s - 2f, y + 1f, 1f, 1f, edge);
        rect(b, x + 1f, y + s - 2f, 1f, 1f, edge);
        rect(b, x + s - 2f, y + s - 2f, 1f, 1f, edge);
        if (st.selected()) {
            float d = Math.max(2f, (float) Math.floor(s * 0.4f));
            float o = (float) Math.floor((s - d) / 2f);
            rect(b, x + o, y + o, d, d, c(BRIGHT));
        }
    }

    private static void checkbox(UiBatch b, PartState st, float x, float y, float w, float h) {
        float on = Math.max(0f, Math.min(1f, st.selectT()));
        MoonlitKit.well(b, x, y, w, h, UiTheme.lerp(UiTheme.lerp(c(LINE), c(LINE2), st.hoverT()), c(ACCENT), on));
        if (on > 0f) {
            rect(b, x + 2f, y + 2f, w - 4f, h - 4f, UiTheme.withAlpha(c(SEL), on));
            b.icon(UiIcon.CHECK, x + 1f, y + 1f, w - 2f, UiTheme.withAlpha(c(BRIGHT), on));
        }
    }

    private static void choiceCard(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        if (v == Variant.GHOST) {
            UiDraw.dashedRoundRect(b, x, y, w, h, 0f, 1f, 3f, 3f, st.hovered() ? c(LINE2) : c(LINE));
            return;
        }
        if (st.selected()) {
            MoonlitKit.bevel(b, x, y, w, h, c(SEL), c(ACCENT), MoonlitKit.shade(c(SEL), 0.4f),
                    UiTheme.lerp(c(ACCENT), c(SEL), 0.5f), 2, true);
        } else if (st.excluded()) {
            MoonlitKit.bevel(b, x, y, w, h, UiTheme.withAlpha(c(DANGER), 0.14f), UiTheme.withAlpha(c(DANGER), 0.6f),
                    0, 0, 2, false);
        } else {
            boolean hov = st.hovered() && !st.disabled();
            int fill = hov ? c(HOVER) : c(BTN);
            MoonlitKit.bevel(b, x, y, w, h, fill, c(LO), c(HI), MoonlitKit.shade(fill, 0.3f), 2, false);
            rect(b, (float) Math.floor(x) + 3f, (float) Math.floor(y), (float) Math.floor(x + w) - (float) Math.floor(x) - 6f,
                    1f, hov ? c(LINE2) : c(LINE));
        }
    }

    private static void toggle(UiBatch b, PartState st, float x0, float y0, float w0, float h0, boolean animate) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float w = (float) Math.floor(w0), h = (float) Math.floor(h0);
        float k = animate ? st.selectT() : st.selected() ? 1f : 0f;
        float on = Math.max(0f, Math.min(1f, k));
        float hover = animate && !st.disabled() ? st.hoverT() : 0f;
        int well = UiTheme.lerp(c(WELL), c(SEL), on);
        int edge = UiTheme.lerp(UiTheme.lerp(c(LINE), c(ACCENT), on), c(BRIGHT), hover * 0.6f);
        MoonlitKit.bevel(b, x, y, w, h, well, edge, c(LO), UiTheme.lerp(c(WELL), c(LINE), 0.4f), 1, true);
        if (animate && st.focused()) {
            MoonlitKit.outline(b, x - 2f, y - 2f, w + 4f, h + 4f, 1, UiTheme.withAlpha(c(BRIGHT), 0.85f));
        }
        float ks = Math.max(3f, h - 4f);
        float travel = w - 4f - ks;
        float kx = (float) Math.floor(x + 2f + travel * Math.max(0f, Math.min(1f, k)));
        if (on > 0.5f && h >= 8f) {
            float dy = (float) Math.floor(y + (h - 2f) / 2f);
            for (float dx = x + 3f; dx + 2f <= kx - 1f; dx += 3f) {
                rect(b, dx, dy, 2f, 2f, UiTheme.withAlpha(c(ACCENT), on));
            }
        }
        int kc = UiTheme.lerp(c(TEXT3), c(BRIGHT), on);
        int kEdge = UiTheme.lerp(c(LO), MoonlitKit.shade(c(ACCENT), 0.3f), on);
        int kHi = UiTheme.lerp(MoonlitKit.lit(c(TEXT3), 0.35f), 0xFFFFFFFF, on);
        int kLo = UiTheme.lerp(MoonlitKit.shade(c(TEXT3), 0.35f), c(LINE2), on);
        MoonlitKit.bevel(b, kx, y + 2f, ks, ks, kc, kEdge, kHi, kLo, ks >= 6f ? 1 : 0, false);
    }

    private static void sectionBody(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        if (v == Variant.GHOST) {
            rect(b, x, y, w, h, UiTheme.withAlpha(c(ACCENT), 0.05f));
            UiDraw.dashedRoundRect(b, x, y, w, h, 0f, 1f, 4f, 3f, UiTheme.withAlpha(c(ACCENT), 0.6f));
            return;
        }
        rect(b, x, y, w, h, UiTheme.lerp(c(PANEL), c(WELL), 0.5f));
        int tone = st.tint();
        if (tone != 0) {
            rect(b, x, y, w, h, UiTheme.withAlpha(tone, 0.08f));
            frame(b, x, y, w, h, UiTheme.withAlpha(tone, 0.6f));
        } else {
            frame(b, x, y, w, h, c(LINE));
        }
    }

    private static void segment(UiBatch b, PartState st, float x, float y, float w, float h) {
        if (st.selected()) {
            MoonlitKit.bevel(b, x, y, w, h, c(SEL), c(ACCENT), MoonlitKit.shade(c(SEL), 0.4f),
                    UiTheme.lerp(c(ACCENT), c(SEL), 0.5f), 1, true);
        } else if (st.hovered()) {
            MoonlitKit.block(b, x + 1f, y + 1f, w - 2f, h - 2f, 1, st.pressed() ? c(PRESS) : c(HOVER));
        }
    }

    private static void dropdown(UiBatch b, PartState st, float x, float y, float w, float h) {
        int fill = UiTheme.lerp(UiTheme.lerp(c(BTN), c(HOVER), st.hoverT()), c(PRESS), st.pressT());
        int edge = st.open() ? c(ACCENT) : st.error() ? c(DANGER)
                : UiTheme.lerp(c(LO), c(LINE2), st.hoverT() * 0.6f);
        bevelButton(b, x, y, w, h, fill, edge, MoonlitKit.lit(c(HI), 0.15f * st.hoverT()), true, false);
    }

    static void stepCell(UiBatch b, int tier, PartState st, float x, float y, float s) {
        int col = Ui.palette().rarity(tier) | 0xFF000000;
        if (st.selected()) {
            MoonlitKit.bevel(b, x, y, s, s, col, MoonlitKit.shade(col, 0.5f), MoonlitKit.lit(col, 0.45f),
                    MoonlitKit.shade(col, 0.3f), 0, false);
            rect(b, x + 2f, y - 2f, s - 4f, 1f, c(BRIGHT));
            return;
        }
        int fill = UiTheme.lerp(c(WELL), col, st.hovered() ? 0.45f : 0.22f);
        MoonlitKit.bevel(b, x, y, s, s, fill, c(LINE), c(LO), UiTheme.lerp(c(WELL), c(LINE), 0.4f), 0, true);
    }

    private static void chip(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        boolean hov = st.hovered() && !st.disabled();
        if (v == Variant.GHOST) {
            if (hov) {
                rect(b, x, y, w, h, c(HOVER));
            }
            UiDraw.dashedRoundRect(b, x, y, w, h, 0f, 1f, 2f, 1.5f, c(LINE2));
            return;
        }
        int fill;
        int edge;
        if (st.selected()) {
            fill = c(SEL);
            edge = c(ACCENT);
        } else if (st.excluded()) {
            fill = UiTheme.withAlpha(c(DANGER), 0.16f);
            edge = UiTheme.withAlpha(c(DANGER), 0.6f);
        } else {
            fill = hov ? c(HOVER) : c(BTN);
            edge = v == Variant.SECONDARY ? c(LINE) : c(LINE2);
        }
        if (hov && (st.selected() || st.excluded())) {
            edge = c(BRIGHT);
        }
        float bx = (float) Math.floor(x), by = (float) Math.floor(y);
        float bw = (float) Math.floor(x + w) - bx, bh = (float) Math.floor(y + h) - by;
        rect(b, bx + 1f, by + bh, bw - 2f, 1f, UiTheme.withAlpha(c(SHADOW), 0.78f));
        int cut = bh >= 12f ? 2 : 1;
        MoonlitKit.bevel(b, bx, by, bw, bh, fill, st.selected() || st.excluded() ? edge : c(LO), c(HI),
                MoonlitKit.shade(c(BTN), 0.35f), cut, false);
        if (!st.selected() && !st.excluded()) {
            rect(b, bx + cut + 1f, by, bw - 2f * cut - 2f, 1f, edge);
        }
    }

    private static void sliderHandle(UiBatch b, PartState st, float x, float y, float w, float h) {
        float hw = 7f;
        float hh = 12f;
        float hx = (float) Math.floor(x + (w - hw) / 2f);
        float hy = (float) Math.floor(y + (h - hh) / 2f);
        if (st.focused()) {
            MoonlitKit.outline(b, hx - 2f, hy - 2f, hw + 4f, hh + 4f, 1, UiTheme.withAlpha(c(BRIGHT), 0.85f));
        }
        int body = st.pressed() || st.pressT() > 0.5f ? c(ACCENT) : UiTheme.lerp(c(LINE2), c(BRIGHT), st.hoverT() * 0.4f);
        int grip = MoonlitKit.shade(body, 0.4f);
        MoonlitKit.bevel(b, hx, hy, hw, hh, body, c(LO), c(BRIGHT), grip, 1, false);
        rect(b, hx + 2f, hy + 5f, 3f, 1f, grip);
        rect(b, hx + 2f, hy + 7f, 3f, 1f, grip);
    }

    private static void stepNode(UiBatch b, PartState st, float x, float y, float w, float h) {
        float s = (float) Math.floor(Math.min(w, h));
        float sx = (float) Math.floor(x + (w - s) / 2f), sy = (float) Math.floor(y + (h - s) / 2f);
        if (!st.selected()) {
            rect(b, sx, sy, s, s, c(PANEL));
            rect(b, sx + 1f, sy + 1f, s - 2f, s - 2f, st.tint());
            return;
        }
        if (st.focused()) {
            frame(b, sx - 3f, sy - 3f, s + 6f, s + 6f, UiTheme.withAlpha(c(BRIGHT), 0.85f));
        }
        rect(b, sx - 1f, sy - 1f, s + 2f, s + 2f, c(BRIGHT));
        rect(b, sx + 1f, sy + 1f, s - 2f, s - 2f, st.tint());
    }

    static int noticeColor(Variant v) {
        return switch (v) {
            case WARNING -> c(WARM);
            case DANGER, DANGER_GHOST -> c(DANGER);
            case SUCCESS -> c(SUCCESS);
            default -> c(LINE2);
        };
    }
}
