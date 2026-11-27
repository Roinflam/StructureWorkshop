package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.BookPage.Kind;
import pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks;
import pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks.Mask;

import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.HINT;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.INK;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.ORANGE;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.PALE;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.RED;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.RULE;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.SEPIA;
import static pers.roinflam.structworkshop.client.ui.theme.BookSkin.WELL;

/**
 * 图册各部件的画法。圈、框线、下划线、分隔线都是 1 界面像素的实心块（不用带抗锯齿的描边），坐标在入口按物理像素吸附：
 * 左上 snap、右下 snap 后相减，动画给的小数坐标也落在整物理像素上。悬停、按下只看 {@link PartState#look()}，
 * 不做渐变。
 */
final class BookPaint {
    static final ResourceLocation WIDGETS = new ResourceLocation("minecraft", "textures/gui/widgets.png");
    static final SpriteRef WIDGETS_N = new SpriteRef(WIDGETS, 256, 256, 0, 66, 200, 20);
    static final SpriteRef WIDGETS_H = new SpriteRef(WIDGETS, 256, 256, 0, 86, 200, 20);
    static final SpriteRef WIDGETS_D = new SpriteRef(WIDGETS, 256, 256, 0, 46, 200, 20);
    /** 书下按钮比贴图窄时右边只取贴图最右 3 列（原版按钮也这样拼，右边那道高光和暗边才在）。 */
    static final int BUTTON_RIGHT = 3;
    /** 原版物品提示框：底和渐变内边（内边比原版浓一点，纸色背景上才看得清）。 */
    static final int TOOLTIP_BG = 0xF0100010, TOOLTIP_EDGE_TOP = 0x805000FF, TOOLTIP_EDGE_BOTTOM = 0x8028007F;
    /** 索引签：没翻到 / 悬停 / 按下的底，没翻到时的字色由界面取 SECONDARY，边线。 */
    static final int TAB_BG = 0xFFE0D2AE, TAB_HOVER = 0xFFF9EED0, TAB_PRESS = 0xFFD1BFA1, TAB_EDGE = 0xFF1C0F00;

    private BookPaint() {
    }

    static void paint(UiBatch b, Part part, Variant v, PartState st, float x0, float y0, float w0, float h0) {
        float x = b.snap(x0);
        float y = b.snap(y0);
        float w = b.snap(x0 + w0) - x;
        float h = b.snap(y0 + h0) - y;
        if (w <= 0f || h <= 0f) {
            return;
        }
        switch (part) {
            case SCREEN_BG -> {
                if (v == Variant.SECONDARY) {
                    b.quad(x, y, x + w, y + h, 0xFF101010);
                } else {
                    gradient(b, x, y, w, h, BookSkin.SCRIM_TOP, BookSkin.SCRIM_BOTTOM);
                }
            }
            case SCRIM -> gradient(b, x, y, w, h, alpha(BookSkin.SCRIM_TOP, st.selectT()),
                    alpha(BookSkin.SCRIM_BOTTOM, st.selectT()));
            case WINDOW -> window(b, x, y, w, h);
            case DIALOG -> BookPage.draw(b, Kind.SINGLE, x, y, w, h);
            case DIALOG_HEADER -> doubleRule(b, x, y + h - BookDialog.RULE_H, w);
            case BUTTON -> button(b, v, st, x, y, w, h);
            case ICON_BUTTON -> {
                if (h >= BookLayout.BUTTON_H) {
                    button(b, Variant.DEFAULT, st, x, y, w, h);
                } else if (st.pressed() || st.selected()) {
                    b.quad(x, y, x + w, y + h, WELL);
                }
            }
            case DROPDOWN, ROW_ACTION, STEPPER_DEC, STEPPER_INC -> {
                if (st.pressed() && !st.disabled()) {
                    b.quad(x, y, x + w, y + h, WELL);
                }
            }
            case INPUT -> {
                // 纸上的输入只是一条横线，底不画
            }
            case INPUT_EDGE -> {
                int c = st.error() ? RED : st.disabled() ? PALE : st.focused() ? INK : SEPIA;
                hline(b, x, x + w, y + h - 1f, c);
            }
            case POPUP, TOAST, VALUE_BUBBLE -> slip(b, x, y, w, h);
            case POPUP_ITEM -> {
                if (st.hovered() && !st.disabled()) {
                    b.quad(x, y, x + w, y + h, WELL);
                }
            }
            case TOOLTIP -> tooltip(b, x, y, w, h);
            case TAB -> tab(b, st, x, y, w, h);
            case TAB_STRIP -> hline(b, x, x + w, y + h - 1f, RULE);
            case TAB_INDICATOR -> hline(b, x, x + w, y + h - 1f, RED);
            case LIST_ROW, CATEGORY_ROW, SEGMENT -> ring(b, st, x, y, w, h);
            case CHECKBOX -> {
                if (v == Variant.DEFAULT) {
                    box(b, st, x, y, w, h);
                } else {
                    ring(b, st, x, y, w, h);
                }
            }
            case TOGGLE -> box(b, st, x, y, w, h);
            case RADIO -> {
                // 主题对话框那一行整行画圈，前面的圆点不画
            }
            case SLIDER_TRACK -> ruler(b, st.disabled() ? PALE : SEPIA, x, y, w, h);
            case SLIDER_FILL -> {
                float to = v == Variant.SECONDARY ? x + w : x + w * Math.max(0f, Math.min(1f, st.selectT()));
                if (!st.disabled()) {
                    hline(b, x, b.snap(to), rulerBase(y, h), INK);
                }
            }
            case SLIDER_HANDLE -> pointer(b, st, x, y, w, h);
            case STEP_NODE -> seal(b, st, x, y, w, h);
            case CHIP -> chip(b, v, st, x, y, w, h);
            case SCROLL_TRACK -> vline(b, x + (float) Math.floor(w / 2f), y, y + h, st.pressed() ? INK : RULE);
            case SCROLL_THUMB -> b.quad(x, y, x + w, y + h, st.hovered() || st.pressed() ? INK : SEPIA);
            case APPLY_BAR -> {
                hline(b, x, x + w, y, SEPIA);
                mask(b, BookMasks.FLAG_WARN, BookMasks.FLAG_WARN_COLORS, x, y + (float) Math.floor((h - 9) / 2f) + 1);
            }
            case DANGER_ZONE -> frame(b, x, y, w, h, RED);
            case PREVIEW_FRAME -> {
                grid(b, x, y, w, h);
                frame(b, x, y, w, h, SEPIA);
            }
            case SLOT, BADGE -> frame(b, x, y, w, h, SEPIA);
            case NOTICE -> frame(b, x, y, w, h, switch (v) {
                case DANGER, DANGER_GHOST -> RED;
                case WARNING -> ORANGE;
                default -> SEPIA;
            });
            default -> {
                // PANEL、SECTION_HEADER、SECTION_BODY、SEGMENT_TRACK、STEP_TRACK、DIALOG_FOOTER、DIALOG_EDGE：纸上不分面板，不画
            }
        }
    }

    /** 键盘焦点：纸上套一圈 1 像素黑墨线；书下按钮换悬停贴图（在 {@link #button} 里），输入框是横线变黑。 */
    static void focus(UiBatch b, Part part, float x0, float y0, float w0, float h0) {
        if (part == Part.INPUT || part == Part.INPUT_EDGE) {
            return;
        }
        if ((part == Part.BUTTON || part == Part.ICON_BUTTON) && h0 >= BookLayout.BUTTON_H) {
            return;
        }
        float x = b.snap(x0) - 1f;
        float y = b.snap(y0) - 1f;
        frame(b, x, y, b.snap(x0 + w0) + 1f - x, b.snap(y0 + h0) + 1f - y, INK);
    }

    // ================================================================ 书和纸

    /** 主界面那本书：比单页最宽还宽就是摊开的两页（左页镜像），否则单页。 */
    private static void window(UiBatch b, float x, float y, float w, float h) {
        if (w > BookLayout.MAX_PAGE_W) {
            float pw = (float) Math.floor(w / 2f);
            BookPage.draw(b, Kind.SPREAD_LEFT, x, y, pw, h);
            BookPage.draw(b, Kind.SPREAD_RIGHT, x + pw, y, w - pw, h);
        } else {
            BookPage.draw(b, Kind.SINGLE, x, y, w, h);
        }
    }

    /** 纸条：纸面平铺 + 1 像素褪色墨内框 + 右下 1 像素硬影。 */
    private static void slip(UiBatch b, float x, float y, float w, float h) {
        b.quad(x + 1f, y + h, x + w + 1f, y + h + 1f, SEPIA);
        b.quad(x + w, y + 1f, x + w + 1f, y + h, SEPIA);
        BookPage.drawPaper(b, x, y, w, h);
        frame(b, x, y, w, h, SEPIA);
    }

    static void doubleRule(UiBatch b, float x, float y, float w) {
        hline(b, x, x + w, y, INK);
        hline(b, x, x + w, y + 2f, SEPIA);
    }

    /** 图版的 8 像素淡方格：从框的左上起，每 8 一条。 */
    private static void grid(UiBatch b, float x, float y, float w, float h) {
        for (float gx = x + 8f; gx < x + w - 1f; gx += 8f) {
            vline(b, gx, y + 1f, y + h - 1f, WELL);
        }
        for (float gy = y + 8f; gy < y + h - 1f; gy += 8f) {
            hline(b, x + 1f, x + w - 1f, gy, WELL);
        }
    }

    private static void tooltip(UiBatch b, float x, float y, float w, float h) {
        // 原版画法：底比框各缩进 1 画一个十字形（四角空着），内边是上紫下深紫的竖向渐变
        b.quad(x + 1f, y, x + w - 1f, y + h, TOOLTIP_BG);
        b.quad(x, y + 1f, x + w, y + h - 1f, TOOLTIP_BG);
        hline(b, x + 1f, x + w - 1f, y + 1f, TOOLTIP_EDGE_TOP);
        hline(b, x + 1f, x + w - 1f, y + h - 2f, TOOLTIP_EDGE_BOTTOM);
        gradient(b, x + 1f, y + 2f, 1f, h - 4f, TOOLTIP_EDGE_TOP, TOOLTIP_EDGE_BOTTOM);
        gradient(b, x + w - 2f, y + 2f, 1f, h - 4f, TOOLTIP_EDGE_TOP, TOOLTIP_EDGE_BOTTOM);
    }

    // ================================================================ 按钮和可点文字

    /**
     * 比书下按钮矮的和 LINK 是可点文字：没有底，按下垫一块纸面暗部（下划线和字由按钮画）。
     * 其余是书下面的原版按钮：普通 / 悬停（含键盘焦点）/ 禁用三张贴图，按下仍是普通那张（字变黄由按钮取色）。
     */
    private static void button(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        if (BookSkin.INSTANCE.linkButton(v, h)) {
            if (st.pressed() && !st.disabled()) {
                b.quad(x, y, x + w, y + h, WELL);
            }
            return;
        }
        SpriteRef s = st.disabled() ? WIDGETS_D : st.hovered() || st.focused() ? WIDGETS_H : WIDGETS_N;
        vanillaButton(b, s, x, y, w, h);
    }

    /** 左边取 w − 3、右边取贴图最右 3；比 200 宽的中间段平铺；高不是 20 时上下各取一半。 */
    static void vanillaButton(UiBatch b, SpriteRef s, float x, float y, float w, float h) {
        float th = Math.min(h, s.h());
        float top = (float) Math.ceil(th / 2f);
        float bottom = th - top;
        float rightW = Math.min(BUTTON_RIGHT, w);
        float leftW = w - rightW;
        float[][] rows = {{y, s.v(), top}, {y + h - bottom, s.v() + s.h() - bottom, bottom}};
        for (float[] r : rows) {
            if (r[2] <= 0f) {
                continue;
            }
            int v0 = (int) r[1];
            int rh = (int) r[2];
            float lx = x;
            float left = leftW;
            while (left > 0f) {
                int seg = (int) Math.min(left, s.w() - BUTTON_RIGHT);
                if (lx > x) {
                    // 中间续上的那段从贴图第 3 列起，不重复左边的亮边
                    seg = (int) Math.min(left, s.w() - 2 * BUTTON_RIGHT);
                    b.sprite(new SpriteRef(s.tex(), s.texW(), s.texH(), s.u() + BUTTON_RIGHT, v0, seg, rh),
                            lx, r[0], seg, r[2], 0xFFFFFFFF);
                } else {
                    b.sprite(new SpriteRef(s.tex(), s.texW(), s.texH(), s.u(), v0, seg, rh), lx, r[0], seg, r[2],
                            0xFFFFFFFF);
                }
                lx += seg;
                left -= seg;
            }
            b.sprite(new SpriteRef(s.tex(), s.texW(), s.texH(), s.u() + s.w() - (int) rightW, v0, (int) rightW, rh),
                    x + leftW, r[0], rightW, r[2], 0xFFFFFFFF);
        }
        if (h > th) {
            // 比 20 高的按钮（几乎没有）中间垫普通贴图的中间那行
            b.sprite(new SpriteRef(s.tex(), s.texW(), s.texH(), s.u(), s.v() + s.h() / 2, s.w(), 1), x, y + top,
                    w, h - th, 0xFFFFFFFF);
        }
    }

    // ================================================================ 纸上的选择

    /** 圈：八边形 1 像素线（四条边各缩进 2，四角各一个斜点）。没选不画；悬停提示灰、按下褪色墨、选中红；禁用里选中的铅笔灰。 */
    static void ring(UiBatch b, PartState st, float x, float y, float w, float h) {
        int c;
        if (st.selected() || st.multi()) {
            c = st.disabled() ? PALE : RED;
        } else if (st.disabled()) {
            return;
        } else if (st.pressed()) {
            c = SEPIA;
        } else if (st.hovered()) {
            c = HINT;
        } else {
            return;
        }
        octagon(b, x, y, w, h, c);
    }

    static void octagon(UiBatch b, float x, float y, float w, float h, int c) {
        if (w < 5f || h < 5f) {
            frame(b, x, y, w, h, c);
            return;
        }
        hline(b, x + 2f, x + w - 2f, y, c);
        hline(b, x + 2f, x + w - 2f, y + h - 1f, c);
        vline(b, x, y + 2f, y + h - 2f, c);
        vline(b, x + w - 1f, y + 2f, y + h - 2f, c);
        dot(b, x + 1f, y + 1f, c);
        dot(b, x + w - 2f, y + 1f, c);
        dot(b, x + 1f, y + h - 2f, c);
        dot(b, x + w - 2f, y + h - 2f, c);
    }

    /**
     * 方框 11×10（9×9 的框在左下，勾尖甩出右上角），在控件给的矩形里居中：框褪色墨，悬停框黑，按下框黑 + 底垫暗部，
     * 选中打黑勾，排除打红叉，禁用整个铅笔灰。开关也画成这个方框。
     */
    private static void box(UiBatch b, PartState st, float x, float y, float w, float h) {
        float bx = x + (float) Math.floor((w - 11f) / 2f);
        float by = y + (float) Math.floor((h - 10f) / 2f);
        boolean dis = st.disabled();
        int edge = dis ? PALE : st.pressed() || st.hovered() ? INK : SEPIA;
        if (st.pressed() && !dis) {
            b.quad(bx + 1f, by + 2f, bx + 8f, by + 9f, WELL);
        }
        frame(b, bx, by + 1f, 9f, 9f, edge);
        if (st.excluded()) {
            mask(b, BookMasks.CROSS, new int[]{dis ? PALE : RED}, bx, by);
        } else if (st.selectT() >= 0.5f) {
            mask(b, BookMasks.TICK, new int[]{dis ? PALE : INK}, bx, by);
        }
    }

    /** 刻度尺：底线在矩形竖直中线往下 2 处，每 10% 一短格（2 高）、每 50% 一长格（5 高）。 */
    private static void ruler(UiBatch b, int c, float x, float y, float w, float h) {
        float base = rulerBase(y, h);
        hline(b, x, x + w, base, c);
        for (int i = 0; i <= 10; i++) {
            float tx = x + Math.round(i * (w - 1f) / 10f);
            float len = i % 5 == 0 ? 5f : 2f;
            vline(b, tx, base - len + 1f, base, c);
        }
    }

    private static float rulerBase(float y, float h) {
        return y + (float) Math.floor(h / 2f) + 2f;
    }

    /** 指针 5×3 的小三角，尖朝上顶在尺子底线下面：平时红、拖着黑、禁用铅笔灰。 */
    private static void pointer(UiBatch b, PartState st, float x, float y, float w, float h) {
        int c = st.disabled() ? PALE : st.pressed() ? INK : RED;
        float cx = x + (float) Math.floor(w / 2f);
        float top = y + (float) Math.floor(h / 2f) + 1f;
        for (int row = 0; row < 3; row++) {
            b.quad(cx - row, top + row, cx + row + 1f, top + row + 1f, c);
        }
    }

    /** 稀有度一档：火漆印 9×9 居中，颜色是数据色 tint；当前档外面画红圈，停用（禁用）只剩压痕。 */
    private static void seal(UiBatch b, PartState st, float x, float y, float w, float h) {
        int tint = st.tint();
        int[] colors = st.disabled() || tint == 0 ? BookMasks.SEAL_OFF_COLORS
                : BookMasks.sealColors(tint, tint == BookSkin.RARITY.get(5));
        float sx = x + (float) Math.floor((w - 9f) / 2f);
        float sy = y + (float) Math.floor((h - 9f) / 2f);
        mask(b, BookMasks.SEAL, colors, sx, sy);
        if (st.selected()) {
            octagon(b, sx - 3f, sy - 3f, 15f, 15f, RED);
        } else if (st.hovered()) {
            octagon(b, sx - 3f, sy - 3f, 15f, 15f, HINT);
        }
    }

    /** 签条：1 像素框；标签褪色墨，选中 / 排除红框，悬停框黑；「添加」（GHOST）没有框。 */
    private static void chip(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        if (v == Variant.GHOST) {
            if (st.pressed()) {
                b.quad(x, y, x + w, y + h, WELL);
            }
            return;
        }
        int c = st.disabled() ? PALE : st.selected() || st.excluded() ? RED : st.hovered() ? INK : SEPIA;
        frame(b, x, y, w, h, c);
    }

    /**
     * 索引签 13×25（翻到的 27 宽、向左伸 14）：底色按状态，1 像素深棕边，右边两个角各切 1 像素。
     * 横着排的页签（比索引签矮）只画选中那张下面一条红线，和 TAB_INDICATOR 一样。
     * 不能按宽高比判：翻到的那张 27×25 本来就比高宽。
     */
    private static void tab(UiBatch b, PartState st, float x, float y, float w, float h) {
        if (h < BookLayout.TAB_H) {
            if (st.selected()) {
                hline(b, x, x + w, y + h - 1f, RED);
            }
            return;
        }
        int bg = st.selected() ? BookSkin.PAPER : st.pressed() ? TAB_PRESS : st.hovered() ? TAB_HOVER : TAB_BG;
        b.quad(x, y + 1f, x + w - 1f, y + h - 1f, bg);
        hline(b, x, x + w - 1f, y, TAB_EDGE);
        hline(b, x, x + w - 1f, y + h - 1f, TAB_EDGE);
        vline(b, x + w - 1f, y + 1f, y + h - 1f, TAB_EDGE);
        if (!st.selected()) {
            vline(b, x, y + 1f, y + h - 1f, TAB_EDGE);
        }
    }

    // ================================================================ 小工具

    static void mask(UiBatch b, Mask m, int[] colors, float x, float y) {
        for (Mask.Run r : m.runs()) {
            int c = colors[Math.min(r.index(), colors.length - 1)];
            b.quad(x + r.x(), y + r.y(), x + r.x() + r.len(), y + r.y() + 1f, c);
        }
    }

    static void frame(UiBatch b, float x, float y, float w, float h, int c) {
        hline(b, x, x + w, y, c);
        hline(b, x, x + w, y + h - 1f, c);
        vline(b, x, y + 1f, y + h - 1f, c);
        vline(b, x + w - 1f, y + 1f, y + h - 1f, c);
    }

    static void hline(UiBatch b, float x0, float x1, float y, int c) {
        if (x1 > x0) {
            b.quad(x0, y, x1, y + 1f, c);
        }
    }

    static void vline(UiBatch b, float x, float y0, float y1, int c) {
        if (y1 > y0) {
            b.quad(x, y0, x + 1f, y1, c);
        }
    }

    private static void dot(UiBatch b, float x, float y, int c) {
        b.quad(x, y, x + 1f, y + 1f, c);
    }

    private static void gradient(UiBatch b, float x, float y, float w, float h, int top, int bottom) {
        b.tri(x, y, top, x, y + h, bottom, x + w, y + h, bottom);
        b.tri(x, y, top, x + w, y + h, bottom, x + w, y, top);
    }

    private static int alpha(int argb, float t) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, t)));
        return (a << 24) | (argb & 0xFFFFFF);
    }
}
