package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.ScrollState;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Kind;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows.Row;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows.Type;
import pers.roinflam.structworkshop.client.ui.theme.Metrics;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.TabColumn;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 一列分类（规格 7.1）：结构库的分类栏，以及分类下拉、「移动到分类…」两种弹层的内容。排法见 {@link CategoryRows}。
 *
 * <p>一项：底由主题画（{@link Part#CATEGORY_ROW}），左 6 起 10 的记号（全部是网格、未分类是文件夹、自带是锁、
 * 自建是标签），记号右 6 起名字，个数靠右、离右边 6；名字放不下时截短，悬停显示全名。组头左 6、字落在顶下 4 起的
 * 8 高一行里。选中、点击、右键都交给 {@link Host}，这里不存筛选状态。
 *
 * <p>scrolls 为真时自己滚（分类栏）；为假时高度就是整列的高，放在弹层里由弹层滚。
 */
class CategoryList extends SwWidget {
    /** 分类列表的使用方：分类栏、分类下拉、「移动到分类…」各给一个。 */
    interface Host {
        /** 这一项画不画成选中。 */
        boolean selected(String key);

        /** 左键点了一项；ctrl 为真表示按着 Ctrl。 */
        void pick(String key, boolean ctrl);

        /** 右键点了一项；row 是那一行（界面像素），菜单挂在它下面。 */
        void context(Category c, Rect row);

        /** 点了末尾的「新建分类…」。 */
        void create();
    }

    /** 记号离左边、名字离记号、个数离右边。 */
    private static final float PAD = UiTheme.S3;
    private static final float PLAIN_PAD = 4f, PLAIN_SCROLL = 8f;
    /** 组头的字从顶下多少开始，占多高的一行。 */
    private static final float HEADER_TOP = UiTheme.S2;
    private static final float HEADER_LINE = 8f;
    /** 分隔线离左右两边、离这一行的顶。 */
    private static final float SEP_INSET = UiTheme.S2;
    private static final float SEP_TOP = UiTheme.S1;

    private final Host host;
    private final boolean includeAll;
    private final boolean newRow;
    private final boolean scrolls;
    private List<Row> rows = List.of();
    private float contentH;
    private final ScrollState st = new ScrollState();
    private boolean pressArmed;
    private boolean dragScrolling;
    private boolean barPress;
    private float pressX;
    private float pressY;
    private int pressRow = -1;
    private int pressButton;

    CategoryList(Host host, boolean includeAll, boolean newRow, boolean scrolls) {
        super(Component.empty());
        this.host = host;
        this.includeAll = includeAll;
        this.newRow = newRow;
        this.scrolls = scrolls;
    }

    /** 不是分类的一列（游戏内结构的来源模组）：名字由调用方按键给，也没有「新建分类」那一行。 */
    @Nullable
    private java.util.function.Function<String, Component> names;

    CategoryList names(java.util.function.Function<String, Component> names) {
        this.names = names;
        return this;
    }

    private Component nameOf(Category c) {
        if (names != null) {
            return names.apply(c.key());
        }
        return CategoryModel.ALL.equals(c.key()) ? Names.t("category.all") : CategoryNames.display(c.key());
    }

    static CategoryRows.Metrics metrics() {
        Metrics m = Ui.metrics();
        return new CategoryRows.Metrics(m.categoryRowH(), m.groupHeaderH(), 5f, 1f);
    }

    /** 分类栏画成贴窗口边的一列标签（进度主题）时的画法；弹层里的分类列表不换。 */
    @Nullable
    private TabColumn column() {
        return scrolls ? Ui.skin().tabColumn() : null;
    }

    /** 标签列一张挨一张、分组之间隔 groupGap（组头和分隔线只占这道缝、不写字），「新建分类」是最后一张。 */
    private CategoryRows.Metrics rowMetrics() {
        TabColumn col = column();
        return col == null ? metrics() : new CategoryRows.Metrics(col.tabH(), col.groupGap(), col.groupGap(), 0f);
    }

    void setCategories(List<Category> cats) {
        rows = CategoryRows.layout(cats, includeAll, names == null && (newRow || column() != null), rowMetrics());
        if (book() && column() == null) {
            rows = bookRows(rows);
        }
        contentH = CategoryRows.height(rows);
    }

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /**
     * 图册（原型 .cat / .cath / .catn）：行 14、组头 12、行间不留缝；「未分类」前空 4，「新建分类…」一行 13 紧跟在后面。
     */
    private static List<Row> bookRows(List<Row> in) {
        List<Row> out = new java.util.ArrayList<>(in.size());
        float y = 0f;
        for (int i = 0; i < in.size(); i++) {
            Row r = in.get(i);
            float h = switch (r.type()) {
                case ITEM -> BOOK_ITEM_H;
                case HEADER -> BOOK_HEADER_H;
                case NEW -> BOOK_NEW_H;
                case SEPARATOR -> i + 1 < in.size() && in.get(i + 1).type() == Type.ITEM ? BOOK_SEP_H : 0f;
            };
            out.add(new Row(r.type(), r.category(), r.group(), y, h));
            y += h;
        }
        return out;
    }

    private static final float BOOK_ITEM_H = 14f, BOOK_HEADER_H = 12f, BOOK_NEW_H = 13f, BOOK_SEP_H = 4f;

    @Override
    public float preferredHeight(float width) {
        return contentH;
    }

    float scroll() {
        return st.target();
    }

    void scrollTo(float y) {
        st.setMax(contentH - fh());
        st.scrollTo(y, false);
    }

    /** 把某个分类滚进可视范围。 */
    void reveal(String key) {
        int i = CategoryRows.indexOf(rows, key);
        if (i < 0 || !scrolls) {
            return;
        }
        Row r = rows.get(i);
        st.setMax(contentH - fh());
        float t = st.target();
        if (r.y() < t) {
            st.scrollTo(r.y(), true);
        } else if (r.bottom() > t + fh()) {
            st.scrollTo(r.bottom() - fh(), true);
        }
    }

    private int rowAt(double my) {
        int i = CategoryRows.rowAt(rows, (float) (my - fy() + (scrolls ? st.pos() : 0f)));
        if (i < 0) {
            return -1;
        }
        Type t = rows.get(i).type();
        return t == Type.ITEM || t == Type.NEW ? i : -1;
    }

    private boolean onBar(double mx, double my) {
        return scrolls && st.onBar(mx, my, fx(), fy(), fw(), fh());
    }

    @Override
    public boolean capturesDrag() {
        return scrolls;
    }

    // ================================================================ 鼠标

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!visible || !contains(mx, my) || !interactive()) {
            return false;
        }
        if (button == 0 && onBar(mx, my)) {
            barPress = true;
            st.pressBar(my, fy() + 2f, fh() - 4f, contentH);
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
            st.dragBar(my, fy() + 2f, fh() - 4f, contentH);
            return true;
        }
        if (dragScrolling) {
            st.drag((float) my);
            return true;
        }
        if (pressArmed && scrolls && st.scrollable()) {
            float ddx = (float) mx - pressX;
            float ddy = (float) my - pressY;
            if (ddx * ddx + ddy * ddy > 16f) {
                dragScrolling = true;
                st.beginDrag(pressY);
                st.drag((float) my);
            }
        }
        return pressArmed;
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
            return false;
        }
        pressArmed = false;
        int i = rowAt(my);
        if (i < 0 || i != pressRow || !contains(mx, my) || button != pressButton) {
            return true;
        }
        Row r = rows.get(i);
        if (r.type() == Type.NEW) {
            if (button == 0) {
                host.create();
            }
            return true;
        }
        Category c = r.category();
        if (c == null) {
            return true;
        }
        if (button == 0) {
            host.pick(c.key(), Screen.hasControlDown());
        } else if (button == 1) {
            host.context(c, new Rect(fx(), rowTop(r), fw(), r.h()));
        }
        return true;
    }

    @Override
    public void cancelPress() {
        super.cancelPress();
        pressArmed = false;
    }

    @Override
    protected boolean onScroll(double mx, double my, double delta) {
        if (!scrolls || !st.scrollable()) {
            return false;
        }
        st.wheel((float) (-delta * ScrollState.wheelStep(rowMetrics().itemH())));
        return true;
    }

    private float rowTop(Row r) {
        return fy() + r.y() - (scrolls ? st.pos() : 0f);
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        if (scrolls) {
            st.setMax(contentH - fh());
            st.update();
        }
        boolean inside = contains(mx, my);
        boolean overBar = inside && onBar(mx, my);
        int hover = inside && !overBar && !dragScrolling && interactive() ? rowAt(my) : -1;
        UiCanvas cv = UiCanvas.current();
        TabColumn col = column();
        // 标签列选中的那张比列宽、往两边伸出去；放得下不用滚时不裁，免得把伸出去的那截裁掉
        boolean clip = scrolls && (col == null || st.scrollable());
        if (clip) {
            cv.pushScissor(g, fx(), fy(), fw(), fh());
        }
        if (col != null) {
            try {
                drawTabs(g, col, hover);
            } finally {
                if (clip) {
                    cv.popScissor(g);
                }
            }
            if (st.scrollable()) {
                try (UiBatch b = UiBatch.begin(g)) {
                    st.drawBar(b, fx(), fy() + 2f, fw(), fh() - 4f, contentH, overBar);
                }
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            float top = fy();
            float bottom = fy() + fh();
            if (book()) {
                for (int i = 0; i < rows.size(); i++) {
                    Row r = rows.get(i);
                    float y = (float) Math.floor(rowTop(r));
                    if (y + r.h() >= top && y <= bottom) {
                        drawBookRow(b, r, y, i == hover, mx, my);
                    }
                }
            }
            for (int i = 0; i < rows.size() && !book(); i++) {
                Row r = rows.get(i);
                float y = rowTop(r);
                if (y + r.h() < top || y > bottom) {
                    continue;
                }
                switch (r.type()) {
                    case HEADER -> {
                        Component t = Names.t(r.group() == CategoryRows.Group.PRESET
                                ? "category.group.preset" : "category.group.custom");
                        float hx = fx() + PAD;
                        if (Ui.skin().plainControls()) {
                            // 经典菜单的段头在行宽里居中（行宽让出右边的滚动条位）
                            hx = (float) Math.floor(fx() + Math.max(0f, (rowW() - UiText.width(t, TextRole.BODY)) / 2f));
                        }
                        b.textEllipsized(t, hx, UiText.centerY(y + HEADER_TOP, HEADER_LINE, TextRole.BODY),
                                fw() - 2 * PAD, TextRole.BODY, Ui.text(Tone.HINT));
                    }
                    case SEPARATOR -> {
                        if (!Ui.skin().plainControls()) {
                            b.quad(fx() + SEP_INSET, y + SEP_TOP, fx() + fw() - SEP_INSET,
                                    y + SEP_TOP + b.px(), Ui.palette().divider());
                        }
                    }
                    case NEW -> {
                        boolean hov = i == hover;
                        Ui.paint(b, Part.CATEGORY_ROW, rowState(hov, false), fx(), y, fw(), r.h());
                        float iconY = y + (r.h() - UiTheme.ICON) / 2f;
                        b.icon(UiIcon.PLUS, fx() + PAD, iconY, UiTheme.ICON, Ui.text(Tone.SECONDARY));
                        float tx = fx() + PAD + UiTheme.ICON + PAD;
                        b.textEllipsized(Names.t("overview.new_category"), tx, UiText.centerY(y, r.h(), TextRole.BODY),
                                fx() + fw() - PAD - tx, TextRole.BODY, Ui.text(hov ? Tone.PRIMARY : Tone.SECONDARY));
                    }
                    case ITEM -> drawItem(b, r, y, i == hover, mx, my);
                }
            }
        } finally {
            if (scrolls) {
                cv.popScissor(g);
            }
        }
        if (scrolls && st.scrollable()) {
            try (UiBatch b = UiBatch.begin(g)) {
                st.drawBar(b, fx(), fy() + 2f, fw(), fh() - 4f, contentH, overBar);
            }
        }
    }

    /** 标签列：先画没选中的，再画选中的那张（压在邻近的标签和窗口框上）；组头和分隔线只是缝。 */
    private void drawTabs(GuiGraphics g, TabColumn col, int hover) {
        Rect area = new Rect(fx(), fy(), fw(), fh());
        boolean left = col.left(area);
        float top = fy();
        float bottom = fy() + fh();
        try (UiBatch b = UiBatch.begin(g)) {
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < rows.size(); i++) {
                    Row r = rows.get(i);
                    if (r.type() != Type.ITEM && r.type() != Type.NEW) {
                        continue;
                    }
                    Category c = r.category();
                    boolean sel = r.type() == Type.ITEM && c != null && host.selected(c.key());
                    if (sel != (pass == 1)) {
                        continue;
                    }
                    float y = (float) Math.floor(rowTop(r));
                    if (y + r.h() < top || y > bottom) {
                        continue;
                    }
                    Rect row = new Rect((float) Math.floor(fx()), y, Math.round(fw()), r.h());
                    boolean hov = i == hover;
                    if (r.type() == Type.NEW) {
                        Component name = Names.t("overview.new_category");
                        col.paint(b, row, rowState(hov, false), left, null, name, null, false, true);
                        offerTabTip(hov, name, row, "new");
                        continue;
                    }
                    if (c == null) {
                        continue;
                    }
                    String icon = CategoryModel.ALL.equals(c.key()) ? "category.all"
                            : c.key().isEmpty() ? "category.none"
                            : c.kind() == Kind.PRESET ? "category." + c.key().substring(1) : "category.custom";
                    Component name = nameOf(c);
                    col.paint(b, row, rowState(hov, sel), left, icon, name, Integer.toString(c.count()),
                            c.kind() == Kind.CUSTOM, false);
                    offerTabTip(hov, name, row, c.key());
                }
            }
        }
    }

    /** 只放图标的标签、名字放不下的标签：悬停时提示全名。 */
    private void offerTabTip(boolean hov, Component name, Rect row, String key) {
        SwScreen s = screen();
        if (!hov || s == null) {
            return;
        }
        TabColumn col = column();
        float room = col == null ? row.w() : col.nameWidth(row, col.left(new Rect(fx(), fy(), fw(), fh())));
        if (UiText.width(name, TextRole.BODY) > room + 0.01f) {
            s.offerTooltip(java.util.List.of(this, key), SwTooltip.of(name));
        }
    }

    private static PartState rowState(boolean hov, boolean sel) {
        return PartState.of(hov, false, hov ? 1f : 0f, 0f, false, false, sel);
    }

    private void drawItem(UiBatch b, Row r, float y, boolean hov, float mx, float my) {
        Category c = r.category();
        if (c == null) {
            return;
        }
        boolean sel = host.selected(c.key());
        float h = r.h();
        if (Ui.skin().plainControls()) {
            drawPlainItem(b, c, sel, hov, y, h);
            return;
        }
        Ui.paint(b, Part.CATEGORY_ROW, rowState(hov, sel), fx(), y, fw(), h);
        UiIcon icon = CategoryModel.ALL.equals(c.key()) ? UiIcon.GRID : c.key().isEmpty() ? UiIcon.FOLDER
                : c.kind() == Kind.PRESET ? UiIcon.LOCK : UiIcon.TAG;
        // 记号：选中是强调色，自建分类是强调色的浅字，其余弱字
        int iconColor = Ui.text(sel ? Tone.LINK : c.kind() == Kind.CUSTOM ? Tone.ACCENT : Tone.HINT);
        b.icon(icon, fx() + PAD, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON, iconColor);
        float ty = UiText.centerY(y, h, TextRole.BODY);
        Component count = Component.literal(Integer.toString(c.count()));
        float cw = UiText.width(count, TextRole.BODY);
        float cx = fx() + fw() - PAD - cw;
        b.text(count, cx, ty, TextRole.BODY, Ui.text(c.count() > 0 ? Tone.HINT : Tone.DISABLED));
        float nx = fx() + PAD + UiTheme.ICON + PAD;
        Component name = nameOf(c);
        float room = cx - PAD - nx;
        FormattedCharSequence shown = UiText.ellipsize(name, room, TextRole.BODY);
        b.text(shown, nx, ty, TextRole.BODY, Ui.text(sel ? Tone.SELECTED : hov ? Tone.PRIMARY : Tone.SECONDARY));
        SwScreen s = screen();
        if (hov && s != null && UiText.width(name, TextRole.BODY) > room + 0.01f) {
            // 按分类键报：从一项移到另一项时提示重新计时
            s.offerTooltip(java.util.List.of(this, c.key()), SwTooltip.of(name));
        }
    }

    private static final String[] BOOK_SYS = {".....", ".###.", "#...#", "#...#", "#...#", ".###.", "....."};
    private static final String[] BOOK_PRESET = {".....", ".....", ".###.", ".###.", ".###.", ".....", "....."};
    private static final String[] BOOK_MINE = {"....#", "...##", "..##.", ".##..", "##...", "#....", "....."};

    /**
     * 图册的一行。分类项：左 4 一个 5×7 记号（全部 / 未分类是小圈、自带是方点、自建是蓝笔尖），隔 3 写名字，
     * 名字后隔 2 一条点线到个数前 2，个数右对齐、离右边 4（个数位至少 12 宽）；字顶都在行顶下 3。
     * 组头：字在行顶下 4，后面隔 4 一条淡线拉到离右边 5。
     */
    private void drawBookRow(UiBatch b, Row r, float y, boolean hov, float mx, float my) {
        float x = (float) Math.floor(fx());
        float right = (float) Math.floor(fx() + fw());
        int sepia = Ui.text(Tone.SECONDARY);
        switch (r.type()) {
            case HEADER -> {
                Component t = Names.t(r.group() == CategoryRows.Group.PRESET
                        ? "category.group.preset" : "category.group.custom");
                b.text(t, x + 4f, y + 4f, TextRole.BODY, sepia);
                float lx = x + 4f + BookPaper.width(t) + 4f;
                if (right - 5f > lx) {
                    b.quad(lx, y + 9f, right - 5f, y + 10f,
                            pers.roinflam.structworkshop.client.ui.theme.BookSkin.RULE);
                }
            }
            case NEW -> BookPaper.link(b, Names.t("overview.new_category"), x + 4f, y + 3f, hov, true, Tone.LINK);
            case ITEM -> {
                Category c = r.category();
                if (c == null) {
                    return;
                }
                boolean sel = host.selected(c.key());
                Ui.paint(b, Part.CATEGORY_ROW, rowState(hov, sel), x, y, right - x, r.h());
                boolean sys = CategoryModel.ALL.equals(c.key()) || c.key().isEmpty();
                String[] mark = sys ? BOOK_SYS : c.kind() == Kind.CUSTOM ? BOOK_MINE : BOOK_PRESET;
                int mc = c.kind() == Kind.CUSTOM && !sys ? Ui.text(Tone.LINK) : sepia;
                for (int ry = 0; ry < mark.length; ry++) {
                    for (int rx = 0; rx < 5; rx++) {
                        if (mark[ry].charAt(rx) == '#') {
                            b.quad(x + 4f + rx, y + 3f + ry, x + 5f + rx, y + 4f + ry, mc);
                        }
                    }
                }
                Component count = Component.literal(Integer.toString(c.count()));
                float cw = BookPaper.width(count);
                float cx = right - 4f - cw;
                b.text(count, cx, y + 3f, TextRole.BODY, sepia);
                float leadEnd = Math.min(cx, right - 4f - 12f) - 2f;
                float nx = x + 12f;
                Component name = nameOf(c);
                float room = Math.max(0f, leadEnd - 4f - 2f - nx);
                FormattedCharSequence shown = UiText.ellipsize(name, room, TextRole.BODY);
                b.text(shown, nx, y + 3f, TextRole.BODY, Ui.text(Tone.PRIMARY));
                // 点线的点从右往左每 2 一个（原型 dots.png 靠右平铺）
                float ls = nx + (float) Math.ceil(UiText.width(shown, TextRole.BODY)) + 2f;
                for (float dx = leadEnd - 2f; dx >= ls; dx -= 2f) {
                    b.quad(dx, y + 9f, dx + 1f, y + 10f, pers.roinflam.structworkshop.client.ui.theme.BookSkin.PALE);
                }
                SwScreen s = screen();
                if (hov && s != null && UiText.width(name, TextRole.BODY) > room + 0.01f) {
                    s.offerTooltip(java.util.List.of(this, c.key()), SwTooltip.of(name));
                }
            }
            default -> {
            }
        }
    }

    /** 行宽：经典菜单照选择世界给滚动条让出右边 8，别的主题占满。 */
    private float rowW() {
        return Ui.skin().plainControls() ? fw() - PLAIN_SCROLL : fw();
    }

    /** 经典菜单：只写名字和个数，左右各空 4，名字一律白字，选中靠行框。 */
    private void drawPlainItem(UiBatch b, Category c, boolean sel, boolean hov, float y, float h) {
        float w = rowW();
        Ui.paint(b, Part.CATEGORY_ROW, rowState(hov, sel), fx(), y, w, h);
        float ty = UiText.centerY(y, h, TextRole.BODY);
        Component count = Component.literal(Integer.toString(c.count()));
        float cx = fx() + w - PLAIN_PAD - UiText.width(count, TextRole.BODY);
        b.text(count, cx, ty, TextRole.BODY, Ui.text(c.count() > 0 ? Tone.HINT : Tone.DISABLED));
        float nx = fx() + PLAIN_PAD;
        Component name = nameOf(c);
        float room = cx - PLAIN_PAD - nx;
        b.text(UiText.ellipsize(name, room, TextRole.BODY), nx, ty, TextRole.BODY, Ui.text(Tone.PRIMARY));
        SwScreen s = screen();
        if (hov && s != null && UiText.width(name, TextRole.BODY) > room + 0.01f) {
            s.offerTooltip(java.util.List.of(this, c.key()), SwTooltip.of(name));
        }
    }

    /** 列在界面上的某一行（弹层里定位用）；没有这一项时为 null。 */
    @Nullable
    Rect rowRect(String key) {
        int i = CategoryRows.indexOf(rows, key);
        if (i < 0) {
            return null;
        }
        Row r = rows.get(i);
        return new Rect(fx(), rowTop(r), fw(), r.h());
    }
}
