package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Metrics;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;

/**
 * 悬停提示的绘制（设计 10.5 SwTooltip）：最宽 180、内边距 S4、R_MD、TOOLTIP_BG + 1px BORDER_STRONG，顶边一条短的铜→琥珀线；
 * 标题 BODY、正文 CAPTION / SECONDARY、脚注 CAPTION / TERTIARY（上面一条分隔线）。
 * 位置按界面宽高夹，不调原版 renderTooltip（它按 guiWidth / guiHeight 夹，缩放 pose 下会摆错）。
 */
final class TooltipPainter {
    private TooltipPainter() {
    }

    /**
     * anchor 为空时跟着鼠标（右下方，放不下就翻到左 / 上）；不为空时锚在那个矩形上方居中，上面放不下放下方。
     */
    static void draw(GuiGraphics g, SwTooltip tip, float mx, float my, @Nullable float[] anchor, float uiW, float uiH,
                     float alpha) {
        Metrics m = Ui.metrics();
        float maxW = m.tooltipMaxW();
        float pad = m.tooltipPad();
        float innerMax = maxW - 2f * pad;
        List<FormattedCharSequence> title = UiText.wrap(tip.title(), innerMax, TextRole.BODY);
        List<FormattedCharSequence> body = tip.body() == null ? List.of()
                : UiText.wrap(tip.body(), innerMax, TextRole.CAPTION);
        List<FormattedCharSequence> foot = tip.footnote() == null ? List.of()
                : UiText.wrap(tip.footnote(), innerMax, TextRole.CAPTION);
        float contentW = 0f;
        for (FormattedCharSequence l : title) {
            contentW = Math.max(contentW, UiText.width(l, TextRole.BODY));
        }
        for (FormattedCharSequence l : body) {
            contentW = Math.max(contentW, UiText.width(l, TextRole.CAPTION));
        }
        for (FormattedCharSequence l : foot) {
            contentW = Math.max(contentW, UiText.width(l, TextRole.CAPTION));
        }
        float lhB = UiText.lineHeight(TextRole.BODY);
        float lhC = UiText.lineHeight(TextRole.CAPTION);
        float h = pad * 2f + title.size() * lhB - 1f;
        if (!body.isEmpty()) {
            h += UiTheme.S1 + body.size() * lhC;
        }
        if (!foot.isEmpty()) {
            h += UiTheme.S4 + foot.size() * lhC;
        }
        float w = Math.min(maxW, contentW + 2f * pad);
        float x;
        float y;
        if (anchor != null) {
            x = anchor[0] + anchor[2] / 2f - w / 2f;
            y = anchor[1] - 4f - h;
            if (y < 4f) {
                y = anchor[1] + anchor[3] + 4f;
            }
        } else {
            x = mx + 8f;
            y = my + 12f;
            if (x + w > uiW - 4f) {
                x = mx - 8f - w;
            }
            if (y + h > uiH - 4f) {
                y = my - 6f - h;
            }
        }
        x = Math.max(4f, Math.min(x, uiW - 4f - w));
        y = Math.max(4f, Math.min(y, uiH - 4f - h));
        int s = UiCanvas.current().s();
        x = LayoutMath.snap(x, s);
        y = LayoutMath.snap(y, s);
        Opacity.push(alpha);
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.TOOLTIP, PartState.NORMAL, x, y, w, h);
            float cy = y + pad;
            for (FormattedCharSequence l : title) {
                b.text(l, x + pad, cy, TextRole.BODY, Ui.text(Tone.PRIMARY, Surface.TOOLTIP));
                cy += lhB;
            }
            cy -= 1f;
            if (!body.isEmpty()) {
                cy += UiTheme.S1;
                for (FormattedCharSequence l : body) {
                    b.text(l, x + pad, cy, TextRole.CAPTION, Ui.text(Tone.SECONDARY, Surface.TOOLTIP));
                    cy += lhC;
                }
            }
            if (!foot.isEmpty()) {
                cy += UiTheme.S2;
                b.quad(x + pad, b.snap(cy), x + w - pad, b.snap(cy) + b.px(), Ui.palette().divider());
                cy += UiTheme.S2;
                for (FormattedCharSequence l : foot) {
                    b.text(l, x + pad, cy, TextRole.CAPTION, Ui.text(Tone.HINT, Surface.TOOLTIP));
                    cy += lhC;
                }
            }
        } finally {
            Opacity.pop();
        }
    }
}
