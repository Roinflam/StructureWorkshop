package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

// 区域类型都是 Rect，一律用 builder() 按名字建，别直接调构造器，免得两个区域串位；没给的区域是 Rect.EMPTY。
// 末尾四项（tabs、previewTools、listStats、flatPanels）只有经典菜单这类整屏版式用，工坊都不给：
// tabs 给了就不再占 params 顶上 22；flatPanels 为真时分类栏和列表按给的区域原样放，不内缩，底下不留统计行和「新建分类」那一条。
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

    public Rect slot(Slot s) {
        return slots.getOrDefault(s, Rect.EMPTY);
    }

    public boolean has(Slot s) {
        return slots.containsKey(s);
    }

    public LibraryLayout withSlots(Map<Slot, Rect> s) {
        return toBuilder().slots(s).build();
    }

    // 版式不给某个槽时，NEW / MODE / FILTER / 导入各收成「更多」菜单里的一项，SORT 和 SORT_DIR 合成一项「排序：…」；SEARCH、BACK 不显示。
    // 版式不给 NEW_CATEGORY 时，「新建分类…」在分类下拉的末尾。
    public enum Slot {
        TITLE, SEARCH, CATEGORY_DROPDOWN, FILTER, SORT, SORT_DIR, MODE, NEW, NEW_CATEGORY, IMPORT, MORE, CLOSE, BACK,
        PAGE_FOOTER,
        SOURCE
    }

    // 顶栏量里把槽想要的宽写成 0 或负数，表示界面这时不用它，版式不给留位
    public static boolean unused(LayoutStrategy.TopBar m, Slot s) {
        Float v = m.wants().get(s);
        return v != null && v <= 0f;
    }

    public static float sourceW(LayoutStrategy.TopBar m) {
        Float v = m.wants().get(Slot.SOURCE);
        return v == null ? 0f : Math.max(0f, v);
    }

    // 四套主题各自的最小宽度：工坊比内宽，其余比界面宽 / 窗口宽
    public static final float SOURCE_WORKSHOP_FROM = 720f, SOURCE_BOOK_FROM = 600f, SOURCE_CLASSIC_FROM = 600f,
            SOURCE_ADVANCEMENT_FROM = 760f;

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
