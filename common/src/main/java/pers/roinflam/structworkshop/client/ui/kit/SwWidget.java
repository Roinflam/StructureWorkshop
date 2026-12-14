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

// 可点击的控件在松开且鼠标还在控件上时才算点击：外层滚动视图拖动超过 4 px 时能把这次按下作废（cancelPress()），拖着翻列表不会误点。
// 位置、尺寸用浮点界面像素存，同时同步给原版 AbstractWidget 的整数坐标，旁白照常能用。
public abstract class SwWidget extends AbstractWidget {
    public static final float FAR = -1.0e6f;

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

    @Nullable
    private SwWidget captured;
    protected boolean pressed;
    private final Smooth hoverFade = new Smooth(45f, 0f);
    private final Smooth pressFade = new Smooth(45f, 0f);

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
            }
        }
        return SwWidget.class;
    }

    @Nullable
    public SwScreen screen() {
        return screen;
    }

    @Nullable
    public SwWidget parent() {
        return parent;
    }

    public List<SwWidget> swChildren() {
        return List.of();
    }

    void attachScreen(@Nullable SwScreen screen) {
        this.screen = screen;
        for (SwWidget c : swChildren()) {
            c.parent = this;
            c.attachScreen(screen);
        }
    }

    protected final void adopt(SwWidget child) {
        child.parent = this;
        child.attachScreen(screen);
    }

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

    public SwWidget bounds(float x, float y, float w, float h) {
        this.fx = x;
        this.fy = y;
        this.fw = w;
        this.fh = h;
        setX(Math.round(x));
        setY(Math.round(y));
        setWidth(Math.max(0, Math.round(w)));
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

    public float preferredHeight(float width) {
        return Ui.metrics().buttonH();
    }

    public float preferredWidth() {
        return 0f;
    }

    protected abstract void draw(GuiGraphics g, float mx, float my, float pt);

    protected float disabledAlpha() {
        return Ui.palette().disabledAlpha();
    }

    // 悬停时先把提示和光标报给界面再画，子控件画的时候会覆盖父控件报的。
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

    protected float hoverAmount() {
        float v = hoverFade.update(isHovered && interactive() ? 1f : 0f);
        return demoHover >= 0f ? demoHover : v;
    }

    protected float pressAmount() {
        float v = pressFade.update(pressed && isHovered ? 1f : 0f);
        return demoPress >= 0f ? demoPress : v;
    }

    protected boolean showFocusRing() {
        return demoFocusRing || (isFocused() && screen != null && screen.keyboardFocus());
    }

    protected boolean focusedLook() {
        return isFocused() || demoFocused;
    }

    private float demoHover = -1f;
    private float demoPress = -1f;
    private boolean demoFocusRing;
    private boolean demoFocused;

    SwWidget demoState(float hover, float press, boolean focusRing, boolean focused) {
        this.demoHover = hover;
        this.demoPress = press;
        this.demoFocusRing = focusRing;
        this.demoFocused = focused;
        return this;
    }

    protected PartState partState(float hover, float press) {
        boolean h = demoHover >= 0f ? demoHover >= 0.5f : isHovered && interactive();
        boolean p = demoPress >= 0f ? demoPress >= 0.5f : pressed && isHovered;
        return PartState.of(h, p, hover, press, !active, showFocusRing(), false);
    }

    protected int stateColor(int color) {
        return Ui.skin().stateText() && !interactive()
                ? Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.DISABLED) : color;
    }

    protected void drawFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        Ui.paintFocus(b, part, x, y, w, h);
    }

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

    protected boolean clickable() {
        return false;
    }

    public boolean focusable() {
        return clickable() && interactive();
    }

    // 为真时外层滚动视图不会把拖动抢走（滑条、文字选择、预览旋转）。默认看这个类有没有重写 mouseDragged / onDragged。
    public boolean capturesDrag() {
        if (captured != null) {
            return captured.capturesDrag();
        }
        if (labelDragging) {
            return true;
        }
        return HANDLES_DRAG.get(getClass());
    }

    @Nullable
    SwWidget capturedChild() {
        return captured;
    }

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

    protected boolean onScroll(double mx, double my, double delta) {
        return false;
    }

    protected boolean inDragZone(double mx, double my) {
        return contains(mx, my);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (clickable() && interactive() && (key == 257 || key == 335 || key == 32)) {
            playPressSound();
            onClick(fx + fw / 2f, fy + fh / 2f);
            return true;
        }
        return false;
    }

    public boolean consumesEscapeAsBlur() {
        return false;
    }

    public void tickSw() {
        for (SwWidget c : swChildren()) {
            c.tickSw();
        }
    }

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
