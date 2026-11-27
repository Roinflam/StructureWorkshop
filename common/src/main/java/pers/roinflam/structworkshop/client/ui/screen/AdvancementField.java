package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

import java.util.function.Supplier;

/**
 * 进度主题节框里的一行表单：左边 56 宽灰字标签，隔 6 是控件。标签按 20 高的控件竖着居中（上空 6），
 * 控件比 20 高时标签仍贴在第一行的位置。
 */
final class AdvancementField extends Box {
    static final float LABEL_W = 56f, LABEL_GAP = 6f;

    private final Supplier<Component> label;
    private final SwWidget control;
    private float labelTop = 6f;
    private float labelW = LABEL_W;
    private Tone labelTone = Tone.SECONDARY;

    AdvancementField(Component label, SwWidget control) {
        this(() -> label, control);
    }

    AdvancementField(Supplier<Component> label, SwWidget control) {
        this.label = label;
        this.control = add(control);
    }

    /** 标签离行顶多少（控件不是 20 高时改）。 */
    AdvancementField labelTop(float v) {
        this.labelTop = v;
        return this;
    }

    /** 标签列宽和字色（单行输入框照原型：白字，宽按字宽 + 2、最宽 72）。 */
    AdvancementField label(float width, Tone tone) {
        this.labelW = width;
        this.labelTone = tone;
        return this;
    }

    SwWidget control() {
        return control;
    }

    private float inset() {
        return labelW + LABEL_GAP;
    }

    @Override
    protected void layout() {
        float x = (float) Math.floor(fx());
        control.bounds(x + inset(), fy(), Math.max(0f, (float) Math.floor(fx() + fw()) - x - inset()), fh());
    }

    @Override
    public float preferredHeight(float width) {
        return Math.max(8f + labelTop, control.preferredHeight(Math.max(0f, width - inset())));
    }

    @Override
    protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
        try (UiBatch b = UiBatch.begin(g)) {
            b.textEllipsized(label.get(), (float) Math.floor(fx()), (float) Math.floor(fy()) + labelTop, labelW,
                    TextRole.BODY, Ui.text(labelTone));
        }
    }

    static float width(Component c) {
        return (float) Math.ceil(UiText.width(c, TextRole.BODY));
    }
}
