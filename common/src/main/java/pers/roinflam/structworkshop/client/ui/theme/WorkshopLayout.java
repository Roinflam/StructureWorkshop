package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy.TopBar;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

import java.util.EnumMap;
import java.util.Map;

import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.APPLY_H;
import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.COLLAPSED_PREVIEW_H;
import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.HEADER_H;
import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.HEADER_H_COMPACT;
import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.MAX_H;
import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.MAX_W;
import static pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.SUMMARY_H;

// 纯数学，不碰客户端类，GameTest 里能直接测各窗口尺寸下的结果
public final class WorkshopLayout implements LayoutStrategy {
    public static final WorkshopLayout INSTANCE = new WorkshopLayout();

    private WorkshopLayout() {
    }

    public static final float SINGLE_BELOW = 440f;
    public static final float FILTER_W = 64f;
    public static final float CATEGORY_W = 112f, CATEGORY_W_WIDE = 128f, WIDE_FROM = 1000f;
    public static final float CATEGORY_DD_H = 18f, CATEGORY_DD_INSET = 4f;
    public static final float NEW_CATEGORY_INSET = 2f;
    public static final float BAR_GAP = UiTheme.S3, BAR_GROUP_GAP = UiTheme.S5;
    /** 标题槽 = 徽标 16 + 空 2 + 标题字 + 后面的结构数和留白 40。 */
    public static final float TITLE_LOGO_W = 18f, TITLE_TAIL_W = 40f;
    public static final float HEADER_TOP = 4f;

    @Override
    public LibraryLayout compute(Input in) {
        return withBar(compute(in.uiW(), in.uiH(), in.showDetail(), in.collapsePreview(), in.userExpanded()), in, true);
    }

    // withTitle 为假时顶栏不放标题，月夜像素把标题写在窗景上
    static LibraryLayout withBar(LibraryLayout l, Input in, boolean withTitle) {
        if (in.bar() == null) {
            return l;
        }
        Map<Slot, Rect> slots = topBar(l, in.bar(), withTitle);
        categorySlots(l, slots);
        if (LibraryLayout.unused(in.bar(), Slot.NEW_CATEGORY)) {
            slots.remove(Slot.NEW_CATEGORY);
        }
        if (!l.singleColumn() || !l.detailVisible()) {
            return l.withSlots(slots);
        }
        Rect h = l.header();
        float bw = Math.min(in.bar().backW(), Math.max(0f, h.w() / 2f));
        float bh = UiTheme.H_SM;
        slots.put(Slot.BACK, new Rect(h.x(), h.y() + (float) Math.floor((h.h() - bh) / 2f), bw, bh));
        float shift = bw + UiTheme.S4;
        Rect header = new Rect(h.x() + shift, h.y(), Math.max(0f, h.w() - shift), h.h());
        return l.toBuilder().header(header).slots(slots).build();
    }

    static void categorySlots(LibraryLayout l, Map<Slot, Rect> out) {
        Rect c = l.categories();
        if (!c.isEmpty()) {
            float h = UiTheme.H_SM;
            out.put(Slot.NEW_CATEGORY, new Rect(c.x() + NEW_CATEGORY_INSET, c.bottom() - NEW_CATEGORY_INSET - h,
                    c.w() - 2 * NEW_CATEGORY_INSET, h));
        } else if (l.listVisible() && !l.list().isEmpty()) {
            Rect r = l.list();
            out.put(Slot.CATEGORY_DROPDOWN, new Rect(r.x() + CATEGORY_DD_INSET, r.y() + CATEGORY_DD_INSET,
                    r.w() - 2 * CATEGORY_DD_INSET, CATEGORY_DD_H));
        }
    }

    // 放不下时依次让位：排序收进「…」菜单、筛选缩成图标、导入缩成 16 的图标钮、缩标题（最少留 22 的徽标）、缩搜索框；连筛选图标都放不下时搜索和筛选都不在顶栏。
    // 控件中线在木纹条（顶栏高 + 6）正中，相邻控件隔 6，左右两组隔 12。
    public static Map<Slot, Rect> topBar(LibraryLayout l, TopBar m) {
        return topBar(l, m, true);
    }

    static Map<Slot, Rect> topBar(LibraryLayout l, TopBar m, boolean withTitle) {
        Map<Slot, Rect> out = topBar(l, m, false, withTitle);
        return out != null ? out : topBar(l, m, true, withTitle);
    }

    /** importIcon 为 false 且筛选缩成图标后搜索框仍不够 60 时返回 null，由调用方改用导入图标钮再排一次。 */
    private static Map<Slot, Rect> topBar(LibraryLayout l, TopBar m, boolean importIcon, boolean withTitle) {
        Map<Slot, Rect> out = new EnumMap<>(Slot.class);
        boolean xs = l.bp() == Breakpoint.XS;
        Rect bar = l.topBar();
        float barH = l.compact() ? 22f : 28f;
        float cy = l.win().y() + (barH + 6f) / 2f;
        float bh = UiTheme.H_MD;
        float by = cy - bh / 2f;

        float x = bar.right() - 16f;
        out.put(Slot.CLOSE, new Rect(x, cy - 8f, 16f, 16f));
        x -= 16f + BAR_GAP;
        out.put(Slot.MORE, new Rect(x, cy - 8f, 16f, 16f));
        if (LibraryLayout.unused(m, Slot.IMPORT)) {
            // 不给导入，后面照常让位
        } else if (importIcon) {
            x -= 16f + BAR_GAP;
            out.put(Slot.IMPORT, new Rect(x, cy - 8f, 16f, 16f));
        } else {
            float iw = Math.max(48f, m.importW());
            x -= iw + BAR_GAP;
            out.put(Slot.IMPORT, new Rect(x, by, iw, bh));
        }
        if (!xs) {
            if (!LibraryLayout.unused(m, Slot.NEW)) {
                float nw = Math.max(48f, m.newW());
                x -= nw + BAR_GAP;
                out.put(Slot.NEW, new Rect(x, by, nw, bh));
            }
            if (!LibraryLayout.unused(m, Slot.MODE)) {
                x -= m.modeW() + BAR_GAP;
                out.put(Slot.MODE, new Rect(x, by, m.modeW(), bh));
            }
        }
        float rightEdge = x - BAR_GROUP_GAP;

        float lx = bar.x();
        float titleW = !withTitle ? 0f : xs ? 22f : TITLE_LOGO_W + m.titleW() + TITLE_TAIL_W;
        float sortW = 110f;
        float filterW = FILTER_W;
        float srcW = l.inner().w() >= LibraryLayout.SOURCE_WORKSHOP_FROM ? LibraryLayout.sourceW(m) : 0f;
        float avail = rightEdge - lx - titleW - (srcW > 0f ? srcW + BAR_GAP : 0f);
        // 第二轮（导入已缩成图标）是第一轮筛选缩成图标后仍放不下才来的：筛选照样是图标、排序照样在菜单里，
        // 不因导入让出的宽又变回带字，让位顺序不倒过来
        boolean showSort = !importIcon && !xs && avail - (filterW + sortW + 16f + 3 * BAR_GAP) >= 100f;
        boolean iconFilter = importIcon || !showSort && avail - (filterW + BAR_GAP) < 60f;
        if (iconFilter) {
            filterW = Math.min(FILTER_W, Math.max(bh, m.filterIconW()));
        }
        if (showSort) {
            avail -= filterW + sortW + 16f + 3 * BAR_GAP;
        } else {
            avail -= filterW + BAR_GAP;
        }
        if (!importIcon && iconFilter && avail < 60f) {
            return null;
        }
        float titleMin = withTitle ? 22f : 0f;
        if (avail < 60f && titleW > titleMin) {
            float give = Math.min(60f - avail, titleW - titleMin);
            titleW -= give;
            avail += give;
        }
        if (withTitle) {
            out.put(Slot.TITLE, new Rect(lx, cy - 8f, titleW, 16f));
        }
        lx += titleW;
        if (srcW > 0f) {
            out.put(Slot.SOURCE, new Rect(lx, by, srcW, bh));
            lx += srcW + BAR_GAP;
        }
        // 搜索框拿扣掉筛选钮之后剩下的宽，不再保底 60（保底会把筛选钮挤到右边的控件上）；
        // 剩下的连筛选钮都放不下（只有很窄的界面），搜索和筛选都不给槽，筛选改从「…」菜单进
        float searchW = clamp(avail, 0f, 260f);
        if (lx + filterW > rightEdge + 0.01f) {
            return out;
        }
        if (searchW > 0f) {
            out.put(Slot.SEARCH, new Rect(lx, by, searchW, bh));
            lx += searchW + BAR_GAP;
        }
        out.put(Slot.FILTER, new Rect(lx, by, filterW, bh));
        lx += filterW + BAR_GAP;
        if (showSort) {
            out.put(Slot.SORT, new Rect(lx, by, sortW, bh));
            lx += sortW + BAR_GAP;
            out.put(Slot.SORT_DIR, new Rect(lx, cy - 8f, 16f, 16f));
        }
        return out;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static LibraryLayout compute(float uiW, float uiH, boolean xsDetail, boolean collapsePreview,
                                        boolean userExpanded) {
        float margin = uiW < 480 ? 4 : uiW < 720 ? 8 : 12;
        float ww = Math.min(uiW - 2 * margin, MAX_W);
        float wh = Math.min(uiH - 2 * margin, MAX_H);
        // 窗口左上取整（往左上偏）：界面宽高是奇数时居中会落在半个界面像素，倍数 1 时就是半个物理像素
        Rect win = new Rect((float) Math.floor((uiW - ww) / 2f), (float) Math.floor((uiH - wh) / 2f), ww, wh);
        float pad0 = 8f;
        Rect probe = new Rect(win.x() + pad0, win.y() + pad0, ww - 2 * pad0, wh - 2 * pad0);
        // 单栏只看按 8 内缩的内宽定（不随 XS 的 6 内缩再判一次，免得 380 / 440 附近来回跳）；
        // XS（内宽 < 380）另管内边距、紧凑密度和顶栏收法
        boolean single = probe.w() < SINGLE_BELOW;
        Breakpoint bp = LayoutMath.breakpoint(probe.w(), probe.h());
        float pad = bp == Breakpoint.XS ? 6f : 8f;
        Rect inner = new Rect(win.x() + pad, win.y() + pad, ww - 2 * pad, wh - 2 * pad);
        bp = LayoutMath.breakpoint(inner.w(), inner.h());
        boolean compact = LayoutMath.compact(inner.h(), bp);
        float barH = compact ? 22f : 28f;
        Rect topBar = new Rect(inner.x(), win.y(), inner.w(), barH + (inner.y() - win.y()));
        float bodyY = win.y() + barH + pad;
        Rect body = new Rect(inner.x(), bodyY, inner.w(), inner.bottom() - bodyY);
        float gap = 8f;

        boolean wide = inner.w() >= WIDE_FROM;
        float catW = !single && bp == Breakpoint.LG ? (wide ? CATEGORY_W_WIDE : CATEGORY_W) : 0f;
        float listW = single ? body.w() : switch (bp) {
            case XS -> body.w();
            case SM -> clamp((float) Math.floor(0.40f * inner.w()), 150, 190);
            case MD -> clamp((float) Math.floor(0.32f * inner.w()), 190, 240);
            case LG -> wide ? 240f : 200f;
        };
        boolean listVisible = !single || !xsDetail;
        boolean detailVisible = !single || xsDetail;
        Rect categories = catW > 0f ? new Rect(body.x(), body.y(), catW, body.h()) : Rect.EMPTY;
        float listX = body.x() + (catW > 0f ? catW + gap : 0f);
        Rect list = listVisible ? new Rect(listX, body.y(), listW, body.h()) : Rect.EMPTY;
        float detailX = listX + listW + gap;
        Rect detail = single ? (xsDetail ? body : Rect.EMPTY)
                : new Rect(detailX, body.y(), body.right() - detailX, body.h());
        float headerH = compact ? HEADER_H_COMPACT : HEADER_H;
        Rect header = new Rect(detail.x(), detail.y() + HEADER_TOP, detail.w(), headerH);
        float contentY = header.bottom() + 4f;
        float contentH = detail.bottom() - contentY;

        Rect preview;
        Rect summary = Rect.EMPTY;
        Rect params;
        Rect apply;
        boolean side = bp == Breakpoint.LG;
        boolean collapsed = false;
        if (side) {
            // 参数栏和预览的分界落在整界面像素上
            float paramsW = clamp((float) Math.floor(0.34f * inner.w()), 300, 380);
            float previewW = detail.w() - paramsW - gap;
            float previewH = contentH - SUMMARY_H - gap;
            preview = new Rect(detail.x(), contentY, previewW, previewH);
            summary = new Rect(detail.x(), preview.bottom() + gap, previewW, SUMMARY_H);
            params = new Rect(preview.right() + gap, contentY, paramsW, contentH - APPLY_H);
            apply = new Rect(params.x(), params.bottom(), paramsW, APPLY_H);
        } else {
            float ph;
            if (bp == Breakpoint.XS) {
                ph = clamp(0.38f * uiH, 80, 160);
            } else {
                ph = clamp(0.42f * contentH, 96, 280);
                boolean autoCollapse = (bp == Breakpoint.MD || bp == Breakpoint.SM) && detail.h() < 260 && !userExpanded;
                collapsed = collapsePreview || autoCollapse;
            }
            if (collapsed) {
                ph = COLLAPSED_PREVIEW_H;
            }
            preview = new Rect(detail.x(), contentY, detail.w(), ph);
            float py = preview.bottom() + 6f;
            params = new Rect(detail.x(), py, detail.w(), detail.bottom() - py - APPLY_H);
            apply = new Rect(detail.x(), params.bottom(), detail.w(), APPLY_H);
        }
        return LibraryLayout.builder().win(win).inner(inner).bp(bp).compact(compact).topBar(topBar).body(body)
                .categories(categories).list(list).detail(detail).header(header).preview(preview).summary(summary).params(params)
                .applyBar(apply).sideBySide(side).previewCollapsed(collapsed).listVisible(listVisible)
                .detailVisible(detailVisible).singleColumn(single).build();
    }
}
