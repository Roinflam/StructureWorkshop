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

/**
 * 结构库（设计 10.2）：顶栏、左边的结构列表、右边的详情。断点、密度按 {@link LibraryLayout} 算。
 * 界面开着时订阅库变更推送；列表、详情、草稿都在 {@link LibraryClientState} 里，关了再开还在。
 */
public final class StructureLibraryScreen extends SwScreen {
    /** 关了再开时保留的界面偏好（模式、排序、筛选、标签页、预览折叠）。 */
    private static final class Prefs {
        static Boolean pro;
        static Sort sort = Sort.MODIFIED;
        static boolean asc;
        static Filter filter = Filter.NONE;
        static int simpleTab;
        static int proTab;
        static boolean previewCollapsed;
        static boolean userExpanded;
        /** 当前来源是「游戏内结构」。 */
        static boolean natives;
        @Nullable
        static String lastSelected;
        /** 参数页各分组展开没有，按 {@link SettingGroup#key()} 记；没记过的算展开。 */
        static final java.util.Map<String, Boolean> groupOpen = new java.util.HashMap<>();

        static {
            // 筛选里记的分类键跟着分类表走：改名换成新键，失效的去掉（界面关着也照做，再开时不残留）
            LibraryClientState.get().addKeyFixer(f -> {
                Set<String> next = f.apply(filter.categories());
                if (next != filter.categories()) {
                    filter = filter.withCategories(next);
                }
            });
        }
    }

    /** 参数页分组的折叠状态（关了界面再开、换结构都记着）。 */
    static java.util.Map<String, Boolean> groupOpen() {
        return Prefs.groupOpen;
    }

    private static final long DETAIL_DEBOUNCE_MS = 150L;
    /** 分类栏里那一列离栏四边的距离、栏底留给分隔线和「新建分类」的高（工坊的量，规格 7.1）。 */
    private static final float CAT_INSET = 4f;
    private static final float CAT_FOOTER_H = 18f;
    /** 分类弹层（「移动到分类…」、窄窗口下拉的最小宽）和分类右键菜单的宽。 */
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
    /** 单栏详情页上选中的结构没了，下一个 tick 回列表。 */
    private boolean backPending;
    private boolean listDirty = true;
    private List<String> visibleIds = new ArrayList<>();
    private LibraryLayout layout;

    // 控件（buildLayout 里建）
    private SwTextField search;
    private SwButton filterBtn;
    /** 顶栏太窄：「筛选」只剩图标（有条件时图标后跟个数）。 */
    private boolean filterIconOnly;
    @Nullable
    private String laidLinks;
    /** 顶栏放不下排序下拉，排序挪进「…」菜单。 */
    private boolean sortInMenu;
    private SwDropdown<Sort> sortDd;
    private SwIconButton orderBtn;
    private SwSegmented<Boolean> modeSeg;
    private SwButton newBtn;
    private SwWidget moreBtn;
    private SwWidget closeBtn;
    private SwButton backBtn;
    private SwWidget importBtn;
    /** 这次排版时「筛选」只剩图标的宽（随条件个数变），个数的位数变了要重排。 */
    private float filterIconW;
    private SwList<String> list;
    private EntryRowRenderer rows;
    private DetailPanel detail;
    private BatchBar batch;
    private SwButton retryBtn;
    private SwButton giveWandBtn;
    private SwButton clearFilterBtn;
    private Paint footer;
    /** LG 的分类栏（版式给了 categories 时才有）、栏底的「新建分类」、窄窗口列表顶上的分类下拉。 */
    @Nullable
    private CategoryList catList;
    @Nullable
    private SwButton newCatBtn;
    @Nullable
    private CategoryDropdown catDropdown;
    /** 刚在分类栏里新建的分类，表推送到了、列表刷新时把它滚进来。 */
    @Nullable
    private String revealCategory;

    private final NativeSourceView nativeView = new NativeSourceView(this);
    private final Runnable nativeListener = () -> nativeView.onStateChanged();
    /** 上一次排版建的是游戏内结构；两个来源的列表各记各的滚动位置和折叠状态，切回来时还原。 */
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

    // ================================================================ 给详情面板和标签页用

    @Nullable
    String selectedId() {
        return selected;
    }

    /** 列表里现在显示的结构（按显示顺序）；分组显示时 grouped 为真。给进度主题的行定第一行、最后一行。 */
    List<String> visibleIds() {
        return visibleIds;
    }

    boolean rowsGrouped() {
        return LibraryQuery.grouped(Prefs.sort);
    }

    /** 当前选中结构的名字（二级窗口标题下的上下文行用）；没选中是 null。 */
    @Nullable
    String selectedName() {
        if (Prefs.natives) {
            return nativeView.selectedName();
        }
        EntrySummary s = selected == null ? null : st.summary(selected);
        return s == null ? selected : s.name();
    }

    /** 槽比高宽出一倍以上时放带字按钮（经典菜单底栏的「更多」「关闭」），否则放图标钮。 */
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

    /** 结构库的版式由当前主题定。 */
    private LibraryLayout computeLayout(float w, float h) {
        return Skins.current().libraryLayout().compute(new LayoutStrategy.Input(w, h, xsDetail,
                Prefs.previewCollapsed, Prefs.userExpanded, pro()));
    }

    /**
     * 按版式落点表摆一个顶栏控件；表里没有这个槽、或者给的宽高不大于 0（窗口太窄被挤没了），就藏起来，
     * 点不中也 Tab 不到（和弹窗的 {@code SwModal.set} 同一个判法）。控件每次排版都重建，不用把 visible 改回来。
     */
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

    /** 切简易 / 专业：尽量留在对应页（简易「生成」↔ 专业「分布」，概览、容器各自对应）。 */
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

    // ================================================================ 排版

    @Override
    protected void buildLayout(float w, float h) {
        // 重建（换主题、改窗口大小）前记下列表滚到哪一条、收起了哪些组，建好后按新行高换算回去
        if (list != null && !builtNative) {
            libAnchor = list.anchor();
            libCatScroll = catList != null ? catList.scroll() : 0f;
        }
        SwList.Anchor keepList = libAnchor;
        float keepCatScroll = libCatScroll;
        // 新建按钮和模式分段的宽随文字变，先建出来量好再交给版式
        // 进度主题的工具条照原型：新建、导入只写字，简易 / 专业是两颗独立按钮，搜索框不带放大镜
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
        // 进度主题照原型：箭头 8、和字隔 6，左右各空 7
        float backW = book() ? SwButton.BACK_ARROW_W + SwButton.BACK_ARROW_GAP
                + UiText.width(Names.t("library.back"), TextRole.BODY)
                : adv ? 28f + UiText.width(Names.t("library.back"), TextRole.BODY) : back.preferredWidth();
        sourceSeg = new SwSegmented<>(List.of(SwDropdown.Option.of(false, Names.t("native.source.mine")),
                SwDropdown.Option.of(true, Names.t("native.source.natives"))), Prefs.natives,
                v -> switchSource(Boolean.TRUE.equals(v))).fitContent(true).separate(adv);
        filterIconW = filterIconWidth();
        laidLinks = laidLinksKey();
        layout = Skins.current().libraryLayout().compute(new LayoutStrategy.Input(w, h, xsDetail,
                Prefs.previewCollapsed, Prefs.userExpanded, pro(), new LayoutStrategy.TopBar(
                UiText.width(Names.t("library.title"), TextRole.TITLE), newBtn.preferredWidth(),
                modeSeg.preferredWidth(), importFull.preferredWidth(), filterIconW, backW,
                linkWants())));
        LibraryLayout l = layout;
        float bh = Ui.metrics().buttonH();

        // 顶栏控件的位置全部照版式的落点表；表里没有的控件不显示（排序进「…」菜单）
        // 槽比高宽出一倍以上（经典菜单的底栏按钮）就用带字按钮，否则是图标钮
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
        // 导入：给的宽不比高大就是 16 的图标钮，否则是带字的次要按钮；没有槽时进「…」菜单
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
        // 顶栏有排序下拉但没有升降序钮（经典菜单）时，「…」里照样有排序项，升降序在它的二级菜单里换
        // 图册没有升降序钮，升降序在排序自己的纸条里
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
        // 版式给的就是图标宽（方块，或图标后跟个数）时只画图标；没有筛选槽时它在「…」菜单里，用完整的字
        Rect fr = l.slot(Slot.FILTER);
        filterIconOnly = l.has(Slot.FILTER) && fr.w() <= filterIconW + 0.01f;
        filterBtn = addSw(new SwButton(filterLabel(), SwButton.Style.SECONDARY, this::openFilter).icon(UiIcon.FILTER)
                .caret(Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin));
        filterMark();
        place(filterBtn, l, Slot.FILTER);
        place(sortDd, l, Slot.SORT);
        place(orderBtn, l, Slot.SORT_DIR);

        // 列表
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
        // 窄窗口下列表面板顶上是分类下拉，列表从下拉底下 4 开始，底边不变
        float listTop = l.has(Slot.CATEGORY_DROPDOWN) ? l.slot(Slot.CATEGORY_DROPDOWN).bottom() + 4f : lr.y() + 4f;
        if (l.listVisible()) {
            addSw(list).bounds(lr.x(), listTop, lr.w(), lr.bottom() - footerH - 4f - listTop);
        }
        footer = addSw(Paint.fixed(footerH, this::paintFooter));
        footer.bounds(lr.x(), lr.bottom() - footerH, lr.w(), footerH);
        footer.visible = l.listVisible();
        if (l.flatPanels()) {
            // 整屏主题：列表照给的区域原样放，统计行在版式给的位置（经典菜单在列表栏头），没给就不显示
            Rect sr = l.listStats();
            list.bounds(lr.x(), lr.y(), lr.w(), lr.h());
            if (book()) {
                // 列表区域比纸上的滚动区往上多给了 3，滚动条照滚动区从顶画到底、贴右边
                list.barInsets(pers.roinflam.structworkshop.client.ui.theme.BookLayout.LIST_INSET, 0f, 0f);
            }
            footer.bounds(sr.x(), sr.y(), sr.w(), sr.h());
            footer.visible = l.listVisible() && !sr.isEmpty();
        } else if (!l.listStats().isEmpty()) {
            // 统计行在列表外面（进度写在窗口底那一条上），列表占满给的区域
            Rect sr = l.listStats();
            if (l.listVisible()) {
                // 进度树从列表左上角起排，右边让出滚动条 6 + 空 2
                float top = l.has(Slot.CATEGORY_DROPDOWN) ? listTop : lr.y();
                list.bounds(lr.x(), top, lr.w(), lr.bottom() - top);
                list.rowInsets(0f, 0f, 2f);
            }
            footer.bounds(sr.x(), sr.y(), sr.w(), sr.h());
            // 单栏的详情也有这一行，写当前结构的名称和 ID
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

        // 分类：LG 单开一栏（列在栏里四边各空 4、底下留 22 给分隔线和「新建分类」），其余是列表顶上的下拉
        Rect cr = l.categories();
        catList = null;
        if (!cr.isEmpty()) {
            // 图册的「新建分类…」是栏里最后一行可点文字，不另放按钮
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

        // 详情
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
        // 单栏详情头最左的「返回列表」：加在详情后面，压在详情面板上面才点得到
        if (l.has(Slot.BACK)) {
            backBtn = addSw(back);
            place(backBtn, l, Slot.BACK);
        } else {
            backBtn = null;
        }
        // 图册右页底的翻页：一个结构一页，翻页 = 选中列表里的上一个 / 下一个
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

    /** 游戏内结构来源的顶栏其余控件、列表、详情；新建、导入、模式、新建分类这几个槽版式不给。 */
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

    /** 切来源前先看当前这边有没有没应用的改动。 */
    private void switchSource(boolean natives) {
        if (sourceSeg != null) {
            // 取消的话分段要回到原值；切过去了重建时会照新值再建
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

    /** 游戏内结构的内容页「在结构库中查看」：切回我的结构并选中这个条目。 */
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

    // 给 NativeSourceView 用：addSw、currentPopover 是 protected，同包的类调不到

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

    /** 游戏内结构列表刷新后，顶栏「筛选」上的个数跟着变。 */
    void nativeRefreshed() {
        if (filterBtn != null) {
            filterBtn.label(filterLabel());
            filterMark();
        }
    }

    private int filterCount() {
        return Prefs.natives ? nativeView.filter().activeCount() : Prefs.filter.activeCount();
    }

    /**
     * 顶栏里按字宽排的几样想要的宽（图册的可点文字和书下按钮用；工坊按自己的固定宽排，不看）：
     * 下拉类是字 + 隔 2 + 5 宽的小三角，书下按钮是字 + 两边各 6。
     */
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

    /** 进度主题的筛选钮只画漏斗：有条件时换金框，条件数照物品堆叠数写在右下角。 */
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

    /** 「筛选」只剩图标时的宽：没有条件是按钮高的方块，有条件时图标后跟个数（左右各留 8）。 */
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
        // 分类栏在列表到了以后才画行（之前的个数都是 0）；下拉跟着列表走，库是空的时候不显示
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
            // 图标钮的悬停说明就是它的名字
            importBtn.tooltip(importBtn instanceof SwButton ? null : SwTooltip.of(Names.t("import.title")));
        }
    }

    // ================================================================ 列表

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
            // 选中的被删了（或者被别人改了 ID 而没收到映射）；单栏详情页上就回列表（这里可能在建界面途中，留到 tick 里回）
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

    /** 分类栏、分类下拉跟着分类表、列表、筛选走（筛选弹层改的是同一个集合，两边一起变）。 */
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

    /** 分类下拉上的字：「全部结构 · 10」「民居 · 3」，选了几项时「已选 N 个分类」。 */
    private Component categoryDropdownLabel(List<Category> cats) {
        Set<String> sel = Prefs.filter.categories();
        String key = CategoryRows.dropdownKey(sel);
        if (key == null) {
            return Names.t("category.selected_many", sel.size());
        }
        if (book()) {
            // 图册的下拉是搜索行里一段可点文字，只写分类名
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
            // 单栏：点一下就进详情（四套主题一致，规格 1.3）；有没应用的修改时照常先问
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

    /** 选中一个结构；当前结构有没应用的改动时先问一句。 */
    public void select(String id) {
        if (id.equals(selected)) {
            listDirty = true;
            return;
        }
        guardDirty(() -> doSelect(id));
    }

    private void doSelect(String id) {
        if (detail == null) {
            // 游戏内结构来源下没有库的详情，只记下来，切回来时选中它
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

    /** 当前结构有改动没应用：「放弃对『X』的修改？[继续编辑] [放弃修改] [应用后继续]」。 */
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

    // ================================================================ 操作

    /** 立即启停（不进草稿），配一条带「撤销」的提示。 */
    void setEnabled(List<String> ids, boolean on) {
        // List.of(...) 这类不可变列表的 contains(null) 会直接抛空指针，所以逐个判
        if (ids.isEmpty() || ids.stream().anyMatch(i -> i == null || i.isEmpty())) {
            return;
        }
        entryAction(on ? EntryAction.ENABLE : EntryAction.DISABLE, ids, "", () -> toasts().show(ToastKind.OK,
                Names.t(on ? "toast.enabled" : "toast.disabled", ids.size()), Names.t("toast.undo"),
                () -> entryAction(on ? EntryAction.DISABLE : EntryAction.ENABLE, ids, "", null)));
    }

    /** 发一个列表 / 菜单操作；成功后跑 onOk（没给就弹默认提示）。 */
    void entryAction(EntryAction action, List<String> ids, String arg, @Nullable Runnable onOk) {
        entryAction(action, ids, arg, onOk, null);
    }

    /** 同上；onFail 非空时失败的回包交给它（回收站恢复时 ID 被占用要弹框换一个）。 */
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

    /**
     * 「移动到分类…」：在鼠标处弹出分类表（不带「全部」，这几个结构的分类都一样时那一项画成选中），点一项就移过去，
     * 末尾「新建分类…」先在表里建出来再移进去（规格 7.1）。详情「…」菜单、列表右键菜单和批量条都从这里进。
     */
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

    // ================================================================ 分类栏

    /** 分类栏：点一项筛这一类，按住 Ctrl 增减一项（和筛选弹层的分类多选是同一个集合），右键自建分类出菜单。 */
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

    /** 窄窗口的分类下拉：展开的弹层和分类栏同一套行为，点一项（不按 Ctrl）筛完就收起。 */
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

    /**
     * 右键自建分类：重命名、上移、下移、删除。表外在用的名字（表满或旧数据留下的）没有上移、下移；
     * 表里的第一项、最后一项对应那一项置灰。全部、未分类、自带分类没有菜单。
     */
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

    /**
     * 重命名：撞上已有分类（自建的同名、或自带分类当前语言的名字）时不算错，确定后问要不要并进去；
     * 本地查不出、服务端回 EXISTS 时也一样问。只改大小写算普通重命名。
     */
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

    /** 「已有分类『X』。是否将『旧名』并入该分类？其中的 N 个结构将移入『X』。」确定后发 MERGE。 */
    private void confirmMergeCategory(String from, String into) {
        int n = CategoryModel.counts(st.summaries()).getOrDefault(from, 0);
        ConfirmModal.open(this, Names.t("category.merge_title"), Names.t("category.confirm_merge",
                        CategoryNames.display(into), CategoryNames.display(from), n), Names.t("category.merge"), false,
                null, checked -> st.categoryOp(CategoryOp.MERGE, from, into, this::categoryResult));
    }

    /** 删除：空分类直接删；里面还有结构的先确认，这些结构变成未分类。 */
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

    /** 分类操作的结果：要提示的（部分没改成、名字不合规、找不到、没权限）弹一条。 */
    private void categoryResult(S2CCategoryResult r) {
        Component msg = CategoryNames.result(r);
        if (msg != null) {
            toasts().show(ToastKind.WARN, msg);
        }
    }

    /**
     * 新建分类：单行输入框，名字先在本地查一遍（和自建分类同名、和自带分类的名字相同、表满都不发包）。
     * 表已满时框一打开就显示上限提示。建好后交给 then；没给时在分类栏里把它滚进来。
     */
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

    /** 弹层、菜单挂靠用的一块看不见的区域（不进界面，只给弹层量位置）。 */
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

    /** 单人时打开 config/structworkshop/&lt;sub&gt;（内置服和本机是同一个 config）。 */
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
        // 顶栏窄到放不下筛选钮时从「…」菜单打开，弹层挂在「…」上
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
            // 游戏内结构没有回收站、导入、新建和模式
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
        // 顶栏放不下的控件进这里：新建、模式（XS）、筛选、排序、导入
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
            // 排序收成一项，点开换成排序方式 + 升降序的二级菜单（六种全列出来时矮窗口会超出屏高）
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
        // 界面主题：放最后一项、前面一条分隔线，不受权限限制（规格 6.1）
        items.add(MenuPopover.Item.of(Names.t("library.theme"), UiIcon.SPARKLE, () -> ThemePickerModal.open(this))
                .separated());
        showPopover(new MenuPopover(moreBtn, 200f, items));
    }

    /** 图册的小册子压到结构库那本书上时，书下按钮排后面垫暗化条。 */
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

    /** 「…」菜单里「排序」的二级菜单：六种排序方式（当前的打勾），分隔线下面升序 / 降序。 */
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

    /** 批量改稀有度：只改分布方式和两个间距（设计 7.1 的 C2SBatchEdit）。 */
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

    // ================================================================ 拖文件进窗口（P1，只在单人可用）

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

    // ================================================================ 键盘

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        // 开着弹层（「…」菜单、下拉、筛选）时 Esc 先关弹层，交给 SwScreen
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
                    // 版式没给搜索框（或窄到被挤没）时别把焦点交给看不见的框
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

    /**
     * 每次成为当前界面时登记（和 {@link #removed} 成对）：全屏预览这类子界面会经过 setScreen 再回到同一个实例，
     * 只在构造时登记的话回来以后就收不到状态通知，服务端也不再推送。
     */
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

    // ================================================================ tick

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
        // 「筛选」只剩图标时宽随条件个数变：个数变了（0 ↔ 有、位数变）等筛选弹层关了再重排顶栏；
        // 筛选被挤进「…」菜单时也比，条件少了可能又放得回顶栏
        if ((filterIconOnly || !layout.has(Slot.FILTER)) && currentPopover() == null && topModal() == null
                && Math.abs(filterIconWidth() - filterIconW) > 0.01f) {
            rebuildWidgets();
        }
        // 图册的「筛选 N」「排序方式」按字宽排：字变了等弹层关了重排，不然新字被截短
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

    // ================================================================ 绘制

    @Override
    protected void drawContent(GuiGraphics g, float mx, float my, float pt) {
        LibraryLayout l = layout();
        Rect win = l.win();
        float barH = l.compact() ? 22f : 28f;
        try (UiBatch b = UiBatch.begin(g)) {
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
                // 标题白字在整屏顶上居中，y = 8，没有徽标和数量（原版菜单界面的标题）；单栏看详情时写结构名
                String sn = l.singleColumn() && xsDetail && (Prefs.natives || selected != null) ? selectedName() : null;
                Component t = sn == null || sn.isEmpty() ? Names.t("library.title") : Component.literal(sn);
                float tw = UiText.width(t, TextRole.TITLE);
                b.text(t, (float) Math.floor((uiW() - tw) / 2f), pers.roinflam.structworkshop.client.ui.theme.ClassicLayout.TITLE_Y,
                        TextRole.TITLE,
                        Ui.style(Tone.TITLE, pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME));
                // 分类栏头：栏上方那一行（列表栏头放统计的同一行）白字居中
                Rect cr = l.categories();
                if (!cr.isEmpty() && l.flatPanels()) {
                    Component ch = Names.t("library.filter.category");
                    float chw = UiText.width(ch, TextRole.BODY);
                    float rowY = cr.y() - 24f;
                    b.text(ch, (float) Math.floor(cr.x() + (cr.w() - chw) / 2f), UiText.centerY(rowY, 20f, TextRole.BODY),
                            TextRole.BODY, Ui.text(Tone.PRIMARY));
                }
            }
            // 徽标在 TITLE 槽左端，标题字从徽标右边 20 起，数量跟在标题后面
            Rect tr = l.slot(Slot.TITLE);
            float x = tr.x();
            float cy = tr.y() + tr.h() / 2f;
            // 版式不给标题槽（进度主题单栏的详情把详情头并进了工具条）时徽标和标题都不画
            // 图册的标题只是纸上一行黑字，不带徽标和数量（数量在列表底的统计行里）
            boolean book = Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
            // 进度主题照原版进度窗口：只有「结构工坊」几个字，不带徽标和数量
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
                if (tw + (count == null ? 0f : 4f + UiText.width(count, TextRole.CAPTION)) <= room) {
                    b.text(t, tx, ty, TextRole.TITLE, Ui.text(Tone.TITLE, Surface.CHROME));
                    if (count != null) {
                        b.text(count, tx + tw + 4f, cy - UiText.glyphHeight(TextRole.CAPTION) / 2f + 1f,
                                TextRole.CAPTION, Ui.text(Tone.HINT));
                    }
                } else if (room > 0f) {
                    // 版式把标题槽缩窄了（窄窗口、长标题）：字截短，数量不画
                    b.textEllipsized(t, tx, ty, room, TextRole.TITLE, Ui.text(Tone.TITLE, Surface.CHROME));
                }
            }
            // 分类栏：面板，底下留 18 给「新建分类」，上面一条分隔线（和列表底的统计行同一种线）
            Rect cr = l.categories();
            if (!cr.isEmpty() && !book) {
                Ui.paint(b, Part.PANEL, PartState.NORMAL, cr.x(), cr.y(), cr.w(), cr.h());
                // 整屏主题的分类列占满整栏、「新建分类」在底栏，没有这条线
                if (!l.flatPanels()) {
                    float ly = cr.bottom() - CAT_FOOTER_H;
                    b.quad(cr.x() + 6f, ly, cr.right() - 6f, ly + b.px(), Ui.palette().divider());
                }
            }
            // 列表栏
            if (l.listVisible()) {
                Rect lr = l.list();
                Ui.paint(b, Part.PANEL, PartState.NORMAL, lr.x(), lr.y(), lr.w(), lr.h());
            }
            // 预览底：图纸蓝 + 两级网格 + 铜色角标（模型由预览控件画在上面）
            // 预览压在页内容里的版式只有概览页有预览，别的页签不画这块底
            Rect nativePreview = Prefs.natives ? nativeView.previewArea() : null;
            if (nativePreview != null || detail != null && detail.visible && detail.id() != null
                    && !l.previewCollapsed() && detail.previewOnPage()) {
                Rect p = nativePreview != null ? nativePreview : l.preview();
                if (Ui.skin().decor() == pers.roinflam.structworkshop.client.ui.theme.Decor.NONE) {
                    Ui.paint(b, Part.PREVIEW_FRAME, PartState.NORMAL, p.x(), p.y(), p.w(), p.h());
                }
                // 图册的图版只要框和方格（PREVIEW_FRAME）
                if (!book && !Ui.skin().plainControls()) {
                    UiDecor.blueprint(b, p.x(), p.y(), p.w(), p.h(), UiTheme.R_LG);
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    UiDecor.cornerBrackets(b, p.x(), p.y(), p.w(), p.h(), 4f, 10f, 2f, UiTheme.accent());
                }
            }
        }
        drawEmptyStates(g, l);
    }

    private void drawEmptyStates(GuiGraphics g, LibraryLayout l) {
        if (Prefs.natives) {
            drawNativeEmpty(g, l);
            return;
        }
        Rect lr = l.list();
        // 列表到之前画骨架；手里只有一份空的旧列表、新的还在路上时也一样，别先闪一下「还没有结构」
        if (st.listPending()) {
            if (st.listError() != null) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Component t = Names.t("library.load_failed", st.listError());
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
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
            // 服务端自检没过：整块只写原因，列表和详情都不出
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
            // 骨架卡片：透明度 0.55~1.0，周期 1.2 s
            float phase = LayoutMath.reduceMotion() ? 0.8f
                    : 0.775f + 0.225f * (float) Math.sin(System.currentTimeMillis() / 1200.0 * Math.PI * 2);
            try (UiBatch b = UiBatch.begin(g)) {
                float rh = l.compact() ? 22f : 32f;
                for (int i = 0; i < 6; i++) {
                    float y = lr.y() + 8f + i * (rh + 2f);
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    int c = UiTheme.withAlpha(UiTheme.SURFACE_2, phase);
                    UiDraw.roundRect(b, lr.x() + 6f, y, lr.w() - 12f, rh, UiTheme.R_MD, c);
                    UiDraw.roundRect(b, lr.x() + 10f, y + (rh - 16f) / 2f, 16f, 16f, UiTheme.R_SM,
                            UiTheme.withAlpha(UiTheme.SURFACE_3, phase));
                    b.quad(lr.x() + 32f, y + 6f, lr.x() + 32f + (lr.w() - 60f) * (0.5f + 0.08f * i), y + 10f,
                            UiTheme.withAlpha(UiTheme.SURFACE_3, phase));
                }
            }
        }
    }

    private void drawLibraryEmpty(GuiGraphics g, LibraryLayout l) {
        if (st.summaries().isEmpty()) {
            Rect body = emptyArea(l);
            float cx = body.x() + body.w() / 2f;
            float cy = body.y() + body.h() / 2f;
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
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

    /** 库是空的时候提示画在哪：有分类栏时在它右边那一块居中（不压分类栏），否则整个主体。 */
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
                // 进度主题的状态字前面带当前分类名，和原版容器标题一样写在窗口框上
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

    /** 当前打开的结构库（保存框关掉后回到它）。 */
    @Nullable
    static StructureLibraryScreen current() {
        Screen s = Minecraft.getInstance().screen;
        return s instanceof StructureLibraryScreen l ? l : null;
    }

    Collection<EntrySummary> summaries() {
        return st.summaries();
    }
}
