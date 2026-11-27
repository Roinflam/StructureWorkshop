package pers.roinflam.structworkshop.client.preview;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

/**
 * 预览工具条上的「全屏」：一个铺满窗口的预览，Esc 回到原来的界面。
 * 同一个结构的网格在缓存里，打开不用重烘。
 */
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
