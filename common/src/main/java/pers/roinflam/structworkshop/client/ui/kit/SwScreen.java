package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import com.mojang.blaze3d.platform.Window;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.core.SwClientConfig;

/**
 * 本模组界面的基类（设计 10.1）：isPauseScreen 一律 false；自己算界面倍数 s，render 开头 pose 缩放 f = s / guiScale，
 * 鼠标坐标先除以 f 再分发，所以控件拿到的全是界面像素。模态框、弹层、悬停提示、界面内提示条都挂在这里统一画、统一分发。
 *
 * <p>控件不进原版 Screen 的 children：原版按 GUI 坐标分发事件、按 GUI 坐标做 Tab 导航，和界面像素对不上，
 * 所以鼠标、键盘、焦点、Tab 顺序都在这里自己走一遍控件树。
 *
 * <p>z 分层：控件 0，弹层 300（压过原版物品数量文字的 200），模态遮罩 490 / 模态框 500（多层时每层再加 20），
 * 模态框里开的弹层压在那一层之上，悬停提示 700 往上，提示条 900 往上。
 */
public abstract class SwScreen extends Screen {
    private static final int KEY_ESC = GLFW.GLFW_KEY_ESCAPE;
    private static final int KEY_TAB = GLFW.GLFW_KEY_TAB;

    private final List<SwWidget> swWidgets = new ArrayList<>();
    private final Deque<SwModal> modals = new ArrayDeque<>();
    /** 已经关掉、还在淡出的模态框。 */
    private final List<SwModal> closingModals = new ArrayList<>();
    @Nullable
    private SwPopover popover;
    private final SwToastHost toasts = new SwToastHost();

    private UiCanvas canvas = UiCanvas.ofGame();
    private int layoutScale = -1;
    private int layoutFbW = -1;
    private int layoutFbH = -1;
    private float uiW = 1f;
    private float uiH = 1f;

    /** 这一帧控件请求的光标；帧末统一设。 */
    private Cursor cursor = Cursor.DEFAULT;
    @Nullable
    private SwWidget focused;
    private boolean keyboardFocus;

    /** 这次按下由谁接住（控件、模态框、弹层、提示条），之后的拖动和松开都交给它。 */
    @Nullable
    private Object captured;

    // 悬停提示
    @Nullable
    private Object offeredKey;
    @Nullable
    private SwTooltip offeredTip;
    @Nullable
    private float[] offeredAnchor;
    @Nullable
    private Object tipKey;
    private long tipSinceNs;
    private boolean tipSuppressed;

    private float lastMx = SwWidget.FAR;
    private float lastMy = SwWidget.FAR;

    protected SwScreen(Component title) {
        super(title);
    }

    @Override
    public final boolean isPauseScreen() {
        return false;
    }

    /** 界面坐标下的屏幕宽（按本界面的倍数 s 换算，不是原版 GUI 缩放下的 width）。 */
    public final float uiW() {
        return uiW;
    }

    /** 界面坐标下的屏幕高。 */
    public final float uiH() {
        return uiH;
    }

    protected final int uiScale() {
        return canvas.s();
    }

    /** 界面倍数上下文（s、f、guiScale）。 */
    public UiCanvas canvas() {
        return canvas;
    }

    /** init 和尺寸变化时调用，在里面 addSw 摆控件。 */
    protected abstract void buildLayout(float w, float h);

    /** 控件之前画的底和装饰。 */
    protected abstract void drawContent(GuiGraphics g, float mx, float my, float pt);

    /** 控件画完、弹层和模态框之前画的东西（拖动中的虚影之类），默认什么都不画。 */
    /** 最底下那层弹窗压着的界面外框（叠放时按钮排后面垫底用）；没有就是 null。 */
    @Nullable
    protected Rect backdropPanel() {
        return null;
    }

    protected void drawOverlay(GuiGraphics g, float mx, float my, float pt) {
    }

    /** 背后的遮罩：有世界时压暗，没有世界（标题界面开的）时铺不透明的窗口底色。 */
    protected void drawBackdrop(GuiGraphics g) {
        try (UiBatch b = UiBatch.begin(g)) {
            boolean world = minecraft != null && minecraft.level != null;
            Ui.paint(b, Part.SCREEN_BG, world ? Variant.DEFAULT : Variant.SECONDARY, PartState.NORMAL, 0f, 0f, uiW, uiH);
        }
    }

    // ================================================================ 缩放

    private UiCanvas computeCanvas() {
        Window w = Minecraft.getInstance().getWindow();
        int gs = (int) Math.max(1, Math.round(w.getGuiScale()));
        String setting;
        try {
            setting = SwClientConfig.UI_SCALE.get();
        } catch (RuntimeException e) {
            setting = "auto";
        }
        int s = LayoutMath.resolveScale(setting, w.getWidth(), w.getHeight(), gs);
        return UiCanvas.ofScale(s);
    }

    /**
     * 换了主题：关掉弹层，按新主题的版式和尺寸重建全部控件（走 {@link #init}）。界面状态在界面对象的字段里，
     * 不丢；控件里的滚动位置由子类在 {@link #buildLayout} 里从旧控件带到新控件。弹窗留在栈上（只有配置热改且没弹窗时才走到这里，
     * 主题对话框在调之前已经关了自己）。
     */
    public void rebuildForTheme() {
        closePopover();
        rebuildWidgets();
    }

    @Override
    protected void init() {
        // 关了界面期间配置热改记下的主题，这次打开时先换上，不用等第一帧再重建一遍
        Skins.applyPending(!modals.isEmpty());
        UiTheme.reloadAccent();
        canvas = computeCanvas();
        Window w = Minecraft.getInstance().getWindow();
        layoutScale = canvas.s();
        layoutFbW = w.getWidth();
        layoutFbH = w.getHeight();
        uiW = w.getWidth() / (float) canvas.s();
        uiH = w.getHeight() / (float) canvas.s();
        for (SwWidget sw : new ArrayList<>(swWidgets)) {
            sw.attachScreen(null);
        }
        swWidgets.clear();
        setSwFocus(null);
        captured = null;
        closePopover();
        UiCanvas old = UiCanvas.enter(canvas);
        try {
            buildLayout(uiW, uiH);
        } finally {
            UiCanvas.restore(old);
        }
    }

    /** 当前鼠标位置（界面像素），由窗口坐标直接换算，不经过 GUI 坐标的取整。 */
    private float[] mouseUi() {
        Minecraft mc = Minecraft.getInstance();
        Window w = mc.getWindow();
        double sx = w.getScreenWidth() > 0 ? (double) w.getWidth() / w.getScreenWidth() : 1.0;
        double sy = w.getScreenHeight() > 0 ? (double) w.getHeight() / w.getScreenHeight() : 1.0;
        return new float[] {(float) (mc.mouseHandler.xpos() * sx / canvas.s()),
                (float) (mc.mouseHandler.ypos() * sy / canvas.s())};
    }

    private float toUi(double gui) {
        return (float) (gui / canvas.f());
    }

    // ================================================================ 控件

    protected <W extends SwWidget> W addSw(W widget) {
        widget.setParent(null);
        widget.attachScreen(this);
        swWidgets.add(widget);
        return widget;
    }

    protected void removeSw(SwWidget widget) {
        if (swWidgets.remove(widget)) {
            if (isInTree(focused, widget)) {
                setSwFocus(null);
            }
            if (captured == widget) {
                captured = null;
            }
            widget.attachScreen(null);
        }
    }

    protected void clearSw() {
        for (SwWidget w : new ArrayList<>(swWidgets)) {
            removeSw(w);
        }
    }

    /** 顶层控件（只读）。 */
    protected List<SwWidget> swWidgets() {
        return java.util.Collections.unmodifiableList(swWidgets);
    }

    private static boolean isInTree(@Nullable SwWidget w, SwWidget root) {
        for (SwWidget p = w; p != null; p = p.parent()) {
            if (p == root) {
                return true;
            }
        }
        return false;
    }

    // ================================================================ 模态框与弹层

    public void pushModal(SwModal modal) {
        closePopover();
        // 先清掉底下界面的焦点再挂模态框：模态框挂上时可能要把焦点交给自己的输入框
        setSwFocus(null);
        captured = null;
        tipKey = null;
        modals.push(modal);
        modal.attach(this);
    }

    /** 关掉最上面的模态框；没有就什么都不做。 */
    public void popModal() {
        SwModal top = modals.peek();
        if (top != null) {
            removeModal(top);
        }
    }

    @Nullable
    public SwModal topModal() {
        return modals.peek();
    }

    /**
     * 这个界面开着时配置热改的主题要不要等关了再换。有弹窗时一律等（规格 6.4 第 7 条）；
     * 本身就是一张表单的界面（保存框）覆盖成 true，免得重建时丢掉输入框的焦点、光标和输入法状态。
     */
    protected boolean defersThemeSwitch() {
        return false;
    }

    /** 现在换主题要不要等：开着弹窗，或界面本身要求等。 */
    public boolean holdsThemeSwitch() {
        return !modals.isEmpty() || defersThemeSwitch();
    }

    /** 由 SwModal.close 调用：把这个模态框从栈里去掉（不一定在栈顶），并让它淡出。 */
    void removeModal(SwModal modal) {
        if (modals.remove(modal)) {
            closePopover();
            if (captured == modal) {
                captured = null;
            }
            setSwFocus(null);
            modal.beginClose();
            closingModals.add(modal);
            modal.detach();
        }
    }

    public void showPopover(SwPopover p) {
        closePopover();
        popover = p;
        p.attach(this);
    }

    public void closePopover() {
        SwPopover old = popover;
        popover = null;
        if (old != null) {
            if (captured == old) {
                captured = null;
            }
            if (focused != null && old.owns(focused)) {
                setSwFocus(null);
            }
            old.detach();
        }
    }

    @Nullable
    protected SwPopover currentPopover() {
        return popover;
    }

    public SwToastHost toasts() {
        return toasts;
    }

    // ================================================================ 光标、焦点、提示

    public void setCursor(Cursor cursor) {
        this.cursor = cursor;
    }

    /** 这一帧请求的光标形状。 */
    public Cursor cursor() {
        return cursor;
    }

    /** 最近一次操作是不是键盘（焦点环只在键盘操作后画）。 */
    public boolean keyboardFocus() {
        return keyboardFocus;
    }

    /** 当前拿着键盘焦点的控件。 */
    @Nullable
    public SwWidget focusedWidget() {
        return focused;
    }

    /** 把焦点交给某个控件（null = 谁都不要）。 */
    public void setSwFocus(@Nullable SwWidget w) {
        if (focused == w) {
            return;
        }
        SwWidget old = focused;
        focused = w;
        if (old != null) {
            old.setFocused(false);
        }
        if (w != null) {
            w.setFocused(true);
        }
        syncIme();
    }

    /** 焦点在文字输入框上时要系统输入法（中文），别的时候不要（数字框、快捷键）。 */
    private void syncIme() {
        ImeBridge.want(focused != null && focused.isFocused()
                && (focused instanceof SwTextField || focused instanceof SwTextArea));
    }

    /** 控件悬停时报提示（后报的盖掉先报的，所以最里层的控件说了算）；key 用来判断「是不是还悬停在同一个东西上」。 */
    public void offerTooltip(Object key, SwTooltip tip) {
        offeredKey = key;
        offeredTip = tip;
        offeredAnchor = null;
    }

    /** 同上，提示锚在一个矩形（界面像素）上方，「?」图标用。 */
    public void offerTooltip(Object key, SwTooltip tip, float ax, float ay, float aw, float ah) {
        offeredKey = key;
        offeredTip = tip;
        offeredAnchor = new float[] {ax, ay, aw, ah};
    }

    // ================================================================ 关闭

    /** 控件没处理的按键才轮到这里；返回 true 表示吃掉。 */
    protected boolean onShortcut(int key, int scan, int mods) {
        return false;
    }

    /** 关界面前的钩子，返回 true 表示已接管（例如先问「放弃修改？」，确认后自己再调 doClose）。 */
    protected boolean beforeClose(Runnable doClose) {
        return false;
    }

    @Override
    public void onClose() {
        if (!beforeClose(super::onClose)) {
            super.onClose();
        }
    }

    @Override
    public void removed() {
        Cursors.reset();
        // 开着弹窗时热改记下的主题，界面直接关了（没等弹窗关）也换上；不用重建，下次打开按新主题建
        Skins.applyPending(false);
        super.removed();
    }

    // ================================================================ 绘制

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        Opacity.reset();
        UiBatch.abandonLeftover();
        UiCanvas.resetScissors();
        UiCanvas fresh = computeCanvas();
        Window win = Minecraft.getInstance().getWindow();
        // 配置热改时开着弹窗没换的主题，弹窗都关了在这一帧换上（规格 6.4 第 7 步）
        if (Skins.applyPending(holdsThemeSwitch())) {
            ThemeSwitcher.logPendingApplied();
            rebuildForTheme();
        } else if (fresh.s() != layoutScale || win.getWidth() != layoutFbW || win.getHeight() != layoutFbH) {
            rebuildWidgets();
        } else {
            canvas = fresh;
        }
        UiCanvas old = UiCanvas.enter(canvas);
        g.pose().pushPose();
        try {
            float f = canvas.f();
            g.pose().scale(f, f, 1f);
            float[] m = mouseUi();
            float mx = m[0];
            float my = m[1];
            lastMx = mx;
            lastMy = my;
            cursor = Cursor.DEFAULT;
            offeredKey = null;
            offeredTip = null;
            offeredAnchor = null;

            drawBackdrop(g);
            boolean blocked = !modals.isEmpty();
            boolean overPopover = popover != null && popover.contains(mx, my);
            boolean overToast = toasts.contains(mx, my, uiW, uiH);
            float wmx = blocked || overPopover || overToast ? SwWidget.FAR : mx;
            float wmy = blocked || overPopover || overToast ? SwWidget.FAR : my;
            drawContent(g, wmx, wmy, pt);
            for (SwWidget w : swWidgets) {
                w.renderSw(g, wmx, wmy, pt);
            }
            drawOverlay(g, wmx, wmy, pt);

            // 模态框：从底到顶
            int layer = 0;
            List<SwModal> stack = new ArrayList<>(modals);
            java.util.Collections.reverse(stack);
            SwModal below = null;
            for (SwModal md : stack) {
                boolean top = md == modals.peek();
                md.stacking(!top, below, below == null ? backdropPanel() : null);
                below = md;
                float z = UiTheme.Z_MODAL_SCRIM + 20f * layer;
                g.pose().pushPose();
                g.pose().translate(0f, 0f, z);
                boolean live = top && !overPopover && !overToast;
                md.render(g, uiW, uiH, live ? mx : SwWidget.FAR, live ? my : SwWidget.FAR, pt);
                g.pose().popPose();
                layer++;
            }
            for (Iterator<SwModal> it = closingModals.iterator(); it.hasNext(); ) {
                SwModal md = it.next();
                g.pose().pushPose();
                g.pose().translate(0f, 0f, UiTheme.Z_MODAL_SCRIM + 20f * layer);
                if (!md.render(g, uiW, uiH, SwWidget.FAR, SwWidget.FAR, pt)) {
                    it.remove();
                }
                g.pose().popPose();
            }

            if (popover != null) {
                // 弹层开着时底下控件报的提示不要了（悬停在「…」上打开菜单，「更多」会盖在菜单上）；弹层里的控件照常报
                offeredKey = null;
                offeredTip = null;
                offeredAnchor = null;
                float z = modals.isEmpty() ? UiTheme.Z_POPOVER : UiTheme.Z_MODAL + 20f * modals.size() + 10f;
                g.pose().pushPose();
                g.pose().translate(0f, 0f, z);
                popover.render(g, uiW, uiH, overToast ? SwWidget.FAR : mx, overToast ? SwWidget.FAR : my, pt);
                g.pose().popPose();
            }

            drawTooltip(g, mx, my);

            g.pose().pushPose();
            g.pose().translate(0f, 0f, UiTheme.Z_TOAST + 20f * (modals.size() + 1));
            toasts.render(g, uiW, uiH, mx, my);
            g.pose().popPose();
        } finally {
            g.pose().popPose();
            UiCanvas.restore(old);
            UiCanvas.resetScissors();
        }
        Cursors.apply(cursor);
    }

    private void drawTooltip(GuiGraphics g, float mx, float my) {
        if (offeredKey == null || offeredTip == null) {
            tipKey = null;
            tipSuppressed = false;
            return;
        }
        long now = System.nanoTime();
        if (!offeredKey.equals(tipKey)) {
            tipKey = offeredKey;
            tipSinceNs = now;
            tipSuppressed = false;
        }
        if (tipSuppressed) {
            return;
        }
        int delay;
        try {
            delay = SwClientConfig.UI_TOOLTIP_DELAY_MS.get();
        } catch (RuntimeException e) {
            delay = 450;
        }
        float shownMs = (now - tipSinceNs) / 1_000_000f - delay;
        if (shownMs < 0f) {
            return;
        }
        float alpha = LayoutMath.instantMotion() ? 1f : Math.min(1f, shownMs / 100f);
        g.pose().pushPose();
        g.pose().translate(0f, 0f, UiTheme.Z_TOOLTIP + 20f * (modals.size() + 1));
        TooltipPainter.draw(g, offeredTip, mx, my, offeredAnchor, uiW, uiH, alpha);
        g.pose().popPose();
    }

    // ================================================================ 鼠标

    @Override
    public void mouseMoved(double gx, double gy) {
        // 悬停由 render 按真实鼠标位置算，这里不用做什么
    }

    @Override
    public boolean mouseClicked(double gx, double gy, int button) {
        float mx = toUi(gx);
        float my = toUi(gy);
        keyboardFocus = false;
        tipSuppressed = true;
        captured = null;
        if (toasts.mouseClicked(mx, my, button, uiW, uiH)) {
            captured = toasts;
            return true;
        }
        SwModal before = modals.peek();
        if (popover != null) {
            if (popover.contains(mx, my)) {
                captured = popover;
                SwWidget hit = popover.mouseClicked(mx, my, button);
                focusAfterClick(hit, before);
                return true;
            }
            // 点弹层外面：关掉弹层，这次点击不再往下传
            closePopover();
            return true;
        }
        SwModal top = modals.peek();
        if (top != null) {
            captured = top;
            SwWidget hit = top.mouseClicked(mx, my, button);
            focusAfterClick(hit, before);
            return true;
        }
        for (int i = swWidgets.size() - 1; i >= 0; i--) {
            SwWidget w = swWidgets.get(i);
            if (w.visible && w.mouseClicked(mx, my, button)) {
                captured = w;
                focusAfterClick(w, before);
                return true;
            }
        }
        setSwFocus(null);
        return false;
    }

    /**
     * 点完之后把焦点交给接住这次按下的最里层、能拿焦点的控件；都不能拿就清掉焦点。
     * 这次点击打开了新的模态框（下拉框选「新建分类…」、「添加」按钮弹输入框）时不动：焦点已经交给模态框里的输入框了。
     */
    private void focusAfterClick(@Nullable SwWidget hit, @Nullable SwModal modalBefore) {
        if (modals.peek() != modalBefore) {
            return;
        }
        SwWidget best = null;
        for (SwWidget w = hit; w != null; w = w.capturedChild()) {
            if (w.focusable()) {
                best = w;
            }
        }
        setSwFocus(best);
    }

    @Override
    public boolean mouseDragged(double gx, double gy, int button, double dgx, double dgy) {
        float mx = toUi(gx);
        float my = toUi(gy);
        float dx = toUi(dgx);
        float dy = toUi(dgy);
        Object c = captured;
        if (c instanceof SwWidget w) {
            return w.mouseDragged(mx, my, button, dx, dy);
        }
        if (c instanceof SwModal md) {
            return md.mouseDragged(mx, my, button, dx, dy);
        }
        if (c instanceof SwPopover p) {
            return p.mouseDragged(mx, my, button, dx, dy);
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double gx, double gy, int button) {
        float mx = toUi(gx);
        float my = toUi(gy);
        Object c = captured;
        captured = null;
        if (c instanceof SwWidget w) {
            return w.mouseReleased(mx, my, button);
        }
        if (c instanceof SwModal md) {
            return md.mouseReleased(mx, my, button);
        }
        if (c instanceof SwPopover p) {
            return p.mouseReleased(mx, my, button);
        }
        if (c == toasts) {
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double gx, double gy, double scrollX, double delta) {
        float mx = toUi(gx);
        float my = toUi(gy);
        tipSuppressed = true;
        if (popover != null) {
            if (popover.contains(mx, my)) {
                popover.mouseScrolled(mx, my, delta);
            }
            return true;
        }
        SwModal top = modals.peek();
        if (top != null) {
            top.mouseScrolled(mx, my, delta);
            return true;
        }
        for (int i = swWidgets.size() - 1; i >= 0; i--) {
            SwWidget w = swWidgets.get(i);
            if (w.visible && w.contains(mx, my) && w.mouseScrolled(mx, my, delta)) {
                return true;
            }
        }
        return false;
    }

    // ================================================================ 键盘

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == KEY_TAB) {
            keyboardFocus = true;
            cycleFocus((mods & GLFW.GLFW_MOD_SHIFT) == 0);
            return true;
        }
        if (focused != null && focused.keyPressed(key, scan, mods)) {
            if (key != GLFW.GLFW_KEY_ENTER && key != GLFW.GLFW_KEY_KP_ENTER) {
                keyboardFocus = keyboardFocus || isNavKey(key);
            }
            return true;
        }
        if (popover != null) {
            if (popover.keyPressed(key, scan, mods)) {
                return true;
            }
            if (key == KEY_ESC) {
                closePopover();
                return true;
            }
        }
        SwModal top = modals.peek();
        if (top != null) {
            if (key == KEY_ESC) {
                top.handleEscape();
            } else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                top.handleEnter();
            }
            return true;
        }
        if (onShortcut(key, scan, mods)) {
            return true;
        }
        if (key == KEY_ESC && shouldCloseOnEsc()) {
            if (focused != null && focused.consumesEscapeAsBlur()) {
                setSwFocus(null);
                return true;
            }
            onClose();
            return true;
        }
        return false;
    }

    private static boolean isNavKey(int key) {
        return key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_LEFT
                || key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_END;
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (focused != null) {
            return focused.keyReleased(key, scan, mods);
        }
        return false;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (focused != null && focused.charTyped(c, mods)) {
            return true;
        }
        if (popover != null) {
            return popover.charTyped(c, mods);
        }
        return false;
    }

    /** Tab / Shift+Tab：在当前这一层（最上面的模态框，或者整个界面）里按树的顺序找下一个能拿焦点的控件。 */
    private void cycleFocus(boolean forward) {
        List<SwWidget> order = new ArrayList<>();
        SwModal top = modals.peek();
        if (popover != null) {
            popover.collectFocusables(order);
        } else if (top != null) {
            top.collectFocusables(order);
        } else {
            for (SwWidget w : swWidgets) {
                collectFocusables(w, order);
            }
        }
        if (order.isEmpty()) {
            return;
        }
        int i = focused == null ? -1 : order.indexOf(focused);
        int next;
        if (i < 0) {
            next = forward ? 0 : order.size() - 1;
        } else {
            next = Math.floorMod(i + (forward ? 1 : -1), order.size());
        }
        SwWidget w = order.get(next);
        setSwFocus(w);
        SwScrollView sv = SwScrollView.enclosing(w);
        if (sv != null) {
            sv.ensureVisible(w, true);
        }
    }

    static void collectFocusables(SwWidget w, List<SwWidget> out) {
        if (!w.visible) {
            return;
        }
        if (w.focusable()) {
            out.add(w);
        }
        for (SwWidget c : w.swChildren()) {
            collectFocusables(c, out);
        }
    }

    @Override
    public void tick() {
        syncIme();
        for (SwWidget w : swWidgets) {
            w.tickSw();
        }
        for (SwModal md : modals) {
            md.tick();
        }
        if (popover != null) {
            popover.tick();
        }
    }

    /** 最近一帧的鼠标位置（界面像素）。 */
    public float mouseX() {
        return lastMx;
    }

    public float mouseY() {
        return lastMy;
    }
}
