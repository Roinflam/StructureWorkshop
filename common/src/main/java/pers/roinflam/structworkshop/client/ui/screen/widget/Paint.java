package pers.roinflam.structworkshop.client.ui.screen.widget;

import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;

/**
 * 只画东西的小控件：高度和画法都用 lambda 给，可以带一个点击回调（数据卡、提示条、占位图这类）。
 */
public class Paint extends SwWidget {
    public interface Painter {
        void paint(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hovered);
    }

    private final Function<Float, Float> height;
    private final Painter painter;
    @Nullable
    private Runnable onClick;

    public Paint(Function<Float, Float> height, Painter painter) {
        super(Component.empty());
        this.height = height;
        this.painter = painter;
    }

    public static Paint fixed(float h, Painter painter) {
        return new Paint(w -> h, painter);
    }

    public Paint onClick(@Nullable Runnable r) {
        this.onClick = r;
        return this;
    }

    @Override
    public float preferredHeight(float width) {
        return height.apply(width);
    }

    @Override
    protected boolean clickable() {
        return onClick != null;
    }

    @Override
    public boolean focusable() {
        return false;
    }

    @Override
    protected Cursor hoverCursor(float mx, float my) {
        return onClick != null && interactive() ? Cursor.HAND : null;
    }

    @Override
    public void onClick(double mx, double my) {
        if (onClick != null) {
            onClick.run();
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        painter.paint(g, fx(), fy(), fw(), fh(), mx, my, contains(mx, my));
    }
}
