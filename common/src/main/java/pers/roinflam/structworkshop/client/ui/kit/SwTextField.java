package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

// setValue 只改内容、不触发 onChange，免得界面载入数据时被标成已改动。
// 字、选区、光标自己按物理像素对齐画，原版 EditBox 画字带阴影。
public class SwTextField extends SwWidget {
    private final Component hint;
    private final int maxLength;
    private final Consumer<String> onChange;
    private final TextEditModel model;
    @Nullable
    private UiIcon leadingIcon;
    private boolean clearable;
    private boolean flush;
    @Nullable
    private Predicate<String> filter;
    @Nullable
    private Consumer<String> onSubmit;
    private float scrollX;
    private long lastClickNs;
    private float lastClickX;
    private boolean selecting;

    public SwTextField(Component hint, int maxLength, Consumer<String> onChange) {
        super(hint);
        this.hint = hint;
        this.maxLength = maxLength;
        this.onChange = onChange;
        this.model = new TextEditModel(maxLength, false);
    }

    public String value() {
        return model.value();
    }

    public void setValue(String v) {
        model.set(v == null ? "" : v);
        scrollX = 0f;
    }

    public SwTextField leadingIcon(@Nullable UiIcon icon) {
        this.leadingIcon = icon;
        return this;
    }

    public SwTextField flush(boolean v) {
        this.flush = v;
        return this;
    }

    public SwTextField clearable(boolean v) {
        this.clearable = v;
        return this;
    }

    public SwTextField filter(Predicate<String> filter) {
        this.filter = filter;
        model.setFilter(filter);
        return this;
    }

    public void focus() {
        SwScreen sc = screen();
        if (sc != null) {
            sc.setSwFocus(this);
        } else {
            setFocused(true);
        }
    }

    public SwTextField onSubmit(Consumer<String> onSubmit) {
        this.onSubmit = onSubmit;
        return this;
    }

    public Component hint() {
        return hint;
    }

    @Nullable
    private Component shortHint;

    public SwTextField shortHint(@Nullable Component c) {
        this.shortHint = c;
        return this;
    }

    public int maxLength() {
        return maxLength;
    }

    private float textLeft() {
        if (flush) {
            return fx();
        }
        if (Ui.skin().plainControls()) {
            return fx() + 4f;
        }
        return fx() + UiTheme.S3 + (leadingIcon != null ? UiTheme.ICON + UiTheme.S2 : 0f);
    }

    private boolean showClear() {
        return clearable && !model.value().isEmpty() && interactive();
    }

    private float textRight() {
        return fx() + fw() - UiTheme.S3 - (showClear() ? UiTheme.ICON_SMALL + UiTheme.S2 : 0f);
    }

    private boolean overClear(double mx, double my) {
        if (!showClear()) {
            return false;
        }
        float cx = fx() + fw() - UiTheme.S3 - UiTheme.ICON_SMALL;
        return mx >= cx - 2f && mx < cx + UiTheme.ICON_SMALL + 2f && my >= fy() && my < fy() + fh();
    }

    private int indexAt(double mx) {
        return UiText.indexAtWidth(model.value(), (float) (mx - textLeft() + scrollX), TextRole.BODY);
    }

    @Override
    public boolean focusable() {
        return visible && active;
    }

    @Override
    public boolean consumesEscapeAsBlur() {
        return true;
    }

    @Override
    public void setFocused(boolean focused) {
        boolean was = isFocused();
        super.setFocused(focused);
        if (focused && !was) {
            model.touch();
        }
        if (!focused) {
            selecting = false;
        }
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        if (!active) {
            return null;
        }
        return overClear(mx, my) ? Cursor.HAND : Cursor.IBEAM;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        if (overClear(mx, my)) {
            pressed = true;
            return true;
        }
        long now = System.nanoTime();
        boolean dbl = now - lastClickNs < 300_000_000L && Math.abs(mx - lastClickX) < 3f;
        lastClickNs = now;
        lastClickX = (float) mx;
        int idx = indexAt(mx);
        if (dbl) {
            model.selectWordAt(idx);
            selecting = false;
        } else {
            model.moveTo(idx, Screen.hasShiftDown() && isFocused());
            selecting = true;
        }
        return true;
    }

    @Override
    protected boolean onDragged(double mx, double my, double dx, double dy) {
        if (selecting) {
            model.moveTo(indexAt(mx), true);
            return true;
        }
        return pressed;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        selecting = false;
        if (pressed) {
            pressed = false;
            if (overClear(mx, my) && interactive()) {
                model.set("");
                scrollX = 0f;
                onChange.accept("");
            }
        }
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !active) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            if (onSubmit != null) {
                onSubmit.accept(model.value());
                return true;
            }
            return false;
        }
        if (readOnly() && !isReadOnlySafe(key)) {
            return isEditKey(key);
        }
        int r = model.key(key);
        if (r == 2) {
            onChange.accept(model.value());
        }
        return r != 0;
    }

    static boolean isReadOnlySafe(int key) {
        return Screen.isCopy(key) || Screen.isSelectAll(key) || key == GLFW.GLFW_KEY_LEFT
                || key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_HOME || key == GLFW.GLFW_KEY_END
                || key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN;
    }

    static boolean isEditKey(int key) {
        return Screen.isPaste(key) || Screen.isCut(key) || key == GLFW.GLFW_KEY_BACKSPACE
                || key == GLFW.GLFW_KEY_DELETE;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        if (model.typed(c)) {
            onChange.accept(model.value());
        }
        return true;
    }

    @Override
    public float preferredHeight(float width) {
        return Ui.metrics().inputH();
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        boolean focus = focusedLook() && active;
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        PartState st = partState(hover, 0f).withFocused(focus).withError(error() != null);
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.INPUT, st, x, y, w, h);
            Ui.paint(b, Part.INPUT_EDGE, st, x, y, w, h);
            if (leadingIcon != null && !Ui.skin().plainControls()) {
                b.icon(leadingIcon, x + UiTheme.S3, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON,
                        Ui.text(focus ? Tone.SECONDARY : Tone.HINT));
            }
            if (showClear()) {
                boolean oc = overClear(mx, my);
                b.icon(UiIcon.CLOSE, x + w - UiTheme.S3 - UiTheme.ICON_SMALL, y + (h - UiTheme.ICON_SMALL) / 2f,
                        UiTheme.ICON_SMALL, Ui.text(oc ? Tone.PRIMARY : Tone.HINT));
            }
        }
        float tl = textLeft();
        float tr = textRight();
        float tw = Math.max(0f, tr - tl);
        Component hi = shortHint != null && UiText.width(hint, TextRole.BODY) > tw ? shortHint : hint;
        scrollX = drawSingleLine(g, model, tl, y, tw, h, focus, readOnly() || !active, hi, scrollX);
    }

    static float drawSingleLine(GuiGraphics g, TextEditModel m, float tl, float y, float tw, float h, boolean focus,
                                boolean dim, @Nullable Component hintText, float scrollX) {
        String v = m.value();
        float caretX = UiText.width(v.substring(0, m.cursor()), TextRole.BODY);
        float full = UiText.width(v, TextRole.BODY);
        float sx = scrollX;
        if (focus) {
            if (caretX - sx > tw - 1f) {
                sx = caretX - tw + 1f;
            } else if (caretX - sx < 0f) {
                sx = caretX;
            }
        }
        sx = Math.max(0f, Math.min(sx, Math.max(0f, full - tw + 1f)));
        if (!focus && full <= tw) {
            sx = 0f;
        }
        UiCanvas cv = UiCanvas.current();
        cv.pushScissor(g, tl - 1f, y, tw + 2f, h);
        try (UiBatch b = UiBatch.begin(g)) {
            float ty = UiText.centerY(y, h, TextRole.BODY);
            float ox = tl - sx;
            float gh = UiText.glyphHeight(TextRole.BODY);
            if (v.isEmpty()) {
                if (hintText != null && (!focus || dim)) {
                    // 窄的时候提示字截成省略号，别被裁剪框切在半个字上
                    b.textEllipsized(hintText, tl, ty, tw, TextRole.BODY, Ui.text(Tone.HINT));
                }
            } else {
                if (focus && m.hasSelection()) {
                    float s0 = ox + UiText.width(v.substring(0, m.selStart()), TextRole.BODY);
                    float s1 = ox + UiText.width(v.substring(0, m.selEnd()), TextRole.BODY);
                    b.quad(b.snap(s0), ty - 1f, b.snap(s1), ty + gh + 1f, UiTheme.withAlpha(Ui.palette().accent(), 0.38f));
                }
                b.text(Component.literal(v), ox, ty, TextRole.BODY,
                        Ui.text(!dim ? Tone.PRIMARY : Ui.skin().stateText() ? Tone.DISABLED : Tone.SECONDARY));
            }
            if (focus && !dim && m.caretVisible()) {
                float cx = b.snap(ox + caretX);
                b.quad(cx, ty - 1f, cx + b.px(), ty + gh + 1f, Ui.text(Tone.PRIMARY));
            }
        } finally {
            cv.popScissor(g);
        }
        return sx;
    }
}
