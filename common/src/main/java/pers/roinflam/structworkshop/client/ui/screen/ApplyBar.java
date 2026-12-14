package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.kit.Anim;
import pers.roinflam.structworkshop.client.ui.kit.Easing;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;

final class ApplyBar extends Box {
    private final DetailPanel panel;
    private final SwButton discard;
    private final SwButton apply;
    private final Anim slide = new Anim(0f);
    private boolean shown;

    ApplyBar(DetailPanel panel) {
        this.panel = panel;
        SwButton.Size size = ParamRows.adv() ? SwButton.Size.MD : SwButton.Size.SM;
        discard = add(new SwButton(Names.t("apply.discard"), SwButton.Style.GHOST, panel::discard).size(size));
        apply = add(new SwButton(Names.t("apply.apply"), SwButton.Style.PRIMARY, () -> panel.apply(null, false))
                .size(size));
    }

    void refresh() {
        boolean want = panel.dirty() || panel.applying();
        if (want != shown) {
            shown = want;
            if (want) {
                slide.animateTo(1f, LayoutMath.reduceMotion() ? 0 : UiTheme.BASE, Easing.OUT_CUBIC);
            } else {
                // 改动没了（拖回原值、放弃、应用完）就直接收起：滑出去那 160 ms 里只能写「0 处修改未应用」
                slide.snapTo(0f);
            }
        }
        apply.loading(panel.applying());
        apply.enabled(!panel.applying());
        discard.enabled(!panel.applying());
    }

    float shownFraction() {
        return slide.value();
    }

    @Override
    protected void layout() {
        float off = (1f - slide.value()) * fh();
        float y = fy() + off;
        if (ParamRows.adv()) {
            float ay = (float) Math.floor(y) + 4f;
            float aw = (float) Math.ceil(UiText.width(apply.getMessage(), TextRole.BODY)) + 14f;
            float dw = (float) Math.ceil(UiText.width(discard.getMessage(), TextRole.BODY)) + 14f;
            apply.bounds((float) Math.floor(fx() + fw()) - 4f - aw, ay, aw, 20f);
            discard.bounds(apply.fx() - 4f - dw, ay, dw, 20f);
            boolean vis = slide.value() > 0.01f;
            apply.visible = vis;
            discard.visible = vis;
            return;
        }
        float bh = 16f;
        float aw = Math.max(48f, apply.preferredWidth());
        float dw = Math.max(48f, discard.preferredWidth());
        apply.bounds(fx() + fw() - aw - UiTheme.S3, y + (fh() - bh) / 2f, aw, bh);
        discard.bounds(apply.fx() - dw - UiTheme.S2, y + (fh() - bh) / 2f, dw, bh);
        boolean vis = slide.value() > 0.01f;
        apply.visible = vis;
        discard.visible = vis;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        refresh();
        if (slide.value() <= 0.01f) {
            return;
        }
        UiCanvas cv = UiCanvas.current();
        cv.pushScissor(g, fx(), fy(), fw(), fh());
        try {
            layout();
            float off = (1f - slide.value()) * fh();
            float y = fy() + off;
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.APPLY_BAR, PartState.NORMAL, fx(), y, fw(), fh());
                Component t = panel.applying() ? Names.t("apply.applying")
                        : Names.t("apply.pending", panel.dirtyCount());
                if (ParamRows.adv()) {
                    float x0 = (float) Math.floor(fx());
                    float y0 = (float) Math.floor(y);
                    pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.BANG.paint(b, x0 + 8f, y0 + 10f);
                    b.textEllipsized(t, x0 + 18f, y0 + 10f, discard.fx() - x0 - 22f, TextRole.BODY,
                            Ui.text(Tone.WARNING));
                } else {
                    b.textEllipsized(t, fx() + UiTheme.S5 + 7f, UiText.centerY(y, fh(), TextRole.BODY),
                            discard.fx() - fx() - UiTheme.S5 - 10f, TextRole.BODY, Ui.text(Tone.PRIMARY));
                }
            }
            discard.renderSw(g, mx, my, pt);
            apply.renderSw(g, mx, my, pt);
        } finally {
            cv.popScissor(g);
        }
    }
}
