package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

final class WorkshopPaint {
    private static final int NO_WORLD_BG = 0xFF0E0B08;
    // UiTheme 那两档（7% / 12%）在炭底上几乎看不出来，所以悬停叠 11%、按下叠 18% 黑
    private static final int HOVER = 0x1CFFE2BE;
    private static final int PRESS = 0x2E000000;
    private static final int DANGER_BORDER = 0x8CE5574B;

    private WorkshopPaint() {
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
            case TOGGLE -> {
                if (v == Variant.SECONDARY) {
                    rowToggle(b, st, x, y, w, h);
                } else {
                    toggle(b, st, x, y, w, h);
                }
            }
            case SECTION_BODY -> sectionBody(b, v, st, x, y, w, h);
            case DANGER_ZONE -> {
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.DANGER_SOFT);
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.withAlpha(UiTheme.DANGER, 0.08f));
                UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_MD, 1f, UiTheme.withAlpha(UiTheme.DANGER, 0.55f));
            }
            case APPLY_BAR -> {
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.SURFACE_2);
                b.quad(x, y, x + 2f * b.px(), y + h, UiTheme.AMBER);
                UiDecor.dot(b, x + UiTheme.S5, y + h / 2f, 2.5f, UiTheme.AMBER);
            }
            case SEGMENT_TRACK -> {
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD + 1f, UiTheme.SURFACE_WELL);
                UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_MD + 1f, 1f, UiTheme.BORDER_SUBTLE);
            }
            case SEGMENT -> segment(b, st, x, y, w, h);
            case TAB_STRIP -> {
                float bottom = b.snap(y + h);
                b.quad(x, bottom - b.px(), x + w, bottom, UiTheme.DIVIDER);
            }
            case TAB_INDICATOR -> {
                // 线粗随界面倍数：倍数 2 是 2 物理像素，往上每档多 1
                float bottom = b.snap(y + h);
                float thick = Math.max(2, b.scale() - 1) * b.px();
                UiDraw.roundRect(b, x, bottom - thick, w, thick, thick / 2f, UiTheme.accent());
            }
            case NOTICE -> notice(b, v, x, y, w, h);
            case INPUT -> UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.SURFACE_WELL);
            case INPUT_EDGE -> inputEdge(b, st, x, y, w, h);
            case STEPPER_DEC, STEPPER_INC -> stepper(b, part == Part.STEPPER_DEC, st, x, y, w, h);
            case DROPDOWN -> dropdown(b, st, x, y, w, h);
            case POPUP_ITEM -> {
                if (st.hovered()) {
                    UiDraw.roundRect(b, x, y, w, h, UiTheme.R_SM, UiTheme.SURFACE_3);
                }
            }
            case ROW_ACTION -> {
                if (st.hovered()) {
                    UiDraw.roundRect(b, x, y, w, h, UiTheme.R_SM, UiTheme.withAlpha(HOVER, 1.4f));
                }
            }
            case CHIP -> chip(b, v, st, x, y, w, h);
            case SLIDER_TRACK -> {
                UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.SURFACE_WELL);
                UiDraw.roundRectStroke(b, x, y, w, h, h / 2f, 1f, UiTheme.BORDER_SUBTLE);
            }
            case SLIDER_FILL -> sliderFill(b, v, st, x, y, w, h);
            case SLIDER_HANDLE -> sliderHandle(b, v, st, x, y, w, h);
            case VALUE_BUBBLE -> {
                UiDraw.shadow(b, x, y, w, h, h / 2f, 4f, 1f, 0x59000000);
                UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.SURFACE_3);
                UiDraw.roundRectStroke(b, x, y, w, h, h / 2f, 1f, UiTheme.BORDER_STRONG);
            }
            case STEP_NODE -> stepNode(b, st, x, y, w, h);
            case LIST_ROW -> {
                if (st.selected()) {
                    UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD + 1f, UiTheme.accentSoft());
                    UiDecor.selectionBar(b, x, y, h, Math.min(6f, h * 0.18f));
                } else if (st.hovered()) {
                    UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD + 1f, UiTheme.SURFACE_3);
                }
            }
            case CATEGORY_ROW -> {
                if (st.selected()) {
                    UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.accentSoft());
                    UiDecor.selectionBar(b, x, y, h, UiTheme.S2);
                } else if (st.hovered()) {
                    UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.SURFACE_3);
                }
            }
            case SCROLL_THUMB -> {
                int color = st.hovered() || st.pressed() ? UiTheme.TEXT_SECONDARY : UiTheme.TEXT_TERTIARY;
                UiDraw.roundRect(b, x, y, w, h, w / 2f, UiTheme.withAlpha(color, 0.85f));
            }
            case SCREEN_BG -> b.quad(x, y, x + w, y + h, v == Variant.SECONDARY ? NO_WORLD_BG : UiTheme.SCRIM);
            case SCRIM -> b.quad(x, y, x + w, y + h, UiTheme.withAlpha(UiTheme.MODAL_SCRIM, st.selectT()));
            case WINDOW -> UiDecor.windowFrame(b, x, y, w, h, UiTheme.R_XL);
            case PANEL -> UiDecor.panel(b, x, y, w, h, UiTheme.R_LG);
            case BADGE -> UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.SURFACE_3);
            case DIALOG -> {
                UiDraw.shadow(b, x, y, w, h, UiTheme.R_XL, UiTheme.SHADOW_WINDOW);
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_XL, UiTheme.SURFACE_1);
            }
            case DIALOG_FOOTER -> {
                // 圆角只要下面两个：整条画圆角，再用直角块把上沿补齐
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_XL, UiTheme.SURFACE_2);
                b.quad(x, y, x + w, y + UiTheme.R_XL, UiTheme.SURFACE_2);
                b.quad(x, y, x + w, y + b.px(), UiTheme.DIVIDER);
            }
            case DIALOG_HEADER -> b.quad(x, y + h - b.px(), x + w, y + h, UiTheme.DIVIDER);
            case DIALOG_EDGE -> {
                UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_XL, 1f, UiTheme.BORDER_SUBTLE);
                UiDecor.brandLine(b, x, y, w);
            }
            case POPUP -> {
                UiDraw.shadow(b, x, y, w, h, UiTheme.R_LG, UiTheme.SHADOW_POPOVER);
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_LG, UiTheme.SURFACE_2);
                UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_LG, 1f, UiTheme.BORDER_STRONG);
            }
            case TOOLTIP -> {
                UiDraw.shadow(b, x, y, w, h, UiTheme.R_MD, 8f, 2f, 0x73000000);
                UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.TOOLTIP_BG);
                UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_MD, 1f, UiTheme.BORDER_STRONG);
                UiDecor.brandLineShort(b, x, y, w, UiTheme.S2);
            }
            case TOAST -> {
                UiDraw.shadow(b, x, y, w, h, h / 2f, 8f, 2f, 0x66000000);
                UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.SURFACE_2);
                UiDraw.roundRectStroke(b, x, y, w, h, h / 2f, 1f, UiTheme.BORDER_STRONG);
            }
            default -> {
                // 工坊没有底的部件：页签、小标题
            }
        }
    }

    // 开关的焦点环夹在轨道和滑块之间，在 toggle 里画
    static void focus(UiBatch b, Part part, float x, float y, float w, float h) {
        float r;
        switch (part) {
            case TOGGLE:
                return;
            case CHECKBOX:
            case TAB:
                r = UiTheme.R_XS;
                break;
            case SECTION_HEADER:
                r = UiTheme.R_SM;
                break;
            case SEGMENT_TRACK:
            case LIST_ROW:
                r = UiTheme.R_MD + 1f;
                break;
            default:
                r = UiTheme.R_MD;
                break;
        }
        ring(b, x, y, w, h, r);
    }

    private static void ring(UiBatch b, float x, float y, float w, float h, float r) {
        float o = 2f * b.px();
        UiDraw.roundRectStroke(b, x - o, y - o, w + 2 * o, h + 2 * o, r + o, 2f, UiTheme.accentRing());
    }

    private static void button(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float hover = st.hoverT();
        float press = st.pressT();
        float r = UiTheme.R_MD;
        switch (v) {
            case PRIMARY: {
                int acc = UiTheme.accent();
                int top = UiTheme.lerp(acc, 0xFFFFFFFF, 0.10f);
                int bottom = UiTheme.lerp(acc, 0xFF000000, 0.04f);
                int hTop = UiTheme.lerp(UiTheme.accentHover(), 0xFFFFFFFF, 0.06f);
                int hBottom = UiTheme.lerp(UiTheme.accentHover(), acc, 0.35f);
                int pTop = UiTheme.lerp(UiTheme.accentPressed(), acc, 0.4f);
                int pBottom = UiTheme.accentPressed();
                top = UiTheme.lerp(UiTheme.lerp(top, hTop, hover), pTop, press);
                bottom = UiTheme.lerp(UiTheme.lerp(bottom, hBottom, hover), pBottom, press);
                UiDraw.roundRectGradientV(b, x, y, w, h, r, top, bottom);
                UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.lerp(UiTheme.accentPressed(), 0xFF000000, 0.08f));
                if (press < 0.5f) {
                    b.quad(x + r * 0.6f, b.snap(y) + b.px(), x + w - r * 0.6f, b.snap(y) + 2f * b.px(), 0x59FFE4C4);
                }
                break;
            }
            case GHOST: {
                UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(HOVER, Math.max(hover, press)));
                if (press > 0.01f) {
                    UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(PRESS, press));
                    UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.withAlpha(UiTheme.BORDER_STRONG, press));
                }
                break;
            }
            case DANGER: {
                int bg = UiTheme.lerp(UiTheme.DANGER_SOLID, UiTheme.DANGER_SOLID_HOVER, hover);
                bg = UiTheme.over(bg, UiTheme.withAlpha(PRESS, press));
                UiDraw.roundRect(b, x, y, w, h, r, bg);
                UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, 0xFF9E2C22);
                break;
            }
            case DANGER_GHOST: {
                UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(UiTheme.DANGER_SOFT, hover + press * 0.5f));
                break;
            }
            default: {
                // SECONDARY；DEFAULT、LINK 在工坊里也按它画
                int bg = UiTheme.over(UiTheme.SURFACE_3, UiTheme.withAlpha(HOVER, hover * 1.6f));
                bg = UiTheme.over(bg, UiTheme.withAlpha(PRESS, press));
                UiDraw.roundRect(b, x, y, w, h, r, bg);
                UiDraw.roundRectStroke(b, x, y, w, h, r, 1f,
                        UiTheme.lerp(UiTheme.BORDER_SUBTLE, UiTheme.BORDER_STRONG, Math.max(hover, press)));
                break;
            }
        }
    }

    private static void iconButton(UiBatch b, PartState st, float x, float y, float w, float h) {
        float r = UiTheme.R_MD;
        if (st.selected()) {
            UiDraw.roundRect(b, x, y, w, h, r, UiTheme.accentSoft());
        }
        float bgA = st.hoverT() + st.pressT() * 0.6f;
        if (bgA > 0.01f) {
            UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(HOVER, Math.min(1.6f, bgA)));
        }
    }

    private static void checkbox(UiBatch b, PartState st, float x, float y, float w, float h) {
        float c = Math.max(0f, Math.min(1f, st.selectT()));
        UiDraw.roundRect(b, x, y, w, h, UiTheme.R_XS, UiTheme.SURFACE_WELL);
        UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_XS, 1f,
                UiTheme.lerp(UiTheme.BORDER_STRONG, UiTheme.withAlpha(UiTheme.TEXT_SECONDARY, 0.6f), st.hoverT()));
        if (c > 0f) {
            UiDraw.roundRect(b, x, y, w, h, UiTheme.R_XS, UiTheme.withAlpha(UiTheme.accent(), c));
            b.icon(UiIcon.CHECK, x + 1f, y + 1f, w - 2f, UiTheme.withAlpha(UiTheme.onAccent(), c));
        }
    }

    private static void radio(UiBatch b, PartState st, float x, float y, float w, float h) {
        float r = Math.min(w, h) / 2f;
        float cx = x + w / 2f;
        float cy = y + h / 2f;
        if (st.selected()) {
            UiDraw.disc(b, cx, cy, r, st.disabled() ? WorkshopSkin.DISABLED_TEXT : UiTheme.accent());
            UiDraw.disc(b, cx, cy, 2f, UiTheme.onAccent());
        } else {
            UiDraw.disc(b, cx, cy, r, UiTheme.SURFACE_WELL);
            UiDraw.ring(b, cx, cy, r, 1f, st.hovered() && !st.disabled() ? UiTheme.withAlpha(UiTheme.TEXT_SECONDARY, 0.6f)
                    : UiTheme.BORDER_STRONG);
        }
    }

    private static void choiceCard(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float rad = UiTheme.R_MD;
        if (v == Variant.GHOST) {
            UiDraw.dashedRoundRect(b, x, y, w, h, rad, 1f, 3f, 3f, st.hovered() ? UiTheme.BORDER_STRONG
                    : UiTheme.BORDER_SUBTLE);
            return;
        }
        if (st.selected()) {
            UiDraw.roundRect(b, x, y, w, h, rad, UiTheme.accentSoft());
            UiDraw.roundRectStroke(b, x, y, w, h, rad, 1f, accentBorder());
        } else if (st.excluded()) {
            UiDraw.roundRect(b, x, y, w, h, rad, UiTheme.DANGER_SOFT);
            UiDraw.roundRectStroke(b, x, y, w, h, rad, 1f, DANGER_BORDER);
        } else {
            UiDraw.roundRect(b, x, y, w, h, rad, st.hovered() && !st.disabled() ? UiTheme.SURFACE_3
                    : UiTheme.SURFACE_2);
            UiDraw.roundRectStroke(b, x, y, w, h, rad, 1f, UiTheme.BORDER_SUBTLE);
        }
    }

    private static void rowToggle(UiBatch b, PartState st, float x, float y, float w, float h) {
        boolean on = st.selected();
        UiDraw.roundRect(b, x, y, w, h, h / 2f, on ? UiTheme.accent() : UiTheme.SURFACE_3);
        if (!on) {
            UiDraw.roundRectStroke(b, x, y, w, h, h / 2f, 1f, UiTheme.BORDER_STRONG);
        }
        float kr = h / 2f - 1f;
        float kx = on ? x + w - kr - 1f : x + kr + 1f;
        UiDraw.disc(b, kx, y + h / 2f, kr, on ? UiTheme.KNOB : UiTheme.KNOB_OFF);
    }

    private static void sectionBody(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float r = UiTheme.R_MD;
        if (v == Variant.GHOST) {
            UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(UiTheme.accent(), 0.05f));
            UiDraw.dashedRoundRect(b, x, y, w, h, r, 1f, 4f, 3f, UiTheme.withAlpha(UiTheme.accent(), 0.55f));
            return;
        }
        UiDraw.roundRect(b, x, y, w, h, r, UiTheme.SURFACE_1);
        int tone = st.tint();
        if (tone != 0) {
            UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(tone, 0.08f));
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.withAlpha(tone, 0.55f));
        } else {
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.BORDER_SUBTLE);
        }
    }

    private static void toggle(UiBatch b, PartState st, float x, float y, float w, float h) {
        float k = st.selectT();
        float on = Math.max(0f, Math.min(1f, k));
        float hover = st.hoverT();
        float r = h / 2f;
        if (on < 1f) {
            UiDraw.roundRect(b, x, y, w, h, r, UiTheme.SURFACE_3);
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.withAlpha(UiTheme.BORDER_STRONG, 1f - on));
        }
        if (on > 0f) {
            int top = UiTheme.withAlpha(UiTheme.lerp(UiTheme.accent(), 0xFFFFFFFF, 0.08f), on);
            int bottom = UiTheme.withAlpha(UiTheme.lerp(UiTheme.accent(), 0xFF000000, 0.06f), on);
            UiDraw.roundRectGradientV(b, x, y, w, h, r, top, bottom);
        }
        if (hover > 0.01f) {
            UiDraw.roundRect(b, x, y, w, h, r, UiTheme.withAlpha(HOVER, hover * 1.4f));
        }
        if (st.focused()) {
            ring(b, x, y, w, h, r);
        }
        // 滑块四周各空 1：空 1.5 时倍数 1、3 下滑块边落在半个物理像素上
        float d = h - 2f;
        float kw = d + d / 4f * st.pressT();
        float inset = (h - d) / 2f;
        float travel = w - 2f * inset - kw;
        float kx = x + inset + travel * k;
        float ky = y + inset;
        UiDraw.shadow(b, kx, ky, kw, d, d / 2f, UiTheme.SHADOW_KNOB);
        UiDraw.roundRect(b, kx, ky, kw, d, d / 2f, UiTheme.lerp(UiTheme.KNOB_OFF, UiTheme.KNOB, on));
    }

    private static void segment(UiBatch b, PartState st, float x, float y, float w, float h) {
        if (st.selected()) {
            UiDraw.roundRect(b, x, y, w, h, UiTheme.R_SM, UiTheme.SURFACE_3);
            UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_SM, 1f, accentBorder());
        } else if (st.hovered()) {
            UiDraw.roundRect(b, x, y, w, h, UiTheme.R_SM,
                    UiTheme.withAlpha(HOVER, st.pressed() ? 2f : 1.2f));
        }
    }

    private static void inputEdge(UiBatch b, PartState st, float x, float y, float w, float h) {
        float r = UiTheme.R_MD;
        float o = 2f * b.px();
        if (st.error()) {
            UiDraw.roundRectStroke(b, x - o, y - o, w + 2 * o, h + 2 * o, r + o, 2f, UiTheme.DANGER_RING);
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.DANGER);
        } else if (st.focused()) {
            ring(b, x, y, w, h, r);
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.accent());
        } else {
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f,
                    UiTheme.lerp(UiTheme.BORDER_SUBTLE, UiTheme.BORDER_STRONG, st.hoverT()));
        }
    }

    private static void stepper(UiBatch b, boolean dec, PartState st, float x, float y, float w, float h) {
        float r = UiTheme.R_MD;
        int bg = UiTheme.SURFACE_3;
        if (st.hovered()) {
            bg = UiTheme.over(bg, UiTheme.withAlpha(HOVER, 1.6f));
        }
        if (st.pressed()) {
            bg = UiTheme.over(bg, PRESS);
        }
        UiDraw.roundRect(b, x, y, w, h, r, bg);
        float sq = dec ? x + w - r : x;
        b.quad(b.snap(sq), y, b.snap(sq + r), y + h, bg);
    }

    private static void dropdown(UiBatch b, PartState st, float x, float y, float w, float h) {
        float r = UiTheme.R_MD;
        int bg = UiTheme.over(UiTheme.SURFACE_3, UiTheme.withAlpha(HOVER, st.hoverT() * 1.6f));
        bg = UiTheme.over(bg, UiTheme.withAlpha(PRESS, st.pressT()));
        UiDraw.roundRect(b, x, y, w, h, r, bg);
        if (st.open()) {
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.accent());
        } else if (st.error()) {
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.DANGER);
        } else {
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f,
                    UiTheme.lerp(UiTheme.BORDER_SUBTLE, UiTheme.BORDER_STRONG, st.hoverT()));
        }
    }

    private static void chip(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float r = h / 2f;
        boolean hov = st.hovered();
        if (v == Variant.GHOST) {
            if (hov) {
                UiDraw.roundRect(b, x, y, w, h, r, HOVER);
            }
            UiDraw.dashedRoundRect(b, x, y, w, h, r, 1f, 2f, 1.5f, UiTheme.BORDER_STRONG);
            return;
        }
        if (v == Variant.SECONDARY) {
            UiDraw.roundRect(b, x, y, w, h, r, hov ? UiTheme.SURFACE_3 : UiTheme.SURFACE_2);
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.BORDER_SUBTLE);
            return;
        }
        boolean normal = !st.selected() && !st.excluded() && !st.disabled();
        int bg;
        int border;
        if (st.selected()) {
            bg = UiTheme.accentSoft();
            border = accentBorder();
        } else if (st.excluded()) {
            bg = UiTheme.DANGER_SOFT;
            border = DANGER_BORDER;
        } else {
            bg = UiTheme.SURFACE_2;
            border = UiTheme.BORDER_SUBTLE;
        }
        if (hov && !st.disabled()) {
            bg = !st.selected() && !st.excluded() ? UiTheme.over(UiTheme.SURFACE_2, UiTheme.withAlpha(HOVER, 1.6f))
                    : UiTheme.withAlpha(st.selected() ? UiTheme.accent() : UiTheme.DANGER, 0.24f);
        }
        UiDraw.roundRect(b, x, y, w, h, r, bg);
        UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, hov && normal ? UiTheme.BORDER_STRONG : border);
    }

    // 不用 UiTheme.ACCENT_BORDER：它是默认强调色的固定值，换了 ui.accent 不跟
    private static int accentBorder() {
        return UiTheme.withAlpha(UiTheme.accent(), 0x8C / 255f);
    }

    private static void notice(UiBatch b, Variant v, float x, float y, float w, float h) {
        int tc = noticeColor(v);
        UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD + 1f, UiTheme.withAlpha(tc | 0xFF000000, 0.08f));
        UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_MD + 1f, 1f, UiTheme.withAlpha(tc | 0xFF000000, 0.22f));
    }

    // 单值滑条的色带按整条轨道取（铜暗 → 铜（60%）→ 琥珀），拖到哪都是同一条色带的一截；
    // 区间滑条的色带按两个把手之间那段铺满。
    private static void sliderFill(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        if (v == Variant.SECONDARY) {
            if (w > 0.5f) {
                fillGradient(b, x, y, w, h, w);
            }
            return;
        }
        float kx = x + st.selectT() * w;
        if (kx - x > 0.5f) {
            fillGradient(b, x, y, kx - x, h, w);
        }
    }

    private static void fillGradient(UiBatch b, float x, float y, float w, float h, float fullW) {
        float r = h / 2f;
        UiDraw.roundRect(b, x, y, Math.max(h, w), h, r, UiTheme.ACCENT_DEEP);
        float[] stops = {0f, 0.6f, 1f};
        int[] cols = {UiTheme.ACCENT_DEEP, UiTheme.accent(), UiTheme.AMBER};
        float x0 = x + r;
        float x1 = x + Math.max(h, w) - r;
        if (x1 <= x0) {
            return;
        }
        for (int i = 0; i < stops.length - 1; i++) {
            float a = x + stops[i] * fullW;
            float c = x + stops[i + 1] * fullW;
            float sa = Math.max(a, x0);
            float sc = Math.min(c, x1);
            if (sc <= sa) {
                continue;
            }
            int ca = UiTheme.lerp(cols[i], cols[i + 1], (sa - a) / (c - a));
            int cc = UiTheme.lerp(cols[i], cols[i + 1], (sc - a) / (c - a));
            b.tri(sa, y, ca, sa, y + h, ca, sc, y + h, cc);
            b.tri(sa, y, ca, sc, y + h, cc, sc, y, cc);
        }
        float t = Math.min(1f, (x1 - x) / Math.max(1f, fullW));
        int end = t < 0.6f ? UiTheme.lerp(cols[0], cols[1], t / 0.6f) : UiTheme.lerp(cols[1], cols[2], (t - 0.6f) / 0.4f);
        UiDraw.disc(b, x1, y + r, r, end);
    }

    private static void sliderHandle(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float d = w;
        float kx = x + d / 2f;
        float cy = y + h / 2f;
        if (v == Variant.SECONDARY) {
            if (st.pressed()) {
                UiDraw.disc(b, kx, cy, 9f, UiTheme.accentSoft());
            }
        } else if (st.pressT() > 0.01f) {
            UiDraw.disc(b, kx, cy, 9f, UiTheme.withAlpha(UiTheme.accentSoft(), st.pressT() * 1.6f));
        }
        if (st.focused()) {
            UiDraw.ring(b, kx, cy, d / 2f + 3f * b.px(), 2f, UiTheme.accentRing());
        }
        UiDraw.shadow(b, x, y, d, d, d / 2f, UiTheme.SHADOW_KNOB);
        UiDraw.disc(b, kx, cy, d / 2f, UiTheme.accent());
        UiDraw.disc(b, kx, cy, d / 2f - 2f * b.px(), UiTheme.KNOB);
    }

    private static void stepNode(UiBatch b, PartState st, float x, float y, float w, float h) {
        float r = w / 2f;
        float cx = x + r;
        float cy = y + h / 2f;
        if (!st.selected()) {
            UiDraw.disc(b, cx, cy, r, UiTheme.SURFACE_1);
            UiDraw.disc(b, cx, cy, r - 1f, st.tint());
            return;
        }
        UiDraw.disc(b, cx, cy, r + 4f, UiTheme.withAlpha(st.tint(), 0.16f));
        if (st.focused()) {
            UiDraw.ring(b, cx, cy, r + 2f, 2f, UiTheme.accentRing());
        }
        UiDraw.shadow(b, x, y, w, h, r, UiTheme.SHADOW_KNOB);
        UiDraw.disc(b, cx, cy, r, st.tint());
        UiDraw.disc(b, cx, cy, r - 1.6f, UiTheme.KNOB);
    }

    static int noticeColor(Variant v) {
        return switch (v) {
            case WARNING -> UiTheme.WARNING;
            case DANGER, DANGER_GHOST -> UiTheme.DANGER;
            case SUCCESS -> UiTheme.SUCCESS;
            default -> UiTheme.INFO;
        };
    }
}
