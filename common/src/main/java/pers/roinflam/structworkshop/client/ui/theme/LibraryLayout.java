package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * 结构库的整体排版结果（设计 10.1）：窗口、断点、密度，以及分类栏、列表、详情、预览、参数栏各在哪，
 * 再加一张顶栏控件的落点表（{@link #slots}）。categories 是单开一栏的分类栏，版式把分类收成下拉时为空，
 * 下拉的位置在落点表的 {@link Slot#CATEGORY_DROPDOWN}。
 * 怎么算由当前主题的版式策略决定（{@code UiSkin.libraryLayout()}），工坊的是 {@code WorkshopLayout}。
 * 下面几个尺寸常量是工坊版式的。
 *
 * <p>区域多、类型又一样（都是 {@link Rect}），一律用 {@link #builder()} 按名字建，别直接调构造器，免得两个区域串位。
 * 没给的区域是 {@link Rect#EMPTY}。
 *
 * <p>末尾四项是经典菜单这类整屏版式用的，工坊都不给：tabs 是详情页签那一排（给了就不再占 params 顶上 22，
 * params 整块是页内容）；previewTools 是预览下面那排工具按钮；listStats 是统计行的位置；flatPanels 为真时
 * 分类栏和列表按给的区域原样放，不内缩、底下不留统计行和「新建分类」那一条。
 */
public record LibraryLayout(Rect win, Rect inner, Breakpoint bp, boolean compact, Rect topBar, Rect body,
                            Rect categories, Rect list, Rect detail, Rect header, Rect preview, Rect summary,
                            Rect params, Rect applyBar,
                            boolean sideBySide, boolean previewCollapsed, boolean listVisible, boolean detailVisible,
                            boolean singleColumn, Map<Slot, Rect> slots,
                            Rect tabs, Rect previewTools, Rect listStats, boolean flatPanels) {
    public static final float MAX_W = 1100f, MAX_H = 680f;
    public static final float HEADER_H = 32f, HEADER_H_COMPACT = 26f;
    public static final float APPLY_H = 24f, COLLAPSED_PREVIEW_H = 22f, SUMMARY_H = 50f;

    public LibraryLayout {
        Objects.requireNonNull(bp, "bp");
        slots = slots.isEmpty() ? Map.of() : Collections.unmodifiableMap(new EnumMap<>(slots));
    }

    public static Builder builder() {
        return new Builder();
    }

    /** 拷一份能改的，改完 {@link Builder#build()} 出新版式。 */
    public Builder toBuilder() {
        Builder b = new Builder();
        b.win = win;
        b.inner = inner;
        b.bp = bp;
        b.compact = compact;
        b.topBar = topBar;
        b.body = body;
        b.categories = categories;
        b.list = list;
        b.detail = detail;
        b.header = header;
        b.preview = preview;
        b.summary = summary;
        b.params = params;
        b.applyBar = applyBar;
        b.sideBySide = sideBySide;
        b.previewCollapsed = previewCollapsed;
        b.listVisible = listVisible;
        b.detailVisible = detailVisible;
        b.singleColumn = singleColumn;
        b.slots = slots;
        b.tabs = tabs;
        b.previewTools = previewTools;
        b.listStats = listStats;
        b.flatPanels = flatPanels;
        return b;
    }

    /** 某个顶栏控件的位置；这套版式放不下它（功能进「更多」菜单或干脆不显示）时是 {@link Rect#EMPTY}。 */
    public Rect slot(Slot s) {
        return slots.getOrDefault(s, Rect.EMPTY);
    }

    public boolean has(Slot s) {
        return slots.containsKey(s);
    }

    public LibraryLayout withSlots(Map<Slot, Rect> s) {
        return toBuilder().slots(s).build();
    }

    /**
     * 顶栏 / 底栏的控件。TITLE 是徽标 + 标题 + 数量那一块（工坊：徽标在左上角 16×16，标题从 x + 20 起）；
     * SORT_DIR 是升降序切换；BACK 是单栏在详情时的「返回列表」（工坊把它放在详情头最左，不在顶栏）；
     * IMPORT 是导入入口（宽不比高大时只画图标）。
     * 版式不给某个槽时：NEW / MODE / FILTER / IMPORT 各收成「更多」菜单里的一项，SORT 和 SORT_DIR 合成一项
     * 「排序：…」（点开是排序方式 + 升降序的二级菜单）；SEARCH、BACK 不显示。
     * CATEGORY_DROPDOWN 是分类收成下拉时下拉框的位置（工坊在列表顶上），NEW_CATEGORY 是「新建分类」入口的区域
     * （工坊在分类栏底，按钮按字宽靠左摆、不超过这个宽）；这两个和 BACK 一样不一定在顶栏里。
     * 版式不给 NEW_CATEGORY 时，「新建分类…」在分类下拉的末尾。
     */
    public enum Slot {
        TITLE, SEARCH, CATEGORY_DROPDOWN, FILTER, SORT, SORT_DIR, MODE, NEW, NEW_CATEGORY, IMPORT, MORE, CLOSE, BACK,
        /** 页脚（图册右页底的翻页箭头和页码）。 */
        PAGE_FOOTER,
        /** 「我的结构 | 游戏内结构」来源切换；不给时它是「…」菜单的第一项。 */
        SOURCE
    }

    /**
     * 顶栏量里把某个槽想要的宽写成 0 或负数，表示界面这时不用这个槽，版式不给它留位（「游戏内结构」来源下
     * 没有简易 / 专业、新建、导入、新建分类）。没写这个槽的照常排。
     */
    public static boolean unused(LayoutStrategy.TopBar m, Slot s) {
        Float v = m.wants().get(s);
        return v != null && v <= 0f;
    }

    /** 来源切换想要的宽；界面没量（没传）就是 0，版式不给槽。 */
    public static float sourceW(LayoutStrategy.TopBar m) {
        Float v = m.wants().get(Slot.SOURCE);
        return v == null ? 0f : Math.max(0f, v);
    }

    /** 四套主题各自给来源切换的最小宽度：工坊看内宽，其余看界面宽 / 窗口宽（17.10）。 */
    public static final float SOURCE_WORKSHOP_FROM = 720f, SOURCE_BOOK_FROM = 600f, SOURCE_CLASSIC_FROM = 600f,
            SOURCE_ADVANCEMENT_FROM = 760f;

    /** 按名字填区域；没填的区域是 {@link Rect#EMPTY}、布尔是 false、没有顶栏落点。断点必须给。 */
    public static final class Builder {
        private Rect win = Rect.EMPTY, inner = Rect.EMPTY, topBar = Rect.EMPTY, body = Rect.EMPTY,
                categories = Rect.EMPTY, list = Rect.EMPTY,
                detail = Rect.EMPTY, header = Rect.EMPTY, preview = Rect.EMPTY, summary = Rect.EMPTY,
                params = Rect.EMPTY, applyBar = Rect.EMPTY;
        private Breakpoint bp;
        private boolean compact, sideBySide, previewCollapsed, listVisible, detailVisible, singleColumn;
        private Map<Slot, Rect> slots = Map.of();
        private Rect tabs = Rect.EMPTY, previewTools = Rect.EMPTY, listStats = Rect.EMPTY;
        private boolean flatPanels;

        private Builder() {
        }

        public Builder tabs(Rect r) {
            tabs = r;
            return this;
        }

        public Builder previewTools(Rect r) {
            previewTools = r;
            return this;
        }

        public Builder listStats(Rect r) {
            listStats = r;
            return this;
        }

        public Builder flatPanels(boolean v) {
            flatPanels = v;
            return this;
        }

        public Builder win(Rect r) {
            win = r;
            return this;
        }

        public Builder inner(Rect r) {
            inner = r;
            return this;
        }

        public Builder bp(Breakpoint b) {
            bp = b;
            return this;
        }

        public Builder compact(boolean v) {
            compact = v;
            return this;
        }

        public Builder topBar(Rect r) {
            topBar = r;
            return this;
        }

        public Builder body(Rect r) {
            body = r;
            return this;
        }

        public Builder categories(Rect r) {
            categories = r;
            return this;
        }

        public Builder list(Rect r) {
            list = r;
            return this;
        }

        public Builder detail(Rect r) {
            detail = r;
            return this;
        }

        public Builder header(Rect r) {
            header = r;
            return this;
        }

        public Builder preview(Rect r) {
            preview = r;
            return this;
        }

        public Builder summary(Rect r) {
            summary = r;
            return this;
        }

        public Builder params(Rect r) {
            params = r;
            return this;
        }

        public Builder applyBar(Rect r) {
            applyBar = r;
            return this;
        }

        public Builder sideBySide(boolean v) {
            sideBySide = v;
            return this;
        }

        public Builder previewCollapsed(boolean v) {
            previewCollapsed = v;
            return this;
        }

        public Builder listVisible(boolean v) {
            listVisible = v;
            return this;
        }

        public Builder detailVisible(boolean v) {
            detailVisible = v;
            return this;
        }

        public Builder singleColumn(boolean v) {
            singleColumn = v;
            return this;
        }

        public Builder slots(Map<Slot, Rect> s) {
            slots = s == null ? Map.of() : s;
            return this;
        }

        public LibraryLayout build() {
            return new LibraryLayout(win, inner, bp, compact, topBar, body, categories, list, detail, header, preview,
                    summary, params, applyBar, sideBySide, previewCollapsed, listVisible, detailVisible, singleColumn,
                    slots, tabs, previewTools, listStats, flatPanels);
        }
    }
}
