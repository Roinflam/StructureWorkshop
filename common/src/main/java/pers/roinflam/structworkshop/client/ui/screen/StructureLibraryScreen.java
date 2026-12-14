package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.ThemePickerModal;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerPage;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.NameCheck;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.NameProblem;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery.Filter;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery.Sort;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.logic.SaveIds;
import pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.MoonlitKit;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.c2s.C2SBatchEdit;
import pers.roinflam.structworkshop.net.c2s.C2SEntryAction;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.platform.Platform;

public final class StructureLibraryScreen extends SwScreen {
    private static final class Prefs {
        static Boolean pro;
        static Sort sort = Sort.MODIFIED;
        static boolean asc;
        static Filter filter = Filter.NONE;
        static int simpleTab;
        static int proTab;
        static boolean previewCollapsed;
        static boolean userExpanded;
        static boolean natives;
        @Nullable
        static String lastSelected;
        static final java.util.Map<String, Boolean> groupOpen = new java.util.HashMap<>();

        static {
            // 界面关着也要跟着改，不然再开时筛选里留着失效的分类键
            LibraryClientState.get().addKeyFixer(f -> {
                Set<String> next = f.apply(filter.categories());
                if (next != filter.categories()) {
                    filter = filter.withCategories(next);
                }
            });
        }
    }

    static java.util.Map<String, Boolean> groupOpen() {
        return Prefs.groupOpen;
    }

    private static final long DETAIL_DEBOUNCE_MS = 150L;
    private static final float CAT_INSET = 4f;
    private static final float CAT_FOOTER_H = 18f;
    private static final float CAT_POPOVER_W = 200f;
    private static final float CAT_MENU_W = 160f;
    private static final long SEARCH_DEBOUNCE_MS = 120L;

    private final LibraryClientState st = LibraryClientState.get();
    private final Runnable stateListener = this::onStateChanged;
    private final Consumer<RenamePair> renameListener = this::onRenamed;

    @Nullable
    private String selected;
    private final Set<String> multi = new LinkedHashSet<>();
    @Nullable
    private String anchor;
    private String query = "";
    private String pendingQuery = "";
    private long queryAt;
    private long detailAt;
    private boolean xsDetail;
    private boolean backPending;
    private boolean listDirty = true;
    private List<String> visibleIds = new ArrayList<>();
    private LibraryLayout layout;

    private SwTextField search;
    private SwButton filterBtn;
    private boolean filterIconOnly;
    @Nullable
    private String laidLinks;
    private boolean sortInMenu;
    private SwDropdown<Sort> sortDd;
    private SwIconButton orderBtn;
    private SwSegmented<Boolean> modeSeg;
    private SwButton newBtn;
    private SwWidget moreBtn;
    private SwWidget closeBtn;
    private SwButton backBtn;
    private SwWidget importBtn;
    private float filterIconW;
    private SwList<String> list;
    private EntryRowRenderer rows;
    private DetailPanel detail;
    private BatchBar batch;
    private SwButton retryBtn;
    private SwButton giveWandBtn;
    private SwButton clearFilterBtn;
    private Paint footer;
    @Nullable
    private CategoryList catList;
    @Nullable
    private SwButton newCatBtn;
    @Nullable
    private CategoryDropdown catDropdown;
    @Nullable
    private String revealCategory;

    private final NativeSourceView nativeView = new NativeSourceView(this);
    private final Runnable nativeListener = () -> nativeView.onStateChanged();
    private boolean builtNative;
    @Nullable
    private SwList.Anchor libAnchor;
    private float libCatScroll;
    private SwSegmented<Boolean> sourceSeg;
    @Nullable
    private SwDropdown<NativeQuery.Sort> nativeSortDd;

    public StructureLibraryScreen(@Nullable String selectId) {
        super(Names.t("library.title"));
        if (Prefs.pro == null) {
            Prefs.pro = configPro();
        }
        if (NativeClientState.get().consumeNativeSource()) {
            Prefs.natives = true;
        }
        this.selected = selectId != null ? selectId : Prefs.lastSelected;
        if (selected != null) {
            detailAt = System.currentTimeMillis();
        }
    }

    private static boolean configPro() {
        try {
            return SwClientConfig.UI_DEFAULT_MODE.get() == SwClientConfig.UiMode.PRO;
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Nullable
    String selectedId() {
        return selected;
    }

    List<String> visibleIds() {
        return visibleIds;
    }

    boolean rowsGrouped() {
        return LibraryQuery.grouped(Prefs.sort);
    }

    @Nullable
    String selectedName() {
        if (Prefs.natives) {
            return nativeView.selectedName();
        }
        EntrySummary s = selected == null ? null : st.summary(selected);
        return s == null ? selected : s.name();
    }

    private static boolean textSlot(LibraryLayout l, Slot s) {
        Rect r = l.slot(s);
        return l.has(s) && r.w() > 2f * r.h();
    }

    LibraryLayout layout() {
        if (layout == null) {
            layout = computeLayout(Math.max(1f, uiW()), Math.max(1f, uiH()));
        }
        return layout;
    }

    private LibraryLayout computeLayout(float w, float h) {
        return Skins.current().libraryLayout().compute(new LayoutStrategy.Input(w, h, xsDetail,
                Prefs.previewCollapsed, Prefs.userExpanded, pro()));
    }

    // 窄到被挤没的控件藏起来，点不中也 Tab 不到；控件每次排版都重建，不用把 visible 改回来
    private static void place(SwWidget wd, LibraryLayout l, Slot s) {
        Rect r = l.slot(s);
        if (!l.has(s) || r.w() <= 0f || r.h() <= 0f) {
            wd.visible = false;
            return;
        }
        wd.bounds(r.x(), r.y(), r.w(), r.h());
    }

    boolean pro() {
        return Boolean.TRUE.equals(Prefs.pro);
    }

    int simpleTab() {
        return Prefs.simpleTab;
    }

    int proTab() {
        return Prefs.proTab;
    }

    boolean compactDensity() {
        return layout().compact();
    }

    void setTabIndex(int i) {
        if (pro()) {
            Prefs.proTab = i;
        } else {
            Prefs.simpleTab = i;
        }
    }

    void setPro(boolean pro, int proTab) {
        if (pro == pro()) {
            if (pro) {
                Prefs.proTab = proTab;
                detail.refresh();
            }
            return;
        }
        if (pro) {
            Prefs.proTab = proTab >= 0 ? proTab : ContainerPage.toPro(Prefs.simpleTab);
        } else {
            Prefs.simpleTab = ContainerPage.toSimple(Prefs.proTab);
        }
        Prefs.pro = pro;
        if (modeSeg != null) {
            modeSeg.setValue(pro, false);
        }
        detail.rebuildTab();
    }

    void setPreviewCollapsed(boolean collapsed) {
        Prefs.previewCollapsed = collapsed;
        Prefs.userExpanded = !collapsed;
        rebuildWidgets();
    }

    void onDraftChanged() {
        listDirty = true;
    }

    @Override
    protected void buildLayout(float w, float h) {
        if (list != null && !builtNative) {
            libAnchor = list.anchor();
            libCatScroll = catList != null ? catList.scroll() : 0f;
        }
        SwList.Anchor keepList = libAnchor;
        float keepCatScroll = libCatScroll;
        boolean adv = Ui.skin().sectionBars();
        newBtn = new SwButton(Names.t("library.new"), SwButton.Style.PRIMARY, this::onNew).icon(adv ? null : UiIcon.PLUS);
        modeSeg = new SwSegmented<>(List.of(SwDropdown.Option.of(false, Names.t("library.mode.simple")),
                SwDropdown.Option.of(true, Names.t("library.mode.pro"))), pro(), v -> setPro(Boolean.TRUE.equals(v),
                -1)).fitContent(true).separate(adv);
        SwButton importFull = new SwButton(Names.t("import.title"), SwButton.Style.SECONDARY, this::openImport)
                .icon(adv ? null : UiIcon.IMPORT);
        SwButton back = book()
                ? new SwButton(Names.t("library.back"), SwButton.Style.GHOST, this::backToList).backArrow(true)
                : adv ? new SwButton(Names.t("library.back"), SwButton.Style.GHOST, this::backToList)
                .glyph((b, gx, gy) -> AdvancementMasks.BACK.paint(b, gx, gy), 8f, 6f)
                : new SwButton(Names.t("library.back"), SwButton.Style.GHOST, this::backToList)
                .icon(UiIcon.CHEVRON_LEFT).size(SwButton.Size.SM);
        float backW = book() ? SwButton.BACK_ARROW_W + SwButton.BACK_ARROW_GAP
                + UiText.width(Names.t("library.back"), TextRole.BODY)
                : adv ? 28f + UiText.width(Names.t("library.back"), TextRole.BODY) : back.preferredWidth();
        sourceSeg = new SwSegmented<>(List.of(SwDropdown.Option.of(false, Names.t("native.source.mine")),
                SwDropdown.Option.of(true, Names.t("native.source.natives"))), Prefs.natives,
                v -> switchSource(Boolean.TRUE.equals(v))).fitContent(true).separate(adv).bookmarks(true);
        filterIconW = filterIconWidth();
        laidLinks = laidLinksKey();
        layout = Skins.current().libraryLayout().compute(new LayoutStrategy.Input(w, h, xsDetail,
                Prefs.previewCollapsed, Prefs.userExpanded, pro(), new LayoutStrategy.TopBar(
                UiText.width(Names.t("library.title"), TextRole.TITLE), newBtn.preferredWidth(),
                modeSeg.preferredWidth(), importFull.preferredWidth(), filterIconW, backW,
                linkWants())));
        LibraryLayout l = layout;
        float bh = Ui.metrics().buttonH();

        closeBtn = addSw(textSlot(l, Slot.CLOSE)
                ? new SwButton(Names.t("library.close"), SwButton.Style.SECONDARY, this::onClose)
                : new SwIconButton(UiIcon.CLOSE, Names.t("library.close"), this::onClose));
        place(closeBtn, l, Slot.CLOSE);
        moreBtn = addSw(textSlot(l, Slot.MORE)
                ? new SwButton(Names.t("library.more"), SwButton.Style.SECONDARY, this::openMoreMenu)
                : new SwIconButton(UiIcon.MORE, Names.t("library.more"), this::openMoreMenu));
        place(moreBtn, l, Slot.MORE);
        addSw(sourceSeg);
        place(sourceSeg, l, Slot.SOURCE);
        if (Prefs.natives) {
            buildNative(l, adv, back);
            builtNative = true;
            return;
        }
        builtNative = false;
        Rect ir = l.slot(Slot.IMPORT);
        if (l.has(Slot.IMPORT) && ir.w() <= ir.h()) {
            importBtn = addSw(new SwIconButton(UiIcon.IMPORT, Names.t("import.title"), this::openImport));
        } else {
            importBtn = addSw(importFull);
        }
        place(importBtn, l, Slot.IMPORT);
        addSw(newBtn);
        place(newBtn, l, Slot.NEW);
        addSw(modeSeg);
        place(modeSeg, l, Slot.MODE);
        sortDd = addSw(new SwDropdown<>(sortOptions(), Prefs.sort, v -> {
            Prefs.sort = v == null ? Sort.MODIFIED : v;
            listDirty = true;
        }).shownAs(Ui.skin().plainControls() ? Names.NS + "library.sort_by" : null));
        if (book()) {
            sortDd.opener(() -> openSortMenu(sortDd));
        }
        orderBtn = addSw(new SwIconButton(UiIcon.SORT, Names.t("library.order"), () -> {
            Prefs.asc = !Prefs.asc;
            orderBtn.toggled(Prefs.asc);
            listDirty = true;
        }));
        orderBtn.toggled(Prefs.asc);
        // 经典菜单有排序下拉没有升降序钮，升降序放进「…」里排序的二级菜单；图册的升降序在排序自己的纸条里
        sortInMenu = !l.has(Slot.SORT) || !l.has(Slot.SORT_DIR) && !book();
        search = addSw(new SwTextField(Names.t("library.search"), 64, v -> {
            pendingQuery = v;
            queryAt = System.currentTimeMillis();
        }).leadingIcon(adv ? null : UiIcon.SEARCH).clearable(true).shortHint(Names.t("library.search.short")));
        // 打了字还没过防抖的也带过去
        String typed = pendingQuery;
        search.setValue(typed);
        pendingQuery = typed;
        place(search, l, Slot.SEARCH);
        Rect fr = l.slot(Slot.FILTER);
        filterIconOnly = l.has(Slot.FILTER) && fr.w() <= filterIconW + 0.01f;
        filterBtn = addSw(new SwButton(filterLabel(), SwButton.Style.SECONDARY, this::openFilter).icon(UiIcon.FILTER)
                .caret(Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin));
        filterMark();
        place(filterBtn, l, Slot.FILTER);
        place(sortDd, l, Slot.SORT);
        place(orderBtn, l, Slot.SORT_DIR);

        rows = new EntryRowRenderer(this);
        list = new SwList<>(rows);
        list.compact(l.compact());
        list.onClick(this::onRowClick);
        list.onDoubleClick(id -> {
            if (layout.singleColumn()) {
                openXsDetail();
            }
        });
        list.onContextMenu((id, at) -> openRowMenu(id));
        Rect lr = l.list();
        float footerH = 18f;
        float listTop = l.has(Slot.CATEGORY_DROPDOWN) ? l.slot(Slot.CATEGORY_DROPDOWN).bottom() + 4f : lr.y() + 4f;
        if (l.listVisible()) {
            addSw(list).bounds(lr.x(), listTop, lr.w(), lr.bottom() - footerH - 4f - listTop);
        }
        footer = addSw(Paint.fixed(footerH, this::paintFooter));
        footer.bounds(lr.x(), lr.bottom() - footerH, lr.w(), footerH);
        footer.visible = l.listVisible();
        if (l.flatPanels()) {
            Rect sr = l.listStats();
            list.bounds(lr.x(), lr.y(), lr.w(), lr.h());
            if (book()) {
                // 列表区域比纸上的滚动区往上多给了 3，滚动条照滚动区从顶画到底、贴右边
                list.barInsets(pers.roinflam.structworkshop.client.ui.theme.BookLayout.LIST_INSET, 0f, 0f);
            }
            footer.bounds(sr.x(), sr.y(), sr.w(), sr.h());
            footer.visible = l.listVisible() && !sr.isEmpty();
        } else if (!l.listStats().isEmpty()) {
            Rect sr = l.listStats();
            if (l.listVisible()) {
                // 进度树从列表左上角起排，右边让出滚动条 6 + 空 2
                float top = l.has(Slot.CATEGORY_DROPDOWN) ? listTop : lr.y();
                list.bounds(lr.x(), top, lr.w(), lr.bottom() - top);
                list.rowInsets(0f, 0f, 2f);
            }
            footer.bounds(sr.x(), sr.y(), sr.w(), sr.h());
            footer.visible = l.listVisible() || Ui.skin().sectionBars();
        }
        batch = addSw(new BatchBar(this));
        batch.bounds(lr.x() + 4f, lr.bottom() - footerH - 4f - 46f, lr.w() - 8f, 46f);
        retryBtn = addSw(new SwButton(Names.t("library.retry"), SwButton.Style.SECONDARY, st::requestList));
        retryBtn.bounds(lr.x() + (lr.w() - 72f) / 2f, lr.y() + 70f, 72f, bh);
        clearFilterBtn = addSw(new SwButton(Names.t("library.filter.clear"), SwButton.Style.SECONDARY, () -> {
            Prefs.filter = Filter.NONE;
            query = "";
            pendingQuery = "";
            search.setValue("");
            filterBtn.label(filterLabel());
            filterMark();
            listDirty = true;
        }));
        clearFilterBtn.bounds(lr.x() + (lr.w() - 96f) / 2f, lr.y() + 70f, 96f, bh);
        Rect body = emptyArea(l);
        giveWandBtn = addSw(new SwButton(Names.t("library.empty.give"), SwButton.Style.PRIMARY, this::giveWand)
                .icon(UiIcon.WAND));
        float gw = Math.max(120f, giveWandBtn.preferredWidth());
        giveWandBtn.bounds(body.x() + (body.w() - gw) / 2f, body.y() + body.h() / 2f + 60f, gw, UiTheme.H_LG);

        Rect cr = l.categories();
        catList = null;
        if (!cr.isEmpty()) {
            catList = addSw(new CategoryList(barHost(), true,
                    Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin, true));
            catList.bounds(cr.x() + CAT_INSET, cr.y() + CAT_INSET, cr.w() - 2 * CAT_INSET,
                    cr.h() - CAT_INSET - CAT_FOOTER_H - CAT_INSET);
            catList.setCategories(st.categories());
            catList.scrollTo(keepCatScroll);
            if (l.flatPanels()) {
                catList.bounds(cr.x(), cr.y(), cr.w(), cr.h());
            }
        }
        newCatBtn = null;
        if (l.has(Slot.NEW_CATEGORY)) {
            Rect nr = l.slot(Slot.NEW_CATEGORY);
            newCatBtn = addSw(new SwButton(Names.t("category.new"), SwButton.Style.GHOST,
                    () -> promptNewCategory(null)).icon(UiIcon.PLUS).size(SwButton.Size.SM));
            newCatBtn.bounds(nr.x(), nr.y(), l.flatPanels() ? nr.w() : Math.min(nr.w(), newCatBtn.preferredWidth()),
                    nr.h());
        }
        catDropdown = null;
        if (l.has(Slot.CATEGORY_DROPDOWN)) {
            catDropdown = addSw(new CategoryDropdown(this::openCategoryDropdown, () -> currentPopover()
                    instanceof CategoryPopover p && p.anchor() == catDropdown));
            place(catDropdown, l, Slot.CATEGORY_DROPDOWN);
        }

        DetailPanel old = detail;
        detail = addSw(new DetailPanel(this));
        detail.setLayout(l);
        Rect d = l.detail();
        detail.bounds(d.x(), d.y(), d.w(), d.h());
        detail.visible = l.detailVisible();
        if (old != null) {
            detail.carryScrollFrom(old);
            old.close();
        }
        detail.show(selected);
        // 「返回列表」加在详情后面，压在详情面板上面才点得到
        if (l.has(Slot.BACK)) {
            backBtn = addSw(back);
            place(backBtn, l, Slot.BACK);
        } else {
            backBtn = null;
        }
        if (l.has(Slot.PAGE_FOOTER) && l.detailVisible()) {
            Rect pf = l.slot(Slot.PAGE_FOOTER);
            // 列表刷新时 visibleIds 整个换掉，这里每次现取，不能绑定在建控件时的那个列表上
            addSw(new BookPageFooter(() -> selected == null ? -1 : visibleIds.indexOf(selected),
                    () -> visibleIds.size(),
                    () -> guardDirty(() -> moveSelection(-1, false)), () -> guardDirty(() -> moveSelection(1, false))))
                    .bounds(pf.x(), pf.y(), pf.w(), pf.h());
        }
        listDirty = true;
        refreshVisibility();
        refreshList();
        if (keepList != null) {
            list.restore(keepList);
        }
    }

    private void buildNative(LibraryLayout l, boolean adv, SwButton back) {
        if (detail != null) {
            detail.close();
            detail = null;
        }
        catList = null;
        catDropdown = null;
        newCatBtn = null;
        SwDropdown<NativeQuery.Sort> sd = addSw(new SwDropdown<>(nativeSortOptions(), nativeView.sort(),
                nativeView::sort).shownAs(Ui.skin().plainControls() ? Names.NS + "library.sort_by" : null));
        nativeSortDd = sd;
        if (book()) {
            sd.opener(() -> nativeView.openSortMenu(sd, true, this::syncNativeSort));
        }
        orderBtn = addSw(new SwIconButton(UiIcon.SORT, Names.t("library.order"), () -> {
            nativeView.asc(!nativeView.asc());
            orderBtn.toggled(nativeView.asc());
        }));
        orderBtn.toggled(nativeView.asc());
        sortInMenu = !l.has(Slot.SORT) || !l.has(Slot.SORT_DIR) && !book();
        search = addSw(new SwTextField(Names.t("native.search"), 64, nativeView::typed)
                .leadingIcon(adv ? null : UiIcon.SEARCH).clearable(true).shortHint(Names.t("library.search.short")));
        String typed = nativeView.pendingQuery();
        search.setValue(typed);
        nativeView.restoreTyped(typed);
        place(search, l, Slot.SEARCH);
        Rect fr = l.slot(Slot.FILTER);
        filterIconOnly = l.has(Slot.FILTER) && fr.w() <= filterIconW + 0.01f;
        filterBtn = addSw(new SwButton(filterLabel(), SwButton.Style.SECONDARY, this::openFilter).icon(UiIcon.FILTER)
                .caret(book()));
        filterMark();
        place(filterBtn, l, Slot.FILTER);
        place(sd, l, Slot.SORT);
        place(orderBtn, l, Slot.SORT_DIR);

        Rect lr = l.list();
        float footerH = 18f;
        footer = addSw(Paint.fixed(footerH, this::paintFooter));
        footer.bounds(lr.x(), lr.bottom() - footerH, lr.w(), footerH);
        footer.visible = l.listVisible();
        if (l.flatPanels()) {
            Rect sr = l.listStats();
            footer.bounds(sr.x(), sr.y(), sr.w(), sr.h());
            footer.visible = l.listVisible() && !sr.isEmpty();
        } else if (!l.listStats().isEmpty()) {
            Rect sr = l.listStats();
            footer.bounds(sr.x(), sr.y(), sr.w(), sr.h());
            footer.visible = l.listVisible() || Ui.skin().sectionBars();
        }

        nativeView.build(l);
        if (l.has(Slot.BACK)) {
            backBtn = addSw(back);
            place(backBtn, l, Slot.BACK);
        } else {
            backBtn = null;
        }
        if (l.has(Slot.PAGE_FOOTER) && l.detailVisible()) {
            Rect pf = l.slot(Slot.PAGE_FOOTER);
            addSw(new BookPageFooter(nativeView::selectedIndex, nativeView::visibleCount,
                    () -> nativeView.step(-1), () -> nativeView.step(1)))
                    .bounds(pf.x(), pf.y(), pf.w(), pf.h());
        }
    }

    private List<SwDropdown.Option<NativeQuery.Sort>> nativeSortOptions() {
        List<SwDropdown.Option<NativeQuery.Sort>> out = new ArrayList<>();
        for (NativeQuery.Sort s : NativeQuery.Sort.values()) {
            out.add(SwDropdown.Option.of(s, NativeSourceView.sortName(s)));
        }
        return out;
    }

    private void syncNativeSort() {
        if (nativeSortDd != null) {
            nativeSortDd.setValue(nativeView.sort(), false);
        }
        if (orderBtn != null) {
            orderBtn.toggled(nativeView.asc());
        }
    }

    private void switchSource(boolean natives) {
        if (sourceSeg != null) {
            sourceSeg.setValue(Prefs.natives, false);
        }
        if (natives == Prefs.natives) {
            return;
        }
        guardDirty(() -> {
            Prefs.natives = natives;
            if (natives) {
                NativeClientState.get().ensureList();
            }
            xsDetail = false;
            closePopover();
            rebuildWidgets();
        });
    }

    void openInLibrary(String id) {
        if (!Prefs.natives) {
            select(id);
            return;
        }
        guardDirty(() -> {
            selected = id;
            Prefs.lastSelected = id;
            // 不设这个 tick 里不会去取详情，右边一直停在「正在载入」
            detailAt = System.currentTimeMillis();
            switchSource(false);
        });
    }

    // addSw、currentPopover 是 protected，NativeSourceView 够不着

    <W extends SwWidget> W addNative(W w) {
        return addSw(w);
    }

    void rebuildNative() {
        rebuildWidgets();
    }

    @Nullable
    pers.roinflam.structworkshop.client.ui.kit.SwPopover popoverNow() {
        return currentPopover();
    }

    boolean xsDetailOpen() {
        return xsDetail;
    }

    void nativeXsDetail(boolean open) {
        if (open == xsDetail || open && !layout().singleColumn()) {
            return;
        }
        xsDetail = open;
        rebuildWidgets();
    }

    void nativeRefreshed() {
        if (filterBtn != null) {
            filterBtn.label(filterLabel());
            filterMark();
        }
    }

    private int filterCount() {
        return Prefs.natives ? nativeView.filter().activeCount() : Prefs.filter.activeCount();
    }

    private String laidLinksKey() {
        if (Prefs.natives) {
            return filterLabel().getString() + "|" + nativeView.sort() + "|" + nativeView.dropdownLabel(book())
                    .getString();
        }
        return filterLabel().getString() + "|" + Prefs.sort + "|" + categoryDropdownLabel(st.categories()).getString();
    }

    private Map<Slot, Float> linkWants() {
        Map<Slot, Float> m = new EnumMap<>(Slot.class);
        m.put(Slot.CATEGORY_DROPDOWN, UiText.width(categoryDropdownLabel(st.categories()), TextRole.BODY) + 7f);
        m.put(Slot.FILTER, UiText.width(filterLabel(), TextRole.BODY) + 7f);
        m.put(Slot.SORT, UiText.width(Names.t("library.sort." + Prefs.sort.name().toLowerCase(Locale.ROOT)),
                TextRole.BODY) + 7f);
        m.put(Slot.NEW, UiText.width(Names.t("library.new"), TextRole.BODY) + 12f);
        m.put(Slot.IMPORT, UiText.width(Names.t("import.title"), TextRole.BODY) + 12f);
        m.put(Slot.MORE, UiText.width(Names.t("library.more"), TextRole.BODY) + 12f);
        m.put(Slot.CLOSE, UiText.width(Names.t("library.close"), TextRole.BODY) + 12f);
        if (Ui.skin().sectionBars()) {
            // 进度主题的按钮照原版：字左右各空 7；下拉再加 6 空隙和 7 宽的小三角
            m.put(Slot.SORT, m.get(Slot.SORT) - 7f + 27f);
            m.put(Slot.NEW, UiText.width(Names.t("library.new"), TextRole.BODY) + 14f);
            m.put(Slot.IMPORT, UiText.width(Names.t("import.title"), TextRole.BODY) + 14f);
        }
        m.put(Slot.SOURCE, sourceSeg == null ? 0f : sourceSeg.preferredWidth());
        if (Prefs.natives) {
            m.put(Slot.CATEGORY_DROPDOWN, UiText.width(nativeView.dropdownLabel(book()), TextRole.BODY) + 7f);
            float sortW = UiText.width(NativeSourceView.sortName(nativeView.sort()), TextRole.BODY) + 7f;
            m.put(Slot.SORT, Ui.skin().sectionBars() ? sortW - 7f + 27f : sortW);
            // 写 0 = 这个来源不用这几个槽，版式不给
            m.put(Slot.MODE, 0f);
            m.put(Slot.NEW, 0f);
            m.put(Slot.IMPORT, 0f);
            m.put(Slot.NEW_CATEGORY, 0f);
        }
        return m;
    }

    private List<SwDropdown.Option<Sort>> sortOptions() {
        List<SwDropdown.Option<Sort>> out = new ArrayList<>();
        for (Sort s : Sort.values()) {
            out.add(SwDropdown.Option.of(s, Names.t("library.sort." + s.name().toLowerCase(Locale.ROOT))));
        }
        return out;
    }

    private void filterMark() {
        int n = filterCount();
        boolean on = Ui.skin().sectionBars() && filterIconOnly && n > 0;
        filterBtn.selected(on).badge(on ? Component.literal(String.valueOf(n)) : null);
    }

    private Component filterLabel() {
        int n = filterCount();
        if (filterIconOnly && Ui.skin().sectionBars()) {
            return Component.empty();
        }
        if (filterIconOnly) {
            return n == 0 ? Component.empty() : Component.literal(String.valueOf(n));
        }
        return n == 0 ? Names.t("library.filter") : Names.t("library.filter_count", n);
    }

    private float filterIconWidth() {
        int n = filterCount();
        float bh = Ui.metrics().buttonH();
        if (n == 0 || Ui.skin().sectionBars()) {
            return bh;
        }
        return Math.max(bh, 2f * UiTheme.S4 + UiTheme.ICON + UiTheme.S2
                + UiText.width(Component.literal(String.valueOf(n)), TextRole.BODY));
    }

    private void openImport() {
        if (ClientSession.can(Perm.EDIT)) {
            ImportModal.open(this, null);
        }
    }

    private void refreshVisibility() {
        if (Prefs.natives) {
            nativeView.refreshVisibility();
            return;
        }
        boolean ready = !st.listPending();
        boolean empty = ready && st.summaries().isEmpty();
        boolean edit = ClientSession.can(Perm.EDIT);
        giveWandBtn.visible = empty && edit;
        retryBtn.visible = st.listError() != null && !st.loaded() && layout.listVisible();
        list.visible = layout.listVisible() && !empty && ready;
        boolean noMatch = ready && !empty && visibleIds.isEmpty();
        clearFilterBtn.visible = noMatch && layout.listVisible();
        detail.visible = layout.detailVisible() && !empty;
        batch.visible = multi.size() > 1 && layout.listVisible();
        if (catList != null) {
            catList.visible = ready;
        }
        if (catDropdown != null) {
            catDropdown.visible = layout.listVisible() && !empty && ready;
        }
        if (newCatBtn != null) {
            newCatBtn.enabled(edit);
            newCatBtn.tooltip(edit ? null : SwTooltip.of(Names.t("library.need_edit")));
        }
        newBtn.enabled(edit);
        importBtn.enabled(edit);
        if (!edit) {
            newBtn.tooltip(SwTooltip.of(Names.t("library.need_edit")));
            importBtn.tooltip(SwTooltip.of(Names.t("library.need_edit")));
        } else {
            newBtn.tooltip(null);
            importBtn.tooltip(importBtn instanceof SwButton ? null : SwTooltip.of(Names.t("import.title")));
        }
    }

    private void onStateChanged() {
        listDirty = true;
        if (detail != null) {
            detail.refresh();
        }
    }

    private void onRenamed(RenamePair r) {
        if (r.from().equals(selected)) {
            selected = r.to();
            if (detail != null) {
                detail.show(null);
                detail.show(selected);
            }
        }
        if (multi.remove(r.from())) {
            multi.add(r.to());
        }
        listDirty = true;
    }

    private void refreshList() {
        if (Prefs.natives) {
            nativeView.refresh();
            return;
        }
        if (list == null) {
            return;
        }
        listDirty = false;
        List<EntrySummary> sorted = LibraryQuery.apply(st.summaries(), query, Prefs.filter, Prefs.sort, Prefs.asc,
                CategoryNames::text);
        List<String> ids = new ArrayList<>();
        if (LibraryQuery.grouped(Prefs.sort)) {
            List<SwList.Group<String>> groups = new ArrayList<>();
            for (LibraryQuery.Group g : LibraryQuery.group(sorted, st.categoryOrder())) {
                List<String> gi = new ArrayList<>();
                for (EntrySummary s : g.items()) {
                    gi.add(s.id());
                }
                ids.addAll(gi);
                groups.add(new SwList.Group<>(CategoryNames.display(g.category()), gi));
            }
            list.setGroups(groups);
        } else {
            for (EntrySummary s : sorted) {
                ids.add(s.id());
            }
            list.setItems(ids);
        }
        visibleIds = ids;
        multi.retainAll(st.summaries().stream().map(EntrySummary::id).toList());
        Set<String> sel = new LinkedHashSet<>(multi);
        if (selected != null && st.summary(selected) != null) {
            sel.add(selected);
        }
        list.setSelection(sel);
        if (selected != null && st.loaded() && st.summary(selected) == null) {
            // 这里可能在建界面途中，单栏详情页回列表留到 tick 里做
            selected = null;
            detail.show(null);
            backPending = xsDetail;
        }
        if (query.isEmpty() && Prefs.filter.activeCount() == 0) {
            list.emptyState(null);
        } else {
            list.emptyState(query.isEmpty() ? Names.t("library.no_match_filter") : Names.t("library.no_match", query));
        }
        filterBtn.label(filterLabel());
        filterMark();
        refreshCategories();
        refreshVisibility();
    }

    private void refreshCategories() {
        List<Category> cats = st.categories();
        if (catList != null) {
            catList.setCategories(cats);
            if (revealCategory != null && CategoryRows.indexOf(CategoryRows.layout(cats, true, false,
                    CategoryList.metrics()), revealCategory) >= 0) {
                catList.reveal(revealCategory);
                revealCategory = null;
            }
        }
        if (catDropdown != null) {
            catDropdown.label(categoryDropdownLabel(cats));
        }
    }

    private Component categoryDropdownLabel(List<Category> cats) {
        Set<String> sel = Prefs.filter.categories();
        String key = CategoryRows.dropdownKey(sel);
        if (key == null) {
            return Names.t("category.selected_many", sel.size());
        }
        if (book()) {
            return CategoryModel.ALL.equals(key) ? Names.t("category.all") : CategoryNames.display(key);
        }
        int n = 0;
        for (Category c : cats) {
            if (c.key().equals(key)) {
                n = c.count();
            }
        }
        Component name = CategoryModel.ALL.equals(key) ? Names.t("category.all") : CategoryNames.display(key);
        return Names.t("category.dropdown", name, n);
    }

    private void onRowClick(String id, int mods) {
        if ((mods & GLFW.GLFW_MOD_CONTROL) == 0 && (mods & GLFW.GLFW_MOD_SHIFT) == 0
                && rows.overToggle(id, mouseX(), mouseY())) {
            EntrySummary s = st.summary(id);
            if (s != null) {
                if (ClientSession.can(Perm.EDIT)) {
                    setEnabled(List.of(id), !s.enabled());
                } else {
                    toasts().show(ToastKind.WARN, Names.t("library.need_edit"));
                }
            }
            return;
        }
        if (rows.overRoot(id, mouseY())) {
            return;
        }
        if ((mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            if (multi.isEmpty() && selected != null) {
                multi.add(selected);
            }
            if (!multi.remove(id)) {
                multi.add(id);
            }
            anchor = id;
            listDirty = true;
            return;
        }
        if ((mods & GLFW.GLFW_MOD_SHIFT) != 0 && anchor != null) {
            int a = visibleIds.indexOf(anchor);
            int b = visibleIds.indexOf(id);
            if (a >= 0 && b >= 0) {
                multi.clear();
                for (int i = Math.min(a, b); i <= Math.max(a, b); i++) {
                    multi.add(visibleIds.get(i));
                }
                listDirty = true;
                return;
            }
        }
        multi.clear();
        anchor = id;
        if (layout.singleColumn()) {
            if (id.equals(selected)) {
                openXsDetail();
            } else {
                guardDirty(() -> {
                    doSelect(id);
                    openXsDetail();
                });
            }
            return;
        }
        select(id);
    }

    public void select(String id) {
        if (id.equals(selected)) {
            listDirty = true;
            return;
        }
        guardDirty(() -> doSelect(id));
    }

    private void doSelect(String id) {
        if (detail == null) {
            selected = id;
            Prefs.lastSelected = id;
            return;
        }
        selected = id;
        Prefs.lastSelected = id;
        detailAt = System.currentTimeMillis();
        detail.show(id);
        list.ensureVisible(id, true);
        listDirty = true;
    }

    private void moveSelection(int delta, boolean absolute) {
        if (visibleIds.isEmpty()) {
            return;
        }
        int cur = selected == null ? -1 : visibleIds.indexOf(selected);
        int next = absolute ? delta : cur < 0 ? 0 : cur + delta;
        next = Math.max(0, Math.min(visibleIds.size() - 1, next));
        multi.clear();
        select(visibleIds.get(next));
    }

    private void guardDirty(Runnable proceed) {
        if (Prefs.natives) {
            nativeView.guardDirty(proceed);
            return;
        }
        if (detail == null || !detail.dirty()) {
            proceed.run();
            return;
        }
        EntrySummary s = selected == null ? null : st.summary(selected);
        String name = s == null ? String.valueOf(selected) : s.name();
        ConfirmModal.openChoice(this, Names.t("confirm.discard_title", name), Names.t("confirm.discard_body"),
                List.of(Names.t("confirm.keep_editing"), Names.t("confirm.discard"), Names.t("confirm.apply_continue")),
                1, choice -> {
                    if (choice == 1) {
                        detail.discard();
                        proceed.run();
                    } else if (choice == 2) {
                        detail.apply(proceed, false);
                    }
                });
    }

    private void openXsDetail() {
        if (layout.singleColumn() && selected != null && !xsDetail) {
            xsDetail = true;
            rebuildWidgets();
        }
    }

    private void backToList() {
        if (xsDetail) {
            xsDetail = false;
            rebuildWidgets();
        }
    }

    void setEnabled(List<String> ids, boolean on) {
        // List.of(...) 这类不可变列表的 contains(null) 会直接抛空指针，所以逐个判
        if (ids.isEmpty() || ids.stream().anyMatch(i -> i == null || i.isEmpty())) {
            return;
        }
        entryAction(on ? EntryAction.ENABLE : EntryAction.DISABLE, ids, "", () -> toasts().show(ToastKind.OK,
                Names.t(on ? "toast.enabled" : "toast.disabled", ids.size()), Names.t("toast.undo"),
                () -> entryAction(on ? EntryAction.DISABLE : EntryAction.ENABLE, ids, "", null)));
    }

    void entryAction(EntryAction action, List<String> ids, String arg, @Nullable Runnable onOk) {
        entryAction(action, ids, arg, onOk, null);
    }

    void entryAction(EntryAction action, List<String> ids, String arg, @Nullable Runnable onOk,
                     @Nullable java.util.function.Consumer<S2CEditResult> onFail) {
        List<String> copy = List.copyOf(ids);
        ClientRequests.send(r -> new C2SEntryAction(r, action, copy, arg), reply -> {
            if (reply instanceof S2CEditResult res) {
                if (res.status() == EditStatus.OK || res.status() == EditStatus.MERGED) {
                    if (res.currentJson() != null && !res.id().isEmpty()) {
                        LibraryClientState.Detail d = st.acceptDetailJson(res.id(), res.newRevision(),
                                res.currentJson(), 0, res.errors());
                        Draft dr = st.draft(res.id());
                        if (dr != null && d != null && d.entry() != null) {
                            dr.rebaseLocal(d.entry());
                        }
                    }
                    if (onOk != null) {
                        onOk.run();
                    } else {
                        toasts().show(ToastKind.OK, Names.t("toast.action." + action.getSerializedName()));
                    }
                    if ((action == EntryAction.DUPLICATE || action == EntryAction.RENAME_ID) && !res.id().isEmpty()) {
                        doSelect(res.id());
                    }
                    if (action == EntryAction.DELETE) {
                        for (String id : copy) {
                            st.dropDraft(id);
                        }
                    }
                    detail.refresh();
                    listDirty = true;
                } else if (onFail != null) {
                    onFail.accept(res);
                } else {
                    toasts().show(ToastKind.ERROR, Names.t("toast.edit." + res.status().getSerializedName()));
                }
            } else if (reply instanceof S2CRequestFailed f) {
                toasts().show(ToastKind.ERROR, f.message());
            }
        });
    }

    void confirmDelete(List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        Component title;
        if (ids.size() == 1) {
            EntrySummary s = st.summary(ids.get(0));
            title = Names.t("confirm.delete_one", s == null ? ids.get(0) : s.name());
        } else {
            title = Names.t("confirm.delete_many", ids.size());
        }
        List<String> target = List.copyOf(ids);
        ConfirmModal.open(this, title, Names.t("confirm.delete_body"), Names.t("confirm.delete"), true, null,
                checked -> entryAction(EntryAction.DELETE, target, "", () -> {
                    toasts().show(ToastKind.OK, Names.t("toast.deleted", target.size()), Names.t("trash.title"),
                            () -> TrashModal.open(this));
                    multi.removeAll(target);
                    if (target.contains(selected)) {
                        selected = null;
                        detail.show(null);
                        backToList();
                    }
                }));
    }

    void promptChangeId(String id) {
        Set<String> taken = new HashSet<>();
        for (EntrySummary s : st.summaries()) {
            taken.add(s.id());
        }
        TextPromptModal.open(this, Names.t("detail.menu.change_id"), Names.t("detail.new_id"), id,
                Names.t("detail.change_id_note"), List.of(), v -> {
                    if (!SaveIds.validId(v)) {
                        return Component.translatable("structworkshop.valid.bad_id");
                    }
                    if (!v.equals(id) && taken.contains(v)) {
                        return Names.t("detail.id_taken");
                    }
                    return null;
                }, v -> {
                    if (!v.equals(id)) {
                        guardDirty(() -> entryAction(EntryAction.RENAME_ID, List.of(id), v, null));
                    }
                });
    }

    void promptCategory(List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        List<String> keys = new ArrayList<>();
        for (String id : ids) {
            EntrySummary s = st.summary(id);
            keys.add(s == null ? "" : CategoryKeys.shown(s.category()));
        }
        String common = CategoryRows.commonKey(keys);
        List<String> target = List.copyOf(ids);
        CategoryList.Host host = new CategoryList.Host() {
            @Override
            public boolean selected(String key) {
                return key.equals(common);
            }

            @Override
            public void pick(String key, boolean ctrl) {
                closePopover();
                if (!key.equals(common)) {
                    entryAction(EntryAction.SET_CATEGORY, target, key, null);
                }
            }

            @Override
            public void context(Category c, Rect row) {
            }

            @Override
            public void create() {
                closePopover();
                promptNewCategory(key -> entryAction(EntryAction.SET_CATEGORY, target, key, null));
            }
        };
        showPopover(new CategoryPopover(pointAnchor(mouseX(), mouseY()), CAT_POPOVER_W, host, false,
                st.categories(), common));
    }

    private CategoryList.Host barHost() {
        return new CategoryList.Host() {
            @Override
            public boolean selected(String key) {
                return CategoryModel.selected(Prefs.filter.categories(), key);
            }

            @Override
            public void pick(String key, boolean ctrl) {
                pickCategory(key, ctrl);
            }

            @Override
            public void context(Category c, Rect row) {
                openCategoryMenu(c, row);
            }

            @Override
            public void create() {
                promptNewCategory(null);
            }
        };
    }

    private void pickCategory(String key, boolean ctrl) {
        Set<String> cur = Prefs.filter.categories();
        Set<String> next = ctrl ? CategoryModel.toggle(cur, key) : CategoryModel.click(key);
        if (!next.equals(cur)) {
            Prefs.filter = Prefs.filter.withCategories(next);
            listDirty = true;
        }
    }

    private void openCategoryDropdown() {
        if (catDropdown == null) {
            return;
        }
        CategoryList.Host bar = barHost();
        CategoryList.Host host = new CategoryList.Host() {
            @Override
            public boolean selected(String key) {
                return bar.selected(key);
            }

            @Override
            public void pick(String key, boolean ctrl) {
                bar.pick(key, ctrl);
                if (!ctrl) {
                    closePopover();
                }
            }

            @Override
            public void context(Category c, Rect row) {
                bar.context(c, row);
            }

            @Override
            public void create() {
                closePopover();
                bar.create();
            }
        };
        Set<String> sel = Prefs.filter.categories();
        String reveal = sel.isEmpty() ? CategoryModel.ALL : sel.iterator().next();
        showPopover(new CategoryPopover(catDropdown, Math.max(CAT_POPOVER_W, catDropdown.fw()), host, true,
                st.categories(), reveal));
    }

    private void openCategoryMenu(Category c, Rect row) {
        Set<CategoryRows.Action> acts = CategoryRows.actions(c, st.categoryCustom());
        if (acts.isEmpty()) {
            return;
        }
        boolean edit = ClientSession.can(Perm.EDIT);
        Component need = Names.t("library.need_edit");
        String key = c.key();
        List<MenuPopover.Item> items = new ArrayList<>();
        items.add(MenuPopover.Item.of(Names.t("category.menu.rename"), UiIcon.EDIT, () -> promptRenameCategory(key))
                .disabled(!edit, need));
        if (c.inTable()) {
            items.add(MenuPopover.Item.of(Names.t("category.menu.up"), UiIcon.CHEVRON_UP,
                    () -> moveCategory(key, CategoryRows.moveUpTarget(st.categoryCustom(), key)))
                    .disabled(!edit || !acts.contains(CategoryRows.Action.MOVE_UP), edit ? null : need));
            items.add(MenuPopover.Item.of(Names.t("category.menu.down"), UiIcon.CHEVRON_DOWN,
                    () -> moveCategory(key, CategoryRows.moveDownTarget(st.categoryCustom(), key)))
                    .disabled(!edit || !acts.contains(CategoryRows.Action.MOVE_DOWN), edit ? null : need));
        }
        items.add(MenuPopover.Item.of(Names.t("category.menu.delete"), UiIcon.TRASH, () -> confirmDeleteCategory(c))
                .disabled(!edit, need).asDanger());
        showPopover(new MenuPopover(pointAnchor(row.x(), row.y(), row.w(), row.h()), CAT_MENU_W, items));
    }

    private void moveCategory(String key, @Nullable String before) {
        if (before != null) {
            st.categoryOp(CategoryOp.MOVE, key, before, this::categoryResult);
        }
    }

    private void promptRenameCategory(String key) {
        TextPromptModal.open(this, Names.t("category.rename_title"), Names.t("category.name"), key,
                Names.t("category.rename_note"), List.of(), v -> {
                    NameCheck c = checkCategoryName(v, key);
                    return mergeable(c) ? null : CategoryNames.problem(c);
                }, v -> {
                    NameCheck c = checkCategoryName(v, key);
                    if (c.name().equals(key)) {
                        return;
                    }
                    if (mergeable(c)) {
                        confirmMergeCategory(key, c.key());
                        return;
                    }
                    st.categoryOp(CategoryOp.RENAME, key, c.name(), r -> {
                        if (r.status() == CategoryStatus.EXISTS) {
                            confirmMergeCategory(key, r.key());
                        } else {
                            categoryResult(r);
                        }
                    });
                });
    }

    private NameCheck checkCategoryName(String v, @Nullable String except) {
        return CategoryModel.checkName(v, st.categoryCustom(), st.summaries(), CategoryNames::text, except);
    }

    private static boolean mergeable(NameCheck c) {
        return c.problem() == NameProblem.EXISTS_CUSTOM || c.problem() == NameProblem.EXISTS_PRESET;
    }

    private void confirmMergeCategory(String from, String into) {
        int n = CategoryModel.counts(st.summaries()).getOrDefault(from, 0);
        ConfirmModal.open(this, Names.t("category.merge_title"), Names.t("category.confirm_merge",
                        CategoryNames.display(into), CategoryNames.display(from), n), Names.t("category.merge"), false,
                null, checked -> st.categoryOp(CategoryOp.MERGE, from, into, this::categoryResult));
    }

    private void confirmDeleteCategory(Category c) {
        String key = c.key();
        if (c.count() == 0) {
            st.categoryOp(CategoryOp.DELETE, key, "", this::categoryResult);
            return;
        }
        ConfirmModal.open(this, Names.t("category.delete_title"), Names.t("category.confirm_delete",
                        CategoryNames.display(key), c.count()), Names.t("confirm.delete"), true, null,
                checked -> st.categoryOp(CategoryOp.DELETE, key, "", this::categoryResult));
    }

    private void categoryResult(S2CCategoryResult r) {
        Component msg = CategoryNames.result(r);
        if (msg != null) {
            toasts().show(ToastKind.WARN, msg);
        }
    }

    private void promptNewCategory(@Nullable Consumer<String> then) {
        if (!ClientSession.can(Perm.EDIT)) {
            toasts().show(ToastKind.WARN, Names.t("library.need_edit"));
            return;
        }
        boolean full = st.categoryCustom().size() >= CategoryKeys.MAX_CUSTOM;
        TextPromptModal.open(this, Names.t("category.new"), Names.t("category.name"), "",
                Names.t("category.name_note"), List.of(),
                v -> full ? Names.t("category.full", CategoryKeys.MAX_CUSTOM) : CategoryNames.check(v, null),
                v -> CategoryNames.create(v, key -> {
                    if (then != null) {
                        then.accept(key);
                    } else {
                        revealCategory = key;
                        listDirty = true;
                    }
                }), full);
    }

    private static SwWidget pointAnchor(float x, float y) {
        return pointAnchor(x, y, 0f, 0f);
    }

    private static SwWidget pointAnchor(float x, float y, float w, float h) {
        return Paint.fixed(h, (g, px, py, pw, ph, mx, my, hov) -> {
        }).bounds(x, y, w, h);
    }

    void openUpdateTemplate(String id) {
        SelectionBox box = SwClientServices.selection().current();
        if (box == null || !box.complete()) {
            toasts().show(ToastKind.WARN, Names.t("library.need_selection"));
            return;
        }
        EntrySummary s = st.summary(id);
        guardDirty(() -> minecraft.setScreen(SaveStructureScreen.forUpdate(this, id, s == null ? id : s.name())));
    }

    // 内置服和本机共用一个 config 目录
    void openConfigFolder(String sub) {
        if (!Minecraft.getInstance().hasSingleplayerServer()) {
            toasts().show(ToastKind.INFO, Names.t("detail.dedicated_files"));
            return;
        }
        Path dir = Platform.get().configDir().resolve("structworkshop").resolve(sub);
        try {
            Files.createDirectories(dir);
        } catch (IOException ignored) {
            // 建不出来就让系统自己报
        }
        Util.getPlatform().openFile(dir.toFile());
    }

    private void giveWand() {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.connection.sendCommand("sw wand");
        }
    }

    private void onNew() {
        if (!ClientSession.can(Perm.EDIT)) {
            toasts().show(ToastKind.WARN, Names.t("library.need_edit"));
            return;
        }
        SelectionBox box = SwClientServices.selection().current();
        if (box == null || !box.complete()) {
            toasts().show(ToastKind.INFO, Names.t("library.need_selection"), Names.t("library.empty.give"),
                    this::giveWand);
            return;
        }
        guardDirty(() -> minecraft.setScreen(SaveStructureScreen.forNew(this)));
    }

    private void openFilter() {
        if (Prefs.natives) {
            nativeView.openFilter(filterBtn.visible ? filterBtn : moreBtn);
            return;
        }
        showPopover(new FilterPopover(filterBtn.visible ? filterBtn : moreBtn, Prefs.filter, new ArrayList<>(st.summaries()), f -> {
            Prefs.filter = f;
            listDirty = true;
        }));
    }

    private void openMoreMenu() {
        boolean edit = ClientSession.can(Perm.EDIT);
        boolean admin = ClientSession.can(Perm.ADMIN);
        List<MenuPopover.Item> items = new ArrayList<>();
        if (!layout.has(Slot.SOURCE)) {
            items.add(MenuPopover.Item.of(Names.t(Prefs.natives ? "native.source.mine" : "native.source.natives"),
                    UiIcon.GRID, () -> switchSource(!Prefs.natives)));
        }
        if (Prefs.natives) {
            if (!filterBtn.visible) {
                items.add(MenuPopover.Item.of(filterLabel(), UiIcon.FILTER, this::openFilter));
            }
            if (sortInMenu) {
                items.add(MenuPopover.Item.of(Names.t("library.sort_by", NativeSourceView.sortName(nativeView.sort())),
                        UiIcon.SORT, () -> nativeView.openSortMenu(moreBtn, false, this::syncNativeSort)));
            }
            MenuPopover.Item reload = MenuPopover.Item.of(Names.t("library.reload"), UiIcon.REFRESH, () -> {
                if (minecraft != null && minecraft.player != null) {
                    minecraft.player.connection.sendCommand("sw reload");
                }
            }).disabled(!admin, Names.t("library.need_admin"));
            items.add(items.isEmpty() ? reload : reload.separated());
            items.add(MenuPopover.Item.of(Names.t("library.theme"), UiIcon.SPARKLE, () -> ThemePickerModal.open(this))
                    .separated());
            showPopover(new MenuPopover(moreBtn, 200f, items));
            return;
        }
        if (!layout.has(Slot.NEW)) {
            items.add(MenuPopover.Item.of(Names.t("library.new"), UiIcon.PLUS, this::onNew).disabled(!edit,
                    Names.t("library.need_edit")));
        }
        if (!layout.has(Slot.MODE)) {
            items.add(MenuPopover.Item.of(pro() ? Names.t("library.mode.to_simple") : Names.t("library.mode.to_pro"),
                    UiIcon.SLIDERS, () -> setPro(!pro(), -1)));
        }
        if (!filterBtn.visible) {
            items.add(MenuPopover.Item.of(filterLabel(), UiIcon.FILTER, this::openFilter));
        }
        if (sortInMenu) {
            // 六种排序全列出来在矮窗口下会超出屏高，所以收成一项开二级菜单
            items.add(MenuPopover.Item.of(Names.t("library.sort_by", sortName(Prefs.sort)), UiIcon.SORT,
                    () -> openSortMenu(moreBtn)));
        }
        boolean importInBar = importBtn != null && importBtn.visible;
        items.add(MenuPopover.Item.of(Names.t("trash.title"), UiIcon.TRASH, () -> TrashModal.open(this))
                .disabled(!edit, Names.t("library.need_edit")).separated());
        if (!importInBar) {
            items.add(MenuPopover.Item.of(Names.t("import.title"), UiIcon.IMPORT, this::openImport)
                    .disabled(!edit, Names.t("library.need_edit")));
        }
        items.add(MenuPopover.Item.of(Names.t("library.reload"), UiIcon.REFRESH, () -> {
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.connection.sendCommand("sw reload");
            }
        }).disabled(!admin, Names.t("library.need_admin")));
        items.add(MenuPopover.Item.of(Names.t("library.theme"), UiIcon.SPARKLE, () -> ThemePickerModal.open(this))
                .separated());
        showPopover(new MenuPopover(moreBtn, 200f, items));
    }

    @Override
    @Nullable
    protected Rect backdropPanel() {
        return book() && layout != null ? layout.win() : null;
    }

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    private static Component sortName(Sort s) {
        return Names.t("library.sort." + s.name().toLowerCase(Locale.ROOT));
    }

    private void openSortMenu(SwWidget anchor) {
        List<MenuPopover.Item> items = new ArrayList<>();
        for (Sort s : Sort.values()) {
            items.add(MenuPopover.Item.of(sortName(s), s == Prefs.sort ? UiIcon.CHECK : null, () -> {
                Prefs.sort = s;
                sortDd.setValue(s, false);
                listDirty = true;
            }));
        }
        items.add(MenuPopover.Item.of(Names.t("library.sort_asc"), Prefs.asc ? UiIcon.CHECK : null, () -> setAsc(true))
                .separated());
        items.add(MenuPopover.Item.of(Names.t("library.sort_desc"), Prefs.asc ? null : UiIcon.CHECK,
                () -> setAsc(false)));
        MenuPopover m = new MenuPopover(anchor, 200f, items);
        showPopover(anchor == moreBtn ? m : m.ticks());
    }

    private void setAsc(boolean asc) {
        Prefs.asc = asc;
        if (orderBtn != null) {
            orderBtn.toggled(asc);
        }
        listDirty = true;
    }

    private void openRowMenu(String id) {
        boolean edit = ClientSession.can(Perm.EDIT);
        Component need = Names.t("library.need_edit");
        List<String> ids = multi.size() > 1 && multi.contains(id) ? List.copyOf(multi) : List.of(id);
        EntrySummary s = st.summary(id);
        List<MenuPopover.Item> items = new ArrayList<>();
        if (ids.size() == 1 && s != null) {
            items.add(MenuPopover.Item.of(Names.t(s.enabled() ? "library.disable" : "library.enable"),
                    s.enabled() ? UiIcon.EYE_OFF : UiIcon.EYE, () -> setEnabled(ids, !s.enabled())).disabled(!edit, need));
            items.add(MenuPopover.Item.of(Names.t("detail.menu.duplicate"), UiIcon.COPY,
                    () -> entryAction(EntryAction.DUPLICATE, ids, "", null)).disabled(!edit, need));
        } else {
            items.add(MenuPopover.Item.of(Names.t("library.enable"), UiIcon.EYE, () -> setEnabled(ids, true))
                    .disabled(!edit, need));
            items.add(MenuPopover.Item.of(Names.t("library.disable"), UiIcon.EYE_OFF, () -> setEnabled(ids, false))
                    .disabled(!edit, need));
        }
        items.add(MenuPopover.Item.of(Names.t("detail.menu.move"), UiIcon.FOLDER, () -> promptCategory(ids))
                .disabled(!edit, need));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.delete"), UiIcon.TRASH, () -> confirmDelete(ids))
                .disabled(!edit, need).asDanger());
        showPopover(new MenuPopover(list, 180f, items));
    }

    void batchRarity(List<String> ids, Rarity r) {
        JsonObject o = new JsonObject();
        o.addProperty("placement.mode", "grid");
        o.addProperty("placement.spacing", r.spacing());
        o.addProperty("placement.separation", r.separation());
        String json = o.toString();
        List<String> copy = List.copyOf(ids);
        ClientRequests.send(req -> new C2SBatchEdit(req, copy, json), reply -> {
            if (reply instanceof S2CEditResult res) {
                if (res.status() == EditStatus.OK || res.status() == EditStatus.MERGED) {
                    toasts().show(ToastKind.OK, Names.t("toast.batch_rarity", copy.size(),
                            Component.translatable(r.langKey())));
                } else {
                    toasts().show(ToastKind.ERROR, Names.t("toast.edit." + res.status().getSerializedName()));
                }
                for (String id : copy) {
                    st.requestDetail(id);
                }
            } else if (reply instanceof S2CRequestFailed f) {
                toasts().show(ToastKind.ERROR, f.message());
            }
        });
    }

    List<String> multiSelection() {
        return List.copyOf(multi);
    }

    void clearMulti() {
        multi.clear();
        listDirty = true;
    }

    public void onSessionChanged() {
        if (!ClientSession.can(Perm.VIEW) && ClientSession.connected()) {
            onCloseNow();
            return;
        }
        refreshVisibility();
        if (Prefs.natives) {
            nativeView.onSessionChanged();
            return;
        }
        if (detail != null) {
            detail.rebuildTab();
        }
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (!Minecraft.getInstance().hasSingleplayerServer()) {
            toasts().show(ToastKind.INFO, Names.t("import.dedicated_hint"));
            return;
        }
        if (!ClientSession.can(Perm.EDIT)) {
            toasts().show(ToastKind.WARN, Names.t("library.need_edit"));
            return;
        }
        Path dir = Platform.get().configDir().resolve("structworkshop").resolve("import");
        String last = null;
        int copied = 0;
        for (Path p : paths) {
            String name = p.getFileName().toString();
            String lower = name.toLowerCase(Locale.ROOT);
            if (!lower.endsWith(".nbt") && !lower.endsWith(".schem")) {
                continue;
            }
            try {
                Files.createDirectories(dir);
                Files.copy(p, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                last = name;
                copied++;
            } catch (IOException e) {
                toasts().show(ToastKind.ERROR, Names.t("import.copy_failed", name));
            }
        }
        if (copied == 0) {
            toasts().show(ToastKind.WARN, Names.t("import.drop_types"));
            return;
        }
        ImportModal.open(this, last);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && topModal() == null && currentPopover() == null && xsDetail
                && layout().singleColumn() && !anyTextFocused()) {
            backToList();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private boolean anyTextFocused() {
        SwWidget f = focusedWidget();
        return f instanceof SwTextField || f instanceof pers.roinflam.structworkshop.client.ui.kit.SwTextArea
                || f instanceof pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
    }

    @Override
    protected boolean onShortcut(int key, int scan, int mods) {
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0;
        if (Prefs.natives) {
            if (ctrl && key == GLFW.GLFW_KEY_F) {
                if (!search.visible) {
                    return false;
                }
                search.focus();
                return true;
            }
            return nativeView.onShortcut(key, mods, anyTextFocused());
        }
        if (ctrl) {
            switch (key) {
                case GLFW.GLFW_KEY_F -> {
                    if (!search.visible) {
                        return false;
                    }
                    search.focus();
                    return true;
                }
                case GLFW.GLFW_KEY_S -> {
                    detail.apply(null, false);
                    return true;
                }
                case GLFW.GLFW_KEY_D -> {
                    if (selected != null && ClientSession.can(Perm.EDIT)) {
                        entryAction(EntryAction.DUPLICATE, List.of(selected), "", null);
                    }
                    return true;
                }
                case GLFW.GLFW_KEY_R -> {
                    detail.beginRename();
                    return true;
                }
                default -> {
                    return false;
                }
            }
        }
        if (anyTextFocused()) {
            return false;
        }
        // 单栏详情页上列表藏着：换选中的导航键不管，免得看不见的情况下换掉正在看的结构
        if (xsDetail && layout.singleColumn() && switch (key) {
            case GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN,
                    GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_END -> true;
            default -> false;
        }) {
            return false;
        }
        int page = Math.max(1, (int) (layout.list().h() / (layout.compact() ? 23f : 33f)) - 1);
        switch (key) {
            case GLFW.GLFW_KEY_UP -> moveSelection(-1, false);
            case GLFW.GLFW_KEY_DOWN -> moveSelection(1, false);
            case GLFW.GLFW_KEY_PAGE_UP -> moveSelection(-page, false);
            case GLFW.GLFW_KEY_PAGE_DOWN -> moveSelection(page, false);
            case GLFW.GLFW_KEY_HOME -> moveSelection(0, true);
            case GLFW.GLFW_KEY_END -> moveSelection(visibleIds.size() - 1, true);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> openXsDetail();
            case GLFW.GLFW_KEY_SPACE -> {
                EntrySummary s = selected == null ? null : st.summary(selected);
                if (s != null && ClientSession.can(Perm.EDIT)) {
                    setEnabled(List.of(s.id()), !s.enabled());
                }
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (multi.size() > 1) {
                    confirmDelete(List.copyOf(multi));
                } else if (selected != null && ClientSession.can(Perm.EDIT)) {
                    confirmDelete(List.of(selected));
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    protected boolean beforeClose(Runnable doClose) {
        if (Prefs.natives) {
            if (!nativeView.dirty()) {
                return false;
            }
            nativeView.guardDirty(doClose);
            return true;
        }
        if (detail == null || !detail.dirty()) {
            return false;
        }
        guardDirty(doClose);
        return true;
    }

    private void onCloseNow() {
        Minecraft.getInstance().setScreen(null);
    }

    // 每次成为当前界面都要登记：全屏预览这类子界面经 setScreen 回到同一个实例，
    // 只在构造时登记的话回来就收不到状态通知，服务端也不再推送
    @Override
    public void added() {
        super.added();
        st.addListener(stateListener);
        st.addRenameListener(renameListener);
        st.openPanel();
        NativeClientState.get().addListener(nativeListener);
        if (Prefs.natives) {
            NativeClientState.get().ensureList();
        }
    }

    @Override
    public void removed() {
        st.removeListener(stateListener);
        st.removeRenameListener(renameListener);
        st.closePanel();
        NativeClientState.get().removeListener(nativeListener);
        if (detail != null) {
            detail.close();
        }
        nativeView.close();
        super.removed();
    }

    @Override
    public void tick() {
        super.tick();
        long now = System.currentTimeMillis();
        if (Prefs.natives) {
            nativeView.tick();
        } else {
            if (!pendingQuery.equals(query) && now - queryAt >= SEARCH_DEBOUNCE_MS) {
                query = pendingQuery;
                listDirty = true;
            }
            if (listDirty) {
                refreshList();
            }
            if (backPending) {
                backPending = false;
                backToList();
            }
        }
        if ((filterIconOnly || !layout.has(Slot.FILTER)) && currentPopover() == null && topModal() == null
                && Math.abs(filterIconWidth() - filterIconW) > 0.01f) {
            rebuildWidgets();
        }
        if ((book() || Ui.skin().sectionBars()) && currentPopover() == null && topModal() == null && laidLinks != null
                && !laidLinks.equals(laidLinksKey())) {
            rebuildWidgets();
        }
        if (Prefs.natives) {
            return;
        }
        // 选中停稳 150 ms 才取详情：按住方向键扫过列表只请求最后停下的那个
        if (selected != null && detailAt > 0 && now - detailAt >= DETAIL_DEBOUNCE_MS) {
            detailAt = 0;
            if (st.detail(selected) == null || st.detailStale(selected)) {
                st.requestDetail(selected);
            }
        }
        if (selected != null && detailAt == 0 && st.detailStale(selected) && !st.detailLoading(selected)) {
            st.requestDetail(selected);
        }
        if (detail != null) {
            detail.tick();
        }
        if (batch != null) {
            batch.visible = multi.size() > 1 && layout.listVisible();
        }
    }

    @Override
    protected void drawContent(GuiGraphics g, float mx, float my, float pt) {
        LibraryLayout l = layout();
        Rect win = l.win();
        float barH = l.compact() ? 22f : 28f;
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.skin().libraryBackdrop(b, uiW(), uiH(), l, Prefs.natives);
            Ui.paint(b, Part.WINDOW, PartState.NORMAL, win.x(), win.y(), win.w(), win.h());
            if (Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin) {
                if (Prefs.natives) {
                    pers.roinflam.structworkshop.client.ui.theme.BookChrome.library(b, nativeView.layoutInUse(l),
                            nativeView.detailShown());
                } else {
                    pers.roinflam.structworkshop.client.ui.theme.BookChrome.library(b,
                            detail != null ? detail.layoutInUse() : l, detail != null && detail.visible && detail.id() != null);
                }
            }
        }
        UiDecor.woodGrain(g, win.x(), win.y(), win.w(), barH + 6f, UiTheme.R_XL, 0f);
        try (UiBatch b = UiBatch.begin(g)) {
            if (Ui.skin().decor() == pers.roinflam.structworkshop.client.ui.theme.Decor.FULL) {
                b.quad(win.x(), win.y() + barH + 6f, win.right(), win.y() + barH + 6f + b.px(), Ui.palette().divider());
            }
            if (Ui.skin().centeredTitle()) {
                String sn = l.singleColumn() && xsDetail && (Prefs.natives || selected != null) ? selectedName() : null;
                Component t = sn == null || sn.isEmpty() ? Names.t("library.title") : Component.literal(sn);
                float tw = UiText.width(t, TextRole.TITLE);
                b.text(t, (float) Math.floor((uiW() - tw) / 2f), pers.roinflam.structworkshop.client.ui.theme.ClassicLayout.TITLE_Y,
                        TextRole.TITLE,
                        Ui.style(Tone.TITLE, pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME));
                Rect cr = l.categories();
                if (!cr.isEmpty() && l.flatPanels()) {
                    Component ch = Names.t("library.filter.category");
                    float chw = UiText.width(ch, TextRole.BODY);
                    float rowY = cr.y() - 24f;
                    b.text(ch, (float) Math.floor(cr.x() + (cr.w() - chw) / 2f), UiText.centerY(rowY, 20f, TextRole.BODY),
                            TextRole.BODY, Ui.text(Tone.PRIMARY));
                }
            }
            Rect tr = l.slot(Slot.TITLE);
            float x = tr.x();
            float cy = tr.y() + tr.h() / 2f;
            boolean book = Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
            boolean plainTitle = book || Ui.skin().sectionBars();
            if (l.has(Slot.TITLE) && !plainTitle) {
                b.icon(UiIcon.LOGO, x, cy - 8f, 16f, 0xFFFFFFFF);
            }
            if (l.has(Slot.TITLE) && (l.bp() != Breakpoint.XS || Ui.skin().sectionBars())) {
                Component t = Names.t("library.title");
                float tx = plainTitle ? x : x + 20f;
                float ty = cy - UiText.glyphHeight(TextRole.TITLE) / 2f;
                NativeClientState nst = NativeClientState.get();
                int shown = Prefs.natives ? nst.structures().size() : st.summaries().size();
                boolean known = Prefs.natives ? nst.loaded() : st.loaded();
                Component count = known && !plainTitle ? Component.literal("· " + shown) : null;
                float tw = UiText.width(t, TextRole.TITLE);
                float room = tr.right() - tx;
                // 月夜像素的标题压在窗景上、字大，数量和标题多隔一点
                float countGap = MoonlitKit.on() ? 8f : 4f;
                if (tw + (count == null ? 0f : countGap + UiText.width(count, TextRole.CAPTION)) <= room) {
                    b.text(t, tx, ty, TextRole.TITLE, Ui.text(Tone.TITLE, Surface.CHROME));
                    if (count != null && MoonlitKit.on()) {
                        float countY = (float) Math.floor(ty + UiText.glyphHeight(TextRole.TITLE)
                                - UiText.glyphHeight(TextRole.CAPTION));
                        b.text(count, tx + tw + countGap, countY, TextRole.CAPTION,
                                pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(Ui.text(Tone.HINT)));
                    } else if (count != null) {
                        b.text(count, tx + tw + 4f, cy - UiText.glyphHeight(TextRole.CAPTION) / 2f + 1f,
                                TextRole.CAPTION, Ui.text(Tone.HINT));
                    }
                } else if (room > 0f) {
                    b.textEllipsized(t, tx, ty, room, TextRole.TITLE, Ui.text(Tone.TITLE, Surface.CHROME));
                }
            }
            boolean sheets = MoonlitKit.on();
            if (sheets) {
                moonlitSheets(b, l);
            }
            Rect cr = l.categories();
            if (!cr.isEmpty() && !book && !sheets) {
                Ui.paint(b, Part.PANEL, PartState.NORMAL, cr.x(), cr.y(), cr.w(), cr.h());
                if (!l.flatPanels()) {
                    float ly = cr.bottom() - CAT_FOOTER_H;
                    b.quad(cr.x() + 6f, ly, cr.right() - 6f, ly + b.px(), Ui.palette().divider());
                }
            }
            if (l.listVisible() && !sheets) {
                Rect lr = l.list();
                Ui.paint(b, Part.PANEL, PartState.NORMAL, lr.x(), lr.y(), lr.w(), lr.h());
            }
            Rect nativePreview = Prefs.natives ? nativeView.previewArea() : null;
            if (nativePreview != null || detail != null && detail.visible && detail.id() != null
                    && !l.previewCollapsed() && detail.previewOnPage()) {
                Rect p = nativePreview != null ? nativePreview : l.preview();
                if (Ui.skin().decor() == pers.roinflam.structworkshop.client.ui.theme.Decor.NONE) {
                    Ui.paint(b, Part.PREVIEW_FRAME, PartState.NORMAL, p.x(), p.y(), p.w(), p.h());
                }
                if (!book && !Ui.skin().plainControls()) {
                    UiDecor.blueprint(b, p.x(), p.y(), p.w(), p.h(), UiTheme.R_LG);
                    UiDecor.cornerBrackets(b, p.x(), p.y(), p.w(), p.h(), 4f, 10f, 2f, UiTheme.accent());
                    if (Ui.skin().decor() == pers.roinflam.structworkshop.client.ui.theme.Decor.PIXEL) {
                        pers.roinflam.structworkshop.client.ui.theme.MoonlitSkin.compass(b, p);
                    }
                }
            }
        }
        drawEmptyStates(g, l);
    }

    private static void moonlitSheets(UiBatch b, LibraryLayout l) {
        float head = MoonlitKit.SHEET_HEAD;
        Rect cr = l.categories();
        if (!cr.isEmpty()) {
            MoonlitKit.sheet(b, cr.x(), cr.y() - head, cr.w(), cr.h() + head, 1,
                    Names.t(Prefs.natives ? "library.sheet.sources" : "library.sheet.categories"));
        }
        Rect lr = l.list();
        if (l.listVisible() && !lr.isEmpty()) {
            MoonlitKit.sheet(b, lr.x(), lr.y() - head, lr.w(), lr.h() + head, 2, Names.t("library.sheet.structures"));
        }
        Rect d = l.detail();
        if (l.detailVisible() && !d.isEmpty()) {
            MoonlitKit.sheet(b, d.x(), d.y(), d.w(), d.h(), 3, null);
        }
    }

    private void drawEmptyStates(GuiGraphics g, LibraryLayout l) {
        if (Prefs.natives) {
            drawNativeEmpty(g, l);
            return;
        }
        Rect lr = l.list();
        // 新列表还在路上时手里可能只有一份空的旧列表，也画骨架，别先闪一下「还没有结构」
        if (st.listPending()) {
            if (st.listError() != null) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Component t = Names.t("library.load_failed", st.listError());
                    b.lines(UiText.wrap(t, lr.w() - 16f, TextRole.BODY), lr.x() + 8f, lr.y() + 30f, TextRole.BODY,
                            UiTheme.DANGER_TEXT);
                }
                return;
            }
            drawSkeleton(g, l);
            return;
        }
        drawLibraryEmpty(g, l);
    }

    private void drawNativeEmpty(GuiGraphics g, LibraryLayout l) {
        NativeClientState nst = NativeClientState.get();
        Rect lr = l.list();
        if (!nst.loaded()) {
            if (nst.listError() != null) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Component t = Names.t("native.load_failed", nst.listError());
                    b.lines(UiText.wrap(t, lr.w() - 16f, TextRole.BODY), lr.x() + 8f, lr.y() + 30f, TextRole.BODY,
                            UiTheme.DANGER_TEXT);
                }
                return;
            }
            drawSkeleton(g, l);
            return;
        }
        if (!nst.available()) {
            int code = nst.reasonCode();
            Component reason = Names.t("native.unavailable." + (code >= 1 && code <= 4 ? code : 0));
            Rect body = emptyArea(l);
            float cx = body.x() + body.w() / 2f;
            try (UiBatch b = UiBatch.begin(g)) {
                List<net.minecraft.util.FormattedCharSequence> lines = UiText.wrap(
                        Names.t("native.unavailable", reason), Math.min(360f, body.w() - 32f), TextRole.BODY);
                float y = (float) Math.floor(body.y() + (body.h() - lines.size() * UiText.lineHeight(TextRole.BODY)) / 2f);
                for (var line : lines) {
                    b.text(line, (float) Math.floor(cx - UiText.width(line, TextRole.BODY) / 2f), y, TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                    y += UiText.lineHeight(TextRole.BODY);
                }
            }
        }
    }

    private void drawSkeleton(GuiGraphics g, LibraryLayout l) {
        Rect lr = l.list();
        {
            float phase = LayoutMath.reduceMotion() ? 0.8f
                    : 0.775f + 0.225f * (float) Math.sin(System.currentTimeMillis() / 1200.0 * Math.PI * 2);
            try (UiBatch b = UiBatch.begin(g)) {
                float rh = l.compact() ? 22f : 32f;
                for (int i = 0; i < 6; i++) {
                    float y = lr.y() + 8f + i * (rh + 2f);
                    int c = UiTheme.withAlpha(UiTheme.surface2(), phase);
                    UiDraw.roundRect(b, lr.x() + 6f, y, lr.w() - 12f, rh, UiTheme.R_MD, c);
                    UiDraw.roundRect(b, lr.x() + 10f, y + (rh - 16f) / 2f, 16f, 16f, UiTheme.R_SM,
                            UiTheme.withAlpha(UiTheme.surface3(), phase));
                    b.quad(lr.x() + 32f, y + 6f, lr.x() + 32f + (lr.w() - 60f) * (0.5f + 0.08f * i), y + 10f,
                            UiTheme.withAlpha(UiTheme.surface3(), phase));
                }
            }
        }
    }

    private void drawLibraryEmpty(GuiGraphics g, LibraryLayout l) {
        if (st.summaries().isEmpty()) {
            Rect body = emptyArea(l);
            float cx = body.x() + body.w() / 2f;
            float cy = body.y() + body.h() / 2f;
            UiDraw.icon(g, UiIcon.WAND, cx - 32f, cy - 100f, 64f, UiTheme.accent());
            try (UiBatch b = UiBatch.begin(g)) {
                Component t = Names.t("library.empty.title");
                b.text(t, cx - UiText.width(t, TextRole.DISPLAY) / 2f, cy - 26f, TextRole.DISPLAY,
                        UiTheme.TEXT_PRIMARY);
                List<net.minecraft.util.FormattedCharSequence> lines = UiText.wrap(Names.t("library.empty.body"),
                        Math.min(360f, body.w() - 32f), TextRole.BODY);
                float y = cy + 4f;
                for (var line : lines) {
                    b.text(line, cx - UiText.width(line, TextRole.BODY) / 2f, y, TextRole.BODY,
                            UiTheme.TEXT_SECONDARY);
                    y += UiText.lineHeight(TextRole.BODY);
                }
            }
        }
    }

    private static Rect emptyArea(LibraryLayout l) {
        Rect b = l.body();
        Rect c = l.categories();
        if (c.isEmpty() || l.list().isEmpty()) {
            return b;
        }
        return new Rect(l.list().x(), b.y(), b.right() - l.list().x(), b.h());
    }

    private void paintFooter(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        if (Prefs.natives) {
            paintNativeFooter(g, x, y, w, h);
            return;
        }
        int total = st.summaries().size();
        int enabled = SummaryText.enabledCount(st.summaries());
        try (UiBatch b = UiBatch.begin(g)) {
            int rule = Ui.skin().footerRule();
            if (rule != 0) {
                b.quad(x + 6f, y, x + w - 6f, y + b.px(), rule);
            }
            Component t = Names.t("library.footer", total, enabled);
            EntrySummary cur = selected == null ? null : st.summary(selected);
            boolean detailRow = Ui.skin().sectionBars() && layout != null && !layout.listVisible();
            if (detailRow) {
                if (cur == null) {
                    return;
                }
                b.textEllipsized(Component.literal(cur.name() + " · " + cur.id()), x + 8f,
                        UiText.centerY(y, h, TextRole.CAPTION), w - 24f, TextRole.CAPTION, Ui.skin().footerText());
                return;
            }
            if (Ui.skin().sectionBars()) {
                Set<String> sel = Prefs.filter.categories();
                String key = CategoryRows.dropdownKey(sel);
                Component cat = key == null ? Names.t("category.selected_many", sel.size())
                        : CategoryModel.ALL.equals(key) ? Names.t("category.all") : CategoryNames.display(key);
                t = Component.empty().append(cat).append(" · ").append(t);
            }
            float tw = UiText.width(t, TextRole.CAPTION);
            float tx = Ui.skin().centeredTitle() ? (float) Math.floor(x + Math.max(0f, (w - tw) / 2f)) : x + 8f;
            b.textEllipsized(t, tx, UiText.centerY(y, h, TextRole.CAPTION), w - 24f, TextRole.CAPTION,
                    Ui.skin().footerText());
            if (enabled > SummaryText.CROWDED) {
                float dx = tx + Math.min(tw, w - 24f) + 6f;
                UiDecor.dot(b, dx, y + h / 2f, 2.5f, UiTheme.AMBER);
                if (hov && mx >= dx - 4f && mx < dx + 4f) {
                    offerTooltip("crowded", SwTooltip.of(Names.t("simple.crowded")));
                }
            }
        }
    }

    private void paintNativeFooter(GuiGraphics g, float x, float y, float w, float h) {
        NativeClientState nst = NativeClientState.get();
        NativeQuery.Totals t = NativeQuery.totals(nst.structures(), nst.sets());
        try (UiBatch b = UiBatch.begin(g)) {
            int rule = Ui.skin().footerRule();
            if (rule != 0) {
                b.quad(x + 6f, y, x + w - 6f, y + b.px(), rule);
            }
            boolean detailRow = Ui.skin().sectionBars() && layout != null && !layout.listVisible();
            if (detailRow) {
                String name = nativeView.selectedName();
                if (name == null) {
                    return;
                }
                String id = nativeView.selectedFullId();
                b.textEllipsized(Component.literal(id == null ? name : name + " · " + id), x + 8f,
                        UiText.centerY(y, h, TextRole.CAPTION), w - 24f, TextRole.CAPTION, Ui.skin().footerText());
                return;
            }
            Component text = Names.t("native.footer", t.structures(), t.disabled(), t.modifiedStructures());
            if (Ui.skin().sectionBars()) {
                text = Component.empty().append(nativeView.scopeName(nativeView.scope())).append(" · ").append(text);
            }
            float tw = UiText.width(text, TextRole.CAPTION);
            float tx = Ui.skin().centeredTitle() ? (float) Math.floor(x + Math.max(0f, (w - tw) / 2f)) : x + 8f;
            b.textEllipsized(text, tx, UiText.centerY(y, h, TextRole.CAPTION), w - 24f, TextRole.CAPTION,
                    Ui.skin().footerText());
        }
    }

    @Nullable
    static StructureLibraryScreen current() {
        Screen s = Minecraft.getInstance().screen;
        return s instanceof StructureLibraryScreen l ? l : null;
    }

    Collection<EntrySummary> summaries() {
        return st.summaries();
    }
}
