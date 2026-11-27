package pers.roinflam.structworkshop.client.ui.screen.widget;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;

/**
 * 自己排子控件的容器基类：子类在 {@link #layout()} 里给每个子控件定 bounds，
 * 在 {@link #drawBack} / {@link #drawFront} 里画子控件下面 / 上面的东西。
 */
public abstract class Box extends SwWidget {
    private final List<SwWidget> kids = new ArrayList<>();

    protected Box() {
        super(Component.empty());
    }

    public <W extends SwWidget> W add(W child) {
        kids.add(child);
        adopt(child);
        return child;
    }

    public void remove(SwWidget child) {
        if (kids.remove(child)) {
            disown(child);
        }
    }

    public void clearKids() {
        for (SwWidget c : new ArrayList<>(kids)) {
            disown(c);
        }
        kids.clear();
    }

    public List<SwWidget> kids() {
        return kids;
    }

    @Override
    public List<SwWidget> swChildren() {
        return kids;
    }

    @Override
    public SwWidget bounds(float x, float y, float w, float h) {
        super.bounds(x, y, w, h);
        layout();
        return this;
    }

    /** 按自己当前的 fx / fy / fw / fh 摆子控件。 */
    protected abstract void layout();

    protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
    }

    protected void drawFront(GuiGraphics g, float mx, float my, float pt) {
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        layout();
        drawBack(g, mx, my, pt);
        for (SwWidget c : kids) {
            if (c.visible) {
                c.renderSw(g, mx, my, pt);
            }
        }
        drawFront(g, mx, my, pt);
    }
}
