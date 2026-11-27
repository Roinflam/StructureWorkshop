package pers.roinflam.structworkshop.client.ui.kit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 纵向排列的容器：高度 = 可见子项 preferredHeight 之和 + 间距 + 两侧内边距。
 * 每帧画之前按当前宽度重排一次子项，子项高度变了（折叠分组、错误行出现）不用手动通知。
 * 放进滚动视图时只画落在可视窗口里的子项。
 */
public class SwPanel extends SwWidget {
    private final List<SwWidget> children = new ArrayList<>();
    private float gap;
    private float padding;
    private float padTop = -1f;
    /** 可视窗口（界面像素的上下边），滚动视图设；窗口外的子项不画。 */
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

    /** 拿掉一个子项。 */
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

    /** 左右和底边 side，顶边 top。 */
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

    /** 只画 [top, bottom] 之间的子项（滚动视图用）。 */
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
