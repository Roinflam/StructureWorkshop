package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;

/**
 * 窄窗口下列表顶上的分类下拉（规格 7.1）：画法同普通下拉框，左边文件夹记号，字是当前筛的分类和个数
 * （「全部结构 · 10」，选了几项时「已选 N 个分类」），点开是 {@link CategoryPopover}。
 * 选项列表不归它管，它只是个开关：分类有分组标题、个数、多选和右键菜单，普通下拉框放不下。
 */
final class CategoryDropdown extends SwWidget {
    private final Runnable open;
    private final BooleanSupplier isOpen;
    private Component label = Component.empty();

    CategoryDropdown(Runnable open, BooleanSupplier isOpen) {
        super(Component.empty());
        this.open = open;
        this.isOpen = isOpen;
    }

    void label(Component label) {
        this.label = label;
        setMessage(label);
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    public void onClick(double mx, double my) {
        open.run();
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        boolean opened = isOpen.getAsBoolean();
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        if (Ui.skin().linkButton(Variant.DEFAULT, h)) {
            // 纸上的下拉（图册）：分类名写成可点文字 + 小三角，不画框和文件夹记号
            Tone tone = hoverAmount() > 0.5f || pressAmount() > 0.5f || opened ? Tone.LINK_HOVER : Tone.LINK;
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.DROPDOWN, partState(hoverAmount(), pressAmount()).withOpen(opened), x, y, w, h);
                if (showFocusRing()) {
                    drawFocus(b, Part.DROPDOWN, x, y, w, h);
                }
                SwButton.caretLink(b, label, x, y, w, h, Ui.text(tone));
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.DROPDOWN, partState(hoverAmount(), pressAmount()).withOpen(opened), x, y, w, h);
            if (showFocusRing()) {
                drawFocus(b, Part.DROPDOWN, x, y, w, h);
            }
            float iy = y + (h - UiTheme.ICON) / 2f;
            float tx = x + UiTheme.S3;
            b.icon(UiIcon.FOLDER, tx, iy, UiTheme.ICON, Ui.text(Tone.SECONDARY));
            tx += UiTheme.ICON + UiTheme.S2;
            float ix = x + w - UiTheme.S3 - UiTheme.ICON;
            b.textEllipsized(label, tx, UiText.centerY(y, h, TextRole.BODY), ix - UiTheme.S2 - tx, TextRole.BODY,
                    Ui.text(Tone.PRIMARY));
            b.icon(opened ? UiIcon.CHEVRON_UP : UiIcon.CHEVRON_DOWN, ix, iy, UiTheme.ICON,
                    Ui.text(opened ? Tone.LINK : Tone.HINT));
        }
    }
}
