package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Metrics;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.TabColumn;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.BitSet;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

// 切页时内容的位移和透明度过渡由 contentShift() / contentAlpha() 给出，界面画内容时自己套上。
public class SwTabs extends SwWidget {
    private static final float GAP = UiTheme.S6;
    private static final float LEFT = UiTheme.S4;

    private final IntConsumer onChange;
    private final BitSet errorDots = new BitSet();
    private List<Component> labels;
    private int index;

    private final Anim barX = new Anim(-1f);
    private final Anim barW = new Anim(0f);
    private boolean barPlaced;
    private final Anim content = new Anim(1f);
    private int pressTab = -1;
    private List<String> icons = List.of();

    public SwTabs(List<Component> labels, int index, IntConsumer onChange) {
        super(Component.empty());
        this.labels = List.copyOf(labels);
        this.index = index;
        this.onChange = onChange;
    }

    public int index() {
        return index;
    }

    public void setIndex(int i, boolean notify) {
        if (i != this.index) {
            content.snapTo(0f);
            content.animateTo(1f, Ui.motion().base(), Easing.OUT_CUBIC);
        }
        this.index = i;
        if (notify) {
            onChange.accept(i);
        }
    }

    public void setLabels(List<Component> labels) {
        this.labels = List.copyOf(labels);
    }

    public void setIcons(List<String> keys) {
        this.icons = List.copyOf(keys);
    }

    @Nullable
    private TabColumn column() {
        TabColumn c = Ui.skin().tabColumn();
        return c != null && fh() > fw() ? c : null;
    }

    private Rect columnCell(TabColumn c, int i) {
        Rect area = new Rect(fx(), fy(), fw(), fh());
        Rect row = new Rect((float) Math.floor(fx()), (float) Math.floor(fy()) + i * c.tabH(), Math.round(fw()),
                c.tabH());
        return c.cell(row, i == index, c.left(area));
    }

    public void setErrorDot(int tab, boolean on) {
        errorDots.set(tab, on);
    }

    public float contentShift() {
        return 6f * (1f - content.value());
    }

    public float contentAlpha() {
        return Math.max(0f, Math.min(1f, content.value()));
    }

    @Override
    public float preferredHeight(float width) {
        return 20f;
    }

    private float tabX(int i) {
        float x = fx() + LEFT;
        for (int k = 0; k < i; k++) {
            x += UiText.width(labels.get(k), TextRole.BODY) + GAP;
        }
        return x;
    }

    private float[] buttonCell(int i) {
        int n = Math.max(1, labels.size());
        int gap = Ui.metrics().tabGap();
        int total = Math.round(fw());
        int w = Math.floorDiv(total - gap * (n - 1), n);
        float x = (float) Math.floor(fx()) + i * (w + gap);
        return new float[] {x, i == n - 1 ? total - (n - 1) * (w + gap) : w};
    }

    private boolean vertical() {
        return fh() > 2f * fw();
    }

    private int glyphs(int i) {
        return Math.max(1, labels.get(i).getString().codePointCount(0, labels.get(i).getString().length()));
    }

    private float[] verticalCell(int i) {
        Metrics m = Ui.metrics();
        float y = (float) Math.floor(fy());
        for (int k = 0; k < i; k++) {
            y += verticalH(k, m) + m.tabGap();
        }
        float right = (float) Math.floor(fx() + fw());
        float w = i == index ? right - (float) Math.floor(fx()) : m.tabW();
        return new float[] {right - w, y, w, verticalH(i, m)};
    }

    private float verticalH(int i, Metrics m) {
        return Math.max(m.tabH(), 9f * glyphs(i) + 7f);
    }

    private int tabAt(double mx, double my) {
        TabColumn col = column();
        if (col != null) {
            for (int i = 0; i < labels.size(); i++) {
                Rect c = columnCell(col, i);
                if (mx >= c.x() && mx < c.right() && my >= c.y() && my < c.bottom()) {
                    return i;
                }
            }
            return -1;
        }
        if (my < fy() || my >= fy() + fh()) {
            return -1;
        }
        if (vertical()) {
            for (int i = 0; i < labels.size(); i++) {
                float[] c = verticalCell(i);
                if (mx >= c[0] && mx < c[0] + c[2] && my >= c[1] && my < c[1] + c[3]) {
                    return i;
                }
            }
            return -1;
        }
        if (Ui.skin().buttonRows()) {
            for (int i = 0; i < labels.size(); i++) {
                float[] c = buttonCell(i);
                if (mx >= c[0] && mx < c[0] + c[1]) {
                    return i;
                }
            }
            return -1;
        }
        for (int i = 0; i < labels.size(); i++) {
            float x = tabX(i);
            float w = UiText.width(labels.get(i), TextRole.BODY);
            if (mx >= x - GAP / 2f && mx < x + w + GAP / 2f) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        return interactive() && tabAt(mx, my) >= 0 ? Cursor.HAND : null;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        pressTab = tabAt(mx, my);
        pressed = pressTab >= 0;
        return pressed;
    }

    @Override
    public void onClick(double mx, double my) {
        int i = tabAt(mx, my);
        if (i >= 0 && i == pressTab && i != index) {
            setIndex(i, true);
        }
        pressTab = -1;
    }

    @Override
    protected void playPressSound() {
        playClickSound();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive()) {
            return false;
        }
        if (vertical() || column() != null) {
            if (key == GLFW.GLFW_KEY_UP && index > 0) {
                setIndex(index - 1, true);
                return true;
            }
            if (key == GLFW.GLFW_KEY_DOWN && index < labels.size() - 1) {
                setIndex(index + 1, true);
                return true;
            }
            return key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN;
        }
        if (key == GLFW.GLFW_KEY_LEFT && index > 0) {
            setIndex(index - 1, true);
            return true;
        }
        if (key == GLFW.GLFW_KEY_RIGHT && index < labels.size() - 1) {
            setIndex(index + 1, true);
            return true;
        }
        return key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT;
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        hoverAmount();
        int hov = isHovered && interactive() ? tabAt(mx, my) : -1;
        TabColumn col = column();
        if (col != null) {
            drawColumn(g, col, hov);
            return;
        }
        if (vertical()) {
            drawVertical(g, hov);
            return;
        }
        if (Ui.skin().buttonRows()) {
            drawButtonRow(g, hov);
            return;
        }
        if (pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.on()) {
            drawFolders(g, hov);
            return;
        }
        if (index >= 0 && index < labels.size()) {
            float tx = tabX(index) - 1f;
            float tw = UiText.width(labels.get(index), TextRole.BODY) + 2f;
            if (!barPlaced) {
                barX.snapTo(tx);
                barW.snapTo(tw);
                barPlaced = true;
            } else {
                barX.animateTo(tx, Ui.motion().base(), Easing.IN_OUT_CUBIC);
                barW.animateTo(tw, Ui.motion().base(), Easing.IN_OUT_CUBIC);
            }
        }
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.TAB_STRIP, PartState.NORMAL, fx(), fy(), fw(), fh());
            float ty = fy() + fh() - 5f - UiText.glyphHeight(TextRole.BODY);
            for (int i = 0; i < labels.size(); i++) {
                float x = tabX(i);
                int color = Ui.text(i == index ? Tone.PRIMARY : i == hov ? Tone.SECONDARY : Tone.HINT);
                b.text(labels.get(i), x, b.snap(ty), TextRole.BODY, color);
                if (errorDots.get(i)) {
                    float w = UiText.width(labels.get(i), TextRole.BODY);
                    UiDraw.disc(b, x + w + 2.5f, ty - 0.5f, 1.8f, Ui.text(Tone.DANGER));
                }
                if (showFocusRing() && i == index) {
                    float w = UiText.width(labels.get(i), TextRole.BODY);
                    drawFocus(b, Part.TAB, x - 2f, ty - 2f, w + 4f, UiText.glyphHeight(TextRole.BODY) + 4f);
                }
            }
            if (index >= 0 && index < labels.size()) {
                Ui.paint(b, Part.TAB_INDICATOR, PartState.NORMAL.withSelected(true), barX.value(), fy(), barW.value(), fh());
            }
        }
    }

    private void drawFolders(GuiGraphics g, int hov) {
        float base = (float) Math.floor(fy() + fh()) - 1f;
        float half = GAP / 2f - 1f;
        try (UiBatch b = UiBatch.begin(g)) {
            pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.tabBase(b, fx(), base, fw());
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < labels.size(); i++) {
                    boolean on = i == index;
                    if (on != (pass == 1)) {
                        continue;
                    }
                    float x = tabX(i);
                    float w = UiText.width(labels.get(i), TextRole.BODY);
                    pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.folderTab(b, x - half, base, w + 2f * half, on,
                            i == hov ? 1f : 0f);
                    float ty = base - (on ? 11f : 10f);
                    b.text(labels.get(i), x, ty, TextRole.BODY,
                            pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.tabText(on, i == hov));
                    if (errorDots.get(i)) {
                        b.quad(x + w + 2f, ty - 1f, x + w + 4f, ty + 1f, Ui.text(Tone.DANGER));
                    }
                    if (showFocusRing() && on) {
                        drawFocus(b, Part.TAB, x - half, base - 16f, w + 2f * half, 17f);
                    }
                }
            }
        }
    }

    private void drawButtonRow(GuiGraphics g, int hov) {
        boolean dis = !interactive();
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < labels.size(); i++) {
                float[] c = buttonCell(i);
                boolean sel = i == index;
                boolean focus = showFocusRing() && sel;
                PartState st = PartState.of(i == hov, pressed && pressTab == i, i == hov ? 1f : 0f, 0f, dis, focus,
                        sel);
                Ui.paint(b, Part.TAB, st, c[0], fy(), c[1], fh());
                Tone tone = sel ? (dis ? Tone.SELECTED_DISABLED : Tone.SELECTED)
                        : dis ? Tone.DISABLED : i == hov || focus ? Tone.LINK_HOVER : Tone.PRIMARY;
                float pad = Ui.metrics().buttonPadX();
                net.minecraft.util.FormattedCharSequence seq = UiText.ellipsize(labels.get(i), c[1] - 2f * pad, TextRole.BODY);
                float tw = UiText.width(seq, TextRole.BODY);
                float tx = (float) Math.floor(c[0] + (c[1] - tw) / 2f);
                b.text(seq, tx, UiText.centerY(fy(), fh(), TextRole.BODY), TextRole.BODY, Ui.style(tone,
                        pers.roinflam.structworkshop.client.ui.theme.Surface.BUTTON));
                if (errorDots.get(i)) {
                    b.quad(c[0] + c[1] - 5f, fy() + 3f, c[0] + c[1] - 3f, fy() + 5f, Ui.text(Tone.DANGER));
                }
            }
        }
    }

    private void drawVertical(GuiGraphics g, int hov) {
        boolean dis = !interactive();
        Metrics m = Ui.metrics();
        try (UiBatch b = UiBatch.begin(g)) {
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < labels.size(); i++) {
                    boolean sel = i == index;
                    if (sel != (pass == 1)) {
                        continue;
                    }
                    float[] c = verticalCell(i);
                    boolean focus = showFocusRing() && sel;
                    PartState st = PartState.of(i == hov, pressed && pressTab == i, i == hov ? 1f : 0f, 0f, dis,
                            focus, sel);
                    Ui.paint(b, Part.TAB, st, c[0], c[1], c[2], c[3]);
                    if (focus) {
                        drawFocus(b, Part.TAB, c[0], c[1], c[2], c[3]);
                    }
                    Tone tone = dis ? Tone.DISABLED : sel || i == hov ? Tone.PRIMARY : Tone.SECONDARY;
                    String str = labels.get(i).getString();
                    int n = glyphs(i);
                    float colX = c[0] + c[2] - m.tabW();
                    float ty = c[1] + (float) Math.floor((c[3] - (9f * n - 1f)) / 2f);
                    for (int k = 0, off = 0; k < n; k++) {
                        int cp = str.codePointAt(off);
                        off += Character.charCount(cp);
                        Component ch = Component.literal(new String(Character.toChars(cp)))
                                .withStyle(labels.get(i).getStyle());
                        float cw = UiText.width(ch, TextRole.BODY);
                        b.text(ch, (float) Math.floor(colX + (m.tabW() - cw) / 2f), ty + 9f * k, TextRole.BODY,
                                Ui.text(tone));
                    }
                    if (errorDots.get(i)) {
                        b.quad(c[0] + c[2] - 4f, c[1] + 2f, c[0] + c[2] - 2f, c[1] + 4f, Ui.text(Tone.DANGER));
                    }
                }
            }
        }
    }

    private void drawColumn(GuiGraphics g, TabColumn col, int hov) {
        boolean dis = !interactive();
        Rect area = new Rect(fx(), fy(), fw(), fh());
        boolean left = col.left(area);
        try (UiBatch b = UiBatch.begin(g)) {
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < labels.size(); i++) {
                    boolean sel = i == index;
                    if (sel != (pass == 1)) {
                        continue;
                    }
                    Rect row = new Rect((float) Math.floor(fx()), (float) Math.floor(fy()) + i * col.tabH(),
                            Math.round(fw()), col.tabH());
                    boolean focus = showFocusRing() && sel;
                    PartState st = PartState.of(i == hov, pressed && pressTab == i, i == hov ? 1f : 0f, 0f, dis,
                            focus, sel);
                    col.paint(b, row, st, left, i < icons.size() ? icons.get(i) : null, labels.get(i), null, false,
                            false);
                    Rect c = col.cell(row, sel, left);
                    if (focus) {
                        drawFocus(b, Part.TAB, c.x(), c.y(), c.w(), c.h());
                    }
                    if (errorDots.get(i)) {
                        b.quad(c.right() - 5f, c.y() + 3f, c.right() - 3f, c.y() + 5f, Ui.text(Tone.DANGER));
                    }
                }
            }
        }
    }
}
