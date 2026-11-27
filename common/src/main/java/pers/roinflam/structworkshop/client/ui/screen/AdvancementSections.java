package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * 进度主题的详情页：每一节是蓝色标题条压在暗说明框上沿 10，框里内容左右空 6、底下空 6；
 * 第一节前面没有标题的那几项也放进一个框。页内容面板左右留 6，条和框比内容各宽出 6。
 */
final class AdvancementSections {
    static final float SIDE = 6f, OVERLAP = 10f, BOTTOM = 6f;

    private AdvancementSections() {
    }

    /** 第一项是节标题时顶上不留空（条贴着页顶），否则留 6 给框的上沿。 */
    static float topPadding(SwPanel panel) {
        for (SwWidget c : panel.children()) {
            if (c.visible) {
                return c instanceof SectionHeader h && h.barred() ? 0f : SIDE;
            }
        }
        return 0f;
    }

    static void paint(GuiGraphics g, SwPanel panel) {
        float x = (float) Math.floor(panel.fx());
        float w = (float) Math.floor(panel.fw());
        List<float[]> boxes = new ArrayList<>();
        List<float[]> bars = new ArrayList<>();
        float top = Float.NaN;
        float bottom = Float.NaN;
        for (SwWidget c : panel.children()) {
            if (!c.visible) {
                continue;
            }
            if (c instanceof SectionHeader h && h.barred()) {
                if (!Float.isNaN(bottom)) {
                    boxes.add(new float[]{top, bottom + BOTTOM});
                }
                float barY = (float) Math.floor(h.fy() + h.fh() - SectionHeader.BAR_H);
                bars.add(new float[]{barY, h.danger() ? 1f : 0f});
                top = barY + OVERLAP;
                bottom = Float.NaN;
            } else {
                if (Float.isNaN(top)) {
                    top = (float) Math.floor(c.fy()) - SIDE;
                }
                bottom = (float) Math.ceil(c.fy() + c.fh());
            }
        }
        if (!Float.isNaN(bottom)) {
            boxes.add(new float[]{top, bottom + BOTTOM});
        }
        try (UiBatch b = UiBatch.begin(g)) {
            for (float[] bx : boxes) {
                Ui.paint(b, Part.SECTION_BODY, PartState.NORMAL, x, bx[0], w, bx[1] - bx[0]);
            }
            for (float[] bar : bars) {
                Ui.paint(b, Part.SECTION_HEADER, bar[1] > 0f ? pers.roinflam.structworkshop.client.ui.theme.Variant.DANGER
                        : pers.roinflam.structworkshop.client.ui.theme.Variant.DEFAULT, PartState.NORMAL, x, bar[0], w,
                        SectionHeader.BAR_H);
            }
        }
    }
}
