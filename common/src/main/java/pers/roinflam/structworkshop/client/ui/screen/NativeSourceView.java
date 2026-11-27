package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery.Scope;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.s2c.S2CNativeActionResult;

/**
 * 结构库「游戏内结构」来源下的列表、来源栏和详情。每个界面实例一份，选中、筛选、滚动位置跨重建保留。
 */
final class NativeSourceView {
    private static final long DETAIL_DEBOUNCE_MS = 150L;
    private static final long SEARCH_DEBOUNCE_MS = 120L;
    private static final float CAT_INSET = 4f;
    private static final float FOOTER_H = 18f;
    private static final float BATCH_H = 46f;

    private final StructureLibraryScreen screen;
    private final NativeClientState st = NativeClientState.get();

    @Nullable
    private String selected;
    private final Set<String> multi = new LinkedHashSet<>();
    @Nullable
    private String anchorKey;
    private Scope scope = Scope.ALL;
    private String query = "";
    private String pendingQuery = "";
    private long queryAt;
    private long detailAt;
    private NativeQuery.Filter filter = NativeQuery.Filter.NONE;
    private NativeQuery.Sort sort = NativeQuery.Sort.NAME;
    private boolean asc = true;
    @Nullable
    private SwList.Anchor listAnchor;
    private float catScroll;
    private boolean listDirty = true;
    private List<String> visible = new ArrayList<>();
    private final Map<String, Scope> scopeByKey = new HashMap<>();
    private final Map<String, Component> scopeNames = new HashMap<>();

    @Nullable
    private SwList<String> list;
    @Nullable
    private SwList<String> globalRow;
    private NativeRows rows;
    @Nullable
    private CategoryList catList;
    @Nullable
    private CategoryDropdown catDropdown;
    @Nullable
    private NativeBatch batch;
    @Nullable
    private NativeDetailPanel detail;
    @Nullable
    private LibraryLayout layout;

    NativeSourceView(StructureLibraryScreen screen) {
        this.screen = screen;
    }

    // 给主屏用的状态

    @Nullable
    String selected() {
        return selected;
    }

    String pendingQuery() {
        return pendingQuery;
    }

    void typed(String v) {
        pendingQuery = v;
        queryAt = System.currentTimeMillis();
    }

    void restoreTyped(String v) {
        pendingQuery = v;
    }

    NativeQuery.Filter filter() {
        return filter;
    }

    NativeQuery.Sort sort() {
        return sort;
    }

    void sort(NativeQuery.Sort s) {
        sort = s == null ? NativeQuery.Sort.NAME : s;
        listDirty = true;
    }

    boolean asc() {
        return asc;
    }

    void asc(boolean v) {
        asc = v;
        listDirty = true;
    }

    void markDirty() {
        listDirty = true;
    }

    Scope scope() {
        return scope;
    }

    Component scopeName(Scope s) {
        if (s.ns() != null) {
            return Component.literal(st.label(s.ns()));
        }
        return Names.t("native.scope." + s.bucket().name().toLowerCase(Locale.ROOT));
    }

    static Component sortName(NativeQuery.Sort s) {
        return Names.t("native.sort." + s.name().toLowerCase(Locale.ROOT));
    }

    /** 分类下拉上的字，图册只写名字。 */
    Component dropdownLabel(boolean book) {
        Component name = scopeName(scope);
        if (book) {
            return name;
        }
        int n = 0;
        for (NativeQuery.ScopeRow r : scopeRows()) {
            if (r.scope().equals(scope)) {
                n = r.count();
            }
        }
        return Names.t("category.dropdown", name, n);
    }

    private void refetchStale(@Nullable Key k) {
        if (k != null && st.detailStale(k) && !st.detailLoading(k)) {
            st.requestDetail(k);
        }
    }

    @Nullable
    static Key keyOf(@Nullable String rowKey) {
        if (rowKey == null) {
            return null;
        }
        if (NativeQuery.GLOBAL_ROW.equals(rowKey)) {
            return Key.global();
        }
        ResourceLocation id = NativeQuery.structureOf(rowKey);
        return id == null ? null : new Key(NativeKind.STRUCTURE, id);
    }

    @Nullable
    NativeStructureSummary selectedStructure() {
        ResourceLocation id = selected == null ? null : NativeQuery.structureOf(selected);
        return id == null ? null : st.structure(id);
    }

    @Nullable
    OrphanInfo orphan(@Nullable String key) {
        if (key == null || !NativeQuery.isOrphanKey(key)) {
            return null;
        }
        for (OrphanInfo o : st.orphans()) {
            if (NativeQuery.orphanKey(o).equals(key)) {
                return o;
            }
        }
        return null;
    }

    /** 选中行的显示名（单栏标题、进度主题底行用）。 */
    @Nullable
    String selectedName() {
        if (selected == null) {
            return null;
        }
        if (NativeQuery.GLOBAL_ROW.equals(selected)) {
            return Names.t("native.global").getString();
        }
        NativeStructureSummary s = selectedStructure();
        if (s != null) {
            return s.id().getPath();
        }
        OrphanInfo o = orphan(selected);
        return o == null ? null : o.id().getPath();
    }

    @Nullable
    String selectedFullId() {
        NativeStructureSummary s = selectedStructure();
        if (s != null) {
            return s.id().toString();
        }
        OrphanInfo o = orphan(selected);
        return o == null ? null : o.id().toString();
    }

    List<String> multiSelection() {
        return List.copyOf(multi);
    }

    int selectedIndex() {
        return selected == null ? -1 : visible.indexOf(selected);
    }

    int visibleCount() {
        return visible.size();
    }

    /** 图册右页底的翻页：选中列表里的上一个 / 下一个。 */
    void step(int d) {
        guardDirty(() -> moveSelection(d, false));
    }

    /** 图册书页、预览底按详情实际用的版式画。 */
    LibraryLayout layoutInUse(LibraryLayout l) {
        return l;
    }

    boolean detailShown() {
        return detail != null && detail.visible && selected != null;
    }

    /** 详情旁边并排放着预览时预览的区域，主屏在它下面画图纸底；没有预览是 null。 */
    @Nullable
    Rect previewArea() {
        return detailShown() ? detail.previewArea() : null;
    }

    void onSessionChanged() {
        listDirty = true;
        if (detail != null) {
            detail.refresh();
        }
    }

    // 排版

    void build(LibraryLayout l) {
        layout = l;
        if (list != null) {
            listAnchor = list.anchor();
        }
        if (catList != null) {
            catScroll = catList.scroll();
        }
        boolean compact = l.compact();
        rows = new NativeRows(screen, () -> visible);
        NativeRows globalRows = new NativeRows(screen, () -> List.of(NativeQuery.GLOBAL_ROW));
        list = new SwList<>(rows);
        list.compact(compact);
        list.onClick(this::onRowClick);
        list.onDoubleClick(k -> {
            if (l.singleColumn()) {
                openDetail();
            }
        });
        globalRow = new SwList<>(globalRows);
        globalRow.compact(compact);
        globalRow.onClick((k, mods) -> onRowClick(k, 0));
        globalRow.setItems(List.of(NativeQuery.GLOBAL_ROW));
        // 统一设置只有一行，钉在主列表上面不随滚动；高 = 行高 + 上下各 3 的列表内缩
        float globalH = globalRows.height(NativeQuery.GLOBAL_ROW, compact) + 6f;

        Rect lr = l.list();
        float listTop = l.has(Slot.CATEGORY_DROPDOWN) ? l.slot(Slot.CATEGORY_DROPDOWN).bottom() + 4f : lr.y() + 4f;
        float top = listTop;
        float bottom = lr.bottom() - FOOTER_H - 4f;
        if (l.flatPanels()) {
            top = lr.y();
            bottom = lr.bottom();
        } else if (!l.listStats().isEmpty()) {
            top = l.has(Slot.CATEGORY_DROPDOWN) ? listTop : lr.y();
            bottom = lr.bottom();
            list.rowInsets(0f, 0f, 2f);
            globalRow.rowInsets(0f, 0f, 2f);
        }
        if (l.listVisible()) {
            screen.addNative(globalRow).bounds(lr.x(), top, lr.w(), globalH);
            screen.addNative(list).bounds(lr.x(), top + globalH, lr.w(), Math.max(0f, bottom - top - globalH));
        }
        globalRow.visible = l.listVisible();
        list.visible = l.listVisible();

        batch = screen.addNative(new NativeBatch());
        batch.bounds(lr.x() + 4f, lr.bottom() - (l.flatPanels() || !l.listStats().isEmpty() ? 0f : FOOTER_H)
                - 4f - BATCH_H, lr.w() - 8f, BATCH_H);

        Rect cr = l.categories();
        catList = null;
        if (!cr.isEmpty()) {
            // 来源栏没有「新建分类」，整栏给列表，不留底下那 18
            catList = screen.addNative(new CategoryList(scopeHost(false), true, false, true)
                    .names(k -> scopeNames.getOrDefault(k, Component.literal(k))));
            if (l.flatPanels()) {
                catList.bounds(cr.x(), cr.y(), cr.w(), cr.h());
            } else {
                catList.bounds(cr.x() + CAT_INSET, cr.y() + CAT_INSET, cr.w() - 2 * CAT_INSET,
                        cr.h() - 2 * CAT_INSET);
            }
        }
        catDropdown = null;
        if (cr.isEmpty() && l.has(Slot.CATEGORY_DROPDOWN)) {
            catDropdown = screen.addNative(new CategoryDropdown(this::openScopeMenu,
                    () -> screen.popoverNow() instanceof MenuPopover m && scopeMenu == m));
            Rect dr = l.slot(Slot.CATEGORY_DROPDOWN);
            catDropdown.bounds(dr.x(), dr.y(), dr.w(), dr.h());
        }
        if (detail != null) {
            detail.close();
        }
        detail = screen.addNative(new NativeDetailPanel(screen, this, l));
        Rect d = l.detail();
        detail.bounds(d.x(), d.y(), d.w(), d.h());
        detail.visible = l.detailVisible();
        detail.show(selected);
        listDirty = true;
        refresh();
        if (catList != null) {
            catList.scrollTo(catScroll);
        }
        if (listAnchor != null) {
            list.restore(listAnchor);
        }
    }

    private CategoryList.Host scopeHost(boolean closeOnPick) {
        return new CategoryList.Host() {
            @Override
            public boolean selected(String key) {
                Scope s = scopeByKey.get(key);
                return s != null && s.equals(scope);
            }

            @Override
            public void pick(String key, boolean ctrl) {
                Scope s = scopeByKey.get(key);
                if (s != null) {
                    pickScope(s);
                }
            }

            @Override
            public void context(Category c, Rect row) {
            }

            @Override
            public void create() {
            }
        };
    }

    private void pickScope(Scope s) {
        if (!s.equals(scope)) {
            scope = s;
            listDirty = true;
        }
    }

    @Nullable
    private MenuPopover scopeMenu;

    private void openScopeMenu() {
        if (catDropdown == null) {
            return;
        }
        List<MenuPopover.Item> items = new ArrayList<>();
        for (NativeQuery.ScopeRow r : scopeRows()) {
            Component label = Component.empty().append(scopeName(r.scope())).append(" · " + r.count());
            items.add(MenuPopover.Item.of(label, r.scope().equals(scope) ? UiIcon.CHECK : null,
                    () -> pickScope(r.scope())));
        }
        scopeMenu = new MenuPopover(catDropdown, Math.max(200f, catDropdown.fw()), items).ticks();
        screen.showPopover(scopeMenu);
    }

    private List<NativeQuery.ScopeRow> scopeRows() {
        return NativeQuery.scopes(st.structures(), st.orphans().size(), st.context(),
                b -> Names.t("native.scope." + b.name().toLowerCase(Locale.ROOT)).getString());
    }

    // 列表

    void refresh() {
        if (list == null || globalRow == null) {
            return;
        }
        listDirty = false;
        NativeQuery.Context ctx = st.context();
        List<String> keys = new ArrayList<>();
        if (scope.ns() == null && scope.bucket() == NativeQuery.Bucket.ORPHANS) {
            for (OrphanInfo o : st.orphans()) {
                keys.add(NativeQuery.orphanKey(o));
            }
            list.setItems(keys);
        } else {
            List<NativeStructureSummary> sorted = NativeQuery.apply(st.structures(), scope, query, filter, sort, asc,
                    ctx);
            if (sort == NativeQuery.Sort.NAME) {
                List<SwList.Group<String>> groups = new ArrayList<>();
                for (NativeQuery.Group g : NativeQuery.group(sorted, ctx)) {
                    List<String> gi = new ArrayList<>();
                    for (NativeStructureSummary s : g.items()) {
                        gi.add(NativeQuery.structureKey(s.id()));
                    }
                    keys.addAll(gi);
                    groups.add(new SwList.Group<>(Component.literal(g.label()), gi));
                }
                list.setGroups(groups);
            } else {
                for (NativeStructureSummary s : sorted) {
                    keys.add(NativeQuery.structureKey(s.id()));
                }
                list.setItems(keys);
            }
        }
        visible = keys;
        multi.removeIf(k -> {
            ResourceLocation id = NativeQuery.structureOf(k);
            return id == null || st.structure(id) == null;
        });
        Set<String> sel = new LinkedHashSet<>(multi);
        if (selected != null && !NativeQuery.GLOBAL_ROW.equals(selected)) {
            sel.add(selected);
        }
        list.setSelection(sel);
        globalRow.setSelection(NativeQuery.GLOBAL_ROW.equals(selected) ? Set.of(NativeQuery.GLOBAL_ROW) : Set.of());
        if (selected != null && st.loaded() && !NativeQuery.GLOBAL_ROW.equals(selected)
                && selectedStructure() == null && orphan(selected) == null) {
            selected = null;
            onSelectionChanged();
            if (screen.xsDetailOpen()) {
                screen.nativeXsDetail(false);
            }
        }
        if (query.isEmpty() && filter.activeCount() == 0) {
            list.emptyState(null);
        } else {
            list.emptyState(query.isEmpty() ? Names.t("native.no_match_filter") : Names.t("native.no_match", query));
        }
        refreshScopes();
        refreshVisibility();
        screen.nativeRefreshed();
    }

    private void refreshScopes() {
        List<Category> cats = new ArrayList<>();
        scopeByKey.clear();
        scopeNames.clear();
        for (NativeQuery.ScopeRow r : scopeRows()) {
            // 「全部」用分类表的 ALL 键，CategoryList 才给它画 GRID 图标
            String key = r.scope().equals(Scope.ALL) ? CategoryModel.ALL : r.scope().key();
            scopeByKey.put(key, r.scope());
            scopeNames.put(key, Component.literal(r.label()));
            cats.add(new Category(key, CategoryModel.Kind.SYSTEM, r.count(), false));
        }
        if (catList != null) {
            catList.setCategories(cats);
        }
        if (catDropdown != null) {
            catDropdown.label(dropdownLabel(Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin));
        }
    }

    void refreshVisibility() {
        if (layout == null || list == null || globalRow == null) {
            return;
        }
        boolean ready = st.loaded();
        boolean usable = st.available();
        boolean show = layout.listVisible() && ready && usable;
        list.visible = show;
        globalRow.visible = show;
        if (catList != null) {
            catList.visible = ready && usable;
        }
        if (catDropdown != null) {
            catDropdown.visible = show;
        }
        if (detail != null) {
            detail.visible = layout.detailVisible() && ready && usable;
        }
        if (batch != null) {
            batch.visible = show && multi.size() > 1;
        }
    }

    void onStateChanged() {
        listDirty = true;
        if (detail != null) {
            detail.refresh();
        }
    }

    private void onRowClick(String key, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        ResourceLocation id = NativeQuery.structureOf(key);
        if (!ctrl && !shift && id != null && rows.overToggle(key, screen.mouseX(), screen.mouseY())) {
            NativeStructureSummary s = st.structure(id);
            if (s != null) {
                setEnabled(List.of(id), !s.enabled());
            }
            return;
        }
        if (ctrl && id != null) {
            if (multi.isEmpty() && selected != null && NativeQuery.structureOf(selected) != null) {
                multi.add(selected);
            }
            if (!multi.remove(key)) {
                multi.add(key);
            }
            anchorKey = key;
            listDirty = true;
            return;
        }
        if (shift && id != null && anchorKey != null) {
            int a = visible.indexOf(anchorKey);
            int b = visible.indexOf(key);
            if (a >= 0 && b >= 0) {
                multi.clear();
                for (int i = Math.min(a, b); i <= Math.max(a, b); i++) {
                    multi.add(visible.get(i));
                }
                listDirty = true;
                return;
            }
        }
        multi.clear();
        anchorKey = key;
        if (layout != null && layout.singleColumn()) {
            if (key.equals(selected)) {
                openDetail();
            } else {
                guardDirty(() -> {
                    doSelect(key);
                    openDetail();
                });
            }
            return;
        }
        select(key);
    }

    void select(String key) {
        if (key.equals(selected)) {
            listDirty = true;
            return;
        }
        guardDirty(() -> doSelect(key));
    }

    private void doSelect(String key) {
        selected = key;
        detailAt = System.currentTimeMillis();
        onSelectionChanged();
        if (list != null && !NativeQuery.GLOBAL_ROW.equals(key)) {
            list.ensureVisible(key, true);
        }
        listDirty = true;
    }

    private void onSelectionChanged() {
        if (detail != null) {
            detail.show(selected);
        }
    }

    private void openDetail() {
        if (selected != null) {
            screen.nativeXsDetail(true);
        }
    }

    private void moveSelection(int delta, boolean absolute) {
        if (visible.isEmpty()) {
            return;
        }
        int cur = selected == null ? -1 : visible.indexOf(selected);
        int next = absolute ? delta : cur < 0 ? 0 : cur + delta;
        next = Math.max(0, Math.min(visible.size() - 1, next));
        multi.clear();
        select(visible.get(next));
    }

    void setEnabled(List<ResourceLocation> ids, boolean on) {
        if (ids.isEmpty()) {
            return;
        }
        if (!canEdit()) {
            screen.toasts().show(ToastKind.WARN, Names.t("library.need_edit"));
            return;
        }
        st.action(NativeAction.SET_ENABLED, NativeKind.STRUCTURE, ids, on ? "true" : "false", false,
                r -> report(r, false));
    }

    void resetStructures(List<ResourceLocation> ids) {
        if (ids.isEmpty() || !canEdit()) {
            return;
        }
        Component name = ids.size() == 1 ? Component.literal(ids.get(0).getPath())
                : Names.t("library.batch.selected", ids.size());
        ConfirmModal.openSoft(screen, Names.t("native.confirm.reset_title", name), Names.t("native.confirm.reset_body"),
                Names.t("native.confirm.ok"), c -> st.action(NativeAction.RESET, NativeKind.STRUCTURE, ids, "", true,
                        r -> report(r, true)));
    }

    /** 操作回包：成功时 loud 为真才出提示（开关这种一眼看得到结果的不出）。 */
    void report(S2CNativeActionResult r, boolean loud) {
        if (r.status() == NativeActionStatus.OK) {
            if (loud) {
                screen.toasts().show(ToastKind.OK, r.lines().isEmpty() ? Names.t("native.action.done")
                        : r.lines().get(0));
            }
            return;
        }
        screen.toasts().show(ToastKind.WARN, r.lines().isEmpty() ? Names.t("native.action.failed") : r.lines().get(0));
    }

    boolean canEdit() {
        return ClientSession.can(Perm.EDIT) && st.available();
    }

    private List<ResourceLocation> multiIds() {
        List<ResourceLocation> out = new ArrayList<>();
        for (String k : multi) {
            ResourceLocation id = NativeQuery.structureOf(k);
            if (id != null) {
                out.add(id);
            }
        }
        return out;
    }

    void clearMulti() {
        multi.clear();
        listDirty = true;
    }

    // 筛选和排序弹层

    void openFilter(SwWidget anchor) {
        List<MenuPopover.Item> items = new ArrayList<>();
        boolean first = true;
        for (ContentClass c : ContentClass.values()) {
            items.add(MenuPopover.Item.of(Names.t("native.class." + c.name().toLowerCase(Locale.ROOT)),
                    filter.classes().contains(c) ? UiIcon.CHECK : null, () -> {
                        filter = filter.withClasses(toggle(filter.classes(), c, ContentClass.class));
                        listDirty = true;
                        openFilter(anchor);
                    }));
        }
        for (PlacementKind p : PlacementKind.values()) {
            MenuPopover.Item it = MenuPopover.Item.of(Names.t("native.placement." + p.name().toLowerCase(Locale.ROOT)),
                    filter.placements().contains(p) ? UiIcon.CHECK : null, () -> {
                        filter = filter.withPlacements(toggle(filter.placements(), p, PlacementKind.class));
                        listDirty = true;
                        openFilter(anchor);
                    });
            items.add(first ? it.separated() : it);
            first = false;
        }
        items.add(MenuPopover.Item.of(Names.t("native.filter.spacing_only"), filter.spacingOnly() ? UiIcon.CHECK : null,
                () -> {
                    filter = filter.withSpacingOnly(!filter.spacingOnly());
                    listDirty = true;
                    openFilter(anchor);
                }).separated());
        items.add(MenuPopover.Item.of(Names.t("native.filter.scaled_only"), filter.scaledOnly() ? UiIcon.CHECK : null,
                () -> {
                    filter = filter.withScaledOnly(!filter.scaledOnly());
                    listDirty = true;
                    openFilter(anchor);
                }));
        screen.showPopover(new MenuPopover(anchor, 220f, items).ticks());
    }

    /** 统一设置页「查看」：列表只留单设了倍率的结构集里的结构，统一设置还选着。 */
    void showScaledOnly() {
        filter = filter.withScaledOnly(true);
        scope = Scope.ALL;
        listDirty = true;
        screen.nativeRefreshed();
    }

    private static <E extends Enum<E>> Set<E> toggle(Set<E> cur, E v, Class<E> type) {
        Set<E> next = cur.isEmpty() ? EnumSet.noneOf(type) : EnumSet.copyOf(cur);
        if (!next.remove(v)) {
            next.add(v);
        }
        return next;
    }

    void openSortMenu(SwWidget anchor, boolean ticks, Runnable changed) {
        List<MenuPopover.Item> items = new ArrayList<>();
        for (NativeQuery.Sort s : NativeQuery.Sort.values()) {
            items.add(MenuPopover.Item.of(sortName(s), s == sort ? UiIcon.CHECK : null, () -> {
                sort(s);
                changed.run();
            }));
        }
        items.add(MenuPopover.Item.of(Names.t("library.sort_asc"), asc ? UiIcon.CHECK : null, () -> {
            asc(true);
            changed.run();
        }).separated());
        items.add(MenuPopover.Item.of(Names.t("library.sort_desc"), asc ? null : UiIcon.CHECK, () -> {
            asc(false);
            changed.run();
        }));
        MenuPopover m = new MenuPopover(anchor, 200f, items);
        screen.showPopover(ticks ? m.ticks() : m);
    }

    // 键盘、tick、关窗

    boolean onShortcut(int key, int mods, boolean textFocused) {
        if ((mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            if (key == GLFW.GLFW_KEY_S) {
                applyNow();
                return true;
            }
            return false;
        }
        if (textFocused) {
            return false;
        }
        boolean xs = screen.xsDetailOpen() && layout != null && layout.singleColumn();
        if (xs && switch (key) {
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN,
                    GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_END -> true;
            default -> false;
        }) {
            return false;
        }
        float rowH = rows == null ? 33f : rows.height("", layout != null && layout.compact()) + 1f;
        int page = layout == null ? 1 : Math.max(1, (int) (layout.list().h() / rowH) - 1);
        switch (key) {
            case GLFW.GLFW_KEY_UP -> moveSelection(-1, false);
            case GLFW.GLFW_KEY_DOWN -> moveSelection(1, false);
            case GLFW.GLFW_KEY_PAGE_UP -> moveSelection(-page, false);
            case GLFW.GLFW_KEY_PAGE_DOWN -> moveSelection(page, false);
            case GLFW.GLFW_KEY_HOME -> moveSelection(0, true);
            case GLFW.GLFW_KEY_END -> moveSelection(visible.size() - 1, true);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> openDetail();
            case GLFW.GLFW_KEY_SPACE -> {
                NativeStructureSummary s = selectedStructure();
                if (s != null) {
                    setEnabled(List.of(s.id()), !s.enabled());
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void applyNow() {
        if (detail != null) {
            detail.apply(null, false);
        }
    }

    boolean dirty() {
        return detail != null && detail.dirty();
    }

    /** 当前详情有改动没应用：「放弃对『X』的修改？[继续编辑] [放弃修改] [应用后继续]」，同库。 */
    void guardDirty(Runnable proceed) {
        if (!dirty()) {
            proceed.run();
            return;
        }
        String name = selectedName();
        ConfirmModal.openChoice(screen, Names.t("confirm.discard_title", name == null ? "" : name),
                Names.t("confirm.discard_body"), List.of(Names.t("confirm.keep_editing"), Names.t("confirm.discard"),
                        Names.t("confirm.apply_continue")), 1, choice -> {
                    if (choice == 1) {
                        detail.discard();
                        proceed.run();
                    } else if (choice == 2) {
                        detail.apply(proceed, false);
                    }
                });
    }

    void tick() {
        long now = System.currentTimeMillis();
        if (!pendingQuery.equals(query) && now - queryAt >= SEARCH_DEBOUNCE_MS) {
            query = pendingQuery;
            listDirty = true;
        }
        if (listDirty) {
            refresh();
        }
        // 选中停稳 150 ms 才取详情，按住方向键扫过列表只取最后停下的那个
        if (selected != null && detailAt > 0 && now - detailAt >= DETAIL_DEBOUNCE_MS) {
            detailAt = 0;
            Key k = keyOf(selected);
            if (k != null) {
                st.ensureDetail(k);
            }
            // 生成页的权重、分布页都在结构所在的集上，一起取
            NativeStructureSummary ss = selectedStructure();
            if (ss != null) {
                for (ResourceLocation set : ss.sets()) {
                    st.ensureDetail(new Key(NativeKind.SET, set));
                }
            }
        }
        if (selected != null && detailAt == 0) {
            refetchStale(keyOf(selected));
            // 应用之后回包不带新详情，集的也要重取，不然分布页一直是旧值、看不到「服务器重启后」那行
            NativeStructureSummary ss = selectedStructure();
            if (ss != null) {
                for (ResourceLocation set : ss.sets()) {
                    refetchStale(new Key(NativeKind.SET, set));
                }
            }
        }
        if (detail != null) {
            detail.tick();
        }
        if (batch != null && layout != null) {
            batch.visible = layout.listVisible() && st.loaded() && st.available() && multi.size() > 1;
        }
    }

    void close() {
        if (detail != null) {
            detail.close();
        }
    }

    /** 多选时浮在列表底上的批量条：已选 N 个 · [启用] [停用] [恢复默认]。 */
    private final class NativeBatch extends Box {
        private final List<SwButton> buttons = new ArrayList<>();
        private final pers.roinflam.structworkshop.client.ui.kit.SwIconButton clear;

        NativeBatch() {
            buttons.add(add(new SwButton(Names.t("library.enable"), SwButton.Style.SECONDARY,
                    () -> setEnabled(multiIds(), true)).size(SwButton.Size.SM)));
            buttons.add(add(new SwButton(Names.t("library.disable"), SwButton.Style.SECONDARY,
                    () -> setEnabled(multiIds(), false)).size(SwButton.Size.SM)));
            buttons.add(add(new SwButton(Names.t("native.reset"), SwButton.Style.SECONDARY,
                    () -> resetStructures(multiIds())).size(SwButton.Size.SM)));
            clear = add(new pers.roinflam.structworkshop.client.ui.kit.SwIconButton(UiIcon.CLOSE,
                    Names.t("library.batch.clear"), NativeSourceView.this::clearMulti));
        }

        @Override
        protected void layout() {
            boolean edit = canEdit();
            // 列表栏窄，三颗按钮等分整行，字长了由按钮自己截短
            float gap = UiTheme.S2;
            float x = fx() + UiTheme.S3;
            float avail = fw() - 2 * UiTheme.S3;
            float bw = (float) Math.floor((avail - gap * (buttons.size() - 1)) / buttons.size());
            float bh = 18f;
            float y = fy() + fh() - bh - UiTheme.S2;
            for (SwButton b : buttons) {
                b.bounds(x, y, bw, bh);
                b.enabled(edit);
                x += bw + gap;
            }
            clear.bounds(fx() + fw() - 16f - UiTheme.S3, fy() + UiTheme.S2, 14f, 14f);
        }

        @Override
        protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
            try (UiBatch b = UiBatch.begin(g)) {
                UiDraw.shadow(b, fx(), fy(), fw(), fh(), UiTheme.R_LG, UiTheme.SHADOW_POPOVER);
                // 和 BatchBar 一样只照工坊的颜色画
                UiDraw.roundRect(b, fx(), fy(), fw(), fh(), UiTheme.R_LG, UiTheme.SURFACE_3);
                UiDraw.roundRectStroke(b, fx(), fy(), fw(), fh(), UiTheme.R_LG, 1f, UiTheme.ACCENT_BORDER);
                b.textEllipsized(Names.t("library.batch.selected", multi.size()), fx() + UiTheme.S4,
                        fy() + UiTheme.S3, fw() - UiTheme.S4 - 16f - UiTheme.S3 - UiTheme.S2, TextRole.CAPTION,
                        UiTheme.TEXT_PRIMARY);
            }
        }

        @Override
        public float preferredHeight(float width) {
            return BATCH_H;
        }
    }
}
