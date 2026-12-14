package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

final class PreviewFullScreen extends SwScreen {
    @Nullable
    private final Screen parent;
    private final StructurePreview preview;

    PreviewFullScreen(@Nullable Screen parent, StructurePreview preview) {
        super(Component.translatable("structworkshop.preview.tool.fullscreen"));
        this.parent = parent;
        this.preview = preview;
    }

    @Override
    protected void buildLayout(float w, float h) {
        float m = UiTheme.S4;
        preview.bounds(m, m, w - 2 * m, h - 2 * m);
        addSw(preview);
    }

    @Override
    protected void drawContent(GuiGraphics g, float mx, float my, float pt) {
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
