package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.Arrays;
import java.util.List;

/**
 * 进度主题的弹窗版式：一个进度窗口外框，标题写在 (8, 6)，凹槽从顶下 18 起（里面铺方块背景、放一块说明框），
 * 底下一排按钮在 h − 26（每个至少 72 宽，字长了按字宽撑开，隔 4，靠右；前 leftCount 个按字宽靠左另成一组）。没有按钮的弹窗在标题栏右端给一个 14 的关闭钮。
 * 按钮一排放不下时竖着排满宽、主操作在最上面。正文高跟内容走，放不下才在正文里滚动。
 *
 * <p>{@link DialogStrategy.Box#header()} 给的是凹槽（DIALOG_HEADER 在这套里画凹槽，不画标题栏的底）。
 */
public final class AdvancementDialog implements DialogStrategy {
    public static final AdvancementDialog INSTANCE = new AdvancementDialog();

    public static final float TITLE_TOP = 18f, SIDE = 8f, WELL_PAD = 7f, BUTTON_MIN_W = 72f, BUTTON_H = 20f,
            BUTTON_GAP = 4f, FOOTER = 30f, BOTTOM = 8f, CLOSE = 14f;
    /** 正文滚动区比内容宽多 4 给滚动条（和工坊的弹窗同一个约定，SwModal 照这个减）。 */
    private static final float SCROLL_RESERVE = 4f;

    private AdvancementDialog() {
    }

    /** 确认框、输入框的正文离凹槽边：说明框缩进 7，字在框里再空 6。 */
    static final float CENTERED_PAD = WELL_PAD + 6f;

    @Override
    public Box compute(Input in) {
        return compute(in, WELL_PAD);
    }

    @Override
    public Box compute(Input in, boolean context, boolean centered) {
        return compute(in, centered ? CENTERED_PAD : WELL_PAD);
    }

    private Box compute(Input in, float pad) {
        int n = in.buttonWs().length;
        float total = 0f;
        for (float bw : in.buttonWs()) {
            total += Math.max(BUTTON_MIN_W, bw);
        }
        total += BUTTON_GAP * Math.max(0, n - 1);
        // 原型窄窗口里弹窗左右各让 16（427 宽时最宽 395），高只让 4
        float w = Math.min(Math.max(in.preferredW(), total + 2 * SIDE), in.uiW() - 32f);
        float rowW = w - 2 * SIDE;
        boolean stacked = n > 0 && total > rowW;
        float footer = n == 0 ? BOTTOM : stacked ? 4f + n * (BUTTON_H + 2f) - 2f + 6f : FOOTER;
        // 确认框、输入框的正文不留滚动条位（SwModal 那边同样只在放不下时才让）
        float reserve = pad == CENTERED_PAD ? 0f : SCROLL_RESERVE;
        float innerW = w - 2 * SIDE - 2 * pad - reserve;
        float bodyH = (float) in.bodyH().applyAsDouble(innerW);
        float maxBody = Math.max(0f, in.uiH() - 8f - TITLE_TOP - 2 * pad - footer);
        float shown = Math.min(bodyH, maxBody);
        float wellH = shown + 2 * pad;
        float h = TITLE_TOP + wellH + footer;
        float px = LayoutMath.snap((in.uiW() - w) / 2f, in.s());
        float py = Math.max(0f, LayoutMath.snap((in.uiH() - h) / 2f, in.s()));

        Rect[] buttons = new Rect[n];
        float wellBottom = py + TITLE_TOP + wellH;
        if (stacked) {
            float by = wellBottom + 4f;
            for (int i = n - 1; i >= 0; i--) {
                buttons[i] = new Rect(px + SIDE, by, rowW, BUTTON_H);
                by += BUTTON_H + 2f;
            }
        } else {
            float by = py + h - 26f;
            int left = Math.max(0, Math.min(n, in.leftCount()));
            float lx = px + SIDE;
            for (int i = 0; i < left; i++) {
                // 靠左那组按字宽（原型 btn），不撑到 72
                float bw = in.buttonWs()[i];
                buttons[i] = new Rect(lx, by, bw, BUTTON_H);
                lx += bw + BUTTON_GAP;
            }
            float bx = px + w - SIDE;
            for (int i = n - 1; i >= left; i--) {
                float bw = Math.max(BUTTON_MIN_W, in.buttonWs()[i]);
                bx -= bw;
                buttons[i] = new Rect(bx, by, bw, BUTTON_H);
                bx -= BUTTON_GAP;
            }
        }
        Rect close = n == 0 ? new Rect(px + w - 4f - CLOSE, py + 2f, CLOSE, CLOSE) : Rect.EMPTY;
        float titleW = w - 2 * SIDE - (n == 0 ? CLOSE + 4f : 0f);
        return new Box(
                new Rect(px, py, w, h),
                new Rect(px + SIDE, py + TITLE_TOP, w - 2 * SIDE, wellH),
                new Rect(px + SIDE, py + 2f, titleW, 16f),
                false,
                new Rect(px + SIDE + pad, py + TITLE_TOP + pad, innerW + reserve, shown),
                n == 0 ? Rect.EMPTY : new Rect(px, wellBottom, w, h - (wellBottom - py)),
                close,
                List.copyOf(Arrays.asList(buttons)));
    }
}
