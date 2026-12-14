package pers.roinflam.structworkshop.client.ui.theme;

import java.util.EnumMap;
import java.util.Map;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

// 纯算术，GameTest 里直接按各种尺寸调
public final class MoonlitLayout implements LayoutStrategy {
    public static final MoonlitLayout INSTANCE = new MoonlitLayout();

    public static final float TITLE_X = 16f;

    private MoonlitLayout() {
    }

    @Override
    public LibraryLayout compute(Input in) {
        float banner = MoonlitSky.bannerHeight(in.uiH());
        float margin = in.uiW() < 480 ? 4 : in.uiW() < 720 ? 8 : 12;
        float h = in.uiH() - banner + margin;
        LibraryLayout base = WorkshopLayout.compute(in.uiW(), h, in.showDetail(), in.collapsePreview(),
                in.userExpanded());
        LibraryLayout l = shift(base, banner - base.win().y());
        l = onSheets(l);
        l = WorkshopLayout.withBar(l, in, false);
        if (in.bar() == null) {
            return l;
        }
        Map<Slot, Rect> slots = new EnumMap<>(Slot.class);
        slots.putAll(l.slots());
        Rect title = titleSlot(in.uiW(), in.uiH(), in.bar().titleW());
        if (!title.isEmpty()) {
            slots.put(Slot.TITLE, title);
        }
        Rect src = slots.get(Slot.SOURCE);
        if (src != null && !src.isEmpty() && src.y() > banner) {
            slots.put(Slot.SOURCE, new Rect(src.x(), banner, src.w(), src.bottom() + BOOKMARK_DROP - banner));
        }
        return l.withSlots(slots);
    }

    public static final float BOOKMARK_DROP = 3f;
    public static final float SHEET_PAD_X = 10f, SHEET_PAD_TOP = 6f, SHEET_PAD_BOTTOM = 9f;

    static LibraryLayout onSheets(LibraryLayout l) {
        float head = MoonlitKit.SHEET_HEAD;
        Rect cats = l.categories();
        Rect list = l.list();
        LibraryLayout.Builder bld = l.toBuilder();
        if (!cats.isEmpty()) {
            bld.categories(new Rect(cats.x(), cats.y() + head, cats.w(), cats.h() - head));
        }
        if (!list.isEmpty()) {
            bld.list(new Rect(list.x(), list.y() + head, list.w(), list.h() - head));
        }
        Rect d = l.detail();
        if (!d.isEmpty() && d.w() > 4f * SHEET_PAD_X && d.h() > 60f) {
            Rect in = new Rect(d.x() + SHEET_PAD_X, d.y() + SHEET_PAD_TOP, d.w() - 2f * SHEET_PAD_X,
                    d.h() - SHEET_PAD_TOP - SHEET_PAD_BOTTOM);
            bld.header(inside(l.header(), d, in)).preview(inside(l.preview(), d, in)).summary(inside(l.summary(), d, in))
                    .params(inside(l.params(), d, in)).applyBar(inside(l.applyBar(), d, in)).tabs(inside(l.tabs(), d, in))
                    .previewTools(inside(l.previewTools(), d, in));
        }
        return bld.build();
    }

    // 边落在整界面像素上，相邻两块共用的边挪完仍重合
    static Rect inside(Rect r, Rect from, Rect to) {
        if (r.isEmpty()) {
            return r;
        }
        float x0 = mapX(r.x(), from, to), x1 = mapX(r.right(), from, to);
        float y0 = mapY(r.y(), from, to), y1 = mapY(r.bottom(), from, to);
        return new Rect(x0, y0, x1 - x0, y1 - y0);
    }

    private static float mapX(float v, Rect from, Rect to) {
        return (float) Math.floor(to.x() + (v - from.x()) * to.w() / from.w() + 0.5f);
    }

    private static float mapY(float v, Rect from, Rect to) {
        return (float) Math.floor(to.y() + (v - from.y()) * to.h() / from.h() + 0.5f);
    }

    static Rect titleSlot(float uiW, float uiH, float titleW) {
        int art = MoonlitSky.artHeight(uiH);
        float w = WorkshopLayout.TITLE_LOGO_W + titleW + WorkshopLayout.TITLE_TAIL_W;
        // 标题不压到第一根窗棂右边去
        float room = (float) Math.floor(uiW * 318f / 960f) - TITLE_X - 6f;
        if (art < 52 || room < 40f) {
            return Rect.EMPTY;
        }
        float y = art >= 88 ? 14f : 8f;
        return new Rect(TITLE_X, y, Math.min(w, room), 16f);
    }

    private static Rect sh(Rect r, float dy) {
        return r.isEmpty() ? r : new Rect(r.x(), r.y() + dy, r.w(), r.h());
    }

    static LibraryLayout shift(LibraryLayout l, float dy) {
        Map<Slot, Rect> slots = new EnumMap<>(Slot.class);
        l.slots().forEach((k, v) -> slots.put(k, sh(v, dy)));
        return l.toBuilder().win(sh(l.win(), dy)).inner(sh(l.inner(), dy)).topBar(sh(l.topBar(), dy))
                .body(sh(l.body(), dy)).categories(sh(l.categories(), dy)).list(sh(l.list(), dy))
                .detail(sh(l.detail(), dy)).header(sh(l.header(), dy)).preview(sh(l.preview(), dy))
                .summary(sh(l.summary(), dy)).params(sh(l.params(), dy)).applyBar(sh(l.applyBar(), dy))
                .tabs(sh(l.tabs(), dy)).previewTools(sh(l.previewTools(), dy)).listStats(sh(l.listStats(), dy))
                .slots(slots).build();
    }
}
