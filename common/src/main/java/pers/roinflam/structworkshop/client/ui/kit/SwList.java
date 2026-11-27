package pers.roinflam.structworkshop.client.ui.kit;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 虚拟化的可滚动列表（设计 10.5）：可分组（组标题可折叠，后面接图纸蓝虚线和条数）、可多选。
 * 只画可见行；滚动手感同 SwScrollView（平滑滚轮、拖动超过 4 px 进入拖动并吞掉点击、惯性、过界回弹、会淡出的滚动条）。
 *
 * <p>行底由列表统一画：悬停 SURFACE_2，选中铜色 16% 底 + 左侧一条铜条；行里的内容交给 {@link RowRenderer}。
 * 选择集由调用方管：点击时回调 onClick(条目, GLFW 修饰键)，调用方算好再 {@link #setSelection}。
 * 键盘：↑↓ 移动并当作一次单击，Home / End，Enter 当作双击。
 */
public class SwList<T> extends SwWidget {
    public interface RowRenderer<T> {
        float height(T item, boolean compact);

        void render(GuiGraphics g, T item, float x, float y, float w, float h, RowState state, float mx, float my);

        /** 行的底由 render 自己画（进度主题的进度树行），列表不再垫 LIST_ROW。 */
        default boolean paintsOwnRows() {
            return false;
        }

        /** 行与行之间空几像素；经典菜单的结构行照选择世界一行挨一行。 */
        default float rowGap() {
            return ROW_GAP;
        }
    }

    public record RowState(boolean hovered, boolean selected, boolean focused, boolean compact) {
    }

    public record Group<T>(Component title, List<T> items) {
    }

    private static final float ROW_INSET = 3f;
    private static final float ROW_GAP = 1f;
    private float rowLeft = ROW_INSET, rowTop = ROW_INSET, rowRight = 0f;

    private final RowRenderer<T> renderer;
    private final Set<T> selection = new LinkedHashSet<>();
    private List<T> items = new ArrayList<>();
    @Nullable
    private List<Group<T>> groups;
    @Nullable
    private BiConsumer<T, Integer> onClick;
    @Nullable
    private Consumer<T> onDoubleClick;
    @Nullable
    private BiConsumer<T, Vector2f> onContext;
    private boolean compact;
    @Nullable
    private Component emptyState;

    /** 收起的组（按组标题文字记，换数据后照样收着）。 */
    private final Set<String> collapsed = new HashSet<>();
    /** 展平后的行：组标题（Integer 组下标）或条目。 */
    private final List<Object> rows = new ArrayList<>();
    private float[] tops = new float[0];
    private float[] heights = new float[0];
    private float contentH;
    private boolean dirty = true;

    private final ScrollState st = new ScrollState();
    private float barTop = 2f, barRight = 1f, barBottom = 2f;
    private boolean pressArmed;
    private boolean dragScrolling;
    private boolean barPress;
    private float pressX;
    private float pressY;
    private int pressRow = -1;
    private int pressButton;
    private long lastClickNs;
    @Nullable
    private Object lastClickItem;
    @Nullable
    private T keyItem;

    private record Header(int group) {
    }

    public SwList(RowRenderer<T> renderer) {
        super(Component.empty());
        this.renderer = renderer;
    }

    /** 平铺条目；会清掉之前设的分组。 */
    public void setItems(List<T> items) {
        this.items = new ArrayList<>(items);
        this.groups = null;
        dirty = true;
    }

    /** 分组条目；组内顺序即显示顺序。 */
    public void setGroups(List<Group<T>> groups) {
        this.groups = new ArrayList<>(groups);
        List<T> flat = new ArrayList<>();
        for (Group<T> gr : groups) {
            flat.addAll(gr.items());
        }
        this.items = flat;
        dirty = true;
    }

    public void setSelection(Collection<T> selection) {
        this.selection.clear();
        this.selection.addAll(selection);
    }

    public Set<T> selection() {
        return Collections.unmodifiableSet(selection);
    }

    /** 点击回调；第二个参数是 GLFW 修饰键。 */
    public SwList<T> onClick(BiConsumer<T, Integer> onClick) {
        this.onClick = onClick;
        return this;
    }

    public SwList<T> onDoubleClick(Consumer<T> onDoubleClick) {
        this.onDoubleClick = onDoubleClick;
        return this;
    }

    /** 右键 / 长按菜单回调；Vector2f 是点击位置（界面像素）。 */
    public SwList<T> onContextMenu(BiConsumer<T, Vector2f> onContext) {
        this.onContext = onContext;
        return this;
    }

    @Nullable
    private T pendingReveal;
    private boolean drawn;

    /** 把某个条目滚进可视范围（它所在的组收着时先展开）。 */
    public void ensureVisible(T item, boolean animate) {
        // 第一次绘制前的尺寸还不是最终的（高 0，或弹窗先按内容高排一遍再压到屏高），
        // 这时算的滚动位置会把条目留在视口外，等第一次绘制时再滚
        if (!drawn || fh() <= 0f) {
            pendingReveal = item;
            return;
        }
        if (groups != null) {
            for (Group<T> gr : groups) {
                if (gr.items().contains(item) && collapsed.remove(gr.title().getString())) {
                    dirty = true;
                }
            }
        }
        rebuild();
        for (int i = 0; i < rows.size(); i++) {
            if (Objects.equals(rows.get(i), item) && !(rows.get(i) instanceof Header)) {
                float top = tops[i];
                float bottom = top + heights[i];
                float t = st.target();
                float h = fh();
                st.setMax(contentH - h);
                if (top < t) {
                    st.scrollTo(top - rowTop, animate);
                } else if (bottom > t + h) {
                    st.scrollTo(bottom - h + rowTop, animate);
                }
                return;
            }
        }
    }

    /** 滚动条离列表顶、右、底的距离（默认 2 / 1 / 2）。 */
    public SwList<T> barInsets(float top, float right, float bottom) {
        barTop = top;
        barRight = right;
        barBottom = bottom;
        return this;
    }

    /** 行离列表左边、顶边的距离，和右边再让出的宽（默认 3 / 3 / 0）。 */
    public SwList<T> rowInsets(float left, float top, float right) {
        if (left != rowLeft || top != rowTop || right != rowRight) {
            dirty = true;
        }
        rowLeft = left;
        rowTop = top;
        rowRight = right;
        return this;
    }

    public SwList<T> compact(boolean v) {
        if (v != compact) {
            dirty = true;
        }
        this.compact = v;
        return this;
    }

    public SwList<T> emptyState(@Nullable Component text) {
        this.emptyState = text;
        return this;
    }

    /** 当前展平后的条目（分组时按组顺序拼接）。 */
    public List<T> items() {
        return Collections.unmodifiableList(items);
    }

    /** 行高或分组变了（条目没换）时手动通知重排。 */
    public void invalidate() {
        dirty = true;
    }

    /** 当前滚动位置。 */
    public float scroll() {
        return st.target();
    }

    /**
     * 重建控件（换主题、改窗口大小）前记下的位置：滚动位置所在的那一行（条目或组标题）、在行里走了几成、
     * 当时的像素位置，以及收起了哪些组。
     */
    public record Anchor(@Nullable Object row, float frac, float pixels, Set<String> collapsed) {
    }

    public Anchor anchor() {
        rebuild();
        float[] a = LayoutMath.scrollAnchor(tops, heights, rows.size(), st.target());
        Object row = a[0] < 0f ? null : rows.get((int) a[0]);
        return new Anchor(row, a[1], st.target(), Set.copyOf(collapsed));
    }

    /**
     * 新建的列表放回 {@link #anchor()} 记下的位置：先恢复收起的组，再按「那一行 + 几成」换算（行高变了也对得上），
     * 夹到新范围；那一行没了就照搬像素。要在 {@link #setItems} / {@link #setGroups} 和定好大小之后调。
     */
    public void restore(Anchor a) {
        collapsed.clear();
        collapsed.addAll(a.collapsed());
        dirty = true;
        rebuild();
        float max = Math.max(0f, contentH - fh());
        st.setMax(max);
        st.scrollTo(LayoutMath.restoreScroll(rows, tops, heights, a.row(), a.frac(), a.pixels(), max), false);
    }

    // ================================================================ 排版

    private float headerH() {
        return compact ? 14f : 16f;
    }

    private void rebuild() {
        if (!dirty) {
            return;
        }
        dirty = false;
        rows.clear();
        if (groups != null) {
            for (int gi = 0; gi < groups.size(); gi++) {
                Group<T> gr = groups.get(gi);
                rows.add(new Header(gi));
                if (!collapsed.contains(gr.title().getString())) {
                    rows.addAll(gr.items());
                }
            }
        } else {
            rows.addAll(items);
        }
        tops = new float[rows.size()];
        heights = new float[rows.size()];
        float y = rowTop;
        for (int i = 0; i < rows.size(); i++) {
            Object r = rows.get(i);
            float h = r instanceof Header ? headerH() : renderer.height(cast(r), compact);
            tops[i] = y;
            heights[i] = h;
            y += h + renderer.rowGap();
        }
        contentH = y + rowTop;
    }

    @SuppressWarnings("unchecked")
    private T cast(Object o) {
        return (T) o;
    }

    private int rowAt(double my) {
        if (rows.isEmpty()) {
            return -1;
        }
        float y = (float) (my - fy() + st.pos());
        int i = LayoutMath.rowAt(tops, rows.size(), y);
        return y >= tops[i] && y < tops[i] + heights[i] ? i : -1;
    }

    private boolean onBar(double mx, double my) {
        return st.onBar(mx, my, fx(), fy(), fw(), fh());
    }

    @Override
    public boolean focusable() {
        return interactive() && !items.isEmpty();
    }

    @Override
    public boolean capturesDrag() {
        return true;
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        return null;
    }

    // ================================================================ 鼠标

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!visible || !contains(mx, my)) {
            return false;
        }
        rebuild();
        if (button == 0 && onBar(mx, my)) {
            barPress = true;
            st.pressBar(my, fy(), fh(), contentH);
            return true;
        }
        st.stop();
        pressArmed = true;
        dragScrolling = false;
        pressX = (float) mx;
        pressY = (float) my;
        pressRow = rowAt(my);
        pressButton = button;
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (barPress) {
            st.dragBar(my, fy(), fh(), contentH);
            return true;
        }
        if (dragScrolling) {
            st.drag((float) my);
            return true;
        }
        if (pressArmed && st.scrollable()) {
            float ddx = (float) mx - pressX;
            float ddy = (float) my - pressY;
            if (ddx * ddx + ddy * ddy > 16f) {
                dragScrolling = true;
                st.beginDrag(pressY);
                st.drag((float) my);
            }
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (barPress) {
            barPress = false;
            st.releaseBar();
            return true;
        }
        if (dragScrolling) {
            dragScrolling = false;
            pressArmed = false;
            st.endDrag();
            return true;
        }
        if (!pressArmed) {
            return true;
        }
        pressArmed = false;
        int row = rowAt(my);
        if (row < 0 || row != pressRow || !contains(mx, my) || !interactive()) {
            return true;
        }
        Object r = rows.get(row);
        if (r instanceof Header h) {
            if (button == 0 && groups != null) {
                String key = groups.get(h.group()).title().getString();
                if (!collapsed.remove(key)) {
                    collapsed.add(key);
                }
                dirty = true;
            }
            return true;
        }
        T item = cast(r);
        if (pressButton == 1) {
            if (onContext != null) {
                onContext.accept(item, new Vector2f((float) mx, (float) my));
            }
            return true;
        }
        if (pressButton != 0) {
            return true;
        }
        keyItem = item;
        long now = System.nanoTime();
        boolean dbl = now - lastClickNs < 300_000_000L && Objects.equals(lastClickItem, item);
        lastClickNs = now;
        lastClickItem = item;
        if (dbl && onDoubleClick != null) {
            onDoubleClick.accept(item);
            lastClickItem = null;
        } else if (onClick != null) {
            onClick.accept(item, currentMods());
        }
        return true;
    }

    /** 现在按着的修饰键，拼成 GLFW 的位掩码。 */
    static int currentMods() {
        int m = 0;
        if (Screen.hasShiftDown()) {
            m |= GLFW.GLFW_MOD_SHIFT;
        }
        if (Screen.hasControlDown()) {
            m |= GLFW.GLFW_MOD_CONTROL;
        }
        if (Screen.hasAltDown()) {
            m |= GLFW.GLFW_MOD_ALT;
        }
        return m;
    }

    @Override
    public void cancelPress() {
        super.cancelPress();
        pressArmed = false;
    }

    @Override
    protected boolean onScroll(double mx, double my, double delta) {
        rebuild();
        if (!st.scrollable()) {
            return false;
        }
        float rowH = items.isEmpty() ? 16f : renderer.height(items.get(0), compact);
        st.wheel((float) (-delta * ScrollState.wheelStep(rowH)));
        return true;
    }

    // ================================================================ 键盘

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!isFocused() || !interactive() || items.isEmpty()) {
            return false;
        }
        rebuild();
        List<T> visibleItems = new ArrayList<>();
        for (Object r : rows) {
            if (!(r instanceof Header)) {
                visibleItems.add(cast(r));
            }
        }
        if (visibleItems.isEmpty()) {
            return false;
        }
        int cur = keyItem == null ? -1 : visibleItems.indexOf(keyItem);
        if (cur < 0 && !selection.isEmpty()) {
            cur = visibleItems.indexOf(selection.iterator().next());
        }
        int next;
        switch (key) {
            case GLFW.GLFW_KEY_DOWN:
                next = Math.min(visibleItems.size() - 1, cur + 1);
                break;
            case GLFW.GLFW_KEY_UP:
                next = Math.max(0, cur < 0 ? 0 : cur - 1);
                break;
            case GLFW.GLFW_KEY_HOME:
                next = 0;
                break;
            case GLFW.GLFW_KEY_END:
                next = visibleItems.size() - 1;
                break;
            case GLFW.GLFW_KEY_ENTER:
            case GLFW.GLFW_KEY_KP_ENTER:
                if (cur >= 0 && onDoubleClick != null) {
                    onDoubleClick.accept(visibleItems.get(cur));
                }
                return true;
            default:
                return false;
        }
        T item = visibleItems.get(next);
        keyItem = item;
        if (onClick != null) {
            onClick.accept(item, mods & GLFW.GLFW_MOD_SHIFT);
        }
        ensureVisible(item, true);
        return true;
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        rebuild();
        drawn = true;
        if (pendingReveal != null && fh() > 0f) {
            T it = pendingReveal;
            pendingReveal = null;
            ensureVisible(it, false);
        }
        st.setMax(contentH - fh());
        st.update();
        boolean inside = contains(mx, my);
        boolean overBar = inside && onBar(mx, my);
        int hoverRow = inside && !overBar && !dragScrolling && interactive() ? rowAt(my) : -1;
        float x = fx();
        float w = fw() - 6f;
        UiCanvas cv = UiCanvas.current();
        cv.pushScissor(g, fx(), fy(), fw(), fh());
        try {
            if (rows.isEmpty()) {
                if (emptyState != null) {
                    try (UiBatch b = UiBatch.begin(g)) {
                        List<net.minecraft.util.FormattedCharSequence> lines = UiText.wrap(emptyState,
                                Math.max(40f, fw() - 24f), TextRole.BODY);
                        float lh = UiText.lineHeight(TextRole.BODY);
                        float ty = fy() + Math.max(8f, (fh() - lines.size() * lh) / 2f);
                        for (int i = 0; i < lines.size(); i++) {
                            float lw = UiText.width(lines.get(i), TextRole.BODY);
                            b.text(lines.get(i), fx() + (fw() - lw) / 2f, ty + i * lh, TextRole.BODY,
                                    Ui.text(Tone.HINT));
                        }
                    }
                }
                return;
            }
            float scroll = st.pos();
            int first = Math.max(0, LayoutMath.rowAt(tops, rows.size(), scroll) - 1);
            float bottom = scroll + fh();
            // 先一批画所有可见行的底和组标题，再逐行交给 renderer 画内容
            int last = first;
            try (UiBatch b = UiBatch.begin(g)) {
                for (int i = first; i < rows.size() && tops[i] < bottom; i++) {
                    last = i;
                    float ry = fy() + tops[i] - scroll;
                    float rh = heights[i];
                    Object r = rows.get(i);
                    if (r instanceof Header h) {
                        drawHeader(b, h, x + rowLeft, ry, w - rowLeft - rowRight, rh, i == hoverRow);
                        continue;
                    }
                    T item = cast(r);
                    boolean sel = selection.contains(item);
                    float rx = x + rowLeft;
                    float rw = w - rowLeft - rowRight;
                    boolean hov = i == hoverRow;
                    PartState rs = PartState.of(hov, false, hov ? 1f : 0f, 0f, false, false, sel);
                    if (!renderer.paintsOwnRows()) {
                        Ui.paint(b, Part.LIST_ROW, rs, rx, ry, rw, rh);
                    }
                    if (showFocusRing() && Objects.equals(item, keyItem)) {
                        drawFocus(b, Part.LIST_ROW, rx, ry, rw, rh);
                    }
                }
            }
            for (int i = first; i <= last; i++) {
                Object r = rows.get(i);
                if (r instanceof Header) {
                    continue;
                }
                T item = cast(r);
                float ry = fy() + tops[i] - scroll;
                RowState state = new RowState(i == hoverRow, selection.contains(item),
                        isFocused() && Objects.equals(item, keyItem), compact);
                renderer.render(g, item, x + rowLeft, ry, w - rowLeft - rowRight, heights[i], state,
                        i == hoverRow ? mx : FAR, i == hoverRow ? my : FAR);
            }
        } finally {
            cv.popScissor(g);
        }
        if (st.scrollable()) {
            try (UiBatch b = UiBatch.begin(g)) {
                st.drawBar(b, fx(), fy() + barTop, fw() - barRight, fh() - barTop - barBottom, contentH, overBar);
            }
        }
    }

    private void drawHeader(UiBatch b, Header h, float x, float y, float w, float rh, boolean hover) {
        if (groups == null) {
            return;
        }
        Group<T> gr = groups.get(h.group());
        boolean open = !collapsed.contains(gr.title().getString());
        b.icon(open ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT, x + 1f, y + (rh - UiTheme.ICON_SMALL) / 2f,
                UiTheme.ICON_SMALL, Ui.text(hover ? Tone.SECONDARY : Tone.HINT));
        float tx = x + UiTheme.ICON_SMALL + UiTheme.S2;
        TextRole role = TextRole.CAPTION;
        float tw = b.textEllipsized(gr.title(), tx, UiText.centerY(y, rh, role), w * 0.6f, role,
                Ui.text(hover ? Tone.PRIMARY : Tone.SECONDARY));
        Component count = Component.literal(Integer.toString(gr.items().size()));
        float cw = UiText.width(count, role);
        b.text(count, x + w - cw - UiTheme.S2, UiText.centerY(y, rh, role), role, Ui.text(Tone.HINT));
        float rs = tx + tw + UiTheme.S3;
        float re = x + w - cw - UiTheme.S2 - UiTheme.S3;
        if (re - rs > 4f) {
            UiDecor.dashedHLine(b, rs, re, y + rh / 2f, 1.5f, 1.5f, UiDecor.SECTION_RULE);
        }
    }
}
