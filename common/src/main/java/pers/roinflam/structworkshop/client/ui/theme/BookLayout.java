package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy.TopBar;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 图册的结构库版式：摊开的一本书，左页目录（分类栏 + 列表）、右页翻到的结构，书下面一排原版按钮（新建、导入、更多、关闭），
 * 页签夹在书的右边。界面宽 &lt; 600 只摊一页，目录和结构页二选一。
 *
 * <p>所有量都是整界面像素，居中一律 {@code floor(空余 / 2)}，多出的一格落在右 / 下。纯算术，GameTest 直接调。
 */
public final class BookLayout implements LayoutStrategy {
    public static final BookLayout INSTANCE = new BookLayout();

    /** 界面宽小于它只摊一页。 */
    public static final float SINGLE_BELOW = 600f;
    /** 界面高小于它时书的上下留白、书和按钮的间隔都收成 4。 */
    public static final float SHORT_BELOW = 300f;
    public static final int MAX_PAGE_W = 430, MAX_BOOK_H = 500;
    /** 书下按钮：原版 98×20，间隔 4，字两边至少留 6。 */
    public static final int BUTTON_W = 98, BUTTON_H = 20, BUTTON_GAP = 4, BUTTON_PAD = 6;
    /** 页内能写字的范围：上 12、下 13；摊开时外侧 18、中缝侧 12；单页左 16、右 18。 */
    public static final int PAD_TOP = 12, PAD_BOTTOM = 13, PAD_OUTER = 18, PAD_GUTTER = 12,
            PAD_SINGLE_L = 16, PAD_SINGLE_R = 18;
    public static final int TITLE_H = 16, SEARCH_H = 12, ROW_GAP = 2, HEAD_GAP = 4;
    /** 分类栏宽；页宽 &lt; 410 时收窄。栏和列表之间一条竖线，左右各空 4。 */
    public static final int CAT_W = 112, CAT_W_NARROW = 92, CAT_NARROW_PAGE = 410, RULE_PAD = 4;
    public static final int STATS_H = 10, STATS_GAP = 2, SCROLL_SLOT = 6, SCROLL_W = 3, LIST_INSET = 3;
    /** 纸宽到 400 起图版单占左边一整条，右边 250 写字（= 纸宽 − 256 是图版宽，隔 6）。 */
    public static final int WIDE_PAGE = 400, TEXT_COL = 250, PLATE_GAP = 6;
    /** 图版下面两行工具条：离图版 2、高 20；图版那一栏比图版高出的部分。 */
    public static final int TOOLS_GAP = 2, TOOLS_H = 20, PLATE_COL_EXTRA = 46;
    /** 纸窄时左上角的小图版：概览大一号；界面矮时再小一号。 */
    public static final int PLATE_OVERVIEW = 96, PLATE_OTHER = 46, PLATE_OVERVIEW_SHORT = 54, PLATE_OTHER_SHORT = 34;
    public static final int HEADER_H = 20, RULE_GAP = 3, RULE_H = 3, BACK_H = 10;
    /** 纸窄时图版右边的几行：名称、ID 各 10，隔 2 是稀有度那行 10；概览页再隔 4 写摘要。 */
    public static final int INFO_LINE = 10, INFO_RARITY_Y = 22, INFO_H = 32, INFO_SUMMARY_GAP = 4;
    public static final int FOOTER_H = 13, FOOTER_INSET = 10, APPLY_H = 13, APPLY_GAP = 2;
    /** 页签：13×25，步距 26，翻到的宽 27、向左伸 14 盖过封皮；第一张离书顶 16。 */
    public static final int TAB_W = 13, TAB_H = 25, TAB_STEP = 26, TAB_SEL_W = 27, TAB_REACH = 14, TAB_TOP = 16;

    private BookLayout() {
    }

    /**
     * 书本身：摊开 / 单页、书的矩形、一页宽、能写字的宽、书和按钮的间隔，以及左右两页（单页时只有 left）能写字的范围。
     *
     * @param small 界面高 &lt; 300
     */
    public record Book(boolean small, boolean spread, Rect book, int pw, int cw, int gap, Rect left, Rect right) {
        /** 书下按钮排的顶。 */
        public float buttonsY() {
            return book.bottom() + gap;
        }
    }

    public static Book book(float uiW, float uiH) {
        boolean small = uiH < SHORT_BELOW;
        int m = small ? 32 : 42;
        int gap = small ? 4 : 6;
        boolean spread = uiW >= SINGLE_BELOW;
        int bh = (int) Math.min(Math.floor(uiH) - m, MAX_BOOK_H);
        int by = small ? 4 : (int) Math.max(8, Math.floor((uiH - bh - (gap + BUTTON_H)) / 2f));
        int pw = spread ? (int) Math.min(Math.floor((uiW - 48) / 2f), MAX_PAGE_W)
                : (int) Math.min(Math.floor(uiW) - 46, MAX_PAGE_W);
        int bw = spread ? 2 * pw : pw;
        int bx = (int) Math.floor((uiW - bw) / 2f);
        Rect book = new Rect(bx, by, bw, bh);
        float ty = by + PAD_TOP;
        float th = bh - PAD_TOP - PAD_BOTTOM;
        if (spread) {
            int cw = pw - PAD_OUTER - PAD_GUTTER;
            return new Book(small, true, book, pw, cw, gap,
                    new Rect(bx + PAD_OUTER, ty, cw, th), new Rect(bx + pw + PAD_GUTTER, ty, cw, th));
        }
        int cw = pw - PAD_SINGLE_L - PAD_SINGLE_R;
        Rect page = new Rect(bx + PAD_SINGLE_L, ty, cw, th);
        return new Book(small, false, book, pw, cw, gap, page, page);
    }

    /**
     * 书下一排按钮：每个 {@code max(98, 字宽 + 12)}、隔 4、整排在界面里居中；整排比界面宽 − 8 还宽时等分压窄。
     */
    public static List<Rect> buttonRow(float uiW, float y, float[] wants) {
        int n = wants.length;
        List<Rect> out = new ArrayList<>(n);
        if (n == 0) {
            return out;
        }
        float[] ws = new float[n];
        float total = BUTTON_GAP * (n - 1);
        for (int i = 0; i < n; i++) {
            ws[i] = (float) Math.ceil(Math.max(BUTTON_W, wants[i]));
            total += ws[i];
        }
        float room = Math.max(0f, (float) Math.floor(uiW) - 8f);
        if (total > room) {
            float each = (float) Math.floor((room - BUTTON_GAP * (n - 1)) / n);
            for (int i = 0; i < n; i++) {
                ws[i] = Math.max(0f, each);
            }
            total = each * n + BUTTON_GAP * (n - 1);
        }
        float x = (float) Math.floor((uiW - total) / 2f);
        for (int i = 0; i < n; i++) {
            out.add(new Rect(x, y, ws[i], BUTTON_H));
            x += ws[i] + BUTTON_GAP;
        }
        return out;
    }

    /**
     * 结构库各块（5 notes §6 两张表）。没有的块是 {@link Rect#EMPTY}。listStats 在 list 底部之内；
     * contentScroll 是没有应用条时的滚动区，有应用条时高少 {@code APPLY_H + APPLY_GAP}。
     * tabX / tabSelX 是没翻到 / 翻到的页签左边，第一张页签顶在 tabY，往下每张 {@link #TAB_STEP}。
     */
    public record Regions(Book book, boolean listPage, boolean detailPage, boolean wide,
                          Rect titleRow, Rect searchRow, Rect categories, Rect catRule,
                          Rect list, Rect listScroll, Rect listScrollbar, Rect listStats,
                          Rect back, Rect header, Rect rule, Rect previewCol, Rect plate, Rect tools,
                          Rect content, Rect contentScroll, Rect applyBar, Rect footer,
                          float tabX, float tabSelX, float tabY, List<Rect> buttons) {
    }

    /**
     * @param showDetail 单页时翻到了结构页（摊开时两页都在，不看它）
     * @param overview   当前是概览页（纸窄时小图版大一号）
     * @param collapsed  预览收起：图版那一栏整个拿掉，双线下一行写「预览已收起」，正文占满整页（只在纸宽时有）
     * @param buttonWs   书下按钮各自想要的宽
     */
    public static Regions regions(float uiW, float uiH, boolean showDetail, boolean overview, boolean collapsed,
                                  float[] buttonWs) {
        Book bk = book(uiW, uiH);
        boolean listPage = bk.spread() || !showDetail;
        boolean detailPage = bk.spread() || showDetail;
        Rect titleRow = Rect.EMPTY, searchRow = Rect.EMPTY, categories = Rect.EMPTY, catRule = Rect.EMPTY;
        Rect list = Rect.EMPTY, listScroll = Rect.EMPTY, listScrollbar = Rect.EMPTY, listStats = Rect.EMPTY;
        if (listPage) {
            Rect p = bk.left();
            titleRow = new Rect(p.x(), p.y(), p.w(), TITLE_H);
            searchRow = new Rect(p.x(), titleRow.bottom() + ROW_GAP, p.w(), SEARCH_H);
            float top = searchRow.bottom() + HEAD_GAP;
            float h = p.bottom() - top;
            float lx = p.x();
            if (bk.spread()) {
                int catW = bk.pw() < CAT_NARROW_PAGE ? CAT_W_NARROW : CAT_W;
                categories = new Rect(p.x(), top, catW, h);
                catRule = new Rect(categories.right() + RULE_PAD, top, 1, h);
                lx = catRule.right() + RULE_PAD;
            }
            list = new Rect(lx, top, p.right() - lx, h);
            listScroll = new Rect(lx, top, list.w() - SCROLL_SLOT, h - STATS_H - STATS_GAP);
            listScrollbar = new Rect(list.right() - SCROLL_W, top, SCROLL_W, listScroll.h());
            listStats = new Rect(lx, list.bottom() - STATS_H, list.w(), STATS_H);
        }
        Rect back = Rect.EMPTY, header = Rect.EMPTY, rule = Rect.EMPTY, previewCol = Rect.EMPTY, plate = Rect.EMPTY;
        Rect tools = Rect.EMPTY, content = Rect.EMPTY, contentScroll = Rect.EMPTY, applyBar = Rect.EMPTY;
        Rect footer = Rect.EMPTY;
        boolean wide = false;
        if (detailPage) {
            Rect p = bk.right();
            footer = new Rect(p.x() + FOOTER_INSET, p.bottom() - FOOTER_H, p.w() - 2 * FOOTER_INSET, FOOTER_H);
            float bottom = footer.y() - HEAD_GAP;
            float top = p.y();
            if (!bk.spread()) {
                back = new Rect(p.x(), top, p.w(), BACK_H);
                top = back.bottom() + ROW_GAP;
            }
            wide = p.w() >= WIDE_PAGE;
            float bodyTop;
            if (wide) {
                header = new Rect(p.x(), top, p.w(), HEADER_H);
                rule = new Rect(p.x(), header.bottom() + RULE_GAP, p.w(), RULE_H);
                bodyTop = rule.bottom() + HEAD_GAP;
                if (collapsed) {
                    // 收起时双线下面一行「预览已收起 · 尺寸」+ 右端「展开预览」，正文从它下面占满整页
                    plate = new Rect(p.x(), bodyTop, p.w(), BACK_H);
                    content = new Rect(p.x(), plate.bottom() + HEAD_GAP, p.w(), bottom - plate.bottom() - HEAD_GAP);
                } else {
                    float pwid = p.w() - (TEXT_COL + PLATE_GAP);
                    previewCol = new Rect(p.x(), bodyTop, pwid, bottom - bodyTop);
                    plate = new Rect(p.x(), bodyTop, pwid, previewCol.h() - PLATE_COL_EXTRA);
                    tools = new Rect(p.x(), plate.bottom() + TOOLS_GAP, pwid, TOOLS_H);
                    content = new Rect(previewCol.right() + PLATE_GAP, bodyTop, TEXT_COL, previewCol.h());
                }
            } else if (collapsed) {
                // 收起时不留图版，名称这几行从页左边写起
                header = new Rect(p.x(), top, p.w(), INFO_H);
                rule = new Rect(p.x(), header.bottom() + RULE_GAP, p.w(), RULE_H);
                bodyTop = rule.bottom() + HEAD_GAP;
                content = new Rect(p.x(), bodyTop, p.w(), bottom - bodyTop);
            } else {
                int size = plateSize(bk.small(), overview);
                plate = new Rect(p.x(), top, size, size);
                previewCol = plate;
                header = new Rect(plate.right() + PLATE_GAP, top, p.right() - plate.right() - PLATE_GAP, size);
                rule = new Rect(p.x(), plate.bottom() + RULE_GAP, p.w(), RULE_H);
                bodyTop = rule.bottom() + HEAD_GAP;
                content = new Rect(p.x(), bodyTop, p.w(), bottom - bodyTop);
            }
            contentScroll = new Rect(content.x(), content.y(), content.w() - SCROLL_SLOT, content.h());
            applyBar = new Rect(content.x(), content.bottom() - APPLY_H, content.w(), APPLY_H);
        }
        Rect b = bk.book();
        return new Regions(bk, listPage, detailPage, wide, titleRow, searchRow, categories, catRule,
                list, listScroll, listScrollbar, listStats, back, header, rule, previewCol, plate, tools,
                content, contentScroll, applyBar, footer,
                b.right(), b.right() - TAB_REACH, b.y() + TAB_TOP, buttonRow(uiW, bk.buttonsY(), buttonWs));
    }

    @Override
    public LibraryLayout compute(Input in) {
        TopBar bar = in.bar();
        Slot[] row = bar != null && LibraryLayout.unused(bar, Slot.NEW) ? new Slot[] {Slot.MORE, Slot.CLOSE}
                : new Slot[] {Slot.NEW, Slot.IMPORT, Slot.MORE, Slot.CLOSE};
        float[] wants = new float[row.length];
        for (int i = 0; i < row.length; i++) {
            float fallback = switch (row[i]) {
                case NEW -> bar == null ? 0f : bar.newW();
                case IMPORT -> bar == null ? 0f : bar.importW();
                default -> 0f;
            };
            wants[i] = bar == null ? 0f : bar.want(row[i], fallback);
        }
        // 版式只在专业 / 简易切换和改窗口时重算，概览页的大图版留给结构页自己判断，这里一律按其它页的小图版
        Regions r = regions(in.uiW(), in.uiH(), in.showDetail(), false, in.collapsePreview(), wants);
        Book bk = r.book();
        Rect content = r.content();
        Rect params = content.isEmpty() ? Rect.EMPTY
                : new Rect(content.x(), content.y(), content.w(), content.h() - APPLY_H - APPLY_GAP);
        boolean single = !bk.spread();
        Rect inner = single ? bk.left()
                : new Rect(bk.left().x(), bk.left().y(), bk.right().right() - bk.left().x(), bk.left().h());
        Rect topBar = r.titleRow().isEmpty() ? Rect.EMPTY
                : new Rect(r.titleRow().x(), r.titleRow().y(), r.titleRow().w(),
                r.searchRow().bottom() - r.titleRow().y());
        Rect body = r.list().isEmpty() ? Rect.EMPTY
                : new Rect(bk.left().x(), r.list().y(), bk.left().w(), r.list().h());
        // 按区域原样放：列表控件占滚动区（连右边 6 的滚动条位），统计行另给
        // 列表控件给每行左边和第一行上面各留 3（LIST_INSET），纸上的行要贴着区域边，控件往左上多给 3
        Rect listArea = r.list().isEmpty() ? Rect.EMPTY
                : new Rect(r.list().x() - LIST_INSET, r.list().y() - LIST_INSET, r.list().w() + LIST_INSET,
                r.listScroll().h() + LIST_INSET);
        LibraryLayout.Builder lb = LibraryLayout.builder()
                .win(bk.book()).inner(inner)
                .bp(breakpoint(bk.spread())).compact(bk.small())
                .topBar(topBar).body(body).categories(r.categories()).list(listArea)
                .detail(r.detailPage() ? bk.right() : Rect.EMPTY)
                .header(r.header()).preview(r.plate()).params(params)
                .applyBar(r.applyBar().isEmpty() ? Rect.EMPTY : r.applyBar())
                .sideBySide(r.wide()).previewCollapsed(r.detailPage() && in.collapsePreview())
                .listVisible(r.listPage()).detailVisible(r.detailPage()).singleColumn(single)
                .listStats(r.listStats()).previewTools(r.tools()).flatPanels(true);
        if (r.detailPage()) {
            // 页签竖着夹在书右边：从翻到的那张向左伸出的位置算起，宽 27，往下排到书底
            lb.tabs(new Rect(r.tabSelX(), r.tabY(), r.tabX() + TAB_W - r.tabSelX(), bk.book().bottom() - r.tabY()));
        }
        if (bar == null) {
            return lb.build();
        }
        Map<Slot, Rect> slots = new EnumMap<>(Slot.class);
        for (int i = 0; i < row.length; i++) {
            slots.put(row[i], r.buttons().get(i));
        }
        if (r.listPage()) {
            searchRow(r, bar, single, slots);
        }
        if (r.detailPage()) {
            if (single) {
                slots.put(Slot.BACK, new Rect(r.back().x(), r.back().y(),
                        Math.min(r.back().w(), Math.max(0f, bar.backW())), BACK_H));
            }
            slots.put(Slot.PAGE_FOOTER, r.footer());
        }
        return lb.slots(slots).build();
    }

    /** 纸窄时左上角小图版的边长。 */
    public static int plateSize(boolean small, boolean overview) {
        return small ? (overview ? PLATE_OVERVIEW_SHORT : PLATE_OTHER_SHORT) : (overview ? PLATE_OVERVIEW : PLATE_OTHER);
    }

    /**
     * 纸窄时的结构页随页签变：概览页图版大一号；详情头高取图版和右边几行字里更高的那个，双线和页内容跟着往下挪。
     * 版式只在改窗口、切模式时重算，换页签不重算，由结构页拿当前版式按页签改一份。
     *
     * @param infoH 给定详情头宽，右边几行字一共多高
     */
    public static LibraryLayout narrowDetail(LibraryLayout l, boolean overview,
                                             java.util.function.DoubleUnaryOperator infoH) {
        Rect h = l.header();
        if (l.sideBySide() || !l.detailVisible() || h.isEmpty()) {
            return l;
        }
        Rect p = l.preview();
        Rect plate = p;
        float hx = h.x();
        if (!p.isEmpty() && !l.previewCollapsed()) {
            int size = plateSize(l.compact(), overview);
            plate = new Rect(p.x(), p.y(), size, size);
            hx = plate.right() + PLATE_GAP;
        }
        float hw = h.right() - hx;
        float hh = (float) Math.max(plate.isEmpty() ? 0f : plate.h(), infoH.applyAsDouble(hw));
        Rect header = new Rect(hx, h.y(), hw, hh);
        Rect pr = l.params();
        float top = header.bottom() + RULE_GAP + RULE_H + HEAD_GAP;
        Rect params = new Rect(pr.x(), top, pr.w(), Math.max(0f, pr.bottom() - top));
        return l.toBuilder().preview(plate).header(header).params(params).build();
    }

    /** 搜索行里可点文字的间隔（原型 .lk 的左边距），放大镜左 4、右 3。 */
    public static final int LINK_GAP = 6;
    /** 下拉、筛选、排序这几段可点文字没量宽时的保底。 */
    public static final float FILTER_FALLBACK = 36f, SORT_FALLBACK = 64f, CATEGORY_FALLBACK = 72f;

    /**
     * 标题行：标题从左 4 起，简易 / 专业贴右；搜索行：搜索横线占剩下的宽，右边从外往里是排序（贴右边，升降序在它的纸条里）、
     * 筛选、单页时的分类下拉，各隔 6。
     */
    private static void searchRow(Regions r, TopBar bar, boolean single, Map<Slot, Rect> out) {
        Rect t = r.titleRow();
        float modeW = LibraryLayout.unused(bar, Slot.MODE) ? 0f : (float) Math.ceil(bar.modeW());
        Rect mode = new Rect(t.right() - modeW, t.y() + 1, modeW, 14);
        if (modeW > 0f) {
            out.put(Slot.MODE, mode);
        }
        float tx = t.x() + 4;
        // 来源切换在标题左边，只有摊开的书才给（单页时它在「…」菜单里）
        float srcW = single ? 0f : (float) Math.ceil(LibraryLayout.sourceW(bar));
        if (srcW > 0f && srcW < mode.x() - LINK_GAP - tx - 40f) {
            out.put(Slot.SOURCE, new Rect(tx, t.y() + 1, srcW, 14));
            tx += srcW + LINK_GAP;
        }
        float titleR = modeW > 0f ? mode.x() - LINK_GAP : t.right();
        out.put(Slot.TITLE, new Rect(tx, t.y(), Math.max(0f, titleR - tx), TITLE_H));
        Rect s = r.searchRow();
        float x = s.right();
        float sortW = (float) Math.ceil(bar.want(Slot.SORT, SORT_FALLBACK));
        x -= sortW;
        out.put(Slot.SORT, new Rect(x, s.y(), sortW, SEARCH_H));
        float fw = (float) Math.ceil(bar.want(Slot.FILTER, FILTER_FALLBACK));
        x -= fw + LINK_GAP;
        out.put(Slot.FILTER, new Rect(x, s.y(), fw, SEARCH_H));
        if (single) {
            float cw = (float) Math.ceil(Math.min(CATEGORY_FALLBACK, bar.want(Slot.CATEGORY_DROPDOWN,
                    CATEGORY_FALLBACK)));
            x -= cw + LINK_GAP;
            out.put(Slot.CATEGORY_DROPDOWN, new Rect(x, s.y(), cw, SEARCH_H));
        }
        float sw = x - LINK_GAP - s.x();
        if (sw > 0f) {
            out.put(Slot.SEARCH, new Rect(s.x(), s.y(), sw, SEARCH_H));
        }
    }

    /** 小册子的设计宽。 */
    public static float bookletW(float uiW, float designW) {
        return Math.max(0f, Math.min((float) Math.floor(uiW) - 46f, designW));
    }

    /** 图册摊开时的断点不分档，界面里只拿它判「是不是 XS」：摊开 LG、单页 SM（单页也要画标题）。 */
    static Breakpoint breakpoint(boolean spread) {
        return spread ? Breakpoint.LG : Breakpoint.SM;
    }
}
