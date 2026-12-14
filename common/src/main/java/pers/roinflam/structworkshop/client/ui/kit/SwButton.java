package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.TextStyle;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public class SwButton extends SwWidget {
    public enum Style { PRIMARY, SECONDARY, GHOST, DANGER, DANGER_GHOST }

    public enum Size { SM, MD, LG }

    private final Style style;
    private final Runnable onPress;
    @Nullable
    private UiIcon icon;
    private Size size = Size.MD;
    private boolean loading;
    private boolean caret;
    private boolean backArrow;
    private boolean selected;
    @Nullable
    private Component badge;
    @Nullable
    private Glyph glyph;
    private float glyphW, glyphGap;

    @FunctionalInterface
    public interface Glyph {
        void paint(UiBatch b, float x, float y);
    }

    public SwButton(Component label, Style style, Runnable onPress) {
        super(label);
        this.style = style;
        this.onPress = onPress;
    }

    public SwButton icon(@Nullable UiIcon icon) {
        this.icon = icon;
        return this;
    }

    public SwButton size(Size size) {
        this.size = size;
        return this;
    }

    public SwButton caret(boolean v) {
        this.caret = v;
        return this;
    }

    public SwButton backArrow(boolean v) {
        this.backArrow = v;
        return this;
    }

    public SwButton glyph(@Nullable Glyph g, float w, float gap) {
        this.glyph = g;
        this.glyphW = w;
        this.glyphGap = gap;
        return this;
    }

    public SwButton selected(boolean v) {
        this.selected = v;
        return this;
    }

    public SwButton badge(@Nullable Component v) {
        this.badge = v;
        return this;
    }

    public SwButton loading(boolean v) {
        this.loading = v;
        return this;
    }

    public SwButton label(Component label) {
        setMessage(label);
        return this;
    }

    public Style style() {
        return style;
    }

    @Nullable
    public UiIcon icon() {
        return icon;
    }

    public Size size() {
        return size;
    }

    public boolean loading() {
        return loading;
    }

    @Override
    public float preferredHeight(float width) {
        switch (size) {
            case SM:
                return Ui.metrics().buttonSmallH();
            case LG:
                return Ui.metrics().buttonLargeH();
            default:
                return Ui.metrics().buttonH();
        }
    }

    @Override
    public float preferredWidth() {
        float w = 2f * UiTheme.S4 + UiText.width(getMessage(), TextRole.BODY);
        if ((icon != null && !(Ui.skin().plainControls() && !getMessage().getString().isEmpty())) || loading) {
            w += UiTheme.ICON + (getMessage().getString().isEmpty() ? 0f : UiTheme.S2);
        }
        return Math.max(48f, w);
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    protected void playPressSound() {
        playClickSound();
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (active && !loading && !readOnly()) {
            onPress.run();
        }
    }

    @Override
    public boolean interactive() {
        return super.interactive() && !loading;
    }

    /** 书下的原版按钮有自己的禁用贴图和字色，不再整体变淡，免得透出压在底下的书页。 */
    @Override
    protected float disabledAlpha() {
        boolean vanilla = !Ui.skin().stateText() && Ui.style(Tone.PRIMARY, Surface.BUTTON).shadow()
                && !Ui.skin().linkButton(variant(), fh());
        return vanilla ? 1f : super.disabledAlpha();
    }

    private Variant variant() {
        return switch (style) {
            case PRIMARY -> Variant.PRIMARY;
            case SECONDARY -> Variant.SECONDARY;
            case GHOST -> Variant.GHOST;
            case DANGER -> Variant.DANGER;
            case DANGER_GHOST -> Variant.DANGER_GHOST;
        };
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        float press = pressAmount();
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        Variant v = variant();
        int text = switch (style) {
            case PRIMARY -> Ui.text(Tone.ON_ACCENT, Surface.BUTTON);
            case SECONDARY -> Ui.text(Tone.PRIMARY, Surface.BUTTON);
            case GHOST -> UiTheme.lerp(Ui.text(Tone.SECONDARY, Surface.BUTTON), Ui.text(Tone.PRIMARY, Surface.BUTTON), hover);
            case DANGER -> Ui.text(Tone.ON_DANGER, Surface.BUTTON);
            case DANGER_GHOST -> Ui.text(Tone.DANGER, Surface.BUTTON);
        };
        if (Ui.skin().linkButton(v, h)) {
            drawLink(g, x, y, w, h, hover > 0.5f, press > 0.5f);
            return;
        }
        boolean shadow = false;
        if (Ui.skin().stateText()) {
            // 贴图主题：字色只看状态，不看样式（危险靠贴图里的竖条表示）
            Tone t = !active ? Tone.DISABLED : hover >= 0.5f || press >= 0.5f || showFocusRing() ? Tone.LINK_HOVER
                    : Tone.PRIMARY;
            if (t == Tone.PRIMARY && style == Style.DANGER_GHOST && Ui.skin().sectionBars()) {
                t = Tone.DANGER;
            }
            text = Ui.text(t, Surface.BUTTON);
        } else if (Ui.style(Tone.PRIMARY, Surface.BUTTON).shadow()) {
            // 带阴影的按钮字（图册书下的原版按钮）：按下时换按下的字色；工坊的按钮字不带阴影，不走这里
            Tone tone = !active ? Tone.DISABLED : press > 0.5f ? Tone.LINK_PRESSED
                    : style == Style.DANGER || style == Style.DANGER_GHOST ? Tone.DANGER : Tone.PRIMARY;
            TextStyle ts = Ui.style(tone, Surface.BUTTON);
            shadow = ts.shadow();
            text = ts.color();
        }
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.BUTTON, v, selected ? partState(hover, press).withSelected(true) : partState(hover, press),
                    x, y, w, h);
            if (showFocusRing()) {
                drawFocus(b, Part.BUTTON, x, y, w, h);
            }
            float dy = press > 0.5f ? Ui.metrics().pressSink() * b.px() : 0f;
            Component label = getMessage();
            boolean hasLabel = !label.getString().isEmpty();
            boolean hasIcon = (icon != null && !shadow && !(Ui.skin().plainControls() && hasLabel)) || loading;
            if (glyph != null) {
                hasIcon = false;
            }
            float contentW = (hasLabel ? UiText.width(label, TextRole.BODY) : 0f)
                    + (hasIcon ? UiTheme.ICON + (hasLabel ? UiTheme.S2 : 0f) : 0f)
                    + (glyph != null ? glyphW + glyphGap : 0f);
            // 原版风按钮的字离两边至少 4（「清除筛选」这类照字宽 + 12 给宽的小按钮才放得下）
            float edge = Ui.skin().plainControls() ? 4f : Ui.skin().sectionBars() ? (size == Size.SM ? 6f : 7f) : UiTheme.S4;
            float cx = x + Math.max(edge, (w - contentW) / 2f);
            if (!hasLabel) {
                cx = x + (w - contentW) / 2f;
            } else if (contentW > w - 2f * edge) {
                cx = x + edge;
            }
            float iconY = y + (h - UiTheme.ICON) / 2f + dy;
            if (loading) {
                UiDraw.spinner(b, cx + UiTheme.ICON / 2f, iconY + UiTheme.ICON / 2f, 4f, text);
                cx += UiTheme.ICON + (hasLabel ? UiTheme.S2 : 0f);
            } else if (hasIcon) {
                b.icon(icon, cx, iconY, UiTheme.ICON, text);
                cx += UiTheme.ICON + (hasLabel ? UiTheme.S2 : 0f);
            } else if (glyph != null) {
                cx = (float) Math.floor(cx);
                glyph.paint(b, cx, (float) Math.floor(UiText.centerY(y, h, TextRole.BODY) + dy));
                cx += glyphW + glyphGap;
            }
            if (hasLabel) {
                float ty = UiText.centerY(y, h, TextRole.BODY) + dy;
                if (shadow) {
                    // 原版按钮字的阴影：同色 ×0.25，往右下错一个字体像素；居中取整，免得字和影各落半像素
                    cx = (float) Math.floor(cx);
                    ty = (float) Math.floor(ty);
                    float px = Ui.skin().textScale(TextRole.BODY, b.scale()) * b.px();
                    b.textEllipsized(label, cx + px, ty + px, x + w - edge - cx, TextRole.BODY,
                            shadowOf(text));
                }
                b.textEllipsized(label, cx, ty, x + w - edge - cx, TextRole.BODY, text);
            }
            if (badge != null) {
                // 物品堆叠数的位置：16 的图标放在 2, 2 时，数字右边贴 19、顶在 11
                float bx = (float) Math.floor(x + w - 1f - UiText.width(badge, TextRole.BODY));
                float by = (float) Math.floor(y + h - 9f);
                b.text(badge, bx, by, TextRole.BODY, TextStyle.shadowed(0xFFFFFFFF));
            }
        }
    }

    private static int shadowOf(int argb) {
        return (argb & 0xFF000000) | ((argb & 0xFCFCFC) >> 2);
    }

    private void drawLink(GuiGraphics g, float x, float y, float w, float h, boolean hovered, boolean pressed) {
        boolean danger = style == Style.DANGER || style == Style.DANGER_GHOST;
        Tone tone = !active ? Tone.DISABLED : hovered || pressed ? Tone.LINK_HOVER
                : danger ? Tone.DANGER : Tone.LINK;
        int text = Ui.text(tone);
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.BUTTON, Variant.LINK, partState(hovered ? 1f : 0f, pressed ? 1f : 0f), x, y, w, h);
            if (showFocusRing()) {
                drawFocus(b, Part.BUTTON, x, y, w, h);
            }
            Component label = getMessage();
            if (caret) {
                caretLink(b, label, x, y, w, h, text);
                return;
            }
            if (backArrow) {
                backLink(b, label, x, y, w, h, text);
                return;
            }
            boolean hasLabel = !label.getString().isEmpty();
            float labelW = hasLabel ? UiText.width(label, TextRole.BODY) : 0f;
            float iconW = icon != null ? UiTheme.ICON + (hasLabel ? UiTheme.S1 : 0f) : 0f;
            float cx = (float) Math.floor(x + Math.max(0f, (w - labelW - iconW) / 2f));
            if (icon != null) {
                b.icon(icon, cx, (float) Math.floor(y + (h - UiTheme.ICON) / 2f), UiTheme.ICON, text);
                cx += iconW;
            }
            if (hasLabel) {
                float ty = (float) Math.floor(UiText.centerY(y, h, TextRole.BODY));
                float room = x + w - cx;
                b.textEllipsized(label, cx, ty, room, TextRole.BODY, text);
                float uy = ty + UiText.glyphHeight(TextRole.BODY);
                b.quad(cx, uy, cx + Math.min(labelW, room), uy + 1f, text);
            }
        }
    }

    public static final float BACK_ARROW_W = 3f, BACK_ARROW_GAP = 3f;

    public static void backLink(UiBatch b, Component label, float x, float y, float w, float h, int color) {
        float ax = (float) Math.floor(x);
        float ty = (float) Math.floor(UiText.centerY(y, h, TextRole.BODY));
        for (int col = 0; col < 3; col++) {
            b.quad(ax + col, ty + 3f - col, ax + col + 1f, ty + 4f + col, color);
        }
        float tx = ax + BACK_ARROW_W + BACK_ARROW_GAP;
        float room = Math.max(0f, x + w - tx);
        float lw = Math.min(UiText.width(label, TextRole.BODY), room);
        if (lw > 0f) {
            b.textEllipsized(label, tx, ty, room, TextRole.BODY, color);
            float uy = ty + UiText.glyphHeight(TextRole.BODY);
            b.quad(tx, uy, tx + lw, uy + 1f, color);
        }
    }

    public static final float CARET_W = 5f, CARET_GAP = 2f;

    public static void caretLink(UiBatch b, Component label, float x, float y, float w, float h, int color) {
        float room = Math.max(0f, w - CARET_GAP - CARET_W);
        float lw = Math.min(UiText.width(label, TextRole.BODY), room);
        float cx = (float) Math.floor(x);
        float ty = (float) Math.floor(UiText.centerY(y, h, TextRole.BODY));
        if (lw > 0f) {
            b.textEllipsized(label, cx, ty, room, TextRole.BODY, color);
            float uy = ty + UiText.glyphHeight(TextRole.BODY);
            b.quad(cx, uy, cx + lw, uy + 1f, color);
        }
        float ax = (float) Math.ceil(cx + lw + CARET_GAP);
        // 小三角在 8 高的字行里下移 3，比按字高居中低 1
        float ay = ty + 3f;
        for (int row = 0; row < 3; row++) {
            b.quad(ax + row, ay + row, ax + CARET_W - row, ay + row + 1f, color);
        }
    }
}
