package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 挂在某个控件旁边的弹层（下拉列表、筛选面板等）；同时只开一个，点外面关闭（那次点击不再往下传）。
 * 用 {@link SwScreen#showPopover} 打开。默认摆在锚点控件正下方，下面放不下就翻到上方；内容超高时滚动。
 * 外观：SURFACE_2、R_LG、弹层阴影、暖白描边；打开动画 scale(1, 0.96) + 透明度 120 ms。
 */
public abstract class SwPopover {
    private static final float GAP = 2f;
    private static final float PAD = UiTheme.S2;

    private final SwWidget anchor;
    private final float width;
    @Nullable
    private SwScreen screen;
    private SwPanel body;
    private SwScrollView scroll;
    private final Anim appear = new Anim(0f);

    private float px;
    private float py;
    private float pw;
    private float ph;
    private boolean above;
    @Nullable
    private SwWidget captured;

    protected SwPopover(SwWidget anchor, float width) {
        this.anchor = anchor;
        this.width = width;
    }

    /** 往弹层的内容面板里放控件。 */
    protected abstract void buildBody(SwPanel body);

    /** 弹层和锚点之间空多少；默认 2。 */
    /** 内容放得下时不给滚动条留位（经典菜单的弹层；别的主题由各弹层自己决定）。 */
    protected boolean reserveOnlyWhenScrolling() {
        return Ui.skin().plainControls();
    }

    protected float anchorGap() {
        return GAP;
    }

    /** 弹层离界面左、右边至少留多少；默认都是 4。 */
    protected float edgeLeft() {
        return 4f;
    }

    protected float edgeRight() {
        return 4f;
    }

    /** 内容离弹层边的距离；默认 4。 */
    protected float padding() {
        return PAD;
    }

    /** 弹层右边和锚点右边对齐（默认左边对齐）。 */
    protected boolean alignRight() {
        return false;
    }

    /** 内容最高多少（界面像素），超出滚动；默认 240。 */
    protected float maxContentHeight() {
        return 240f;
    }

    /** 弹层自己处理按键（下拉的上下键、回车）；返回 true 表示吃掉。 */
    protected boolean onKey(int key, int scan, int mods) {
        return false;
    }

    /** 弹层自己处理打字（下拉的搜索、按首字跳转）。 */
    protected boolean onChar(char c, int mods) {
        return false;
    }

    /** 关闭弹层；已经被别的弹层顶掉时什么都不做。 */
    public final void close() {
        SwScreen s = screen;
        if (s != null && s.currentPopover() == this) {
            s.closePopover();
        }
    }

    @Nullable
    public final SwScreen screen() {
        return screen;
    }

    public SwWidget anchor() {
        return anchor;
    }

    public float width() {
        return width;
    }

    public SwPanel body() {
        return body;
    }

    /** 内容所在的滚动视图（下拉要把当前项滚进可视范围）。 */
    protected SwScrollView scrollView() {
        return scroll;
    }

    /** 这一帧弹层是不是翻到了锚点上方。 */
    public boolean openedAbove() {
        return above;
    }

    void attach(SwScreen screen) {
        this.screen = screen;
        this.body = new SwPanel().padding(padding());
        buildBody(body);
        this.scroll = new SwScrollView(body).reserveOnlyWhenScrolling(reserveOnlyWhenScrolling());
        this.scroll.attachScreen(screen);
        appear.snapTo(0f);
        appear.animateTo(1f, 120, Easing.OUT_CUBIC);
        onOpened();
    }

    /** 建好内容之后调一次（下拉在这里把当前项滚进来）。 */
    protected void onOpened() {
    }

    void detach() {
        this.screen = null;
        this.captured = null;
        onClosed();
    }

    /** 关掉之后调一次。 */
    protected void onClosed() {
    }

    boolean owns(SwWidget w) {
        for (SwWidget p = w; p != null; p = p.parent()) {
            if (p == scroll) {
                return true;
            }
        }
        return false;
    }

    void tick() {
        scroll.tickSw();
    }

    void collectFocusables(List<SwWidget> out) {
        SwScreen.collectFocusables(scroll, out);
    }

    // ================================================================ 排版与绘制

    private void layout(float uiW, float uiH) {
        float w = Math.min(width(), uiW - 8f);
        float contentH = body.preferredHeight(w);
        float h = Math.min(contentH, maxContentHeight());
        float gap = anchorGap();
        float below = uiH - (anchor.fy() + anchor.fh() + gap) - 4f;
        float up = anchor.fy() - gap - 4f;
        above = h > below && up > below;
        if (above) {
            h = Math.min(h, up);
        } else {
            h = Math.min(h, Math.max(24f, below));
        }
        float ax = alignRight() ? anchor.fx() + anchor.fw() - w : anchor.fx();
        float x = Math.max(edgeLeft(), Math.min(ax, uiW - edgeRight() - w));
        float y = above ? anchor.fy() - gap - h : anchor.fy() + anchor.fh() + gap;
        int s = UiCanvas.current().s();
        px = LayoutMath.snap(x, s);
        py = LayoutMath.snap(y, s);
        pw = w;
        ph = h;
        scroll.bounds(px, py, pw, ph);
    }

    void render(GuiGraphics g, float uiW, float uiH, float mx, float my, float pt) {
        layout(uiW, uiH);
        float a = appear.value();
        float sy = 0.96f + 0.04f * a;
        float oy = above ? py + ph : py;
        g.pose().pushPose();
        g.pose().translate(0f, oy, 0f);
        g.pose().scale(1f, sy, 1f);
        g.pose().translate(0f, -oy, 0f);
        Opacity.push(a);
        try {
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.POPUP, PartState.NORMAL, px, py, pw, ph);
            }
            scroll.renderSw(g, mx, my, pt);
        } finally {
            Opacity.pop();
            g.pose().popPose();
        }
    }

    boolean contains(float mx, float my) {
        return mx >= px && my >= py && mx < px + pw && my < py + ph;
    }

    // ================================================================ 事件

    @Nullable
    SwWidget mouseClicked(float mx, float my, int button) {
        captured = scroll.mouseClicked(mx, my, button) ? scroll : null;
        return captured;
    }

    boolean mouseDragged(float mx, float my, int button, float dx, float dy) {
        return captured != null && captured.mouseDragged(mx, my, button, dx, dy);
    }

    boolean mouseReleased(float mx, float my, int button) {
        SwWidget c = captured;
        captured = null;
        return c != null && c.mouseReleased(mx, my, button);
    }

    boolean mouseScrolled(float mx, float my, double delta) {
        return scroll.mouseScrolled(mx, my, delta);
    }

    boolean keyPressed(int key, int scan, int mods) {
        return onKey(key, scan, mods);
    }

    boolean charTyped(char c, int mods) {
        return onChar(c, mods);
    }
}
