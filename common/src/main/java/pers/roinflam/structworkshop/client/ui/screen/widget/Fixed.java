package pers.roinflam.structworkshop.client.ui.screen.widget;

import pers.roinflam.structworkshop.client.ui.kit.SwWidget;

/** 给一个子控件定死高度（列表、预览这类自己不报首选高度的控件放进纵向面板时用）。 */
public class Fixed extends Box {
    private float height;

    public Fixed(SwWidget child, float height) {
        this.height = height;
        add(child);
    }

    public Fixed height(float h) {
        this.height = h;
        return this;
    }

    @Override
    protected void layout() {
        for (SwWidget c : kids()) {
            c.bounds(fx(), fy(), fw(), fh());
        }
    }

    @Override
    public float preferredHeight(float width) {
        return height;
    }
}
