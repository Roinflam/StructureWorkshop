package pers.roinflam.structworkshop.client.ui.screen.widget;

import net.minecraft.client.gui.GuiGraphics;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

/**
 * 卡片：底由主题画（{@link Part#SECTION_BODY}），里面一个纵向面板。tone 不为 0 时按那个颜色强调（警告、出错、
 * 试放结果）；dashed 是引导条（「想要更细的控制？」）；danger 是危险操作区（{@link Part#DANGER_ZONE}）。
 */
public class Card extends Box {
    private final SwPanel content;
    private float pad = UiTheme.S4;
    private int tone;
    private boolean dashed;
    private boolean danger;
    private boolean bare;

    public Card() {
        content = add(new SwPanel().gap(UiTheme.S3));
    }

    public SwPanel content() {
        return content;
    }

    public Card pad(float p) {
        this.pad = p;
        return this;
    }

    public Card tone(int argb) {
        this.tone = argb;
        return this;
    }

    public Card dashed(boolean v) {
        this.dashed = v;
        return this;
    }

    /** 不画底、不留内边距，内容直接排在外面的框里（进度主题的逐个容器）。 */
    public Card bare(boolean v) {
        this.bare = v;
        if (v) {
            pad = 0f;
        }
        return this;
    }

    public Card danger(boolean v) {
        this.danger = v;
        return this;
    }

    @Override
    protected void layout() {
        content.bounds(fx() + pad, fy() + pad, Math.max(0f, fw() - 2 * pad), Math.max(0f, fh() - 2 * pad));
    }

    @Override
    public float preferredHeight(float width) {
        return content.preferredHeight(Math.max(0f, width - 2 * pad)) + 2 * pad;
    }

    @Override
    protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
        if (bare) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            if (danger) {
                Ui.paint(b, Part.DANGER_ZONE, PartState.NORMAL, fx(), fy(), fw(), fh());
            } else {
                Ui.paint(b, Part.SECTION_BODY, dashed ? Variant.GHOST : Variant.DEFAULT,
                        PartState.NORMAL.withTint(tone), fx(), fy(), fw(), fh());
            }
        }
    }
}
