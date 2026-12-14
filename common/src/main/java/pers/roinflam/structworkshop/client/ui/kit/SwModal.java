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

public abstract class SwModal {

    private Component title;
    private final float preferredWidth;
    @Nullable
    private SwScreen screen;
    private SwPanel body;
    private SwScrollView scroll;
    private SwIconButton closeButton;
    private List<SwButton> buttons = List.of();
    private DialogStrategy.Box box;

    private final Anim appear = new Anim(0f);
    private boolean closing;

    private float px;
    private float py;
    private float pw;
    private float ph;
    @Nullable
    private SwWidget captured;
    @Nullable
    private SwWidget openFocus;
    @Nullable
    private SwWidget headRow;
    @Nullable
    private SwWidget footRow;

    protected SwModal(Component title, float preferredWidth) {
        this.title = title;
        this.preferredWidth = preferredWidth;
    }

    private final java.util.EnumMap<pers.roinflam.structworkshop.client.ui.theme.UiThemeId, Float> themeWidths =
            new java.util.EnumMap<>(pers.roinflam.structworkshop.client.ui.theme.UiThemeId.class);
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

    protected abstract void buildBody(SwPanel body);

    protected abstract List<SwButton> buildButtons();

    protected int leftButtons() {
        return 0;
    }

    // buildBody 时控件还没挂到界面上，直接 focus() 只会有光标、按键进不去，所以等挂好再由界面交焦点。
    protected final void focusOnOpen(SwWidget w) {
        openFocus = w;
    }

    // 只有给了这两个位置的主题（经典菜单）才该调；别的主题拿到的位置是空的，控件会被藏起来。
    protected final void chromeRows(@Nullable SwWidget head, @Nullable SwWidget foot) {
        headRow = head;
        footRow = foot;
    }

    protected boolean onEnter() {
        return false;
    }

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

    // r 宽或高不大于 0 表示这套主题没有这个控件，会被藏起来；可见性每帧按版式重写，别自己改 visible。
    public static void set(SwWidget w, Rect r) {
        w.visible = r.w() > 0f && r.h() > 0f;
        w.bounds(r.x(), r.y(), r.w(), r.h());
    }

    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title) {
        paintShell(g, bx, title, null);
    }

    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title, @Nullable UiIcon icon) {
        paintShell(g, bx, title, icon, false);
    }

    public static void paintShell(GuiGraphics g, DialogStrategy.Box bx, Component title, @Nullable UiIcon icon,
                                  boolean centered) {
        paintShell(g, bx, title, icon, centered, false);
    }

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

    @Nullable
    protected Component context() {
        return null;
    }

    protected boolean fillsWidth() {
        return bareWell();
    }

    protected boolean bareWell() {
        return false;
    }

    protected boolean centeredShell() {
        return false;
    }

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
