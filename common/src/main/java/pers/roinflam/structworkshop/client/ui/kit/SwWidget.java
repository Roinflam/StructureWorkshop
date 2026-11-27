package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * 本模组所有控件的基类：位置、尺寸用浮点的界面像素存（{@link #fx()} 等），同时同步给原版 AbstractWidget 的整数坐标，
 * 原版的旁白照常能用。
 *
 * <p><b>事件</b>：SwScreen 把鼠标坐标换成界面像素后交下来。按下时先问子控件（{@link #swChildren()}，后加的在上面），
 * 谁接住了，这次按下之后的拖动和松开都交给它；没有子控件接住才轮到自己（{@link #onMouseDown}）。
 * 可点击的控件（{@link #clickable()}）在<b>松开</b>且鼠标还在控件上时才算点击、调 {@link #onClick}：
 * 这样外层的滚动视图在拖动超过 4 px 时能把这次按下作废（{@link #cancelPress()}），手机上拖着翻列表不会误点。
 *
 * <p><b>容器</b>：重写 {@link #swChildren()} 返回子控件，并在 {@link #draw} 里画它们（{@link #renderSw}）。
 * 界面、父控件、焦点、Tab 顺序、悬停提示都会顺着这棵树走。
 */
public abstract class SwWidget extends AbstractWidget {
    /** 鼠标不在任何地方时传下去的坐标（被模态框、弹层挡住时用）。 */
    public static final float FAR = -1.0e6f;

    /** 哪些控件类自己处理拖动（重写了 mouseDragged 或 onDragged），外层滚动视图不抢它们的拖动。 */
    private static final ClassValue<Boolean> HANDLES_DRAG = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                Class<?> a = type.getMethod("mouseDragged", double.class, double.class, int.class, double.class,
                        double.class).getDeclaringClass();
                return (a != SwWidget.class && a != AbstractWidget.class) || findOnDrag(type) != SwWidget.class;
            } catch (NoSuchMethodException e) {
                return false;
            }
        }
    };

    private float fx;
    private float fy;
    private float fw;
    private float fh;
    private boolean readOnly;
    @Nullable
    private SwTooltip tooltip;
    @Nullable
    private Component help;
    @Nullable
    private Component error;
    @Nullable
    private SwScreen screen;
    @Nullable
    private SwWidget parent;

    /** 本次按下由哪个子控件接住（之后的拖动、松开都交给它）。 */
    @Nullable
    private SwWidget captured;
    /** 左键按在这个控件自己身上、还没松开。 */
    protected boolean pressed;
    /** 悬停渐变（τ = 45 ms，和帧率无关）。 */
    private final Smooth hoverFade = new Smooth(45f, 0f);
    /** 按下渐变。 */
    private final Smooth pressFade = new Smooth(45f, 0f);

    /** 被 {@link SwNumberField#dragHandle} 指定为拖动标签时，拖它改的是哪个数字框。 */
    @Nullable
    SwNumberField dragTarget;
    private boolean labelDragging;

    protected SwWidget(Component message) {
        super(0, 0, 0, 0, message);
    }

    private static Class<?> findOnDrag(Class<?> type) {
        for (Class<?> c = type; c != null && c != SwWidget.class; c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod("onDragged", double.class, double.class, double.class, double.class);
                return c;
            } catch (NoSuchMethodException ignored) {
                // 往父类找
            }
        }
        return SwWidget.class;
    }

    // ================================================================ 树：界面、父控件、子控件

    /** 所在的界面（addSw / 放进 SwPanel 时设好）；预览这类控件要 setCursor、开弹层时用。 */
    @Nullable
    public SwScreen screen() {
        return screen;
    }

    /** 父控件（顶层控件、模态框 / 弹层的直接内容为 null）。 */
    @Nullable
    public SwWidget parent() {
        return parent;
    }

    /** 子控件，后面的画在上面、先收到鼠标。容器类重写它。 */
    public List<SwWidget> swChildren() {
        return List.of();
    }

    /** 由 SwScreen / 容器在加入、移出时调用：把界面传给自己和整棵子树。 */
    void attachScreen(@Nullable SwScreen screen) {
        this.screen = screen;
        for (SwWidget c : swChildren()) {
            c.parent = this;
            c.attachScreen(screen);
        }
    }

    /** 容器加子控件时调用：认领它（设父控件、传界面）。 */
    protected final void adopt(SwWidget child) {
        child.parent = this;
        child.attachScreen(screen);
    }

    /** 容器移除子控件时调用。 */
    protected final void disown(SwWidget child) {
        if (child.parent == this) {
            child.parent = null;
        }
        if (captured == child) {
            captured = null;
        }
        child.attachScreen(null);
    }

    void setParent(@Nullable SwWidget parent) {
        this.parent = parent;
    }

    // ================================================================ 位置与状态

    public SwWidget bounds(float x, float y, float w, float h) {
        this.fx = x;
        this.fy = y;
        this.fw = w;
        this.fh = h;
        setX(Math.round(x));
        setY(Math.round(y));
        setWidth(Math.max(0, Math.round(w)));
        // 1.20.1 原版没有 setHeight（是 Forge 补的），它本来就只写这个字段
        this.height = Math.max(0, Math.round(h));
        return this;
    }

    public float fx() {
        return fx;
    }

    public float fy() {
        return fy;
    }

    public float fw() {
        return fw;
    }

    public float fh() {
        return fh;
    }

    /** (x, y) 是否落在控件矩形里（界面像素）。 */
    public boolean contains(double x, double y) {
        return x >= fx && y >= fy && x < fx + fw && y < fy + fh;
    }

    public SwWidget enabled(boolean v) {
        this.active = v;
        return this;
    }

    public boolean enabled() {
        return this.active;
    }

    public SwWidget readOnly(boolean v) {
        this.readOnly = v;
        return this;
    }

    public boolean readOnly() {
        return readOnly;
    }

    /** 能不能操作：启用且不是只读。 */
    public boolean interactive() {
        return active && !readOnly && visible;
    }

    public SwWidget tooltip(@Nullable SwTooltip t) {
        this.tooltip = t;
        return this;
    }

    @Nullable
    public SwTooltip tooltip() {
        return tooltip;
    }

    public SwWidget help(@Nullable Component helpText) {
        this.help = helpText;
        return this;
    }

    @Nullable
    public Component help() {
        return help;
    }

    public SwWidget error(@Nullable Component error) {
        this.error = error;
        return this;
    }

    @Nullable
    public Component error() {
        return error;
    }

    /** 给定宽度下想要多高（容器排版用）；默认一个标准控件高。 */
    public float preferredHeight(float width) {
        return Ui.metrics().buttonH();
    }

    /** 内容需要的宽度（按钮、分段这类按内容定宽的控件重写）；0 表示随容器。 */
    public float preferredWidth() {
        return 0f;
    }

    // ================================================================ 绘制

    /** 控件自己的绘制；坐标是界面像素。 */
    protected abstract void draw(GuiGraphics g, float mx, float my, float pt);

    /** 禁用时整体乘的不透明度，默认取主题的 disabledAlpha。 */
    protected float disabledAlpha() {
        return Ui.palette().disabledAlpha();
    }

    /**
     * 画这个控件（容器画子控件也调它）：按浮点坐标算悬停，禁用时整体透明度乘主题的 disabledAlpha（工坊 0.4），
     * 悬停时把提示和光标报给界面（先报再画，子控件画的时候会覆盖父控件报的）。
     */
    public void renderSw(GuiGraphics g, float mx, float my, float pt) {
        if (!visible) {
            return;
        }
        boolean inside = contains(mx, my);
        this.isHovered = inside;
        SwScreen s = screen;
        if (inside && s != null) {
            if (tooltip != null) {
                s.offerTooltip(this, tooltip);
            }
            Cursor c = hoverCursor(mx, my);
            if (c != null) {
                s.setCursor(c);
            }
        }
        boolean dim = !active;
        if (dim) {
            Opacity.push(disabledAlpha());
        }
        try {
            draw(g, mx, my, pt);
        } finally {
            if (dim) {
                Opacity.pop();
            }
        }
    }

    @Override
    protected final void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        draw(g, mouseX, mouseY, partialTick);
    }

    /** 悬停渐变量 0..1（禁用、只读时不响应悬停）。每帧调一次。 */
    protected float hoverAmount() {
        float v = hoverFade.update(isHovered && interactive() ? 1f : 0f);
        return demoHover >= 0f ? demoHover : v;
    }

    /** 按下渐变量 0..1。每帧调一次。 */
    protected float pressAmount() {
        float v = pressFade.update(pressed && isHovered ? 1f : 0f);
        return demoPress >= 0f ? demoPress : v;
    }

    /** 焦点环该不该画：有焦点、而且最近一次操作是键盘。 */
    protected boolean showFocusRing() {
        return demoFocusRing || (isFocused() && screen != null && screen.keyboardFocus());
    }

    /** 画成「有焦点」的样子（输入框的铜色描边、光标）：真有焦点，或者陈列页把它定格成焦点态。 */
    protected boolean focusedLook() {
        return isFocused() || demoFocused;
    }

    // 陈列页用：把控件定格在某个状态（悬停、按下、焦点），截图验收时不用真的去悬停
    private float demoHover = -1f;
    private float demoPress = -1f;
    private boolean demoFocusRing;
    private boolean demoFocused;

    /** 定格悬停 / 按下的程度（−1 = 不定格）、是否画焦点环、是否画成有焦点。只给控件陈列页用。 */
    SwWidget demoState(float hover, float press, boolean focusRing, boolean focused) {
        this.demoHover = hover;
        this.demoPress = press;
        this.demoFocusRing = focusRing;
        this.demoFocused = focused;
        return this;
    }

    /**
     * 交给主题画部件底时的状态：悬停、按下用真实状态（陈列页定格时按定格的量），过渡量给工坊做渐变，
     * 焦点 = 该画焦点环，禁用 = 控件没启用。
     */
    protected PartState partState(float hover, float press) {
        boolean h = demoHover >= 0f ? demoHover >= 0.5f : isHovered && interactive();
        boolean p = demoPress >= 0f ? demoPress >= 0.5f : pressed && isHovered;
        return PartState.of(h, p, hover, press, !active, showFocusRing(), false);
    }

    /** 主题按状态给字色（经典菜单）时，禁用的控件字换成禁用色；别的主题照传入的色，禁用靠整体变淡。 */
    protected int stateColor(int color) {
        return Ui.skin().stateText() && !interactive()
                ? Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.DISABLED) : color;
    }

    /** 让主题画键盘焦点的标记（工坊是外扩 2 物理像素的铜色环，设计 10.4）。 */
    protected void drawFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        Ui.paintFocus(b, part, x, y, w, h);
    }

    /** 鼠标在 (mx, my) 时想要的光标；null 表示不管（由下面的控件或界面决定）。 */
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        if (!interactive()) {
            return null;
        }
        if (dragTarget != null && inDragZone(mx, my)) {
            return Cursor.HRESIZE;
        }
        return clickable() ? Cursor.HAND : null;
    }

    // ================================================================ 鼠标

    /** 能不能点：为真时松开在控件上算一次点击，调 {@link #onClick}。 */
    protected boolean clickable() {
        return false;
    }

    /** 能不能拿键盘焦点（Tab 能停在它上面）。默认可点的控件都能。 */
    public boolean focusable() {
        return clickable() && interactive();
    }

    /**
     * 这次按下的拖动是不是自己要（滑条、文字选择、预览旋转）。为真时外层滚动视图不会把拖动抢走。
     * 默认看这个类有没有重写 mouseDragged / onDragged；容器转问接住按下的那个子控件。
     */
    public boolean capturesDrag() {
        if (captured != null) {
            return captured.capturesDrag();
        }
        if (labelDragging) {
            return true;
        }
        return HANDLES_DRAG.get(getClass());
    }

    /** 这次按下由哪个子控件接住（没有时为 null）。 */
    @Nullable
    SwWidget capturedChild() {
        return captured;
    }

    /** 外层把这次按下作废（开始拖动滚动了）：松开时不再算点击。 */
    public void cancelPress() {
        pressed = false;
        labelDragging = false;
        if (captured != null) {
            captured.cancelPress();
        }
    }

    @Override
    public boolean isMouseOver(double x, double y) {
        return visible && contains(x, y);
    }

    @Override
    protected boolean clicked(double x, double y) {
        return visible && active && contains(x, y);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!visible) {
            return false;
        }
        List<SwWidget> kids = swChildren();
        for (int i = kids.size() - 1; i >= 0; i--) {
            SwWidget c = kids.get(i);
            if (c.visible && c.mouseClicked(mx, my, button)) {
                captured = c;
                return true;
            }
        }
        captured = null;
        if (!contains(mx, my)) {
            return false;
        }
        if (!interactive()) {
            // 禁用的控件吞掉点击，免得落到下面的东西上
            return clickable() || dragTarget != null;
        }
        if (dragTarget != null && button == 0 && inDragZone(mx, my)) {
            labelDragging = true;
            dragTarget.beginLabelDrag(mx);
            return true;
        }
        return onMouseDown(mx, my, button);
    }

    /** 按在自己身上（子控件都没接）。默认：可点的控件左键记下按下。 */
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button == 0 && clickable()) {
            pressed = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (captured != null) {
            return captured.mouseDragged(mx, my, button, dx, dy);
        }
        if (labelDragging && dragTarget != null) {
            dragTarget.labelDrag(mx);
            return true;
        }
        return onDragged(mx, my, dx, dy);
    }

    /** 按下之后的拖动（子控件都没接时）。 */
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        return pressed;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (captured != null) {
            SwWidget c = captured;
            captured = null;
            return c.mouseReleased(mx, my, button);
        }
        if (labelDragging) {
            labelDragging = false;
            if (dragTarget != null) {
                dragTarget.endLabelDrag();
            }
            return true;
        }
        return onMouseUp(mx, my, button);
    }

    /** 松开（子控件都没接时）。默认：按下过、还在控件上就算一次点击。 */
    protected boolean onMouseUp(double mx, double my, int button) {
        if (pressed && button == 0) {
            pressed = false;
            if (contains(mx, my) && interactive()) {
                playPressSound();
                onClick(mx, my);
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        return mouseScrolled(mx, my, scrollY);
    }

    // 子控件之间只传竖向滚动，StructurePreview 覆盖的是这个三参版本
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (!visible) {
            return false;
        }
        List<SwWidget> kids = swChildren();
        for (int i = kids.size() - 1; i >= 0; i--) {
            SwWidget c = kids.get(i);
            if (c.visible && c.contains(mx, my) && c.mouseScrolled(mx, my, delta)) {
                return true;
            }
        }
        return contains(mx, my) && onScroll(mx, my, delta);
    }

    /** 滚轮（子控件都没接时）。 */
    protected boolean onScroll(double mx, double my, double delta) {
        return false;
    }

    /** 拖动标签区（{@link SwNumberField#dragHandle}）：默认整个控件；FieldRow 只算标签那一块。 */
    protected boolean inDragZone(double mx, double my) {
        return contains(mx, my);
    }

    // ================================================================ 键盘

    /** 有焦点时的按键。默认：可点的控件 Enter / Space 算一次点击。 */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (clickable() && interactive() && (key == 257 || key == 335 || key == 32)) {
            playPressSound();
            onClick(fx + fw / 2f, fy + fh / 2f);
            return true;
        }
        return false;
    }

    /** 有焦点时按 Esc 是不是只取消焦点（输入框这样做），而不是关界面。 */
    public boolean consumesEscapeAsBlur() {
        return false;
    }

    /** 每个客户端 tick 调一次（光标闪烁之类）；容器转给子控件。 */
    public void tickSw() {
        for (SwWidget c : swChildren()) {
            c.tickSw();
        }
    }

    // ================================================================ 声音与旁白

    /** 点击音效；默认不出声，按钮类重写成 {@link #playClickSound()}。列表行不出声。 */
    protected void playPressSound() {
    }

    /** 原版按钮的点击声，音量取原版的 0.6 倍（原版按钮是 0.25）。 */
    protected static void playClickSound() {
        Minecraft.getInstance().getSoundManager()
                .play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0f, 0.25f * 0.6f));
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager manager) {
        // 声音由 playPressSound 在松开时出
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
