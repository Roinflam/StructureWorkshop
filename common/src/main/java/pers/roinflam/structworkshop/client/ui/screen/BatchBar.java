package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.Rarity;

/**
 * 多选时浮在列表底部的批量条：「已选 3 个 · [启用] [停用] [改稀有度…] [移动到…] [导出] [删除]」。
 * 列表栏窄，按钮用图标，悬停出名字。
 */
final class BatchBar extends Box {
    private final StructureLibraryScreen screen;
    private final List<SwIconButton> buttons = new ArrayList<>();
    private final SwIconButton clear;

    BatchBar(StructureLibraryScreen screen) {
        this.screen = screen;
        buttons.add(add(new SwIconButton(UiIcon.EYE, Names.t("library.enable"),
                () -> screen.setEnabled(screen.multiSelection(), true))));
        buttons.add(add(new SwIconButton(UiIcon.EYE_OFF, Names.t("library.disable"),
                () -> screen.setEnabled(screen.multiSelection(), false))));
        buttons.add(add(new SwIconButton(UiIcon.SLIDERS, Names.t("library.batch.rarity"), this::rarityMenu)));
        buttons.add(add(new SwIconButton(UiIcon.FOLDER, Names.t("detail.menu.move"),
                () -> screen.promptCategory(screen.multiSelection()))));
        buttons.add(add(new SwIconButton(UiIcon.EXPORT, Names.t("library.batch.export"), this::exportMenu)));
        buttons.add(add(new SwIconButton(UiIcon.TRASH, Names.t("detail.menu.delete"),
                () -> screen.confirmDelete(screen.multiSelection()))));
        clear = add(new SwIconButton(UiIcon.CLOSE, Names.t("library.batch.clear"), screen::clearMulti));
    }

    private void rarityMenu() {
        List<MenuPopover.Item> items = new ArrayList<>();
        for (Rarity r : Rarity.values()) {
            items.add(MenuPopover.Item.of(Component.translatable(r.langKey()), null,
                    () -> screen.batchRarity(screen.multiSelection(), r)));
        }
        screen.showPopover(new MenuPopover(buttons.get(2), 140f, items));
    }

    private void exportMenu() {
        List<MenuPopover.Item> items = List.of(
                MenuPopover.Item.of(Names.t("detail.menu.export_nbt"), UiIcon.EXPORT,
                        () -> screen.entryAction(EntryAction.EXPORT_NBT, screen.multiSelection(), "", null)),
                MenuPopover.Item.of(Names.t("detail.menu.export_schem"), UiIcon.EXPORT,
                        () -> screen.entryAction(EntryAction.EXPORT_SCHEM, screen.multiSelection(), "", null)));
        screen.showPopover(new MenuPopover(buttons.get(4), 180f, items));
    }

    @Override
    protected void layout() {
        boolean edit = ClientSession.can(Perm.EDIT);
        float y = fy() + fh() - 18f - UiTheme.S2;
        float x = fx() + UiTheme.S3;
        for (SwIconButton b : buttons) {
            b.bounds(x, y, 18f, 18f);
            b.enabled(edit);
            x += 18f + UiTheme.S2;
        }
        clear.bounds(fx() + fw() - 16f - UiTheme.S3, fy() + UiTheme.S2, 14f, 14f);
    }

    @Override
    protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
        try (UiBatch b = UiBatch.begin(g)) {
            UiDraw.shadow(b, fx(), fy(), fw(), fh(), UiTheme.R_LG, UiTheme.SHADOW_POPOVER);
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            UiDraw.roundRect(b, fx(), fy(), fw(), fh(), UiTheme.R_LG, UiTheme.SURFACE_3);
            UiDraw.roundRectStroke(b, fx(), fy(), fw(), fh(), UiTheme.R_LG, 1f, UiTheme.ACCENT_BORDER);
            b.text(Names.t("library.batch.selected", screen.multiSelection().size()), fx() + UiTheme.S4,
                    fy() + UiTheme.S3, TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
        }
    }

    @Override
    public float preferredHeight(float width) {
        return 46f;
    }

    static float textW(Component c) {
        return UiText.width(c, TextRole.CAPTION);
    }
}
