package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

// 宽度放不下所有段时自动改成下拉，同一套选项、同一个回调。
public class SwSegmented<T> extends SwWidget {
    private static final float PAD_BAR = 2f;
    private static final float SEG_PAD_BAR = UiTheme.S4;

    private final List<SwDropdown.Option<T>> options;
    private final Consumer<T> onChange;
    private final Map<T, Component> disabled = new HashMap<>();
    @Nullable
    private T value;
    private boolean fitContent;

    private final Anim selX = new Anim(-1f);
    private final Anim selW = new Anim(0f);
    private boolean selPlaced;
    @Nullable
    private SwDropdown<T> fallback;
    private boolean narrow;
    private int hoverSeg = -1;
    private int pressSeg = -1;

    public SwSegmented(List<SwDropdown.Option<T>> options, @Nullable T value, Consumer<T> onChange) {
        super(Component.empty());
        this.options = List.copyOf(options);
        this.value = value;
        this.onChange = onChange;
    }

    @Nullable
    public T value() {
        return value;
    }

    public void setValue(@Nullable T v, boolean notify) {
        this.value = v;
        if (fallback != null) {
            fallback.setValue(v, false);
        }
        if (notify && v != null) {
            onChange.accept(v);
        }
    }

    public void setDisabled(T option, @Nullable Component reason) {
        if (reason == null) {
            disabled.remove(option);
        } else {
            disabled.put(option, reason);
        }
        if (fallback != null) {
            fallback.setOptions(enabledOptions());
        }
    }

    public SwSegmented<T> fitContent(boolean v) {
        this.fitContent = v;
        return this;
    }

    private List<SwDropdown.Option<T>> enabledOptions() {
        List<SwDropdown.Option<T>> list = new ArrayList<>();
        for (SwDropdown.Option<T> o : options) {
            if (!disabled.containsKey(o.value())) {
                list.add(o);
            }
        }
        return list;
    }

    private static float pad() {
        return Ui.skin().circledSegments() ? 0f : PAD_BAR;
    }

    private static float segPad() {
        return Ui.skin().circledSegments() ? 4f : SEG_PAD_BAR;
    }

    private float contentWidth(int i) {
        SwDropdown.Option<T> o = options.get(i);
        float w = UiText.width(o.label(), TextRole.BODY) + 2f * segPad();
        if (o.icon() != null) {
            w += UiTheme.ICON + UiTheme.S1;
        }
        return w;
    }

    private boolean separate;

    public SwSegmented<T> separate(boolean v) {
        this.separate = v;
        return this;
    }

    private boolean bookmarks;

    public SwSegmented<T> bookmarks(boolean v) {
        this.bookmarks = v;
        return this;
    }

    private boolean small;

    public SwSegmented<T> small(boolean v) {
        this.small = v;
        if (v) {
            separate = true;
        }
        return this;
    }

    private float separateWidth(int i) {
        return (float) Math.ceil(UiText.width(options.get(i).label(), TextRole.BODY)) + (small ? 12f : 14f);
    }

    @Override
    public float preferredWidth() {
        if (separate) {
            float w = 0f;
            for (int i = 0; i < options.size(); i++) {
                w += separateWidth(i);
            }
            return w + Math.max(0, options.size() - 1) * BUTTON_GAP;
        }
        float w = 2f * pad();
        for (int i = 0; i < options.size(); i++) {
            w += contentWidth(i);
        }
        return w + Math.max(0, options.size() - 1) * pad();
    }

    private boolean wrap;

    public SwSegmented<T> wrap(boolean v) {
        this.wrap = v;
        return this;
    }

    private float rowH() {
        return small ? 16f : Ui.metrics().buttonH();
    }

    @Override
    public float preferredHeight(float width) {
        if (separate && wrap) {
            int rows = (int) (separateRows(0f, (float) Math.floor(width))[options.size()][2] / (rowH() + BUTTON_GAP)) + 1;
            return rows * rowH() + (rows - 1) * BUTTON_GAP;
        }
        return rowH();
    }

    private float[][] separateRows(float left, float width) {
        int n = options.size();
        float[][] out = new float[n + 1][3];
        float bx = left;
        float by = 0f;
        for (int i = 0; i < n; i++) {
            float sw = separateWidth(i);
            if (wrap && bx > left && bx + sw > left + width) {
                bx = left;
                by += rowH() + BUTTON_GAP;
            }
            out[i][0] = bx;
            out[i][1] = sw;
            out[i][2] = by;
            bx += sw + BUTTON_GAP;
        }
        out[n][2] = by;
        return out;
    }

    private float[][] segments() {
        int n = options.size();
        float[][] out = new float[n][3];
        if (separate) {
            float[][] r = separateRows((float) Math.floor(fx()), (float) Math.floor(fw()));
            System.arraycopy(r, 0, out, 0, n);
            return out;
        }
        if (Ui.skin().buttonRows() && n > 0) {
            int total = Math.round(fw());
            int each = Math.floorDiv(total - BUTTON_GAP * (n - 1), n);
            float bx = (float) Math.floor(fx());
            for (int i = 0; i < n; i++) {
                out[i][0] = bx + i * (each + BUTTON_GAP);
                out[i][1] = i == n - 1 ? total - (n - 1) * (each + BUTTON_GAP) : each;
            }
            return out;
        }
        float x = fx() + pad();
        if (fitContent) {
            for (int i = 0; i < n; i++) {
                out[i][0] = x;
                out[i][1] = contentWidth(i);
                x += out[i][1] + pad();
            }
        } else {
            float each = (fw() - 2f * pad() - Math.max(0, n - 1) * pad()) / Math.max(1, n);
            for (int i = 0; i < n; i++) {
                out[i][0] = x;
                out[i][1] = each;
                x += each + pad();
            }
        }
        return out;
    }

    private float boxWidth() {
        return fitContent && !Ui.skin().buttonRows() ? Math.min(fw(), preferredWidth()) : fw();
    }

    private static final int BUTTON_GAP = 2, BUTTON_MAX = 4;

    private boolean computeNarrow() {
        if (options.isEmpty() || separate) {
            return false;
        }
        if (Ui.skin().buttonRows()) {
            return options.size() > BUTTON_MAX;
        }
        if (fitContent) {
            return preferredWidth() > fw() + 0.5f;
        }
        float each = (fw() - 2f * pad() - Math.max(0, options.size() - 1) * pad()) / options.size();
        for (int i = 0; i < options.size(); i++) {
            if (contentWidth(i) - 2f * segPad() + 2f * UiTheme.S2 > each) {
                return true;
            }
        }
        return false;
    }

    private int segAt(double mx, double my) {
        if (my < fy() || my >= fy() + fh()) {
            return -1;
        }
        float[][] s = segments();
        for (int i = 0; i < s.length; i++) {
            if (separate && wrap && (my < fy() + s[i][2] || my >= fy() + s[i][2] + rowH())) {
                continue;
            }
            if (mx >= s[i][0] && mx < s[i][0] + s[i][1]) {
                return i;
            }
        }
        return -1;
    }

    private int selectedIndex() {
        for (int i = 0; i < options.size(); i++) {
            if (Objects.equals(options.get(i).value(), value)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public SwWidget bounds(float x, float y, float w, float h) {
        super.bounds(x, y, w, h);
        narrow = computeNarrow();
        if (narrow) {
            if (fallback == null) {
                fallback = new SwDropdown<>(enabledOptions(), value, v -> {
                    value = v;
                    onChange.accept(v);
                });
                adopt(fallback);
            }
            fallback.setValue(value, false);
            fallback.bounds(x, y, w, h);
        }
        return this;
    }

    @Override
    public List<SwWidget> swChildren() {
        return narrow && fallback != null ? List.of(fallback) : List.of();
    }

    @Override
    public boolean focusable() {
        return !narrow && interactive();
    }

    @Override
    protected boolean clickable() {
        return !narrow;
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        int i = segAt(mx, my);
        if (narrow || i < 0 || !interactive() || disabled.containsKey(options.get(i).value())) {
            return null;
        }
        return Cursor.HAND;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        pressSeg = segAt(mx, my);
        pressed = true;
        return true;
    }

    @Override
    public void onClick(double mx, double my) {
        int i = segAt(mx, my);
        if (i >= 0 && i == pressSeg) {
            select(i);
        }
        pressSeg = -1;
    }

    private void select(int i) {
        SwDropdown.Option<T> o = options.get(i);
        if (disabled.containsKey(o.value()) || Objects.equals(o.value(), value)) {
            return;
        }
        value = o.value();
        onChange.accept(value);
    }

    @Override
    protected void playPressSound() {
        playClickSound();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive() || narrow) {
            return false;
        }
        int dir = key == GLFW.GLFW_KEY_LEFT ? -1 : key == GLFW.GLFW_KEY_RIGHT ? 1 : 0;
        if (dir == 0) {
            return false;
        }
        int i = selectedIndex();
        for (int k = 0; k < options.size(); k++) {
            i += dir;
            if (i < 0 || i >= options.size()) {
                break;
            }
            if (!disabled.containsKey(options.get(i).value())) {
                select(i);
                break;
            }
        }
        return true;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        if (narrow && fallback != null) {
            fallback.renderSw(g, mx, my, pt);
            return;
        }
        hoverAmount();
        float[][] seg = segments();
        int sel = selectedIndex();
        int hov = isHovered && interactive() ? segAt(mx, my) : -1;
        hoverSeg = hov;
        if (sel >= 0) {
            if (!selPlaced) {
                selX.snapTo(seg[sel][0]);
                selW.snapTo(seg[sel][1]);
                selPlaced = true;
            } else {
                selX.animateTo(seg[sel][0], Ui.motion().base(), Easing.IN_OUT_CUBIC);
                selW.animateTo(seg[sel][1], Ui.motion().base(), Easing.IN_OUT_CUBIC);
            }
        }
        float x = fx();
        float y = fy();
        float w = boxWidth();
        float h = fh();
        if (bookmarks && pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.on()) {
            drawBookmarks(g, seg, sel, hov, y, h);
            return;
        }
        if (Ui.skin().buttonRows() || separate) {
            drawButtonRow(g, seg, sel, hov, y, h);
            if (hov >= 0 && screen() != null) {
                SwDropdown.Option<T> o = options.get(hov);
                Component reason = disabled.get(o.value());
                Component tip = reason != null ? reason : o.description();
                if (tip != null) {
                    screen().offerTooltip(o, new SwTooltip(o.label(), tip, null));
                }
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            PartState track = partState(0f, 0f);
            Ui.paint(b, Part.SEGMENT_TRACK, track, x, y, w, h);
            if (showFocusRing()) {
                drawFocus(b, Part.SEGMENT_TRACK, x, y, w, h);
            }
            for (int i = 0; i < seg.length; i++) {
                if (i == hov && i != sel && !disabled.containsKey(options.get(i).value())) {
                    boolean down = pressed && pressSeg == i;
                    Ui.paint(b, Part.SEGMENT, PartState.of(true, down, 1f, down ? 1f : 0f, false, false, false),
                            seg[i][0], y + pad(), seg[i][1], h - 2f * pad());
                }
            }
            if (sel >= 0) {
                Ui.paint(b, Part.SEGMENT, PartState.NORMAL.withSelected(true),
                        selX.value(), y + pad(), selW.value(), h - 2f * pad());
            }
            for (int i = 0; i < seg.length; i++) {
                SwDropdown.Option<T> o = options.get(i);
                boolean dis = disabled.containsKey(o.value());
                int color = Ui.text(i == sel ? Tone.SELECTED : i == hov || Ui.skin().circledSegments() ? Tone.PRIMARY
                        : Tone.SECONDARY);
                if (dis) {
                    color = UiTheme.withAlpha(Ui.text(Tone.SECONDARY), 0.4f);
                }
                float cw = UiText.width(o.label(), TextRole.BODY) + (o.icon() != null ? UiTheme.ICON + UiTheme.S1 : 0f);
                float cx = seg[i][0] + Math.max(UiTheme.S2, (seg[i][1] - cw) / 2f);
                if (o.icon() != null) {
                    b.icon(o.icon(), cx, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON, color);
                    cx += UiTheme.ICON + UiTheme.S1;
                }
                b.textEllipsized(o.label(), cx, UiText.centerY(y, h, TextRole.BODY),
                        seg[i][0] + seg[i][1] - UiTheme.S2 - cx, TextRole.BODY, color);
            }
        }
        if (hov >= 0 && screen() != null) {
            SwDropdown.Option<T> o = options.get(hov);
            Component reason = disabled.get(o.value());
            if (reason != null) {
                screen().offerTooltip(o, new SwTooltip(o.label(), reason, null));
            } else if (o.description() != null) {
                screen().offerTooltip(o, new SwTooltip(o.label(), o.description(), null));
            }
        }
    }

    private void drawBookmarks(GuiGraphics g, float[][] seg, int sel, int hov, float y0, float h0) {
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < seg.length; i++) {
                boolean on = i == sel;
                float x = (float) Math.floor(seg[i][0]) + (i > 0 ? 2f : 0f);
                float w = (float) Math.floor(seg[i][1]) - (i > 0 ? 2f : 0f) - (i < seg.length - 1 ? 2f : 0f);
                float h = (float) Math.floor(on ? h0 : h0 - 6f);
                pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.bookmark(b, x, (float) Math.floor(y0), w, h, on,
                        i == hov && !on ? 1f : 0f);
                SwDropdown.Option<T> o = options.get(i);
                Component label = o.label();
                float tw = Math.min(UiText.width(label, TextRole.BODY), w - 4f);
                float ty = (float) Math.floor(y0) + h - 15f;
                b.textEllipsized(label, (float) Math.floor(x + (w - tw) / 2f), ty, w - 4f, TextRole.BODY,
                        pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.bookmarkText(on, i == hov));
            }
        }
        if (hov >= 0 && screen() != null) {
            SwDropdown.Option<T> o = options.get(hov);
            Component reason = disabled.get(o.value());
            if (reason != null) {
                screen().offerTooltip(o, new SwTooltip(o.label(), reason, null));
            } else if (o.description() != null) {
                screen().offerTooltip(o, new SwTooltip(o.label(), o.description(), null));
            }
        }
    }

    private void drawButtonRow(GuiGraphics g, float[][] seg, int sel, int hov, float y0, float h0) {
        boolean groupOff = !interactive();
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < seg.length; i++) {
                SwDropdown.Option<T> o = options.get(i);
                boolean dis = groupOff || disabled.containsKey(o.value());
                boolean on = i == sel;
                boolean focus = showFocusRing() && on;
                boolean down = pressed && pressSeg == i;
                PartState st = PartState.of(i == hov && !dis, down, i == hov ? 1f : 0f, down ? 1f : 0f, dis, focus, on);
                float y = y0 + seg[i][2];
                float h = separate && wrap ? rowH() : h0;
                Ui.paint(b, Part.SEGMENT, st, seg[i][0], y, seg[i][1], h);
                Tone tone = on ? (dis ? Tone.SELECTED_DISABLED : Tone.SELECTED)
                        : dis ? Tone.DISABLED : i == hov || focus ? Tone.LINK_HOVER : Tone.PRIMARY;
                pers.roinflam.structworkshop.client.ui.theme.TextStyle style = Ui.style(tone,
                        pers.roinflam.structworkshop.client.ui.theme.Surface.BUTTON);
                float pad = separate ? (small ? 6f : 7f) : Ui.metrics().buttonPadX();
                float iconW = o.icon() != null ? UiTheme.ICON + UiTheme.S1 : 0f;
                net.minecraft.util.FormattedCharSequence seq = UiText.ellipsize(o.label(),
                        seg[i][1] - 2f * pad - iconW, TextRole.BODY);
                float cw = UiText.width(seq, TextRole.BODY) + iconW;
                float cx = (float) Math.floor(seg[i][0] + (seg[i][1] - cw) / 2f);
                if (o.icon() != null) {
                    b.icon(o.icon(), cx, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON, style.color());
                    cx += iconW;
                }
                b.text(seq, cx, UiText.centerY(y, h, TextRole.BODY), TextRole.BODY, style);
            }
        }
    }
}
