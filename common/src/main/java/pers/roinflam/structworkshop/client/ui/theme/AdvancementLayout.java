package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy.TopBar;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

import java.util.EnumMap;
import java.util.Map;

/**
 * 进度主题的结构库版式：一个原版进度窗口，左边一列标签（分类），右边一列标签（详情页），窗口里工具条、凹槽、底部状态字。
 * 凹槽里列表在左、详情在右；界面宽 ≥ 940 时预览和页并排（预览 min(340, 详情宽 − 268) 见方），否则预览在上。
 * 界面宽 &lt; 600 单栏：列表和详情二选一，详情顶上那行标题条并进工具条。
 * 纯算术，不碰客户端类。
 */
public final class AdvancementLayout implements LayoutStrategy {
    public static final AdvancementLayout INSTANCE = new AdvancementLayout();

    public static final float MAX_W = 1060f, MAX_H = 660f;
    /** 单栏断点、左标签带名字、右标签带名字、预览并排，都只看界面宽（详情宽在 853～879 之间会来回跳）。 */
    public static final float SINGLE_BELOW = 600f, LEFT_NAMES_FROM = 880f, RIGHT_NAMES_FROM = 760f,
            SIDE_FROM = 940f;
    /** 标签宽：只放图标 25；带名字左 118、右 50。选中的那张凸出 4，未选的压住窗口框 1。 */
    public static final float TAB_ICON_W = 25f, TAB_LEFT_W = 118f, TAB_RIGHT_W = 50f, TAB_OUT = 4f;
    /** 工具条在窗口里 (8, 6) 起、高 20；凹槽从窗口顶下 30 起，内边距 7；列表和详情隔 8。 */
    public static final float BAR_X = 8f, BAR_Y = 6f, BAR_H = 20f, WELL_Y = 30f, PAD = 7f, GAP = 8f;
    /** 详情顶上的标题条：占 30 的一行，条本身 26。 */
    public static final float DETAIL_TOP = 30f, DETAIL_HEAD_H = 26f;
    /** 应用条 28，页的滚动区让出 32。 */
    public static final float APPLY_H = 28f, APPLY_RESERVE = 32f;
    public static final float BUTTON = 20f, ICON_GAP = 4f;

    private AdvancementLayout() {
    }

    /** 外边距：宽 ≥ 600 左右 6，否则 3；高 ≥ 330 上下 6，否则 3。 */
    static float marginX(float uiW) {
        return uiW >= 600f ? 6f : 3f;
    }

    static float marginY(float uiH) {
        return uiH >= 330f ? 6f : 3f;
    }

    /** 底部状态字一条的高：窗口矮（不到 324，即界面高 &lt; 330）时 18。画窗口的 WINDOW 部件只拿得到窗口矩形，按同一条判。 */
    public static float footerH(float winH) {
        return winH < 324f ? 18f : 20f;
    }

    /** 窗口里的凹槽（方块背景铺在这里）。 */
    public static Rect well(Rect win) {
        return new Rect(win.x() + BAR_X, win.y() + WELL_Y, win.w() - 2 * BAR_X,
                win.h() - WELL_Y - footerH(win.h()));
    }

    /** 凹槽下面那一条底部状态字。 */
    public static Rect footerRow(Rect win) {
        Rect w = well(win);
        return new Rect(w.x(), w.bottom(), w.w(), footerH(win.h()));
    }

    /** 标签高：界面高 ≥ 330 时 28，否则 20。 */
    public static float tabH(float uiH) {
        return uiH >= 330f ? 28f : 20f;
    }

    @Override
    public LibraryLayout compute(Input in) {
        float uiW = in.uiW();
        float uiH = in.uiH();
        boolean single = uiW < SINGLE_BELOW;
        boolean showDetail = single && in.showDetail();
        float mx = marginX(uiW);
        float my = marginY(uiH);
        float leftTab = uiW >= LEFT_NAMES_FROM ? TAB_LEFT_W : TAB_ICON_W;
        float rightTab = single ? 0f : uiW >= RIGHT_NAMES_FROM ? TAB_RIGHT_W : TAB_ICON_W;
        float leftPad = mx + TAB_OUT;
        float rightPad = single ? mx : mx + TAB_OUT;
        float leftSpan = leftTab - 1f;
        float rightSpan = rightTab > 0f ? rightTab - 1f : 0f;
        float availW = uiW - leftPad - rightPad - leftSpan - rightSpan;
        float ww = Math.min(availW, MAX_W);
        float availH = uiH - 2 * my;
        float wh = Math.min(availH, MAX_H);
        // 多出来的连同两边标签整体居中，左上取整（和工坊一样往左上偏）
        float wx = leftPad + leftSpan + (float) Math.floor((availW - ww) / 2f);
        float wy = my + (float) Math.floor((availH - wh) / 2f);
        Rect win = new Rect(wx, wy, ww, wh);
        Rect bar = new Rect(wx + BAR_X, wy + BAR_Y, ww - 2 * BAR_X, BAR_H);
        Rect well = well(win);
        Rect body = new Rect(well.x() + PAD, well.y() + PAD, well.w() - 2 * PAD, well.h() - 2 * PAD);
        Breakpoint bp = LayoutMath.breakpoint(body.w(), body.h());
        boolean compact = LayoutMath.compact(body.h(), bp);

        float listW = single ? body.w() : clamp(Math.round(0.38f * well.w()), 200f, 330f);
        boolean listVisible = !single || !showDetail;
        boolean detailVisible = !single || showDetail;
        Rect list = listVisible ? new Rect(body.x(), body.y(), listW, body.h()) : Rect.EMPTY;
        Rect detail;
        if (single) {
            detail = showDetail ? body : Rect.EMPTY;
        } else {
            float dx = body.x() + listW + GAP;
            detail = new Rect(dx, body.y(), body.right() - dx, body.h());
        }
        // 左边一列标签：列表看得见时是分类（界面宽 ≥ 880 带名字，否则只放图标），单栏进了详情换成详情各页；
        // 右边一列是详情各页（单栏不放）
        // 跟着窗口走：窗口到了 MAX_W 居中后，标签列不能还贴在界面左边
        Rect leftCol = new Rect(wx - leftSpan, wy + TAB_OUT, leftTab, wh - 2 * TAB_OUT);
        Rect categories = listVisible ? catBounds(leftCol) : Rect.EMPTY;
        Rect tabs = single ? (showDetail ? leftCol : Rect.EMPTY)
                : new Rect(wx + ww - 1f, wy + WELL_Y, rightTab, well.h());
        liveTabH = tabH(uiH);
        liveMidX = uiW / 2f;

        float top = single ? 0f : DETAIL_TOP;
        Rect header = single ? Rect.EMPTY : new Rect(detail.x(), detail.y(), detail.w(), DETAIL_HEAD_H);
        float cy = detail.y() + top;
        float ch = detail.h() - top;
        boolean collapsed = in.collapsePreview() && detailVisible;
        boolean side = !single && uiW >= SIDE_FROM && !collapsed;
        Rect preview;
        Rect page;
        Rect summary = Rect.EMPTY;
        if (detail.isEmpty()) {
            preview = Rect.EMPTY;
            page = Rect.EMPTY;
        } else if (collapsed) {
            // 收起后只剩一条 20 高的说明框，页往上顶，并排也改回上下排
            preview = new Rect(detail.x(), cy, detail.w(), 20f);
            page = new Rect(detail.x(), cy + 24f, detail.w(), ch - 24f);
        } else if (side) {
            float pw = Math.min(340f, detail.w() - 268f);
            preview = new Rect(detail.x(), cy, pw, pw);
            page = new Rect(detail.x() + pw + GAP, cy, detail.w() - pw - GAP, ch);
            if (pw >= 300f) {
                // 预览够宽时「概况」挪到预览下面
                summary = new Rect(detail.x(), preview.bottom() + GAP, pw, ch - pw - GAP);
            }
        } else if (single && in.pro()) {
            // 窄窗口的专业页不放预览，页从详情顶上开始
            preview = Rect.EMPTY;
            page = new Rect(detail.x(), cy, detail.w(), ch);
        } else if (single) {
            // 窄窗口只有概览页带预览：预览压在页顶上，别的页从详情顶上开始（详情面板按 previewInPage 让位）
            float ph = clamp((float) Math.floor(ch * 0.36f), 56f, 156f);
            preview = new Rect(detail.x(), cy, detail.w(), ph);
            page = new Rect(detail.x(), cy, detail.w(), ch);
        } else {
            float ph = clamp((float) Math.floor(ch * 0.36f), 56f, 156f);
            preview = new Rect(detail.x(), cy, detail.w(), ph);
            page = new Rect(detail.x(), cy + ph + 4f, detail.w(), ch - ph - 4f);
        }
        Rect params = page.isEmpty() ? Rect.EMPTY : new Rect(page.x(), page.y(), page.w(), page.h() - APPLY_RESERVE);
        Rect apply = page.isEmpty() ? Rect.EMPTY : new Rect(page.x(), page.bottom() - APPLY_H, page.w(), APPLY_H);

        // 状态字写在凹槽下面那条窗口框上：字从凹槽左边起，在 FH − 4 高里竖直居中。结构库的统计行把字写在
        // 给的区域左边 8、最宽到 w − 24，所以区域取整个窗口宽
        Rect fr = footerRow(win);
        Rect stats = new Rect(win.x(), fr.y(), win.w(), fr.h() - 4f);
        LibraryLayout l = LibraryLayout.builder().win(win).inner(well).bp(bp).compact(compact).topBar(bar).body(body)
                .listStats(stats)
                .categories(categories).tabs(tabs).list(list).detail(detail).header(header).preview(preview).summary(summary)
                .params(params).applyBar(apply).sideBySide(side).previewCollapsed(collapsed).listVisible(listVisible)
                .detailVisible(detailVisible).singleColumn(single).build();
        if (in.bar() == null) {
            return l;
        }
        Map<Slot, Rect> slots = new EnumMap<>(Slot.class);
        if (single && showDetail) {
            // 单栏的详情：工具条左起「返回列表」，右端关闭，中间整段给详情头（名称、ID、启用、「…」）
            float bw = Math.min(Math.max(48f, in.bar().backW()), bar.w() / 2f);
            slots.put(Slot.BACK, new Rect(bar.x(), bar.y(), bw, BUTTON));
            slots.put(Slot.CLOSE, new Rect(bar.right() - BUTTON, bar.y(), BUTTON, BUTTON));
            float hx = bar.x() + bw + ICON_GAP;
            Rect head = new Rect(hx, bar.y(), Math.max(0f, bar.right() - BUTTON - ICON_GAP - hx), BUTTON);
            return l.toBuilder().header(head).slots(slots).build();
        }
        topBar(bar, in.bar(), single, win.w() >= LibraryLayout.SOURCE_ADVANCEMENT_FROM, slots);
        categorySlots(l, slots);
        return l.withSlots(slots);
    }

    /**
     * 结构库把分类栏的列表放在 categories 四边各缩 {@link #CAT_INSET}、底下再让出 {@link #CAT_FOOTER} 的地方；
     * 这套的分类列要正好落在窗口左边那一列上，所以给出去的区域先往外扩同样的量。
     */
    static final float CAT_INSET = 4f, CAT_FOOTER = 18f;

    static Rect catBounds(Rect col) {
        return new Rect(col.x() - CAT_INSET, col.y() - CAT_INSET, col.w() + 2 * CAT_INSET,
                col.h() + 2 * CAT_INSET + CAT_FOOTER);
    }

    /** 分类标签那一列实际落在哪（{@link #catBounds} 反过来）。 */
    public static Rect categoryColumn(LibraryLayout l) {
        Rect c = l.categories();
        return c.isEmpty() ? c : new Rect(c.x() + CAT_INSET, c.y() + CAT_INSET, c.w() - 2 * CAT_INSET,
                c.h() - 2 * CAT_INSET - CAT_FOOTER);
    }

    /**
     * 最近一次排版时的标签高和界面中线：标签列的画法只拿得到自己的区域，按这两个数定标签多高、贴在哪边。
     * 只在渲染线程排版时写。
     */
    static volatile float liveTabH = 28f, liveMidX = 480f;

    /** 分类一律是窗口左边那一列标签（「新建分类」是列里最后一张）；只有列表不在时没有分类。 */
    static void categorySlots(LibraryLayout l, Map<Slot, Rect> out) {
        Rect c = l.categories();
        if (!c.isEmpty()) {
            return;
        }
        if (l.listVisible() && !l.list().isEmpty()) {
            Rect r = l.list();
            out.put(Slot.CATEGORY_DROPDOWN, new Rect(r.x(), r.y(), r.w(), BUTTON));
        }
    }

    /**
     * 工具条：右边从外往里是关闭、更多（20 的方框按钮）、导入、新建、简易 | 专业；左边是标题、搜索、筛选（方框按钮）、排序。
     * 放不下时依次让位：排序收进「更多」，导入缩成方框按钮，新建和模式收进「更多」（单栏一开始就收），最后缩标题；
     * 搜索框不到 60 就不放。控件之间隔 4，都在工具条里、互不重叠。
     */
    static void topBar(Rect bar, TopBar m, boolean single, boolean source, Map<Slot, Rect> out) {
        for (int level = single ? 2 : 0; level <= 3; level++) {
            out.clear();
            if (tryTopBar(bar, m, level, single, source, out)) {
                return;
            }
        }
    }

    private static boolean tryTopBar(Rect bar, TopBar m, int level, boolean single, boolean source,
                                     Map<Slot, Rect> out) {
        float y = bar.y();
        float x = bar.right() - BUTTON;
        out.put(Slot.CLOSE, new Rect(x, y, BUTTON, BUTTON));
        x -= ICON_GAP + BUTTON;
        out.put(Slot.MORE, new Rect(x, y, BUTTON, BUTTON));
        boolean noNew = LibraryLayout.unused(m, Slot.NEW);
        if (noNew) {
            // 「游戏内结构」来源：新建、导入、简易 / 专业都不在工具条上
        } else if (single && level == 2) {
            // 单栏照原型留「新建」带字按钮，导入收进「…」
            float nw = m.want(Slot.NEW, Math.max(48f, m.newW()));
            x -= ICON_GAP + nw;
            out.put(Slot.NEW, new Rect(x, y, nw, BUTTON));
        } else {
            float iw = level >= 1 ? BUTTON : m.want(Slot.IMPORT, Math.max(48f, m.importW()));
            x -= ICON_GAP + iw;
            out.put(Slot.IMPORT, new Rect(x, y, iw, BUTTON));
        }
        if (level < 2 && !noNew) {
            float nw = m.want(Slot.NEW, Math.max(48f, m.newW()));
            x -= ICON_GAP + nw;
            out.put(Slot.NEW, new Rect(x, y, nw, BUTTON));
            x -= ICON_GAP + m.modeW();
            out.put(Slot.MODE, new Rect(x, y, m.modeW(), BUTTON));
        }
        float right = x - ICON_GAP;
        // 原型标题只有字（右空 4），排序下拉后面没有升降序钮
        float titleW = m.titleW() + 4f;
        boolean sort = level == 0;
        float sortW = m.want(Slot.SORT, 110f);
        float srcW = source ? LibraryLayout.sourceW(m) : 0f;
        float fixed = BUTTON + ICON_GAP + (sort ? sortW + ICON_GAP : 0f) + (srcW > 0f ? srcW + ICON_GAP : 0f);
        float search = right - bar.x() - titleW - ICON_GAP - fixed;
        if (search < 60f && level < 3) {
            return false;
        }
        if (search < 60f) {
            // 最后一档：标题让出宽给搜索框，最少留 22
            float give = Math.min(60f - search, Math.max(0f, titleW - 22f));
            titleW -= give;
            search += give;
        }
        float lx = bar.x();
        out.put(Slot.TITLE, new Rect(lx, y, titleW, BUTTON));
        lx += titleW + ICON_GAP;
        if (srcW > 0f) {
            out.put(Slot.SOURCE, new Rect(lx, y, srcW, BUTTON));
            lx += srcW + ICON_GAP;
        }
        if (search >= 60f) {
            out.put(Slot.SEARCH, new Rect(lx, y, search, BUTTON));
            lx += search + ICON_GAP;
        }
        if (lx + BUTTON > right + 0.01f) {
            return true;
        }
        out.put(Slot.FILTER, new Rect(lx, y, BUTTON, BUTTON));
        lx += BUTTON + ICON_GAP;
        if (sort) {
            out.put(Slot.SORT, new Rect(lx, y, sortW, BUTTON));
        }
        return true;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
