package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.client.preview.PreviewSource;
import pers.roinflam.structworkshop.client.preview.StructurePreview;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScrollView;
import pers.roinflam.structworkshop.client.ui.kit.SwTabs;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerPage;
import pers.roinflam.structworkshop.client.ui.theme.BookLayout;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.screen.LibraryClientState.Detail;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.net.c2s.C2SEntryEdit;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;

/**
 * 结构库右边的详情：详情头（名称、ID、在世界中生成、「…」菜单）、3D 预览、标签页、生成摘要和应用条。
 * 也是标签页读写草稿的 {@link EditHost}：所有改动都进 {@link LibraryClientState} 里的草稿，点「应用」才发服务端。
 */
final class DetailPanel extends Box implements EditHost {
    static final int TAB_OVERVIEW = ContainerPage.SIMPLE_OVERVIEW, TAB_SIMPLE_GEN = ContainerPage.SIMPLE_GEN,
            TAB_SIMPLE_CONTAINERS = ContainerPage.SIMPLE_CONTAINERS;
    static final int TAB_PRO_SPREAD = ContainerPage.PRO_SPREAD, TAB_PRO_POSITION = ContainerPage.PRO_POSITION,
            TAB_PRO_PLACING = ContainerPage.PRO_PLACING, TAB_PRO_CONTAINERS = ContainerPage.PRO_CONTAINERS,
            TAB_PRO_ADVANCED = ContainerPage.PRO_ADVANCED;

    private final StructureLibraryScreen screen;
    private final LibraryClientState st = LibraryClientState.get();
    private LibraryLayout layout;
    /** 界面给的版式；图册纸窄时 {@link #layout} 是按当前页签改过的一份。 */
    private LibraryLayout baseLayout;
    @Nullable
    private String id;

    // 详情头
    private final Paint header;
    private final SwTextField renameField;
    private boolean renaming;
    private long lastNameClick;
    private final SwIconButton copyId;
    private final SwToggle generate;
    private final pers.roinflam.structworkshop.client.ui.kit.SwCheckbox enableBox;
    private final SwIconButton menu;
    // 预览
    private final StructurePreview preview;
    private final Paint previewBar;
    private final SwIconButton collapse;
    private final ClassicPreviewBar previewTools;
    private final AdvancementPreviewBar advTools;
    private final BookPreviewBar bookTools;
    private final Paint bookInfo;
    /** 图册纸窄时名称、ID 下面那几行：稀有度 + 尺寸 + 块数，概览页再加摘要；行尾「预览」纸条。 */
    private final Paint bookHead;
    private final pers.roinflam.structworkshop.client.ui.kit.SwButton previewLink;
    @Nullable
    private String previewHash;
    // 标签页
    private final SwTabs tabs;
    private final SwPanel content;
    private final SwScrollView scroll;
    @Nullable
    private DetailTab tab;
    private String tabKey = "";
    private int builtTabIndex = -1;
    private boolean builtPro;
    @Nullable
    private String builtFor;
    /** 重建控件（换主题、改窗口大小）时从旧面板带过来的页内滚动位置：同一个结构、同一页第一次建出来时用上。 */
    @Nullable
    private String carriedFor;
    private int carriedTab = -1;
    private boolean carriedPro;
    private float carriedScroll;
    private final Paint summaryBox;
    private final ApplyBar applyBar;
    private final Paint placeholder;
    @Nullable
    private net.minecraft.core.BlockPos pendingContainer;

    // 缓存与校验
    @Nullable
    private StructureEntry treeFor;
    private JsonObject tree = new JsonObject();
    @Nullable
    private StructureEntry defaultFor;
    private JsonObject defaultTree = new JsonObject();
    private List<FieldError> localErrors = List.of();
    private final Map<String, List<FieldError>> serverErrors = new HashMap<>();
    private final Map<String, Component> parseErrors = new HashMap<>();
    private boolean applying;
    private int applyReq;

    DetailPanel(StructureLibraryScreen screen) {
        this.screen = screen;
        this.baseLayout = screen.layout();
        this.layout = baseLayout;
        header = add(Paint.fixed(LibraryLayout.HEADER_H, this::paintHeader));
        renameField = add(new SwTextField(Names.t("detail.rename_hint"), 48, v -> {
        }).onSubmit(v -> endRename(true)));
        renameField.visible = false;
        copyId = add(new SwIconButton(UiIcon.COPY, Names.t("detail.copy_id"), this::copyId));
        copyId.size(pers.roinflam.structworkshop.client.ui.kit.SwButton.Size.SM);
        generate = add(new SwToggle(Names.t("detail.generate"), false, v -> screen.setEnabled(java.util.Collections.singletonList(id()), v)));
        menu = add(new SwIconButton(UiIcon.MORE, Names.t("detail.menu"), this::openMenu));
        enableBox = add(new pers.roinflam.structworkshop.client.ui.kit.SwCheckbox(Names.t("library.enable"), false,
                v -> screen.setEnabled(java.util.Collections.singletonList(id()), v)));
        preview = add(new StructurePreview());
        preview.onBlockPicked(this::onBlockPicked);
        previewBar = add(Paint.fixed(LibraryLayout.COLLAPSED_PREVIEW_H, this::paintPreviewBar)
                .onClick(() -> screen.setPreviewCollapsed(false)));
        collapse = add(new SwIconButton(UiIcon.CHEVRON_UP, Names.t("detail.collapse_preview"),
                () -> screen.setPreviewCollapsed(true)));
        collapse.size(pers.roinflam.structworkshop.client.ui.kit.SwButton.Size.SM);
        previewTools = add(new ClassicPreviewBar(preview, () -> screen.setPreviewCollapsed(true)));
        advTools = add(new AdvancementPreviewBar(preview, () -> screen.setPreviewCollapsed(true)));
        bookTools = add(new BookPreviewBar(preview, () -> screen.setPreviewCollapsed(true)));
        bookInfo = add(Paint.fixed(BOOK_INFO_H, this::paintBookInfo));
        bookHead = add(Paint.fixed(BookLayout.INFO_LINE, this::paintBookHead));
        previewLink = add(new pers.roinflam.structworkshop.client.ui.kit.SwButton(Names.t("book.detail.preview"),
                pers.roinflam.structworkshop.client.ui.kit.SwButton.Style.GHOST, this::openPreviewMenu).caret(true));
        bookHead.visible = false;
        previewLink.visible = false;
        tabs = add(new SwTabs(List.of(), 0, this::onTab));
        content = new SwPanel() {
            @Override
            public SwWidget bounds(float x, float y, float w, float h) {
                syncSectionPadding(this);
                return super.bounds(x, y, w, h);
            }

            @Override
            public float preferredHeight(float width) {
                syncSectionPadding(this);
                return super.preferredHeight(width);
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                if (Ui.skin().sectionBars()) {
                    syncSectionPadding(this);
                    AdvancementSections.paint(g, this);
                }
                super.draw(g, mx, my, pt);
            }
        }.gap(UiTheme.S4).padding(UiTheme.S4);
        scroll = add(new SwScrollView(content));
        summaryBox = add(Paint.fixed(LibraryLayout.SUMMARY_H, this::paintSummary));
        applyBar = add(new ApplyBar(this));
        placeholder = add(Paint.fixed(10f, this::paintPlaceholder));
    }

    // ================================================================ 状态

    @Nullable
    String id() {
        return id;
    }

    void setLayout(LibraryLayout l) {
        this.baseLayout = l;
        this.layout = narrowLayout();
    }

    /** 画书页上的双线和图版框用的版式（图册纸窄时随页签变）。 */
    LibraryLayout layoutInUse() {
        return layout;
    }

    private boolean bookNarrow() {
        return book() && !baseLayout.sideBySide() && baseLayout.detailVisible() && !baseLayout.header().isEmpty();
    }

    private LibraryLayout narrowLayout() {
        if (!bookNarrow()) {
            return baseLayout;
        }
        boolean ov = currentTabIndex() == 0;
        return BookLayout.narrowDetail(baseLayout, ov, w -> BookLayout.INFO_H
                + (ov ? BookLayout.INFO_SUMMARY_GAP + summaryLines((float) w) * BookLayout.INFO_LINE : 0f));
    }

    private int summaryLines(float w) {
        StructureEntry e = working();
        return e == null ? 0 : UiText.wrap(SummaryText.sentence(e), w, TextRole.BODY).size();
    }

    /** 换到另一个结构（null = 没选中）。 */
    void show(@Nullable String newId) {
        if (java.util.Objects.equals(id, newId)) {
            // 重建界面时新面板的控件都还是默认可见，没选中也要按状态收一遍
            if (newId == null) {
                refresh();
            }
            return;
        }
        endRename(false);
        closeTab();
        id = newId;
        serverErrors.clear();
        parseErrors.clear();
        treeFor = null;
        defaultFor = null;
        applying = false;
        previewHash = null;
        preview.setSource(null);
        refresh();
    }

    @Nullable
    Detail detail() {
        return id == null ? null : st.detail(id);
    }

    @Nullable
    Draft draft() {
        return id == null ? null : st.draft(id);
    }

    boolean dirty() {
        Draft d = draft();
        return d != null && d.dirty();
    }

    int dirtyCount() {
        Draft d = draft();
        return d == null ? 0 : d.count();
    }

    boolean applying() {
        return applying;
    }

    private int currentTabIndex() {
        return screen.pro() ? screen.proTab() : screen.simpleTab();
    }

    /** 状态变了（详情到了、草稿改了、模式切了、权限变了）：重算校验，必要时重建标签页，再同步控件。 */
    void refresh() {
        LibraryLayout nl = narrowLayout();
        if (!nl.equals(layout)) {
            // 图册纸窄：换页签、摘要行数变了，图版和详情头跟着变
            layout = nl;
            layout();
        }
        StructureEntry w = working();
        boolean has = w != null;
        for (SwWidget c : List.of(header, copyId, generate, menu, tabs, scroll, applyBar)) {
            c.visible = id != null;
        }
        // 图册的正文从页内容的左上角写起，块与块之间只隔 4（原型里各块自带上边距）
        // 经典菜单的页内容照原型贴着页区域左边，块与块隔 6（表单行距）
        boolean classic = Ui.skin().plainControls();
        if (classic) {
            content.padding(0f, tab != null ? tab.classicTopInset() : 0f);
        } else {
            content.padding(book() ? 0f : UiTheme.S4);
        }
        // 进度主题照原型：节框里行与行隔 4，节框底到下一条也是 4（条上的 6 由节标题自己留）
        content.gap(book() ? BOOK_CONTENT_GAP : classic ? 6f : Ui.skin().sectionBars() ? 4f : UiTheme.S4);
        syncSectionPadding(content);
        // 图册右上角是「启用」方框，复制 ID 的小钮也不要
        enableBox.visible = id != null && book();
        if (book()) {
            generate.visible = false;
            copyId.visible = false;
        }
        if (advHead() || advBarHead() || classicNarrowHead()) {
            copyId.visible = false;
        }
        placeholder.visible = id == null || !has;
        tabs.visible = has;
        scroll.visible = has;
        summaryBox.visible = has && layout.sideBySide() && !layout.summary().isEmpty();
        if (id == null) {
            preview.visible = false;
            previewBar.visible = false;
            collapse.visible = false;
            previewTools.visible = false;
            advTools.visible = false;
            bookTools.visible = false;
            bookInfo.visible = false;
            closeTab();
            return;
        }
        boolean collapsed = layout.previewCollapsed();
        boolean shown = classicPreviewShown();
        preview.visible = !collapsed && shown;
        // 图册纸窄收起时没有「预览已收起」那一行，展开在「预览」纸条里
        previewBar.visible = collapsed && shown && !(book() && layout.preview().isEmpty());
        boolean advBar = Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
        boolean bookBar = book();
        boolean ownBar = classicToolbar() || advBar || bookBar;
        collapse.visible = !collapsed && !layout.sideBySide() && !ownBar;
        previewTools.visible = classicToolbar() && !collapsed && shown;
        advTools.visible = advBar && !collapsed && shown;
        bookTools.visible = bookBar && !collapsed && shown && !layout.previewTools().isEmpty();
        bookInfo.visible = bookTools.visible;
        // 图册和经典菜单的预览框由底下画，预览不画自己的深色底和尺寸胶囊
        preview.setPlain(bookBar || Ui.skin().plainControls());
        preview.setFitWidth(bookBar);
        EntrySummary s = summary();
        if (s != null && !s.hash().isEmpty() && !s.hash().equals(previewHash)) {
            previewHash = s.hash();
            preview.setSource(PreviewSource.ofEntry(id, s.hash()));
        }
        preview.setProMode(screen.pro());
        preview.setToolbar(!ownBar);
        preview.setToolbarPinned(layout.sideBySide());
        boolean canEdit = canEdit();
        generate.enabled(canEdit);
        boolean enabledNow = s != null ? s.enabled() : w != null && w.enabled();
        generate.setValue(enabledNow, false);
        enableBox.enabled(canEdit);
        enableBox.setValue(enabledNow, false);
        placeBookHeader();
        List<Component> labels = screen.pro()
                ? List.of(Names.t("tab.overview"), Names.t("tab.spread"), Names.t("tab.position"),
                Names.t("tab.placing"), Names.t("tab.containers"), Names.t("tab.advanced"))
                : List.of(Names.t("tab.overview"), Names.t("tab.generation"), Names.t("tab.containers"));
        tabs.setLabels(labels);
        tabs.setIcons(screen.pro()
                ? List.of("page.overview", "page.spread", "page.position", "page.placing", "page.containers",
                "page.advanced")
                : List.of("page.overview", "page.gen", "page.containers"));
        if (tabs.index() != currentTabIndex()) {
            tabs.setIndex(currentTabIndex(), false);
        }
        if (w == null) {
            closeTab();
            return;
        }
        revalidate();
        ensureTab(w);
        if (tab != null) {
            tab.sync();
        }
        updateErrorDots(labels.size());
        // 专业页「位置」「放置」正在看第 k 种放法时，地面线跟着那种的嵌入深度 / 偏移走
        int idx = currentTabIndex();
        boolean placeTab = screen.pro() && (idx == TAB_PRO_POSITION || idx == TAB_PRO_PLACING);
        preview.setGroundLayer(placeTab ? PlaceView.viewOf(w, placeView()).groundDelta() : w.groundDelta());
        ResourceLocation tint = null;
        for (String b : w.where().biomes()) {
            if (!b.startsWith("#")) {
                tint = ResourceLocation.tryParse(b);
                break;
            }
        }
        preview.setTintBiome(tint);
    }

    /** 界面重建时调：记下旧面板当前页的滚动位置，新面板建同一页时滚回去（夹到新范围）。 */
    public void carryScrollFrom(DetailPanel old) {
        preview.carryViewFrom(old.preview);
        pendingContainer = old.pendingContainer;
        if (old.hidden() && old.carriedFor != null) {
            // 旧面板没有大小（单栏列表页）：它的页内滚动没意义，把它从更早那个面板带来的接着往下带
            carriedFor = old.carriedFor;
            carriedTab = old.carriedTab;
            carriedPro = old.carriedPro;
            carriedScroll = old.carriedScroll;
        } else if (!old.hidden() && old.tab != null && old.builtFor != null) {
            carriedFor = old.builtFor;
            carriedTab = old.builtTabIndex;
            carriedPro = old.builtPro;
            carriedScroll = old.scroll.scroll();
        }
    }

    /** 面板没有大小（单栏列表页上详情不显示）。 */
    private boolean hidden() {
        return fw() <= 0f || fh() <= 0f;
    }

    private void ensureTab(StructureEntry w) {
        int idx = currentTabIndex();
        boolean pro = screen.pro();
        if (tab != null && builtTabIndex == idx && builtPro == pro && id.equals(builtFor)
                && tab.structureKey(w).equals(tabKey)) {
            return;
        }
        float keep = tab != null && builtTabIndex == idx && builtPro == pro && id.equals(builtFor)
                ? scroll.scroll() : 0f;
        if (tab == null && carriedFor != null && carriedTab == idx && carriedPro == pro && id.equals(carriedFor)) {
            keep = carriedScroll;
        }
        // 单栏列表页上面板没有大小，这时建的页滚不到位置；带来的滚动留着，等回到详情页再用
        if (!hidden()) {
            carriedFor = null;
        }
        closeTab();
        tab = createTab(idx, pro);
        builtTabIndex = idx;
        builtPro = pro;
        builtFor = id;
        tabKey = tab.structureKey(w);
        content.clear();
        tab.build(content, w);
        if (Ui.skin().plainControls()) {
            content.padding(0f, tab.classicTopInset());
        }
        tab.sync();
        scroll.scrollTo(keep, false);
    }

    private DetailTab createTab(int idx, boolean pro) {
        if (idx == TAB_OVERVIEW) {
            return new OverviewTab(this);
        }
        if (!pro) {
            return idx == TAB_SIMPLE_CONTAINERS ? new ContainersTab(this) : new SimpleGenTab(this);
        }
        return switch (idx) {
            case TAB_PRO_SPREAD -> new SpreadTab(this);
            case TAB_PRO_CONTAINERS -> new ContainersTab(this);
            case TAB_PRO_POSITION -> new PositionTab(new PlaceView(this));
            case TAB_PRO_PLACING -> new PlacingTab(new PlaceView(this));
            default -> new AdvancedTab(this);
        };
    }

    private void closeTab() {
        if (tab != null) {
            tab.close();
            tab = null;
        }
        builtFor = null;
        builtTabIndex = -1;
        content.clear();
    }

    /** 强制下一次 refresh 整页重建（模式切换、权限变化）。 */
    void rebuildTab() {
        closeTab();
        refresh();
    }

    private void onTab(int index) {
        screen.setTabIndex(index);
        refresh();
        if (previewInPage()) {
            layout();
        }
    }

    /** 预览下面那排工具按钮由经典菜单另画（版式给了位置、主题画按钮排），预览自带的工具条就不画。 */
    private boolean classicToolbar() {
        return !layout.previewTools().isEmpty() && Ui.skin().buttonRows();
    }

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /** 图册的详情头：「启用」方框贴右上，「…」跟在名字（和铅笔）后面，名称行高 10。 */
    private void placeBookHeader() {
        if (!book()) {
            menu.text(null);
            return;
        }
        Rect h = layout.header();
        float bw = (float) Math.ceil(enableBox.preferredWidth());
        enableBox.bounds(h.right() - bw, h.y(), bw, BOOK_LINE);
        header.bounds(h.x(), h.y(), Math.max(0f, h.w() - bw - UiTheme.S4), h.h());
        float nameW = renaming ? 0f : Math.min(header.fw() - 40f, UiText.width(Component.literal(shownName()),
                TextRole.TITLE));
        float after = (float) Math.ceil(h.x() + nameW) + (canEdit() ? BOOK_PEN_GAP + BOOK_PEN + BOOK_MENU_GAP
                : BOOK_PEN_GAP);
        Component dots = Component.literal("…");
        menu.text(dots);
        menu.bounds(after, h.y(), (float) Math.ceil(UiText.width(dots, TextRole.BODY)), BOOK_LINE);
        menu.visible = id != null && !renaming;
        boolean narrow = bookNarrow() && id != null && summary() != null;
        bookHead.visible = narrow;
        previewLink.visible = narrow;
        if (narrow) {
            float lw = (float) Math.ceil(UiText.width(previewLink.getMessage(), TextRole.BODY)
                    + pers.roinflam.structworkshop.client.ui.kit.SwButton.CARET_GAP
                    + pers.roinflam.structworkshop.client.ui.kit.SwButton.CARET_W);
            float ly = h.y() + BookLayout.INFO_RARITY_Y;
            previewLink.bounds(h.right() - lw, ly, lw, BookLayout.INFO_LINE);
            bookHead.bounds(h.x(), ly, h.w(), h.bottom() - ly);
        }
    }

    /** 稀有度那行（火漆印、档名、尺寸、块数，后两样褪色墨，各隔一个空格），概览页再隔 4 写摘要。 */
    private void paintBookHead(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        EntrySummary s = summary();
        if (s == null) {
            return;
        }
        float x0 = (float) Math.floor(x);
        float y0 = (float) Math.floor(y);
        float right = (float) Math.floor(previewLink.fx()) - BOOK_CONTENT_GAP;
        int ink = Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY);
        int sepia = Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY);
        try (UiBatch b = UiBatch.begin(g)) {
            pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge badge =
                    pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge.of(s);
            float tx = x0;
            if (badge.mode() == pers.roinflam.structworkshop.data.PlacementMode.GRID) {
                pers.roinflam.structworkshop.client.ui.theme.BookChrome.seal(b, badge.tier(), !s.enabled(), x0, y0);
                tx += b.textEllipsized(Component.translatable(badge.rarity().langKey()), x0 + 12f, y0 + 1f,
                        right - x0 - 12f, TextRole.BODY, ink) + 12f;
            } else {
                Component c = badge.mode() == pers.roinflam.structworkshop.data.PlacementMode.RINGS
                        ? Names.t("library.badge.rings", badge.rings()) : Names.t("library.badge.fixed");
                tx += b.textEllipsized(c, x0, y0 + 1f, right - x0, TextRole.BODY, sepia);
            }
            Component rest = Component.literal(" " + s.size().getX() + "×" + s.size().getY() + "×" + s.size().getZ()
                    + " ").append(Names.t("book.detail.blocks", Names.grouped(s.blocks())));
            if (right - tx > 0f) {
                b.textEllipsized(rest, (float) Math.ceil(tx), y0 + 1f, right - (float) Math.ceil(tx), TextRole.BODY,
                        sepia);
            }
            StructureEntry e = working();
            if (currentTabIndex() == 0 && e != null) {
                float sw = (float) Math.floor(w);
                List<net.minecraft.util.FormattedCharSequence> lines = UiText.wrap(SummaryText.sentence(e), sw,
                        TextRole.BODY);
                float ly = y0 + BookLayout.INFO_LINE + BookLayout.INFO_SUMMARY_GAP;
                for (int i = 0; i < lines.size(); i++) {
                    b.text(lines.get(i), x0, ly + 1f + i * BookLayout.INFO_LINE, TextRole.BODY, ink);
                }
            }
        }
    }

    private void openPreviewMenu() {
        boolean shut = layout.previewCollapsed();
        List<MenuPopover.Item> items = new ArrayList<>();
        for (String key : preview.toolKeys()) {
            boolean on = BookPreviewBar.isToggle(key) && preview.toolOn(key);
            items.add(MenuPopover.Item.of(BookPreviewBar.label(key), on ? UiIcon.CHECK : null,
                    () -> preview.clickTool(key)).note(BookPreviewBar.note(key)).disabled(shut, null));
        }
        items.add(MenuPopover.Item.of(Names.t(shut ? "book.detail.expand_preview" : "book.detail.collapse_preview"),
                null, () -> screen.setPreviewCollapsed(!shut)).separated());
        MenuPopover pop = new MenuPopover(previewLink, 200f, items).ticks();
        if (layout != null) {
            pop.within(layout.win().x() + layout.win().w());
        }
        screen.showPopover(pop);
    }

    /** 原型：名字后隔 4 是 7×7 的笔尖（比字顶低 2），再隔 4 是「…」。 */
    private static final float BOOK_CONTENT_GAP = 4f;
    private static final float BOOK_LINE = 10f, BOOK_PEN_GAP = 4f, BOOK_PEN = 7f, BOOK_PEN_Y = 2f, BOOK_MENU_GAP = 4f;

    private String shownName() {
        EntrySummary s = summary();
        StructureEntry wk = working();
        String name = wk != null ? wk.meta().name() : s != null ? s.name() : id;
        return name == null ? "" : name;
    }

    /** 预览块压在页内容顶上（经典菜单的单栏详情）：只有概览页显示，页内容往下让。 */
    private boolean previewInPage() {
        LibraryLayout l = layout;
        Rect p = l.preview(), pr = l.params();
        boolean adv = Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin && l.singleColumn();
        return (l.flatPanels() && Ui.skin().buttonRows() || adv) && !p.isEmpty() && p.y() >= pr.y() && p.bottom() <= pr.bottom()
                && p.x() >= pr.x() && p.right() <= pr.right();
    }

    private boolean classicPreviewShown() {
        return !previewInPage() || currentTabIndex() == 0;
    }

    boolean previewOnPage() {
        return classicPreviewShown();
    }

    void tick() {
        if (tab != null) {
            tab.tick();
        }
        if (renaming && !renameField.isFocused()) {
            endRename(true);
        }
    }

    void close() {
        closeTab();
    }

    // ================================================================ 校验

    private void revalidate() {
        StructureEntry w = working();
        if (w == null) {
            localErrors = List.of();
            return;
        }
        try {
            localErrors = EntryValidator.validate(w, ClientValidationContext.forEntry(w.id()));
        } catch (RuntimeException e) {
            localErrors = List.of();
        }
    }

    List<FieldError> allErrors() {
        List<FieldError> out = new ArrayList<>(localErrors);
        for (List<FieldError> l : serverErrors.values()) {
            out.addAll(l);
        }
        return out;
    }

    private void updateErrorDots(int count) {
        DetailTab probe;
        for (int i = 0; i < count; i++) {
            probe = i == builtTabIndex && tab != null ? tab : createTab(i, screen.pro());
            boolean err = false;
            for (FieldError fe : allErrors()) {
                if (fe.severity() == Severity.ERROR && probe.owns(fe.path())) {
                    err = true;
                    break;
                }
            }
            if (!err) {
                for (String p : parseErrors.keySet()) {
                    if (probe.owns(p)) {
                        err = true;
                        break;
                    }
                }
            }
            tabs.setErrorDot(i, err);
        }
    }

    boolean hasBlockingErrors() {
        if (!parseErrors.isEmpty()) {
            return true;
        }
        for (FieldError fe : localErrors) {
            if (fe.severity() == Severity.ERROR) {
                return true;
            }
        }
        return false;
    }

    // ================================================================ EditHost

    @Override
    @Nullable
    public StructureEntry working() {
        if (id == null) {
            return null;
        }
        Draft d = st.draft(id);
        if (d != null) {
            return d.working();
        }
        Detail det = st.detail(id);
        return det == null ? null : det.entry();
    }

    @Override
    public JsonObject tree() {
        StructureEntry w = working();
        if (w == null) {
            return new JsonObject();
        }
        if (w != treeFor) {
            tree = EntryCodecs.toTree(w);
            treeFor = w;
        }
        return tree;
    }

    @Override
    public JsonObject defaultTree() {
        StructureEntry w = working();
        if (w == null) {
            return new JsonObject();
        }
        if (w != defaultFor) {
            defaultTree = defaultTreeOf(w);
            defaultFor = w;
        }
        return defaultTree;
    }

    /** 按 w 的主放法推出的默认值（多选时 PlaceView 拿第 k 种单独算）。 */
    static JsonObject defaultTreeOf(StructureEntry w) {
        ResourceLocation dim = w.where().dimensions().isEmpty() ? Level.OVERWORLD.location()
                : w.where().dimensions().get(0);
        StructureEntry d = StructureEntry.defaults(w.id(), w.template(),
                net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dim),
                w.meta().author(), Instant.EPOCH);
        SimplePlace place = SimpleMappings.placeOf(w.onlyPlace(0)).orElse(SimplePlace.SURFACE);
        d = SimpleMappings.withPlace(d, place);
        // 名称、分类这些不算「默认值」，和当前一样就不会亮「↺」
        d = d.withMeta(w.meta()).withEnabled(w.enabled());
        d = d.withPlacement(withSalt(d.placement(), w.placement().salt()));
        return EntryCodecs.toTree(d);
    }

    // ================================================================ 「放在」多选：专业页正在看第几种（设计 3.3a）

    private int placeView;
    @Nullable
    private String placeViewFor;

    /** 专业页「位置」「放置」正在编辑第几种放法（0 = 主放法）；换了结构回到 0。 */
    int placeView() {
        StructureEntry w = working();
        if (w == null || id == null || !id.equals(placeViewFor)) {
            return 0;
        }
        return Math.max(0, Math.min(placeView, w.placeCount() - 1));
    }

    void setPlaceView(int k) {
        placeViewFor = id;
        placeView = Math.max(0, k);
        refresh();
    }

    /** 按第 k 种放法单独看的那份条目上按路径改值；解析错误记在 morePlaces.k.路径 上。 */
    void setInPlace(int k, String path, JsonElement value) {
        if (k == 0) {
            set(path, value);
            return;
        }
        if (id == null || !canEdit()) {
            return;
        }
        Draft d = st.draftOrCreate(id);
        if (d == null) {
            return;
        }
        String key = EntryValidator.placePath(k, path);
        try {
            d.update(real -> {
                try {
                    return PlaceView.writeBack(real, k, EntryPaths.apply(PlaceView.viewOf(real, k),
                            java.util.Map.of(path, value)));
                } catch (EntryFormatException e) {
                    throw new IllegalArgumentException(e);
                }
            });
            parseErrors.remove(key);
        } catch (RuntimeException e) {
            parseErrors.put(key, Names.t("pro.bad_value"));
        }
        serverErrors.remove(key);
        afterEdit();
    }

    private static StructureEntry.PlacementRules withSalt(StructureEntry.PlacementRules p, int salt) {
        return new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(), p.chance(), salt,
                p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(), p.avoid(), p.avoidAll(),
                p.avoidOwn(), p.fixed(), p.rings(), p.scale());
    }

    /** 图版下工具条下面隔 4 两行（原型 rightPage 宽纸：火漆印 + 稀有度名、右边尺寸；「N 块 · N 个容器」）。 */
    private static final float BOOK_INFO_GAP = 4f, BOOK_INFO_H = 20f;

    private void paintBookInfo(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        EntrySummary s = summary();
        StructureEntry e = working();
        if (s == null) {
            return;
        }
        float x0 = (float) Math.floor(x);
        float y0 = (float) Math.floor(y);
        float right = (float) Math.floor(x + w);
        int ink = Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY);
        int sepia = Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY);
        try (UiBatch b = UiBatch.begin(g)) {
            Component size = Component.literal(s.size().getX() + "×" + s.size().getY() + "×" + s.size().getZ());
            float sw = (float) Math.ceil(UiText.width(size, TextRole.BODY));
            b.text(size, right - sw, y0 + 1f, TextRole.BODY, sepia);
            pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge badge =
                    pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge.of(s);
            float room = right - sw - 6f;
            if (badge.mode() == pers.roinflam.structworkshop.data.PlacementMode.GRID) {
                pers.roinflam.structworkshop.client.ui.theme.BookChrome.seal(b, badge.tier(), !s.enabled(), x0, y0);
                b.textEllipsized(Component.translatable(badge.rarity().langKey()), x0 + 12f, y0 + 1f,
                        room - x0 - 12f, TextRole.BODY, ink);
            } else if (badge.mode() == pers.roinflam.structworkshop.data.PlacementMode.RINGS) {
                b.textEllipsized(Names.t("library.badge.rings", badge.rings()), x0, y0 + 1f, room - x0,
                        TextRole.BODY, sepia);
            } else {
                b.textEllipsized(Names.t("library.badge.fixed"), x0, y0 + 1f, room - x0, TextRole.BODY, sepia);
            }
            int containers = e == null ? 0 : e.template().containers().size();
            b.textEllipsized(Names.t("book.detail.blocks_containers", Names.grouped(s.blocks()), containers), x0,
                    y0 + 11f, right - x0, TextRole.BODY, sepia);
        }
    }

    @Override
    @Nullable
    public EntrySummary summary() {
        return id == null ? null : st.summary(id);
    }

    @Override
    public boolean canEdit() {
        return ClientSession.can(Perm.EDIT) && working() != null
                && (summary() == null || (summary().flags() & EntrySummary.NEWER_FORMAT) == 0);
    }

    @Override
    public boolean pro() {
        return screen.pro();
    }

    @Override
    public void edit(UnaryOperator<StructureEntry> fn) {
        if (id == null || !canEdit()) {
            return;
        }
        Draft d = st.draftOrCreate(id);
        if (d == null) {
            return;
        }
        d.update(fn);
        afterEdit();
    }

    @Override
    public void set(String path, JsonElement value) {
        if (id == null || !canEdit()) {
            return;
        }
        Draft d = st.draftOrCreate(id);
        if (d == null) {
            return;
        }
        try {
            d.set(path, value);
            parseErrors.remove(path);
        } catch (EntryFormatException | RuntimeException e) {
            parseErrors.put(path, Names.t("pro.bad_value"));
        }
        serverErrors.remove(path);
        afterEdit();
    }

    private void afterEdit() {
        treeFor = null;
        refresh();
        screen.onDraftChanged();
    }

    @Override
    public List<FieldError> errorsFor(String path) {
        List<FieldError> out = new ArrayList<>();
        Component parse = parseErrors.get(path);
        if (parse != null) {
            out.add(FieldError.error(path, "valid.default_used", path));
        }
        for (FieldError fe : localErrors) {
            if (fe.path().equals(path)) {
                out.add(fe);
            }
        }
        out.addAll(serverErrors.getOrDefault(path, List.of()));
        return out;
    }

    @Override
    public StructureLibraryScreen screen() {
        return screen;
    }

    @Override
    public void switchToPro(int proTab) {
        screen.setPro(true, proTab);
    }

    @Override
    public void highlightGround(boolean on) {
        preview.highlightGround(on);
    }

    StructurePreview preview() {
        return preview;
    }

    // ================================================================ 应用 / 放弃

    void discard() {
        Draft d = draft();
        if (d != null) {
            d.discard();
            serverErrors.clear();
            parseErrors.clear();
            afterEdit();
        }
    }

    /** 应用草稿；成功后跑 after（「应用后继续」用）。force 是冲突时「用我的覆盖」。 */
    void apply(@Nullable Runnable after, boolean force) {
        Draft d = draft();
        if (d == null || !d.dirty() || applying || id == null) {
            if (after != null && (d == null || !d.dirty())) {
                after.run();
            }
            return;
        }
        if (hasBlockingErrors()) {
            screen.toasts().show(ToastKind.ERROR, Names.t("apply.has_errors"));
            return;
        }
        Map<String, JsonElement> changes = d.beginSubmit();
        String json = Draft.toJson(changes);
        String target = id;
        int base = d.baseRevision();
        applying = true;
        applyBar.refresh();
        try {
            if (Draft.utf8Bytes(json) > C2SEntryEdit.MAX_JSON_BYTES) {
                int uploadId = uploadLarge(json);
                applyReq = ClientRequests.send(r -> new C2SEntryEdit(r, target, base, force, "", uploadId),
                        reply -> onApplyReply(target, reply, after));
            } else {
                applyReq = ClientRequests.send(r -> new C2SEntryEdit(r, target, base, force, json, 0),
                        reply -> onApplyReply(target, reply, after));
            }
        } catch (RuntimeException e) {
            applying = false;
            d.submitFailed();
            screen.toasts().show(ToastKind.ERROR, Names.t("toast.send_failed"));
        }
    }

    /** 补丁超过单包上限：先分片上传，再让修改包按 uploadId 取。 */
    private static int uploadLarge(String json) {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        int uploadId = ClientSession.nextReqId();
        String sha1;
        try {
            sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            sha1 = "";
        }
        int reqId = ClientSession.nextReqId();
        SwNetwork.toServer(new C2SUploadBegin(reqId, uploadId, UploadKind.EDIT, "changes.json", bytes.length, sha1));
        int index = 0;
        for (int off = 0; off < bytes.length; off += C2SUploadPart.MAX_DATA) {
            int n = Math.min(C2SUploadPart.MAX_DATA, bytes.length - off);
            byte[] part = new byte[n];
            System.arraycopy(bytes, off, part, 0, n);
            SwNetwork.toServer(new C2SUploadPart(uploadId, index++, part));
        }
        return uploadId;
    }

    private void onApplyReply(String target, Object reply, @Nullable Runnable after) {
        applying = false;
        Draft d = st.draft(target);
        if (reply instanceof S2CEditResult r) {
            switch (r.status()) {
                case OK, MERGED -> {
                    if (r.currentJson() != null) {
                        Detail det = st.acceptDetailJson(r.id(), r.newRevision(), r.currentJson(),
                                summary() == null ? 0 : summary().flags(), r.errors());
                        if (d != null && det != null && det.entry() != null) {
                            d.rebase(det.entry());
                        }
                    } else if (d != null) {
                        d.submitFailed();
                        st.requestDetail(target);
                    }
                    serverErrors.clear();
                    if (r.status() == EditStatus.MERGED) {
                        screen.toasts().show(ToastKind.OK, Names.t("apply.merged", r.by()));
                    } else {
                        screen.toasts().show(ToastKind.OK, Names.t("apply.applied_note"));
                    }
                    if (after != null) {
                        after.run();
                    }
                }
                case CONFLICT -> {
                    if (d != null) {
                        d.submitFailed();
                    }
                    openConflict(target, r, after);
                }
                case INVALID -> {
                    if (d != null) {
                        d.submitFailed();
                    }
                    serverErrors.clear();
                    for (FieldError fe : r.errors()) {
                        serverErrors.computeIfAbsent(fe.path(), k -> new ArrayList<>()).add(fe);
                    }
                    screen.toasts().show(ToastKind.ERROR, Names.t("apply.invalid", r.errors().size()));
                }
                default -> {
                    if (d != null) {
                        d.submitFailed();
                    }
                    screen.toasts().show(ToastKind.ERROR, Names.t("toast.edit." + r.status().getSerializedName()));
                }
            }
        } else if (reply instanceof S2CRequestFailed f) {
            if (d != null) {
                d.submitFailed();
            }
            screen.toasts().show(ToastKind.ERROR, f.message());
        }
        if (target.equals(id)) {
            treeFor = null;
            refresh();
        }
        screen.onDraftChanged();
    }

    private void openConflict(String target, S2CEditResult r, @Nullable Runnable after) {
        Component body;
        if (r.conflictPaths().isEmpty()) {
            body = Names.t("apply.conflict_unknown");
        } else {
            List<Component> names = new ArrayList<>();
            for (String p : r.conflictPaths()) {
                names.add(EntryPaths.info(p) != null ? Names.param(p) : Component.literal(p));
            }
            String time = r.at() > 0 ? DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(r.at())) : "--:--";
            body = Names.t("apply.conflict_detail", r.by().isEmpty() ? Names.t("apply.someone") : Component.literal(
                    r.by()), time, Names.joined(names, 4));
        }
        ConfirmModal.openChoice(screen, Names.t("apply.conflict"), body,
                List.of(Names.t("apply.reload"), Names.t("apply.overwrite")), -1, choice -> {
                    if (choice == 1) {
                        apply(after, true);
                    } else if (choice == 0) {
                        if (r.currentJson() != null) {
                            Detail det = st.acceptDetailJson(target, r.newRevision(), r.currentJson(), 0, List.of());
                            Draft d = st.draft(target);
                            if (d != null && det != null && det.entry() != null) {
                                d.reset(det.entry());
                            }
                        } else {
                            Draft d = st.draft(target);
                            if (d != null) {
                                d.discard();
                            }
                            st.requestDetail(target);
                        }
                        treeFor = null;
                        refresh();
                        screen.onDraftChanged();
                    }
                });
    }

    // ================================================================ 详情头

    private void copyId() {
        if (id != null) {
            Minecraft.getInstance().keyboardHandler.setClipboard(id);
            screen.toasts().show(ToastKind.INFO, Names.t("toast.copied", id));
        }
    }

    void beginRename() {
        StructureEntry w = working();
        if (w == null || !canEdit()) {
            return;
        }
        renaming = true;
        renameField.visible = true;
        renameField.setValue(w.meta().name());
        renameField.focus();
    }

    private void endRename(boolean commit) {
        if (!renaming) {
            return;
        }
        renaming = false;
        renameField.visible = false;
        String v = renameField.value().trim();
        StructureEntry w = working();
        if (commit && w != null && !v.isEmpty() && !v.equals(w.meta().name())) {
            set("meta.name", new com.google.gson.JsonPrimitive(v));
        }
    }

    private void openMenu() {
        if (id == null) {
            return;
        }
        boolean edit = ClientSession.can(Perm.EDIT);
        Component needEdit = Names.t("library.need_edit");
        boolean single = Minecraft.getInstance().hasSingleplayerServer();
        String target = id;
        List<MenuPopover.Item> items = new ArrayList<>();
        boolean modeItem = advBarHead();
        if (modeItem) {
            // 单栏的详情工具条里没有简易 / 专业，收在菜单最上面
            boolean pro = screen.pro();
            items.add(MenuPopover.Item.of(pro ? Names.t("library.mode.to_simple") : Names.t("library.mode.to_pro"),
                    UiIcon.SLIDERS, () -> screen.setPro(!pro, -1)));
        }
        MenuPopover.Item rename = MenuPopover.Item.of(Names.t("detail.menu.rename"), UiIcon.EDIT, this::beginRename)
                .disabled(!edit, needEdit);
        items.add(modeItem ? rename.separated() : rename);
        items.add(MenuPopover.Item.of(Names.t("detail.menu.update_template"), UiIcon.WAND,
                () -> screen.openUpdateTemplate(target)).disabled(!edit, needEdit));
        StructureEntry cur = working();
        if (cur != null && !cur.template().missingBlocks().isEmpty()) {
            String shownName = cur.meta().name().isEmpty() ? target : cur.meta().name();
            items.add(MenuPopover.Item.of(Names.t("detail.menu.remap"), UiIcon.WAND,
                    () -> ImportModal.openEntry(screen, target, shownName)).disabled(!edit, needEdit));
        }
        items.add(MenuPopover.Item.of(Names.t("detail.menu.duplicate"), UiIcon.COPY,
                () -> screen.entryAction(EntryAction.DUPLICATE, List.of(target), "", null)).disabled(!edit, needEdit));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.change_id"), UiIcon.TAG,
                () -> screen.promptChangeId(target)).disabled(!edit, needEdit));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.move"), UiIcon.FOLDER,
                () -> screen.promptCategory(List.of(target))).disabled(!edit, needEdit));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.export_nbt"), UiIcon.EXPORT,
                () -> screen.entryAction(EntryAction.EXPORT_NBT, List.of(target), "", null)).disabled(!edit, needEdit)
                .separated());
        items.add(MenuPopover.Item.of(Names.t("detail.menu.export_schem"), UiIcon.EXPORT,
                () -> screen.entryAction(EntryAction.EXPORT_SCHEM, List.of(target), "", null))
                .disabled(!edit, needEdit));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.open_folder"), UiIcon.FOLDER,
                () -> screen.openConfigFolder("structures")).disabled(!single, Names.t("detail.dedicated_files")));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.reload_file"), UiIcon.REFRESH,
                () -> screen.entryAction(EntryAction.RELOAD_FILE, List.of(target), "", null)).disabled(!edit, needEdit));
        items.add(MenuPopover.Item.of(Names.t("detail.menu.delete"), UiIcon.TRASH,
                () -> screen.confirmDelete(List.of(target))).disabled(!edit, needEdit).asDanger());
        screen.showPopover(new MenuPopover(menu, 200f, items));
    }

    /** 预览里点了一个容器：切到容器页，滚到它那一组并在预览里标出来（设计 15.3）。 */
    private void onBlockPicked(@Nullable net.minecraft.core.BlockPos pos) {
        StructureEntry w = working();
        if (pos == null || w == null || !w.template().containers().contains(pos)) {
            return;
        }
        pendingContainer = pos.immutable();
        if (screen.pro()) {
            screen.setPro(true, TAB_PRO_CONTAINERS);
        } else {
            screen.setTabIndex(TAB_SIMPLE_CONTAINERS);
            refresh();
        }
    }

    @Nullable
    net.minecraft.core.BlockPos pendingContainer() {
        return pendingContainer;
    }

    void clearPendingContainer() {
        pendingContainer = null;
    }

    @Nullable
    net.minecraft.core.BlockPos located() {
        return preview.located();
    }

    /** 在预览里标出一格；预览收着时先展开，不然看不到。 */
    void locate(@Nullable net.minecraft.core.BlockPos pos) {
        if (pos != null && layout.previewCollapsed()) {
            // 展开会重建整个界面，本面板和它的预览随即作废：记成待定位带给新面板，由容器页滚到那一组再标
            pendingContainer = pos.immutable();
            screen.setPreviewCollapsed(false);
            return;
        }
        preview.locate(pos);
    }

    /** 参数区滚到让 w 的上边贴着可视区顶（留 S2）。 */
    void scrollParamsTo(SwWidget w) {
        scroll.scrollTo(w.fy() - content.fy() - UiTheme.S2, true);
    }

    // ================================================================ 排版与绘制

    @Override
    protected void layout() {
        LibraryLayout l = layout;
        Rect h = l.header();
        float right = h.right();
        float bh = Ui.metrics().buttonH();
        // 「…」故意做成和旁边「生成」按钮一样高的方块（工坊 18），不是顶栏图标钮的 iconButton（16）：
        // 它和按钮排在一行，等高才齐。原版风主题按钮高不同，到时这里跟着按钮高变
        menu.bounds(right - bh, h.y() + (h.h() - bh) / 2f, bh, bh);
        right -= bh + UiTheme.S4;
        float gw = generate.preferredWidth();
        if (Ui.skin().plainControls()) {
            // 经典菜单：复选框带字，字尾离「…」4
            right += UiTheme.S4 - 4f;
            generate.setMessage(Names.t("detail.generate"));
            gw = generate.preferredWidth();
        } else if (h.w() < 360f) {
            generate.setMessage(Component.empty());
            gw = generate.preferredWidth();
        } else {
            generate.setMessage(Names.t("detail.generate"));
        }
        generate.bounds(right - gw, h.y() + (h.h() - bh) / 2f, gw, bh);
        header.bounds(h.x(), h.y(), Math.max(0f, right - gw - UiTheme.S4 - h.x()), h.h());
        float nameH = UiText.lineHeight(TextRole.TITLE);
        renameField.bounds(h.x(), h.y(), Math.min(240f, header.fw()), Math.min(h.h() - 10f, UiTheme.H_LG));
        EntrySummary s = summary();
        float idW = UiText.width(Component.literal(id == null ? "" : id), TextRole.CAPTION);
        copyId.bounds(h.x() + idW + UiTheme.S2, h.y() + nameH + 1f, 12f, 12f);
        generate.square(0f);
        if (advHead()) {
            // 标题条 (0, 3) 起 20 高：「…」14 见方离条尾 3，复选 14 在它左边 2，字到复选左 6 为止
            float by = h.y() + 6f;
            float mx = h.right() - 3f - 14f;
            menu.bounds(mx, by, 14f, 14f);
            generate.setMessage(Component.empty());
            generate.square(14f);
            generate.bounds(mx - 2f - 14f, by, 14f, 14f);
            header.bounds(h.x(), h.y(), Math.max(0f, mx - 2f - 14f - 6f - h.x()), h.h());
            renameField.bounds(h.x() + 28f, h.y() + 3f, Math.max(0f, header.fw() - 28f), 20f);
        } else if (advBarHead()) {
            // 并进工具条的一行：复选、「…」都是 20 见方，彼此和名称、ID 之间隔 4（同工具条）
            float by = h.y() + (float) Math.floor((h.h() - 20f) / 2f);
            menu.bounds(h.right() - 20f, by, 20f, 20f);
            generate.setMessage(Component.empty());
            generate.square(20f);
            generate.bounds(h.right() - 44f, by, 20f, 20f);
            header.bounds(h.x(), h.y(), Math.max(0f, h.right() - 48f - h.x()), h.h());
            renameField.bounds(h.x(), by, header.fw(), 20f);
        }
        placeBookHeader();
        Rect p = l.preview();
        if (book() || Ui.skin().plainControls()) {
            // 图版的框和方格由底下画，模型画在框里面
            preview.bounds(p.x() + 1f, p.y() + 1f, Math.max(0f, p.w() - 2f), Math.max(0f, p.h() - 2f));
        } else {
            preview.bounds(p.x(), p.y(), p.w(), p.h());
        }
        previewBar.bounds(p.x(), p.y(), p.w(), p.h());
        collapse.bounds(p.right() - 18f, p.bottom() - 18f, 14f, 14f);
        Rect pr = l.params();
        tabs.bounds(pr.x(), pr.y(), pr.w(), 20f);
        // 应用条收起时那一条空着，参数区往下伸进去；应用条滑出时盖在参数区上面，滑完再缩回来
        float spare = (1f - applyBar.shownFraction()) * Math.max(0f, l.applyBar().bottom() - pr.bottom());
        // 应用条落在页内容里面的版式（经典菜单简易模式）：条滑出时页内容底让到条上面，不然盖住最后一行
        Rect abr = l.applyBar();
        if (!abr.isEmpty() && abr.y() < pr.bottom()) {
            spare -= applyBar.shownFraction() * (pr.bottom() - abr.y() + 2f);
        }
        scroll.bounds(pr.x(), pr.y() + 22f, pr.w(), Math.max(0f, pr.h() - 22f + spare));
        Rect tr = l.tabs();
        if (!tr.isEmpty()) {
            // 版式单给了页签那一排（经典菜单在页内容上面、窄窗口在标题下）：params 整块都是页内容
            tabs.bounds(tr.x(), tr.y(), tr.w(), tr.h());
            scroll.bounds(pr.x(), pr.y(), pr.w(), Math.max(0f, pr.h() + spare));
            if (previewInPage() && classicPreviewShown()) {
                float top = p.bottom() + 4f - pr.y();
                scroll.bounds(pr.x(), pr.y() + top, pr.w(), Math.max(0f, pr.h() - top + spare));
            }
        }
        Rect pt = l.previewTools();
        previewTools.bounds(pt.x(), pt.y(), pt.w(), pt.h());
        // 进度主题的工具条排在预览框里右边那一列
        advTools.place(p);
        bookTools.bounds(pt.x(), pt.y(), pt.w(), pt.h());
        bookInfo.bounds(pt.x(), pt.bottom() + BOOK_INFO_GAP, pt.w(), BOOK_INFO_H);
        Rect sm = l.summary();
        summaryBox.bounds(sm.x(), sm.y(), sm.w(), sm.h());
        Rect ab = l.applyBar();
        applyBar.bounds(ab.x(), ab.y(), ab.w(), ab.h());
        placeholder.bounds(fx(), fy(), fw(), fh());
        if (s == null && id == null) {
            placeholder.bounds(fx(), fy(), fw(), fh());
        }
    }

    @Override
    protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
        if (id == null) {
            return;
        }
        LibraryLayout l = layout;
        Rect pr = l.params();
        try (UiBatch b = UiBatch.begin(g)) {
            // 参数栏：面板底，连着下面的应用条
            float top = pr.y() - 2f;
            Ui.paint(b, Part.PANEL, PartState.NORMAL, pr.x() - 2f, top, pr.w() + 4f, l.applyBar().bottom() - top);
        }
    }

    /** 版式把详情头并进了工具条（进度主题的单栏详情）时，名称和 ID 写在窗口框上，取窗口框上的字色。 */
    private pers.roinflam.structworkshop.client.ui.theme.Surface headerSurface() {
        LibraryLayout l = layout;
        Rect hr = l.header();
        Rect tb = l.topBar();
        boolean onBar = l.singleColumn() && !hr.isEmpty() && !tb.isEmpty() && hr.y() < tb.bottom()
                && hr.bottom() > tb.y();
        return onBar ? pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME
                : pers.roinflam.structworkshop.client.ui.theme.Surface.BASE;
    }

    /** 节画成标题条 + 说明框的主题：内容左右留 6，顶上看第一项是不是节标题。 */
    private static void syncSectionPadding(SwPanel p) {
        if (Ui.skin().sectionBars()) {
            p.padding(AdvancementSections.SIDE, AdvancementSections.topPadding(p));
        }
    }

    /** 进度主题的详情头单独一行（不是并进工具条的单栏详情）：画成进度标题条。 */
    private boolean advHead() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin
                && !layout.header().isEmpty() && headerSurface() == pers.roinflam.structworkshop.client.ui.theme.Surface.BASE;
    }

    /** 进度主题单栏的详情：详情头并进工具条，照原型一行写名称（左）和 ID（靠右），不带铅笔和复制钮。 */
    private boolean advBarHead() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin
                && !layout.header().isEmpty() && headerSurface() == pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME;
    }

    /** 经典菜单单栏的详情：窗口标题写结构名，头里只写 ID（原型窄窗口）。 */
    private boolean classicNarrowHead() {
        return Ui.skin().plainControls() && layout.singleColumn() && !book();
    }

    private void paintHeader(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        EntrySummary s = summary();
        StructureEntry wk = working();
        String name = wk != null ? wk.meta().name() : s != null ? s.name() : id;
        boolean nameDirty = false;
        Draft d = draft();
        if (d != null && wk != null) {
            nameDirty = !d.base().meta().name().equals(wk.meta().name());
        }
        if (advHead()) {
            boolean on = s != null ? s.enabled() : wk != null && wk.enabled();
            AdvancementRows.detailHeader(g, s, id == null ? "" : id, renaming || name == null ? "" : name, nameDirty,
                    on, x, y, x + w, layout.header().w());
            return;
        }
        if (advBarHead()) {
            try (UiBatch b = UiBatch.begin(g)) {
                int col = Ui.text(Tone.TITLE, pers.roinflam.structworkshop.client.ui.theme.Surface.CHROME);
                float ty = UiText.centerY((float) Math.floor(y), h, TextRole.BODY);
                Component idc = Component.literal(id == null ? "" : id);
                // ID 最宽 96，长了截短
                float iw = Math.min(UiText.width(idc, TextRole.BODY), 96f);
                float ix = (float) Math.floor(x + w - iw);
                b.textEllipsized(idc, ix, ty, iw, TextRole.BODY, col);
                if (!renaming) {
                    float room = Math.max(0f, ix - 4f - x);
                    b.textEllipsized(Component.literal(name == null ? "" : name), (float) Math.floor(x), ty, room,
                            TextRole.BODY, col);
                    if (nameDirty) {
                        b.quad(x - 3f, ty + 3f, x - 1f, ty + 5f, Ui.palette().issueWarn());
                    }
                }
            }
            return;
        }
        if (classicNarrowHead()) {
            if (renaming) {
                return;
            }
            // 经典菜单单栏：结构名写在窗口标题上，头里只剩灰字 ID，竖直居中（字形高 8）
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(Component.literal(id == null ? "" : id), (float) Math.floor(x),
                        (float) Math.floor(y + (h - 8f) / 2f), w, TextRole.BODY, Ui.text(Tone.SECONDARY, headerSurface()));
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            float nameW = 0f;
            if (!renaming) {
                Component n = Component.literal(name == null ? "" : name);
                nameW = Math.min(w - 40f, UiText.width(n, TextRole.TITLE));
                // 图册的名字比行顶低 1，和原型的字顶对齐
                b.textEllipsized(n, x, book() ? y + 1f : y, w - 40f, TextRole.TITLE, Ui.text(Tone.TITLE, headerSurface()));
                if (nameDirty) {
                    UiDecor.dot(b, x + nameW + 4f, y + 3f, 2f, Ui.palette().issueWarn());
                }
                if (canEdit() && book()) {
                    float px = (float) Math.ceil(x + nameW) + BOOK_PEN_GAP;
                    boolean overPen = hov && mx >= px && mx < px + BOOK_PEN && my < y + BOOK_LINE;
                    pers.roinflam.structworkshop.client.ui.theme.BookSkin.pen(b, px, y + BOOK_PEN_Y,
                            Ui.text(overPen ? Tone.LINK_HOVER : Tone.LINK));
                } else if (canEdit()) {
                    boolean overPen = hov && mx >= x + nameW + 8f && mx < x + nameW + 20f
                            && my < y + UiText.lineHeight(TextRole.TITLE);
                    b.icon(UiIcon.EDIT, x + nameW + 8f, y + (UiText.glyphHeight(TextRole.TITLE) - UiTheme.ICON) / 2f,
                            UiTheme.ICON, Ui.text(overPen ? Tone.LINK_HOVER : Tone.HINT));
                }
            }
            float idY = y + UiText.lineHeight(TextRole.TITLE) + (Ui.skin().plainControls() ? 2f : 1f);
            if (book()) {
                b.text(Names.t("book.detail.id", id == null ? "" : id), x, y + BOOK_LINE + 1f, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            } else {
                b.text(Component.literal(id == null ? "" : id), x, idY, TextRole.CAPTION,
                        Ui.text(Tone.HINT, headerSurface()));
            }
            if (!canEdit() && working() != null) {
                float idW = UiText.width(Component.literal(id), TextRole.CAPTION) + 20f;
                Component ro = Names.t("detail.readonly");
                float bw = UiDecor.badgeWidth(ro) + UiTheme.ICON_SMALL + 2f;
                float bx = x + idW;
                Ui.paint(b, Part.BADGE, PartState.NORMAL, bx, idY - 1f, bw, UiDecor.badgeHeight());
                int fg = Ui.text(Tone.SECONDARY);
                b.icon(UiIcon.LOCK, bx + UiTheme.S2, idY + 1f, UiTheme.ICON_SMALL, fg);
                b.text(ro, bx + UiTheme.S2 + UiTheme.ICON_SMALL + 2f, UiText.centerY(idY - 1f, UiDecor.badgeHeight(),
                        TextRole.CAPTION), TextRole.CAPTION, fg);
            }
        }
    }

    /** 名称旁铅笔的点击（详情头是 Paint，点击在这里判位置）。 */
    boolean clickHeader(double mx, double my) {
        if (id == null || renaming || !canEdit()) {
            return false;
        }
        StructureEntry wk = working();
        if (wk == null) {
            return false;
        }
        if (advHead() || advBarHead()) {
            // 进度标题条没有铅笔，双击名称改名
            float off = advBarHead() ? 0f : AdvancementRows.HEAD_NAME_X;
            float top = advBarHead() ? 0f : 3f;
            float nx = header.fx() + off;
            float nw = Math.min(header.fw() - off, UiText.width(Component.literal(wk.meta().name()), TextRole.BODY));
            if (my < header.fy() + top || my >= header.fy() + top + 20f || mx < nx || mx >= nx + nw) {
                return false;
            }
            long now = System.currentTimeMillis();
            boolean dbl = now - lastNameClick < 400L;
            lastNameClick = now;
            if (dbl) {
                beginRename();
            }
            return dbl;
        }
        if (classicNarrowHead()) {
            // 头里没有名字和铅笔，改名走「…」菜单
            return false;
        }
        float nameW = Math.min(header.fw() - 40f, UiText.width(Component.literal(wk.meta().name()), TextRole.TITLE));
        float x = header.fx();
        float y = header.fy();
        if (my < y || my >= y + UiText.lineHeight(TextRole.TITLE)) {
            return false;
        }
        boolean onPen = book() ? mx >= Math.ceil(x + nameW) + BOOK_PEN_GAP - 1f
                && mx < Math.ceil(x + nameW) + BOOK_PEN_GAP + BOOK_PEN + 1f
                : mx >= x + nameW + 6f && mx < x + nameW + 22f;
        if (onPen) {
            beginRename();
            return true;
        }
        // 双击名称也能改名
        long now = System.currentTimeMillis();
        boolean dbl = mx >= x && mx < x + nameW && now - lastNameClick < 400L;
        lastNameClick = now;
        if (dbl) {
            beginRename();
            return true;
        }
        return false;
    }

    private void paintPreviewBar(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            UiDecor.blueprint(b, x, y, w, h, UiTheme.R_MD);
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.icon(UiIcon.CHEVRON_DOWN, x + UiTheme.S4, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON,
                    hov ? UiTheme.accentHover() : UiTheme.BLUEPRINT_INK);
            EntrySummary s = summary();
            Component t = s == null ? Names.t("detail.preview_collapsed")
                    : Names.t("detail.preview_collapsed_size", s.size().getX(), s.size().getY(), s.size().getZ());
            b.text(t, x + UiTheme.S4 + UiTheme.ICON + UiTheme.S3, UiText.centerY(y, h, TextRole.CAPTION),
                    TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
        }
    }

    /** 经典菜单：预览下两行四个数，两列各占一半，灰字标签后空 4 写白字数值，行距 10。 */
    private static void paintClassicStats(GuiGraphics g, float x0, float y0, float w, StructureEntry.TemplateInfo t) {
        Component[] labels = {Names.t("overview.stat.size"), Names.t("overview.stat.blocks"),
                Names.t("overview.stat.block_entities"), Names.t("overview.stat.entities")};
        String[] values = {t.size().getX() + "×" + t.size().getY() + "×" + t.size().getZ(), Names.grouped(t.blocks()),
                Names.grouped(t.blockEntities()), Names.grouped(t.entities())};
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float colW = (float) Math.floor(w / 2f);
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < 4; i++) {
                float cx = x + (i % 2) * colW;
                float cy = y + (i / 2) * 10f;
                float lw = UiText.width(labels[i], TextRole.BODY);
                b.text(labels[i], cx, cy, TextRole.BODY, Ui.text(Tone.SECONDARY));
                b.textEllipsized(Component.literal(values[i]), cx + lw + 4f, cy, Math.max(0f, colW - lw - 8f),
                        TextRole.BODY, Ui.text(Tone.PRIMARY));
            }
        }
    }

    private void paintSummary(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry wk = working();
        if (wk == null) {
            return;
        }
        if (Ui.skin().plainControls()) {
            paintClassicStats(g, x, y, w, wk.template());
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.PANEL, PartState.NORMAL, x, y, w, h);
            float capY = y + UiTheme.S4 - 1f;
            // 方块按小字字形高居中，同 OverviewTab.paintSummary
            float mark = UiDecor.SECTION_MARK;
            UiDecor.sectionMark(b, x + UiTheme.S5, capY + (UiText.glyphHeight(TextRole.CAPTION) - mark) / 2f, mark);
            b.text(Names.t("overview.summary.title"), x + UiTheme.S5 + UiDecor.sectionMarkAdvance(), capY, TextRole.CAPTION,
                    Ui.text(Tone.HINT));
            float ty = y + UiTheme.S4 + UiText.lineHeight(TextRole.CAPTION) + 2f;
            var lines = UiText.wrap(SummaryText.sentence(wk), w - 2 * UiTheme.S5, TextRole.BODY);
            int max = Math.max(1, (int) ((y + h - ty - 2f) / UiText.lineHeight(TextRole.BODY)));
            b.lines(lines.size() > max ? lines.subList(0, max) : lines, x + UiTheme.S5, ty, TextRole.BODY,
                    Ui.text(Tone.PRIMARY));
        }
    }

    /** 工坊没选结构时：16 的图标、次字色的一句、下面一行小字指向顶栏的新建和导入，三样作为一块整体上下居中。 */
    private static void paintPickHint(UiBatch b, Component t, float x, float y, float w, float h) {
        Component more = Names.t("detail.pick_more");
        float icon = 16f;
        float gap = UiTheme.S3;
        float bodyH = UiText.lineHeight(TextRole.BODY);
        float capH = UiText.lineHeight(TextRole.CAPTION);
        float top = (float) Math.floor(y + (h - (icon + gap + bodyH + UiTheme.S2 + capH)) / 2f);
        b.icon(UiIcon.CHEVRON_LEFT, (float) Math.floor(x + (w - icon) / 2f), top, icon, Ui.text(Tone.HINT));
        float ty = top + icon + gap;
        b.text(t, (float) Math.floor(x + (w - UiText.width(t, TextRole.BODY)) / 2f), ty, TextRole.BODY,
                Ui.text(Tone.SECONDARY));
        float cw = Math.min(UiText.width(more, TextRole.CAPTION), w - 2 * UiTheme.S4);
        b.textEllipsized(more, (float) Math.floor(x + (w - cw) / 2f), ty + bodyH + UiTheme.S2, cw, TextRole.CAPTION,
                Ui.text(Tone.HINT));
    }

    private void paintPlaceholder(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        try (UiBatch b = UiBatch.begin(g)) {
            if (id == null) {
                Component t = Names.t("detail.pick");
                if (Ui.skin().id() == pers.roinflam.structworkshop.client.ui.theme.UiThemeId.WORKSHOP) {
                    paintPickHint(b, t, x, y, w, h);
                    return;
                }
                b.text(t, x + (w - UiText.width(t, TextRole.BODY)) / 2f, y + h / 2f - 4f, TextRole.BODY,
                        UiTheme.TEXT_TERTIARY);
                return;
            }
            Detail d = detail();
            Rect pr = layout.params();
            if (d == null) {
                Component t = Names.t("detail.loading");
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.text(t, pr.x() + (pr.w() - UiText.width(t, TextRole.BODY)) / 2f, pr.y() + 60f, TextRole.BODY,
                        UiTheme.TEXT_TERTIARY);
            } else if (d.entry() == null || d.parseError() != null) {
                Component t = Names.t("detail.broken", d.parseError() == null ? "" : d.parseError());
                b.lines(UiText.wrap(t, pr.w() - 16f, TextRole.BODY), pr.x() + 8f, pr.y() + 40f, TextRole.BODY,
                        UiTheme.DANGER_TEXT);
            }
        }
        if (id != null && detail() == null) {
            Rect pr = layout.params();
            UiDraw.spinner(g, pr.x() + pr.w() / 2f, pr.y() + 40f, 7f, UiTheme.accent());
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && header.visible && header.contains(mx, my) && clickHeader(mx, my)) {
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /** 给 GameTest 外的调用方用：当前用的工具提示。 */
    static SwTooltip tip(Component c) {
        return SwTooltip.of(c);
    }

    static Optional<StructureEntry> parse(String json) {
        try {
            return Optional.of(EntryCodecs.readJson(json).entry());
        } catch (EntryFormatException | RuntimeException e) {
            return Optional.empty();
        }
    }
}
