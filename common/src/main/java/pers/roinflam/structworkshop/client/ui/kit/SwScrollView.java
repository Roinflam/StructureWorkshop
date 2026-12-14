package pers.roinflam.structworkshop.client.ui.kit;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

// 右侧固定留 6 界面像素给滚动条，内容变得可滚时宽度不跳。
public class SwScrollView extends SwWidget {
    private static final float BAR_RESERVE = 6f;

    private final SwPanel content;
    private final ScrollState st = new ScrollState();
    private boolean pressArmed;
    private boolean dragScrolling;
    private boolean barPress;
    private float pressX;
    private float pressY;
    private float contentH;

    public SwScrollView(SwPanel content) {
        super(Component.empty());
        this.content = content;
        adopt(content);
    }

    public SwPanel content() {
        return content;
    }

    public float scroll() {
        return st.target();
    }

    public float maxScroll() {
        refreshMax();
        return st.max();
    }

    public void scrollTo(float y, boolean animate) {
        refreshMax();
        st.scrollTo(y, animate);
        layoutContent();
    }

    public void ensureVisible(float top, float bottom, boolean animate) {
        refreshMax();
        float h = fh();
        float t = st.target();
        if (top < t) {
            scrollTo(top, animate);
        } else if (bottom > t + h) {
            scrollTo(Math.min(top, bottom - h), animate);
        }
    }

    public void ensureVisible(SwWidget descendant, boolean animate) {
        float top = descendant.fy() - (fy() - st.pos());
        ensureVisible(top - UiTheme.S2, top + descendant.fh() + UiTheme.S2, animate);
    }

    private boolean reserveOnlyWhenScrolling;

    public SwScrollView reserveOnlyWhenScrolling(boolean v) {
        this.reserveOnlyWhenScrolling = v;
        return this;
    }

    public SwScrollView alwaysShowBar(boolean v) {
        st.alwaysVisible = v;
        return this;
    }

    private float contentWidth() {
        if (reserveOnlyWhenScrolling && content.preferredHeight(fw()) <= fh()) {
            return fw();
        }
        return Math.max(0f, fw() - reserve());
    }

    private static float reserve() {
        float f = Ui.skin().fixedScrollbar();
        return f > 0f ? Math.max(f + 2f, BAR_RESERVE) : BAR_RESERVE;
    }

    private void refreshMax() {
        contentH = content.preferredHeight(contentWidth());
        st.setMax(contentH - fh());
    }

    private void layoutContent() {
        content.bounds(fx(), fy() - st.pos(), contentWidth(), contentH);
        content.setVisibleWindow(fy(), fy() + fh());
    }

    @Override
    public List<SwWidget> swChildren() {
        return List.of(content);
    }

    @Override
    public SwWidget bounds(float x, float y, float w, float h) {
        super.bounds(x, y, w, h);
        refreshMax();
        layoutContent();
        return this;
    }

    @Override
    public float preferredHeight(float width) {
        return content.preferredHeight(Math.max(0f, width - reserve()));
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        refreshMax();
        st.update();
        layoutContent();
        boolean inside = contains(mx, my);
        boolean overBar = inside && st.onBar(mx, my, fx(), fy(), fw(), fh());
        float cmx = inside && !overBar ? mx : FAR;
        float cmy = inside && !overBar ? my : FAR;
        UiCanvas cv = UiCanvas.current();
        cv.pushScissor(g, fx(), fy(), fw(), fh());
        try {
            content.renderSw(g, cmx, cmy, pt);
        } finally {
            cv.popScissor(g);
        }
        if (st.scrollable()) {
            try (UiBatch b = UiBatch.begin(g)) {
                st.drawBar(b, fx(), fy(), fw(), fh(), contentH, overBar);
            }
        }
    }

    @Override
    public boolean capturesDrag() {
        SwWidget c = capturedChild();
        if (c != null && c.capturesDrag()) {
            return true;
        }
        return st.scrollable() || barPress;
    }

    @Override
    public void cancelPress() {
        pressArmed = false;
        super.cancelPress();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!visible || !contains(mx, my)) {
            return false;
        }
        if (button == 0 && st.onBar(mx, my, fx(), fy(), fw(), fh())) {
            barPress = true;
            st.pressBar(my, fy(), fh(), contentH);
            return true;
        }
        st.stop();
        pressArmed = button == 0;
        dragScrolling = false;
        pressX = (float) mx;
        pressY = (float) my;
        super.mouseClicked(mx, my, button);
        // 视口里的按下都由滚动视图接住，这样没落在子控件上的按下也能拖动翻页
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (barPress) {
            st.dragBar(my, fy(), fh(), contentH);
            return true;
        }
        if (dragScrolling) {
            st.drag((float) my);
            return true;
        }
        SwWidget c = capturedChild();
        boolean childWants = c != null && c.capturesDrag();
        if (pressArmed && !childWants && st.scrollable()) {
            float ddx = (float) mx - pressX;
            float ddy = (float) my - pressY;
            if (ddx * ddx + ddy * ddy > 16f) {
                dragScrolling = true;
                super.cancelPress();
                st.beginDrag(pressY);
                st.drag((float) my);
                return true;
            }
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (barPress) {
            barPress = false;
            st.releaseBar();
            return true;
        }
        if (dragScrolling) {
            dragScrolling = false;
            pressArmed = false;
            st.endDrag();
            super.cancelPress();
            super.mouseReleased(mx, my, button);
            return true;
        }
        pressArmed = false;
        super.mouseReleased(mx, my, button);
        return true;
    }

    @Override
    protected boolean onScroll(double mx, double my, double delta) {
        if (!st.scrollable()) {
            return false;
        }
        st.wheel((float) (-delta * ScrollState.wheelStep(12f)));
        return true;
    }

    @Nullable
    static SwScrollView enclosing(SwWidget w) {
        for (SwWidget p = w.parent(); p != null; p = p.parent()) {
            if (p instanceof SwScrollView sv) {
                return sv;
            }
        }
        return null;
    }
}
