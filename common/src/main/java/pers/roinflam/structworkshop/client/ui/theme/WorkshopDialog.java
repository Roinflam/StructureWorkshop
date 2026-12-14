package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.Arrays;
import java.util.List;

public final class WorkshopDialog implements DialogStrategy {
    public static final WorkshopDialog INSTANCE = new WorkshopDialog();

    private static final float CLOSE = 16f;
    private static final float CLOSE_INSET = 4f;
    private static final float TITLE_RESERVE = 28f;

    private WorkshopDialog() {
    }

    @Override
    public Box compute(Input in) {
        Metrics m = WorkshopSkin.INSTANCE.metrics();
        float padX = m.dialogPadX();
        float padY = m.dialogPadY();
        float headerH = m.dialogHeaderH();
        float btnH = m.buttonH();
        float minBtnW = m.buttonMinW();
        int n = in.buttonWs().length;
        float total = 0f;
        for (float bw : in.buttonWs()) {
            total += Math.max(minBtnW, bw);
        }
        total += UiTheme.S3 * Math.max(0, n - 1);
        float w = Math.min(Math.max(in.preferredW(), total + 2f * padX), in.uiW() - 16f);
        float innerW = w - 2f * padX;
        boolean stacked = n > 0 && total > innerW;
        float footer = n == 0 ? 0f
                : stacked ? n * (btnH + UiTheme.S2) - UiTheme.S2 + 2f * UiTheme.S3 : m.dialogFooterH();
        float bodyH = (float) in.bodyH().applyAsDouble(innerW);
        // 矮界面下正文可以缩到 0，外框不超过界面高 − 16；正文给保底高会把关闭钮和按钮顶出屏幕
        float maxBody = Math.max(0f, in.uiH() - 16f - headerH - footer - 2f * padY);
        float shownBody = Math.min(bodyH, maxBody);
        float h = headerH + 2f * padY + shownBody + footer;
        float px = LayoutMath.snap((in.uiW() - w) / 2f, in.s());
        // 标题栏、底栏和内边距本身就比界面高时，宁可底边出屏也让标题栏和关闭钮留在屏内
        float py = Math.max(0f, LayoutMath.snap((in.uiH() - h) / 2f, in.s()));

        Rect[] buttons = new Rect[n];
        if (stacked) {
            float by = py + h - footer + UiTheme.S3;
            for (int i = n - 1; i >= 0; i--) {
                buttons[i] = new Rect(px + padX, by, innerW, btnH);
                by += btnH + UiTheme.S2;
            }
        } else {
            float bx = px + w - padX;
            float by = py + h - footer + (footer - btnH) / 2f;
            for (int i = n - 1; i >= 0; i--) {
                float bw = Math.max(minBtnW, in.buttonWs()[i]);
                bx -= bw;
                buttons[i] = new Rect(bx, by, bw, btnH);
                bx -= UiTheme.S3;
            }
        }
        return new Box(
                new Rect(px, py, w, h),
                new Rect(px, py, w, headerH),
                new Rect(px + padX, py, w - padX - TITLE_RESERVE, headerH),
                false,
                new Rect(px + padX, py + headerH + padY, innerW + 4f, shownBody),
                n == 0 ? Rect.EMPTY : new Rect(px, py + h - footer, w, footer),
                new Rect(px + w - CLOSE_INSET - CLOSE, py + (headerH - CLOSE) / 2f, CLOSE, CLOSE),
                List.copyOf(Arrays.asList(buttons)));
    }
}
