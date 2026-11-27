package pers.roinflam.structworkshop.client.ui.kit;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.DialogStrategy;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 模态框基类（设计 10.5）：标题栏 + 可滚动正文 + 底部按钮。用 {@link SwScreen#pushModal} 打开，{@link #close} 关闭。
 *
 * <p>外观：遮罩 160 ms 淡入；面板 SURFACE_1、R_XL、窗口阴影、顶边品牌线，标题栏 28 高、铺一层木纹；
 * 进入 scale 0.96 → 1 + 透明度 200 ms，退出 140 ms。正文高不超过 H − 16，超出滚动。
 * 打开期间界面上别的控件收不到鼠标（悬停状态清零），Tab 只在模态框里转。
 */
public abstract class SwModal {

    private Component title;
    private final float preferredWidth;
    @Nullable
    private SwScreen screen;
    private SwPanel body;
    private SwScrollView scroll;
    private SwIconButton closeButton;
    private List<SwButton> buttons = List.of();
    /** 这一帧主题排好的各块位置。 */
    private DialogStrategy.Box box;

    private final Anim appear = new Anim(0f);
    private boolean closing;

    // 这一帧的面板位置
    private float px;
    private float py;
    private float pw;
    private float ph;
    @Nullable
    private SwWidget captured;
    /** 打开后拿键盘焦点的控件（buildBody 里指定）。 */
    @Nullable
    private SwWidget openFocus;
    /** 主题放在标题区 / 底栏按钮排上方的两块（buildBody 里用 {@link #chromeRows} 指定）。 */
    @Nullable
    private SwWidget headRow;
    @Nullable
    private SwWidget footRow;

    protected SwModal(Component title, float preferredWidth) {
        this.title = title;
        this.preferredWidth = preferredWidth;
    }

    /** 各主题和默认不同的设计宽（图册的小册子比工坊的弹窗窄）。 */
    private final java.util.EnumMap<pers.roinflam.structworkshop.client.ui.theme.UiThemeId, Float> themeWidths =
            new java.util.EnumMap<>(pers.roinflam.structworkshop.client.ui.theme.UiThemeId.class);
    /** 这一帧有没有被上层弹窗盖住、下面那层的外框（叠放时用）。 */
    private boolean covered;
    @Nullable
    private Rect belowPanel;

    public final SwModal widthFor(pers.roinflam.structworkshop.client.ui.theme.UiThemeId theme, float w) {
        themeWidths.put(theme, w);
        return this;
    }

    void stacking(boolean covered, @Nullable SwModal below, @Nullable Rect screenPanel) {
        this.covered = covered;
        this.belowPanel = below == null ? screenPanel : below.box == null ? null : below.box.panel();
    }

    /** 往正文面板里放控件。 */
    protected abstract void buildBody(SwPanel body);

    /** 底部按钮，从左到右（靠右对齐）。 */
    protected abstract List<SwButton> buildButtons();

    /** 按钮排前几个靠左成一组（只有进度主题的版式理会）；默认 0，全部靠右。 */
    protected int leftButtons() {
        return 0;
    }

    /**
     * 打开后把键盘焦点交给 w（在 buildBody 里调用）。buildBody 时控件还没挂到界面上，直接 focus()
     * 只会让它看起来有光标、按键却进不去，所以等挂好以后再由界面正式交焦点。
     */
    protected final void focusOnOpen(SwWidget w) {
        openFocus = w;
    }

    /**
     * 把一排控件放进标题区、一行放到底栏按钮排上方（在 buildBody 里调用，这两块不再加进正文）。
     * 只有给了这两个位置的主题（经典菜单）才该调；别的主题拿到的位置是空的，控件会被藏起来。
     */
    protected final void chromeRows(@Nullable SwWidget head, @Nullable SwWidget foot) {
        headRow = head;
        footRow = foot;
    }

    /** 按下 Enter 时调用，返回 true 表示已处理。 */
    protected boolean onEnter() {
        return false;
    }

    /** 按下 Esc 时调用；返回 true 表示已自己处理，返回 false（默认）则关闭模态框。 */
    protected boolean onEscape() {
        return false;
    }

    public final void close() {
        SwScreen s = screen;
        if (s != null) {
            s.removeModal(this);
        }
    }

    @Nullable
    public final SwScreen screen() {
        return screen;
    }

    public Component title() {
        return title;
    }

    public float preferredWidth() {
        return preferredWidth;
    }

    protected final void setTitle(Component title) {
        this.title = title;
    }

    /**
     * 弹窗换一屏内容（导入框从选文件换成逐种处理）：重新调 buildBody / buildButtons，正文滚回顶上，
     * 不重放入场动画。只能在打开期间调。
     */
    protected final void rebuild() {
        SwScreen s = screen;
        if (s == null) {
            return;
        }
        captured = null;
        openFocus = null;
        headRow = null;
        footRow = null;
        s.setSwFocus(null);
        body.clear();
        buildBody(body);
        attachChromeRows(s);
        // 换屏后外壳可能换了排法（进度的导入框：选文件那屏是说明框缩进的版式）
        scroll.reserveOnlyWhenScrolling((centeredShell() || fillsWidth()) && Ui.skin().sectionBars());
        scroll.scrollTo(0f, false);
        buttons = List.copyOf(buildButtons());
        for (SwButton b : buttons) {
            b.attachScreen(s);
        }
        if (openFocus != null) {
            s.setSwFocus(openFocus);
        }
    }

    public SwPanel body() {
        return body;
    }

    public List<SwButton> buttons() {
        return buttons;
    }

    void attach(SwScreen screen) {
        this.screen = screen;
        this.closing = false;
        this.body = new SwPanel().gap(UiTheme.S4);
        this.openFocus = null;
        this.headRow = null;
        this.footRow = null;
        buildBody(body);
        attachChromeRows(screen);
        // 进度主题的确认框、输入框、列表弹窗照原型：内容占满，不给滚动条留位（真放不下才让）
        this.scroll = new SwScrollView(body).reserveOnlyWhenScrolling((centeredShell() || fillsWidth())
                && Ui.skin().sectionBars());
        this.scroll.attachScreen(screen);
        this.closeButton = new SwIconButton(UiIcon.CLOSE, Component.translatable("structworkshop.ui.close"),
                () -> {
                    if (!onEscape()) {
                        close();
                    }
                });
        this.closeButton.attachScreen(screen);
        this.buttons = List.copyOf(buildButtons());
        for (SwButton b : buttons) {
            b.attachScreen(screen);
        }
        appear.snapTo(0f);
        appear.animateTo(1f, 200, Easing.OUT_CUBIC);
        if (openFocus != null) {
            screen.setSwFocus(openFocus);
        }
    }

    private void attachChromeRows(SwScreen s) {
        if (headRow != null) {
            headRow.attachScreen(s);
        }
        if (footRow != null) {
            footRow.attachScreen(s);
        }
    }

    void detach() {
        this.screen = null;
        this.captured = null;
    }

    /** 开始淡出（已经从栈里拿掉了）。 */
    void beginClose() {
        closing = true;
        appear.animateTo(0f, 140, Easing.IN_CUBIC);
    }

    void handleEscape() {
        if (!onEscape()) {
            close();
        }
    }

    void handleEnter() {
        onEnter();
    }

    void tick() {
        if (scroll != null) {
            scroll.tickSw();
        }
        if (headRow != null) {
            headRow.tickSw();
        }
        if (footRow != null) {
            footRow.tickSw();
        }
        for (SwButton b : buttons) {
            b.tickSw();
        }
    }

    void collectFocusables(List<SwWidget> out) {
        if (headRow != null) {
            SwScreen.collectFocusables(headRow, out);
        }
        SwScreen.collectFocusables(scroll, out);
        if (footRow != null) {
            SwScreen.collectFocusables(footRow, out);
        }
        for (SwButton b : buttons) {
            SwScreen.collectFocusables(b, out);
        }
        SwScreen.collectFocusables(closeButton, out);
    }

    private List<SwWidget> parts() {
        List<SwWidget> list = new ArrayList<>(buttons.size() + 4);
        list.add(scroll);
        if (headRow != null) {
            list.add(headRow);
        }
        if (footRow != null) {
            list.add(footRow);
        }
        list.addAll(buttons);
        list.add(closeButton);
        return list;
    }

    // ================================================================ 排版与绘制

    /** 外框、标题栏、底栏、关闭钮和按钮排的位置交给主题的弹窗版式，这里只把结果套到控件上。 */
    private void layout(float uiW, float uiH) {
        float[] wants = new float[buttons.size()];
        for (int i = 0; i < wants.length; i++) {
            wants[i] = buttons.get(i).preferredWidth();
        }
        float designW = themeWidths.getOrDefault(Ui.skin().id(), preferredWidth);
        DialogStrategy dl = Ui.skin().dialogLayout();
        DialogStrategy.Input in = new DialogStrategy.Input(uiW, uiH, designW,
                wants, innerW -> body.preferredHeight((float) innerW), UiCanvas.current().s(), leftButtons());
        DialogStrategy.Box bx = headRow == null && footRow == null
                ? dl.compute(in, context() != null, centeredShell(), bareHeader())
                : dl.compute(in, context() != null, centeredShell(), bareHeader(), footRow != null);
        box = bx;
        Rect p = bx.panel();
        px = p.x();
        py = p.y();
        pw = p.w();
        ph = p.h();
        set(closeButton, bx.close());
        set(scroll, bx.body());
        if (headRow != null) {
            set(headRow, dl.headerRow(bx));
        }
        if (footRow != null) {
            set(footRow, dl.footerRow(bx));
        }
        boolean hide = covered && Ui.skin().dialogLayout().hideCoveredButtons();
        for (int i = 0; i < buttons.size(); i++) {
            set(buttons.get(i), hide ? Rect.EMPTY : bx.buttons().get(i));
        }
    }

    /** 叠放时上层的按钮排压到下面那层外框上，按钮排后面垫一条底（四周各多 2）。 */
    private void paintButtonBacking(GuiGraphics g) {
        int c = Ui.skin().dialogLayout().stackedButtonBacking();
        Rect below = belowPanel;
        if (c == 0 || below == null || box == null || box.buttons().isEmpty()) {
            return;
        }
        Rect a = box.buttons().get(0);
        Rect z = box.buttons().get(box.buttons().size() - 1);
        float x0 = a.x() - 2f, y0 = a.y() - 2f, x1 = z.right() + 2f, y1 = a.bottom() + 2f;
        if (x1 <= below.x() || x0 >= below.right() || y1 <= below.y() || y0 >= below.bottom()) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            b.quad(b.snap(x0), b.snap(y0), b.snap(x1), b.snap(y1), c);
        }
    }

    /**
     * 放到 r 上；r 宽或高不大于 0（{@code Rect.EMPTY} 或被挤没了）表示这套主题没有这个控件，藏起来，
     * 点不中也 Tab 不到。可见性每帧按版式重写，弹窗要藏某个按钮就别把它放进按钮列表，别自己改 visible。
     */
    public static void set(SwWidget w, Rect r) {
        w.visible = r.w() > 0f && r.h() > 0f;
        w.bounds(r.x(), r.y(), r.w(), r.h());
    }

    /**
     * 按主题排好的版式画弹窗外壳：面板、底栏、标题栏、外边、标题栏装饰和标题字（遮罩、控件不在内）。
     * 保存框是整个界面而不是弹窗，外壳也走这里，换主题时和弹窗一起变。
     */
    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title) {
        paintShell(g, bx, title, null);
    }

    /**
     * 同上，标题前多画一个强调色小图标（保存框的徽标）；图标和标题一起算居中，标题区放不下时字照样截短。
     *
     * @param icon 为 null 时和不带图标的那个一样
     */
    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title, @Nullable UiIcon icon) {
        paintShell(g, bx, title, icon, false);
    }

    /** centered 为真时标题栏的底按选中态画（进度主题的确认框、输入框：凹槽里那块说明框缩进 7）。 */
    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title, @Nullable UiIcon icon,
                                  boolean centered) {
        paintShell(g, bx, title, icon, centered, false);
    }

    /** bare 为真时标题栏的底按不活动态画（进度主题的列表弹窗：行直接排在凹槽的方块背景上，不垫说明框）。 */
    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title, @Nullable UiIcon icon,
                                  boolean centered, boolean bare) {
        Rect p = bx.panel();
        Rect header = bx.header();
        Rect footer = bx.footer();
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.DIALOG, PartState.NORMAL, p.x(), p.y(), p.w(), p.h());
            if (footer.h() > 0f) {
                Ui.paint(b, Part.DIALOG_FOOTER, PartState.NORMAL, footer.x(), footer.y(), footer.w(), footer.h());
            }
            if (header.h() > 0f) {
                PartState hs = centered ? PartState.NORMAL.withSelected(true) : PartState.NORMAL;
                Ui.paint(b, Part.DIALOG_HEADER, bare ? hs.withInactive(true) : hs,
                        header.x(), header.y(), header.w(), header.h());
            }
            Ui.paint(b, Part.DIALOG_EDGE, PartState.NORMAL, p.x(), p.y(), p.w(), p.h());
        }
        if (header.h() > 0f) {
            UiDecor.titleBarGrain(g, header.x(), header.y(), header.w(), header.h());
        }
        try (UiBatch b = UiBatch.begin(g)) {
            Rect t = bx.title();
            float iconW = icon == null ? 0f : UiTheme.ICON + UiTheme.S2;
            float tx = t.x();
            if (bx.titleCentered()) {
                tx += Math.max(0f, (t.w() - iconW - UiText.width(title, TextRole.TITLE)) / 2f);
            }
            if (icon != null) {
                b.icon(icon, tx, t.y() + (t.h() - UiTheme.ICON) / 2f, UiTheme.ICON, Ui.palette().accent());
                tx += iconW;
            }
            b.textEllipsized(title, tx, UiText.centerY(t.y(), t.h(), TextRole.TITLE), t.w() - (tx - t.x()),
                    TextRole.TITLE, Ui.text(Tone.TITLE, Surface.CHROME));
        }
    }

    /**
     * 标题下那一行上下文（「结构名 · 用途」），选群系、选维度、选表、选结构集这几个窗口给；没有是 null。
     * 只有给了上下文行位置的主题（经典菜单）才画。
     */
    @Nullable
    protected Component context() {
        return null;
    }

    /** 正文不给滚动条留位、真放不下才让（只有进度主题看这个）。默认跟着 {@link #bareWell()}。 */
    protected boolean fillsWidth() {
        return bareWell();
    }

    /** 凹槽里不垫说明框（只有进度主题看这个）。 */
    protected boolean bareWell() {
        return false;
    }

    /** 正文很短的确认框、单行输入：整屏主题把标题、正文、按钮一起竖直居中。 */
    protected boolean centeredShell() {
        return false;
    }

    /** 正文顶上没有搜索行之类的控件：整屏主题的标题区矮一截。 */
    protected boolean bareHeader() {
        return false;
    }

    private void paintContext(GuiGraphics g) {
        Component ctx = context();
        Rect r = ctx == null || box == null ? Rect.EMPTY : Ui.skin().dialogLayout().contextLine(box);
        if (r.isEmpty()) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            net.minecraft.util.FormattedCharSequence seq = UiText.ellipsize(ctx, r.w(), TextRole.BODY);
            float tw = UiText.width(seq, TextRole.BODY);
            b.text(seq, (float) Math.floor(r.x() + (r.w() - tw) / 2f), r.y(), TextRole.BODY,
                    Ui.style(Tone.HINT, pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME));
        }
    }

    /** 画遮罩和面板；淡出结束返回 false。 */
    boolean render(GuiGraphics g, float uiW, float uiH, float mx, float my, float pt) {
        float a = appear.value();
        if (closing && !appear.running() && a <= 0.001f) {
            return false;
        }
        layout(uiW, uiH);
        float scrimA = closing ? a : Math.min(1f, a * 1.25f);
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.SCRIM, PartState.NORMAL.withSelectT(scrimA), 0f, 0f, uiW, uiH);
        }
        float scale = 0.96f + 0.04f * a;
        float cx = px + pw / 2f;
        float cy = py + ph / 2f;
        g.pose().pushPose();
        g.pose().translate(cx, cy, 10f);
        g.pose().scale(scale, scale, 1f);
        g.pose().translate(-cx, -cy, 0f);
        Opacity.push(a);
        try {
            paintButtonBacking(g);
            paintShell(g, box, title, null, centeredShell(), bareWell());
            paintContext(g);
            for (SwWidget w : parts()) {
                w.renderSw(g, mx, my, pt);
            }
        } finally {
            Opacity.pop();
            g.pose().popPose();
        }
        return true;
    }

    boolean contains(float mx, float my) {
        return mx >= px && my >= py && mx < px + pw && my < py + ph;
    }

    // ================================================================ 事件

    /** 返回接住这次按下的控件（焦点用）；点在面板外什么都不做（模态框不因点外面关闭）。 */
    @Nullable
    SwWidget mouseClicked(float mx, float my, int button) {
        captured = null;
        List<SwWidget> ps = parts();
        for (int i = ps.size() - 1; i >= 0; i--) {
            SwWidget w = ps.get(i);
            if (w.visible && w.mouseClicked(mx, my, button)) {
                captured = w;
                return w;
            }
        }
        return null;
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
        return scroll.contains(mx, my) && scroll.mouseScrolled(mx, my, delta);
    }
}
