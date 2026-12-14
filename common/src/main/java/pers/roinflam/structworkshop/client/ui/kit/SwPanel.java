package pers.roinflam.structworkshop.client.ui.kit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public class SwPanel extends SwWidget {
    private final List<SwWidget> children = new ArrayList<>();
    private float gap;
    private float padding;
    private float padTop = -1f;
    private float visibleTop = Float.NEGATIVE_INFINITY;
    private float visibleBottom = Float.POSITIVE_INFINITY;

    public SwPanel() {
        super(Component.empty());
    }

    public <W extends SwWidget> W add(W child) {
        children.add(child);
        adopt(child);
        return child;
    }

    public void remove(SwWidget child) {
        if (children.remove(child)) {
            disown(child);
        }
    }

    public void clear() {
        for (SwWidget c : new ArrayList<>(children)) {
            disown(c);
        }
        children.clear();
    }

    public SwPanel gap(float g) {
        this.gap = g;
        return this;
    }

    public SwPanel padding(float p) {
        this.padding = p;
        this.padTop = -1f;
        return this;
    }

    public SwPanel padding(float side, float top) {
        this.padding = side;
        this.padTop = top;
        return this;
    }

    private float top() {
        return padTop < 0f ? padding : padTop;
    }

    public List<SwWidget> children() {
        return Collections.unmodifiableList(children);
    }

    @Override
    public List<SwWidget> swChildren() {
        return children;
    }

    void setVisibleWindow(float top, float bottom) {
        this.visibleTop = top;
        this.visibleBottom = bottom;
    }

    @Override
    public SwWidget bounds(float x, float y, float w, float h) {
        super.bounds(x, y, w, h);
        layoutChildren();
        return this;
    }

    private void layoutChildren() {
        float innerW = Math.max(0f, fw() - 2f * padding);
        float cy = fy() + top();
        boolean first = true;
        for (SwWidget c : children) {
            if (!c.visible) {
                continue;
            }
            if (!first) {
                cy += gap;
            }
            first = false;
            float ch = c.preferredHeight(innerW);
            c.bounds(fx() + padding, cy, innerW, ch);
            cy += ch;
        }
    }

    @Override
    public float preferredHeight(float width) {
        float innerW = Math.max(0f, width - 2f * padding);
        float total = padding + top();
        boolean first = true;
        for (SwWidget c : children) {
            if (!c.visible) {
                continue;
            }
            if (!first) {
                total += gap;
            }
            first = false;
            total += c.preferredHeight(innerW);
        }
        return total;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        layoutChildren();
        for (SwWidget c : children) {
            if (!c.visible || c.fy() + c.fh() < visibleTop || c.fy() > visibleBottom) {
                continue;
            }
            c.renderSw(g, mx, my, pt);
        }
    }
}
