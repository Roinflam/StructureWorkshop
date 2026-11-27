package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

import java.util.EnumMap;
import java.util.Map;

/**
 * 经典菜单的结构库版式：整屏泥土，上标题区 48、下按钮栏 36，中间暗带里分三栏（宽 ≥ 860）、两栏加小预览（600～859）
 * 或单栏（&lt; 600，列表、详情二选一）。所有坐标都是整界面像素，一排等宽按钮整数均分、余数给最后一个。
 * 新建、导入、更多、关闭、新建分类、返回列表在底栏；搜索、筛选、排序、简易 / 专业在标题下一排。
 * 纯算术，GameTest 直接调。
 */
public final class ClassicLayout implements LayoutStrategy {
    public static final ClassicLayout INSTANCE = new ClassicLayout();

    /** 标题区高、底栏高、栏间距、屏幕边距、主体最宽。 */
    public static final int TOP_H = 48, FOOT_H = 36, GAP = 8, EDGE = 8, MAX_W = 1200;
    /** 标题字的 y、标题下那一排控件的 y、底栏按钮离底。 */
    public static final int TITLE_Y = 8, ROW_Y = 22, FOOT_BTN_FROM_BOTTOM = 28;
    /** 栏头一行（标题区下 6）、栏内容起点（标题区下 30）。 */
    public static final int HEAD_DY = 6, CONTENT_DY = 30;
    public static final int ROW_H = 20;
    /** 宽窗口、中等宽度的下限。 */
    public static final int WIDE_FROM = 860, MID_FROM = 600;
    /** 顶排四样的宽：搜索、筛选、排序下拉、简易 / 专业（两个 39 隔 2）；窄窗口的分类下拉和筛选。 */
    public static final int SEARCH_W = 200, FILTER_W = 60, SORT_W = 104, MODE_W = 80, ROW_GAP = 4;
    public static final int NARROW_CAT_W = 110, NARROW_FILTER_W = 56;
    /** 页内容右边让给滚动条（6 宽 + 离行 2），表单最宽。 */
    public static final int SCROLL_RESERVE = 8, FORM_MAX = 400;
    /** 中等宽度和窄窗口的小预览块边长、它到右边详情头的距离。 */
    public static final int SMALL_PREVIEW = 64, SMALL_PREVIEW_GAP = 8;
    /** 宽窗口预览高要给下面的工具条（4 + 20）和两行数字（6 + 18 + 26）让出的高。 */
    public static final int PREVIEW_BELOW = 74;
    /** 应用条离暗带底的距离（26 = 20 高 + 6）、有应用条时页内容让出的高。 */
    public static final int APPLY_FROM_BOTTOM = 26, APPLY_RESERVE = 28;

    /** SwList 的行内缩和滚动条宽。 */
    public static final int LIST_INSET = 3, LIST_BAR = 6;

    private static Rect listControl(int x, int y, int w, int h) {
        return new Rect(x - LIST_INSET, y - LIST_INSET, w - SCROLL_RESERVE + LIST_INSET + LIST_BAR, h + LIST_INSET);
    }

    private ClassicLayout() {
    }

    public enum Mode { WIDE, MID, NARROW }

    public static Mode mode(float uiW) {
        return uiW >= WIDE_FROM ? Mode.WIDE : uiW >= MID_FROM ? Mode.MID : Mode.NARROW;
    }

    /** n 个按钮共 total 宽、隔 gap：每个 ⌊(total − gap·(n − 1)) / n⌋，除不尽的给最后一个。 */
    public static int[] row(int n, int total, int gap) {
        int[] out = new int[n];
        int w = Math.floorDiv(total - gap * (n - 1), n);
        for (int i = 0; i < n; i++) {
            out[i] = i == n - 1 ? total - (n - 1) * (w + gap) : w;
        }
        return out;
    }

    /** 表单两列每列宽：⌊(min(400, 页宽 − 8) − 8) / 2⌋。 */
    public static int formColumn(int pageW) {
        return Math.floorDiv(Math.min(FORM_MAX, pageW - SCROLL_RESERVE) - GAP, 2);
    }

    /** 表单宽 = 两列 + 列间。 */
    public static int formWidth(int pageW) {
        return 2 * formColumn(pageW) + GAP;
    }

    /** 表单在页内容里离左边多少（超出 400 的部分两边均分）。 */
    public static int formOffset(int pageW) {
        return Math.max(0, Math.floorDiv(pageW - SCROLL_RESERVE - formWidth(pageW), 2));
    }

    @Override
    public LibraryLayout compute(Input in) {
        int gw = (int) Math.floor(in.uiW());
        int gh = (int) Math.floor(in.uiH());
        Mode mode = mode(gw);
        int bigW = Math.min(gw - 2 * EDGE, MAX_W);
        int x0 = Math.floorDiv(gw - bigW, 2);
        int y1 = gh - FOOT_H;
        int r0 = TOP_H + HEAD_DY;
        int c0 = TOP_H + CONTENT_DY;
        boolean narrow = mode == Mode.NARROW;
        boolean showDetail = narrow && in.showDetail();

        int catW;
        int listW;
        int detW;
        int pvW;
        int tabW;
        if (mode == Mode.WIDE) {
            catW = bigW >= 1100 ? 140 : 120;
            listW = bigW >= 1100 ? 268 : 232;
            detW = bigW - catW - listW - 2 * GAP;
            pvW = Math.max(160, Math.min(280, detW - GAP - 342));
            tabW = detW - pvW - GAP;
        } else if (mode == Mode.MID) {
            catW = 100;
            listW = 196;
            detW = bigW - catW - listW - 2 * GAP;
            pvW = SMALL_PREVIEW;
            tabW = detW;
        } else {
            catW = 0;
            listW = bigW;
            detW = bigW;
            pvW = SMALL_PREVIEW;
            tabW = bigW;
        }
        int catX = x0;
        int listX = x0 + (catW > 0 ? catW + GAP : 0);
        int detX = narrow ? x0 : listX + listW + GAP;
        int tabX = mode == Mode.WIDE ? detX + pvW + GAP : detX;
        int formW = formWidth(tabW);
        int off = formOffset(tabW);

        Rect win = new Rect(0, 0, gw, gh);
        Rect body = new Rect(x0, TOP_H, bigW, y1 - TOP_H);
        boolean listVisible = !narrow || !showDetail;
        boolean detailVisible = !narrow || showDetail;
        Rect categories = catW > 0 ? new Rect(catX, c0, catW, y1 - c0) : Rect.EMPTY;
        // 列表控件给行左边和第一行上面各留 3、右边滚动条占 6；行要贴着区域左上、右边让出 8，控件按这几个数放大
        Rect list = !listVisible ? Rect.EMPTY
                : narrow ? listControl(x0, r0, bigW, y1 - r0) : listControl(listX, c0, listW, y1 - c0);
        Rect listStats = narrow ? Rect.EMPTY : new Rect(listX, r0, listW - SCROLL_RESERVE, ROW_H);

        Rect detail;
        Rect header;
        Rect preview;
        Rect previewTools;
        Rect summary = Rect.EMPTY;
        Rect tabs;
        int pageY;
        boolean collapsed = in.collapsePreview();
        if (mode == Mode.WIDE) {
            detail = new Rect(detX, r0, detW, y1 - r0);
            header = new Rect(detX, r0, pvW, ROW_H);
            if (collapsed) {
                preview = new Rect(detX, c0, pvW, ROW_H);
                previewTools = Rect.EMPTY;
                summary = new Rect(detX, c0 + ROW_H + 6, pvW, 18);
            } else {
                int ph = Math.min(pvW, y1 - c0 - PREVIEW_BELOW);
                preview = new Rect(detX, c0, pvW, ph);
                previewTools = new Rect(detX, c0 + ph + 4, pvW, ROW_H);
                summary = new Rect(detX, c0 + ph + 4 + 26, pvW, 18);
            }
            tabs = new Rect(tabX + off, r0, formW, ROW_H);
            pageY = c0;
        } else if (mode == Mode.MID) {
            detail = new Rect(detX, r0, detW, y1 - r0);
            int bx = detX + off;
            if (collapsed) {
                header = new Rect(bx, c0, formW, ROW_H);
                preview = new Rect(bx, c0 + SMALL_PREVIEW + 4, formW, ROW_H);
                previewTools = Rect.EMPTY;
            } else {
                int hx = bx + SMALL_PREVIEW + SMALL_PREVIEW_GAP;
                header = new Rect(hx, c0, formW - SMALL_PREVIEW - SMALL_PREVIEW_GAP, ROW_H);
                preview = new Rect(bx, c0, SMALL_PREVIEW, SMALL_PREVIEW);
                previewTools = new Rect(bx, c0 + SMALL_PREVIEW + 4, formW, ROW_H);
            }
            tabs = new Rect(tabX + off, r0, formW, ROW_H);
            pageY = c0 + SMALL_PREVIEW + 4 + ROW_H + 4;
        } else if (showDetail) {
            // 窄窗口：标题下那一排换成页签，ID ｜ 在世界中生成 ｜「…」一行在暗带顶上
            // 详情区从页签那一排算起，页签才落在详情面板里（点得到、按详情面板裁剪）
            // 预览块和工具条压在页内容顶上，只有概览页显示，页内容往下让（DetailPanel 按「预览落在页内容里」判断）
            detail = new Rect(x0, ROW_Y, bigW, y1 - ROW_Y);
            int bx = tabX + off;
            header = new Rect(bx, r0, formW, ROW_H);
            if (collapsed) {
                preview = new Rect(bx, c0, formW, ROW_H);
                previewTools = Rect.EMPTY;
            } else {
                preview = new Rect(bx, c0, SMALL_PREVIEW, SMALL_PREVIEW);
                int tx = bx + SMALL_PREVIEW + 4;
                previewTools = new Rect(tx, c0 + SMALL_PREVIEW - ROW_H, bx + formW - tx, ROW_H);
            }
            tabs = new Rect(x0, ROW_Y, bigW, ROW_H);
            pageY = c0;
        } else {
            detail = Rect.EMPTY;
            header = Rect.EMPTY;
            preview = Rect.EMPTY;
            previewTools = Rect.EMPTY;
            tabs = Rect.EMPTY;
            pageY = c0;
        }
        Rect params = Rect.EMPTY;
        Rect apply = Rect.EMPTY;
        if (detailVisible) {
            int pageBottom = in.pro() ? y1 - APPLY_RESERVE : y1;
            params = new Rect(tabX, pageY, tabW, Math.max(0, pageBottom - pageY));
            apply = new Rect(tabX + off, y1 - APPLY_FROM_BOTTOM, formW, ROW_H);
        }

        Breakpoint bp = switch (mode) {
            case WIDE -> Breakpoint.LG;
            case MID -> Breakpoint.MD;
            case NARROW -> Breakpoint.SM;
        };
        LibraryLayout.Builder b = LibraryLayout.builder().win(win).inner(body).bp(bp).compact(false)
                .topBar(new Rect(0, 0, gw, TOP_H)).body(body).categories(categories).list(list).detail(detail)
                .header(header).preview(preview).summary(summary).params(params).applyBar(apply)
                .sideBySide(mode == Mode.WIDE).previewCollapsed(collapsed).listVisible(listVisible)
                .detailVisible(detailVisible).singleColumn(narrow)
                .tabs(tabs).previewTools(previewTools).listStats(listStats).flatPanels(true);
        if (in.bar() != null) {
            b.slots(slots(in.bar(), mode, gw, gh, x0, bigW, catX, catW, listX, listW, detX, detW, showDetail));
        }
        return b.build();
    }

    private static Map<Slot, Rect> slots(TopBar bar, Mode mode, int gw, int gh, int x0, int bigW, int catX, int catW,
                                         int listX, int listW, int detX, int detW, boolean showDetail) {
        Map<Slot, Rect> out = new EnumMap<>(Slot.class);
        // 不给 TITLE 槽：那个槽是工坊「徽标 + 标题 + 数量」的一条，这里标题没有徽标、在整屏顶上居中（y = TITLE_Y），
        // 由界面按 UiSkin.centeredTitle() 另画
        int fy = gh - FOOT_BTN_FROM_BOTTOM;
        boolean noMode = LibraryLayout.unused(bar, Slot.MODE);
        if (mode != Mode.NARROW) {
            // 来源切换排在这一行最左，整行一起居中；放不下时先压搜索框（最窄 100）
            int srcW = gw >= LibraryLayout.SOURCE_CLASSIC_FROM ? (int) Math.ceil(LibraryLayout.sourceW(bar)) : 0;
            int searchW = SEARCH_W;
            int total = searchW + FILTER_W + SORT_W + 2 * ROW_GAP + (noMode ? 0 : MODE_W + ROW_GAP)
                    + (srcW > 0 ? srcW + ROW_GAP : 0);
            if (total > bigW) {
                int give = Math.min(total - bigW, SEARCH_W - 100);
                searchW -= give;
                total -= give;
            }
            int x = Math.floorDiv(gw - total, 2);
            if (srcW > 0) {
                out.put(Slot.SOURCE, new Rect(x, ROW_Y, srcW, ROW_H));
                x += srcW + ROW_GAP;
            }
            out.put(Slot.SEARCH, new Rect(x, ROW_Y, searchW, ROW_H));
            x += searchW + ROW_GAP;
            out.put(Slot.FILTER, new Rect(x, ROW_Y, FILTER_W, ROW_H));
            x += FILTER_W + ROW_GAP;
            out.put(Slot.SORT, new Rect(x, ROW_Y, SORT_W, ROW_H));
            x += SORT_W + ROW_GAP;
            if (!noMode) {
                out.put(Slot.MODE, new Rect(x, ROW_Y, MODE_W, ROW_H));
            }

            if (!LibraryLayout.unused(bar, Slot.NEW_CATEGORY)) {
                out.put(Slot.NEW_CATEGORY, new Rect(catX, fy, catW, ROW_H));
            }
            if (!LibraryLayout.unused(bar, Slot.NEW)) {
                int[] lw = row(2, listW - SCROLL_RESERVE, ROW_GAP);
                out.put(Slot.NEW, new Rect(listX, fy, lw[0], ROW_H));
                out.put(Slot.IMPORT, new Rect(listX + lw[0] + ROW_GAP, fy, lw[1], ROW_H));
            }
            int wm = Math.min(150, Math.floorDiv(detW - ROW_GAP, 2));
            out.put(Slot.MORE, new Rect(detX, fy, wm, ROW_H));
            out.put(Slot.CLOSE, new Rect(detX + detW - wm, fy, wm, ROW_H));
        } else if (!showDetail) {
            int sw = bigW - NARROW_CAT_W - NARROW_FILTER_W - 2 * ROW_GAP;
            out.put(Slot.SEARCH, new Rect(x0, ROW_Y, sw, ROW_H));
            out.put(Slot.CATEGORY_DROPDOWN, new Rect(x0 + sw + ROW_GAP, ROW_Y, NARROW_CAT_W, ROW_H));
            out.put(Slot.FILTER, new Rect(x0 + sw + NARROW_CAT_W + 2 * ROW_GAP, ROW_Y, NARROW_FILTER_W, ROW_H));
            Slot[] order = LibraryLayout.unused(bar, Slot.NEW) ? new Slot[] {Slot.MORE, Slot.CLOSE}
                    : new Slot[] {Slot.NEW, Slot.IMPORT, Slot.MORE, Slot.CLOSE};
            int[] w4 = row(order.length, bigW, ROW_GAP);
            int x = x0;
            for (int i = 0; i < order.length; i++) {
                out.put(order[i], new Rect(x, fy, w4[i], ROW_H));
                x += w4[i] + ROW_GAP;
            }
        } else {
            int[] w3 = row(3, bigW, ROW_GAP);
            Slot[] order = {Slot.BACK, Slot.MORE, Slot.CLOSE};
            int x = x0;
            for (int i = 0; i < 3; i++) {
                out.put(order[i], new Rect(x, fy, w3[i], ROW_H));
                x += w3[i] + ROW_GAP;
            }
        }
        return out;
    }
}
