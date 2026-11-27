package pers.roinflam.structworkshop.client.ui.screen;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.preview.PreviewSource;
import pers.roinflam.structworkshop.client.preview.StructurePreview;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScrollView;
import pers.roinflam.structworkshop.client.ui.kit.SwTabs;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDraft;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.c2s.C2SNativePreview;
import pers.roinflam.structworkshop.net.s2c.S2CNativeEditResult;

/**
 * 游戏内结构的详情，照 {@link DetailPanel} 简化：详情头（名字、ID、模组、生成开关、「…」）、并排时的预览、
 * 结构的三个页签（统一设置不分页）、应用条。页内容按页签各由一个 build 方法建。
 */
final class NativeDetailPanel extends Box {
    static final int TAB_GEN = 0, TAB_SPREAD = 1, TAB_CONTENT = 2;
    private static final float BOOK_LINE = 10f, BOOK_MENU_GAP = 6f;
    /** 结构详情停在哪个页签，换结构、关了再开都记着。 */
    private static int tabPref;

    private final StructureLibraryScreen screen;
    private final NativeSourceView view;
    private final NativeClientState st = NativeClientState.get();
    private final LibraryLayout layout;

    private final Paint header;
    private final SwIconButton copyId;
    private final SwToggle generate;
    private final SwCheckbox enableBox;
    private final SwIconButton menu;
    private final StructurePreview preview;
    private final SwTabs tabs;
    private final SwPanel content;
    private final SwScrollView scroll;
    private final NativeApplyBar applyBar;
    private final Paint placeholder;

    @Nullable
    private String rowKey;
    @Nullable
    private ResourceLocation spreadSet;
    /** 当前页是按什么建的；变了就整页重建。 */
    @Nullable
    private String builtFor;
    private final List<NativeParamRows> pageRows = new ArrayList<>();
    private final Map<Key, List<FieldError>> serverErrors = new HashMap<>();
    private int applying;
    // 同一页整页重建（应用后、换主题、整个界面重排换了面板对象）回到原来的滚动位置。
    // 重建出来一时比原来短（详情还在取）就先记着 scrollWant，够长了再滚过去，期间用户自己滚了就作废
    @Nullable
    private static String keptPage;
    private static float keptScroll;
    @Nullable
    private String scrollPage;
    private float scrollWant = -1f;
    private float scrollSet;
    private boolean restoreScroll;

    NativeDetailPanel(StructureLibraryScreen screen, NativeSourceView view, LibraryLayout layout) {
        this.screen = screen;
        this.view = view;
        this.layout = layout;
        header = add(Paint.fixed(LibraryLayout.HEADER_H, this::paintHeader));
        copyId = add(new SwIconButton(UiIcon.COPY, Names.t("native.menu.copy_id"), this::copyId));
        copyId.size(SwButton.Size.SM);
        generate = add(new SwToggle(Names.t("native.header.enabled"), false, this::setEnabled));
        enableBox = add(new SwCheckbox(Names.t("native.header.enabled"), false, this::setEnabled));
        menu = add(new SwIconButton(UiIcon.MORE, Names.t("detail.menu"), this::openMenu));
        preview = add(new StructurePreview());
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
        };
        scroll = add(new SwScrollView(content));
        applyBar = add(new NativeApplyBar(this));
        placeholder = add(Paint.fixed(10f, this::paintPlaceholder));
    }

    private static void syncSectionPadding(SwPanel p) {
        if (Ui.skin().sectionBars()) {
            p.padding(AdvancementSections.SIDE, AdvancementSections.topPadding(p));
        }
    }

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    // 状态

    StructureLibraryScreen libScreen() {
        return screen;
    }

    NativeSourceView view() {
        return view;
    }

    @Nullable
    String rowKey() {
        return rowKey;
    }

    boolean isGlobal() {
        return NativeQuery.GLOBAL_ROW.equals(rowKey);
    }

    @Nullable
    NativeStructureSummary structure() {
        ResourceLocation id = rowKey == null ? null : NativeQuery.structureOf(rowKey);
        return id == null ? null : st.structure(id);
    }

    @Nullable
    OrphanInfo orphan() {
        return view.orphan(rowKey);
    }

    @Nullable
    Key key() {
        return NativeSourceView.keyOf(rowKey);
    }

    /** 这页涉及的几份记录：结构自己 + 它所在的各个集（生成页的权重、分布页都写在集上）；统一设置只有它自己。 */
    List<Key> keys() {
        List<Key> out = new ArrayList<>();
        Key k = key();
        if (k == null) {
            return out;
        }
        out.add(k);
        NativeStructureSummary s = structure();
        if (s != null) {
            for (ResourceLocation set : s.sets()) {
                out.add(new Key(NativeKind.SET, set));
            }
            // 内容页改权重、移出放回写在各个模板池的记录上
            out.addAll(NativeContentTab.poolKeys(s.id()));
        }
        return out;
    }

    boolean dirty() {
        for (Key k : keys()) {
            NativeDraft d = st.draft(k);
            if (d != null && d.dirty()) {
                return true;
            }
        }
        return false;
    }

    int dirtyCount() {
        int n = 0;
        for (Key k : keys()) {
            NativeDraft d = st.draft(k);
            if (d != null) {
                n += d.count();
            }
        }
        return n;
    }

    boolean applying() {
        return applying > 0;
    }

    boolean canEdit() {
        return ClientSession.can(isGlobal() ? Perm.ADMIN : Perm.EDIT) && st.available();
    }

    List<FieldError> serverErrors(Key k, String path) {
        List<FieldError> all = serverErrors.get(k);
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        List<FieldError> out = new ArrayList<>();
        for (FieldError e : all) {
            if (path.equals(e.path())) {
                out.add(e);
            }
        }
        return out;
    }

    /** 给页签用：建一组绑在 k 上的参数行，草稿变了面板会替它同步。 */
    NativeParamRows rows(Key k) {
        NativeParamRows r = new NativeParamRows(this, k);
        pageRows.add(r);
        return r;
    }

    void onDraftChanged(Key k) {
        for (NativeParamRows r : pageRows) {
            r.sync();
        }
        applyBar.refresh();
        view.markDirty();
    }

    /** 并排时预览占的区域（主屏在它下面画图纸底）；没放预览是 null。 */
    @Nullable
    Rect previewArea() {
        if (!preview.visible) {
            return null;
        }
        return previewRect();
    }

    private Rect previewRect() {
        Rect p = layout.preview();
        Rect sm = layout.summary();
        float bottom = sm.isEmpty() ? p.bottom() : Math.max(p.bottom(), sm.bottom());
        return new Rect(p.x(), p.y(), p.w(), bottom - p.y());
    }

    // 显示

    void show(@Nullable String key) {
        if (java.util.Objects.equals(key, rowKey)) {
            refresh();
            return;
        }
        rowKey = key;
        builtFor = null;
        serverErrors.clear();
        scrollWant = -1f;
        scroll.scrollTo(0f, false);
        refresh();
    }

    private String pageKey() {
        Key k = key();
        boolean has = k != null && st.detail(k) != null;
        return rowKey + "|" + (isGlobal() ? -1 : tabPref) + "|" + has + "|" + Ui.skin().id() + spreadPart();
    }

    /** 分布页按哪个集、集的详情到没到、摆放方式建，三者变了要整页重建。 */
    private String spreadPart() {
        if (isGlobal() || tabPref != TAB_SPREAD) {
            return "";
        }
        ResourceLocation set = spreadSet();
        if (set == null) {
            return "|-";
        }
        NativeDetail d = st.detail(new Key(NativeKind.SET, set));
        return "|" + set + "|" + (d == null ? "-" : d.placement().name());
    }

    void refresh() {
        boolean any = rowKey != null;
        boolean global = isGlobal();
        NativeStructureSummary s = structure();
        OrphanInfo o = orphan();
        boolean structure = s != null;
        boolean edit = canEdit();
        header.visible = any;
        copyId.visible = any && !global && !book() && !advHead() && !advBarHead();
        generate.visible = structure && !book();
        enableBox.visible = structure && book();
        menu.visible = structure || o != null;
        tabs.visible = structure;
        scroll.visible = any && (global || o != null || structure && st.detail(key()) != null);
        applyBar.visible = any && o == null;
        placeholder.visible = !scroll.visible;
        preview.visible = structure && layout.sideBySide() && !layout.preview().isEmpty();
        if (preview.visible) {
            syncPreview(s);
        }
        if (structure) {
            generate.enabled(edit);
            generate.setValue(s.enabled(), false);
            enableBox.enabled(edit);
            enableBox.setValue(s.enabled(), false);
            tabs.setLabels(List.of(Names.t("native.tab.gen"), Names.t("native.tab.spread"),
                    Names.t("native.tab.content")));
            // 进度主题窄屏时页签收成一列只画图标，不给就是三个空方块
            tabs.setIcons(List.of("page.gen", "page.spread", "page.overview"));
            if (tabs.index() != tabPref) {
                tabs.setIndex(tabPref, false);
            }
        }
        boolean classic = Ui.skin().plainControls();
        if (classic) {
            content.padding(0f, 5f);
        } else {
            content.padding(book() ? 0f : UiTheme.S4);
        }
        content.gap(book() ? 4f : classic ? 6f : Ui.skin().sectionBars() ? 4f : UiTheme.S4);
        syncSectionPadding(content);
        String pk = pageKey();
        if (!pk.equals(builtFor) && scroll.visible) {
            builtFor = pk;
            rebuildPage();
        } else {
            for (NativeParamRows r : pageRows) {
                r.sync();
            }
        }
        applyBar.refresh();
        layout();
        if (restoreScroll) {
            // 等 layout 定了滚动区的高再夹范围
            restoreScroll = false;
            applyScroll();
        }
    }

    private String scrollPageId() {
        boolean spread = !isGlobal() && tabPref == TAB_SPREAD;
        return rowKey + "|" + (isGlobal() ? -1 : tabPref) + "|" + (spread ? spreadSet() : "");
    }

    private void applyScroll() {
        if (scrollWant < 0f) {
            return;
        }
        scroll.scrollTo(scrollWant, false);
        scrollSet = scroll.scroll();
        if (scrollSet >= scrollWant - 0.5f) {
            scrollWant = -1f;
        }
    }

    /** 「换一种」点过几次，按结构记；关掉界面再开还接着用。 */
    private static final Map<ResourceLocation, Integer> VARIANTS = new HashMap<>();

    /**
     * 整座替换了的看替换者；内容页选中一个模板时看那个模板（已拿进库的看库条目）；
     * 别的情况由服务端现算整座结构的一种生成结果（设计 17.19）。
     */
    private void syncPreview(NativeStructureSummary s) {
        preview.setEmptyText(Names.t("native.preview.empty"));
        String replaced = s.replacedBy();
        if (!replaced.isEmpty()) {
            EntrySummary e = LibraryClientState.get().summary(replaced);
            preview.setNote(null, null, null);
            preview.setSource(e == null ? null : PreviewSource.ofEntry(e.id(), e.hash()));
            return;
        }
        long rev = NativeClientState.get().revision();
        ResourceLocation tpl = tabPref == TAB_CONTENT ? NativeContentTab.selectedTemplate(s.id()) : null;
        if (tpl != null) {
            String adopted = NativeContentTab.selectedEntry(s.id());
            EntrySummary e = adopted.isEmpty() ? null : LibraryClientState.get().summary(adopted);
            preview.setNote(null, null, null);
            preview.setSource(e != null ? PreviewSource.ofEntry(e.id(), e.hash())
                    : PreviewSource.ofNative(s.id(), tpl, 0, rev));
            return;
        }
        ResourceLocation id = s.id();
        int variant = VARIANTS.getOrDefault(id, 0);
        preview.setNote(Names.t("native.preview.note"), Names.t("native.preview.another"), () -> {
            VARIANTS.put(id, (VARIANTS.getOrDefault(id, 0) + 1) % (C2SNativePreview.MAX_VARIANT + 1));
            NativeStructureSummary now = structure();
            if (now != null && now.id().equals(id) && preview.visible) {
                syncPreview(now);
            }
        });
        preview.setSource(PreviewSource.ofNative(id, null, variant, rev));
    }

    private void rebuildPage() {
        String page = scrollPageId();
        float want;
        if (page.equals(scrollPage)) {
            want = scrollWant >= 0f ? scrollWant : scroll.scroll();
        } else if (scrollPage == null && page.equals(keptPage)) {
            want = keptScroll;
        } else {
            want = 0f;
        }
        scrollPage = page;
        keptPage = null;
        content.clear();
        pageRows.clear();
        if (isGlobal()) {
            buildGlobalPage(content);
        } else if (orphan() != null) {
            buildOrphanPage(content, orphan());
        } else if (tabPref == TAB_GEN) {
            buildGenTab(content);
        } else if (tabPref == TAB_SPREAD) {
            buildSpreadTab(content);
        } else {
            buildContentTab(content);
        }
        for (NativeParamRows r : pageRows) {
            r.sync();
        }
        scrollWant = want;
        scroll.scrollTo(0f, false);
        restoreScroll = want > 0f;
        if (!restoreScroll) {
            scrollWant = -1f;
        }
    }

    // 各页的内容：生成、分布由后面的批换成 NativeGenTab / NativeSpreadTab，内容页换成 NativeContentTab

    private void buildGenTab(SwPanel p) {
        NativeStructureSummary s = structure();
        if (s != null) {
            new NativeGenTab(this, s).build(p);
        }
    }

    private void buildSpreadTab(SwPanel p) {
        NativeStructureSummary s = structure();
        if (s != null) {
            new NativeSpreadTab(this, s).build(p);
        }
    }

    /** 分布页正在看的结构集：选过的还在这个结构的集里就用它，否则第一个；不在集里是 null。 */
    @Nullable
    ResourceLocation spreadSet() {
        NativeStructureSummary s = structure();
        if (s == null || s.sets().isEmpty()) {
            return null;
        }
        return spreadSet != null && s.sets().contains(spreadSet) ? spreadSet : s.sets().get(0);
    }

    void spreadSet(ResourceLocation set) {
        spreadSet = set;
        refresh();
    }

    private void buildContentTab(SwPanel p) {
        NativeStructureSummary s = structure();
        if (s != null) {
            new NativeContentTab(this, s).build(p);
        }
    }

    private void buildGlobalPage(SwPanel p) {
        new NativeSettingsPage(this).build(p);
    }

    private void buildOrphanPage(SwPanel p, OrphanInfo o) {
        Component kind = Names.t("native.kind." + o.kind().name().toLowerCase(Locale.ROOT));
        p.add(new SwLabel(Names.t("native.orphan.body", kind)).color(Tone.SECONDARY));
        SwButton del = p.add(new SwButton(Names.t("native.orphan.delete"), SwButton.Style.SECONDARY,
                () -> st.action(NativeAction.DELETE_ORPHAN, o.kind(), List.of(o.id()), "", false,
                        r -> view.report(r, true))).icon(UiIcon.TRASH));
        del.enabled(ClientSession.can(Perm.EDIT) && st.available());
    }

    private void onTab(int index) {
        if (index == tabPref) {
            return;
        }
        tabPref = index;
        refresh();
    }

    void tick() {
        applyBar.refresh();
        if (scrollWant >= 0f && !restoreScroll) {
            if (Math.abs(scroll.scroll() - scrollSet) > 0.5f) {
                scrollWant = -1f;
            } else if (scroll.maxScroll() >= scrollWant - 0.5f) {
                applyScroll();
            }
        }
    }

    void close() {
        keptPage = scrollPage;
        keptScroll = scrollWant >= 0f ? scrollWant : scroll.scroll();
    }

    // 详情头的操作

    private void setEnabled(boolean on) {
        NativeStructureSummary s = structure();
        if (s != null) {
            view.setEnabled(List.of(s.id()), on);
        }
    }

    private void copyId() {
        String id = view.selectedFullId();
        if (id != null) {
            Minecraft.getInstance().keyboardHandler.setClipboard(id);
            screen.toasts().show(ToastKind.INFO, Names.t("toast.copied", id));
        }
    }

    private void openMenu() {
        List<MenuPopover.Item> items = new ArrayList<>();
        NativeStructureSummary s = structure();
        if (s != null) {
            List<ResourceLocation> ids = List.of(s.id());
            items.add(MenuPopover.Item.of(Names.t("native.menu.reset"), UiIcon.REFRESH,
                    () -> view.resetStructures(ids)).disabled(!canEdit(), Names.t("library.need_edit")));
            items.add(MenuPopover.Item.of(Names.t("native.menu.locate"), UiIcon.SEARCH,
                    () -> st.action(NativeAction.LOCATE, NativeKind.STRUCTURE, ids, "", false,
                            r -> view.report(r, true))));
            items.add(MenuPopover.Item.of(Names.t("native.menu.sample"), UiIcon.WAND,
                    () -> st.action(NativeAction.GENERATE_SAMPLE, NativeKind.STRUCTURE, ids, "", false,
                            r -> view.report(r, true))).disabled(!ClientSession.can(Perm.PLACE),
                    Names.t("native.need_place")));
        }
        items.add(MenuPopover.Item.of(Names.t("native.menu.copy_id"), UiIcon.COPY, this::copyId));
        screen.showPopover(new MenuPopover(menu, 200f, items));
    }

    // 应用

    void discard() {
        for (Key k : keys()) {
            NativeDraft d = st.draft(k);
            if (d != null) {
                d.discard();
            }
            serverErrors.remove(k);
        }
        onDraftChanged(key());
    }

    /** 依次提交这页各份有改动的草稿；全部成功才跑 after。force 为真时冲突也照写（「用我的覆盖」）。 */
    void apply(@Nullable Runnable after, boolean force) {
        List<Key> dirty = new ArrayList<>();
        for (Key k : keys()) {
            NativeDraft d = st.draft(k);
            if (d != null && d.dirty() && !d.submitting()) {
                if (!d.validate().isEmpty()) {
                    screen.toasts().show(ToastKind.WARN, Names.t("apply.has_errors"));
                    return;
                }
                dirty.add(k);
            }
        }
        if (dirty.isEmpty()) {
            if (after != null && !dirty()) {
                after.run();
            }
            return;
        }
        int[] left = {dirty.size()};
        int[] restart = {0};
        boolean[] ok = {true};
        Runnable finish = () -> {
            if (--left[0] > 0) {
                return;
            }
            if (dirty.stream().anyMatch(k -> k.kind() == NativeKind.POOL)) {
                // 模板清单里的权重和「已移出」是服务端叠好的，池改过就重取
                NativeStructureSummary cur = structure();
                if (cur != null) {
                    st.invalidateTemplates(cur.id());
                }
                // 回包不带池的新详情，只标了过期；不重取的话权重和「↺」一直按旧记录显示
                for (Key k : dirty) {
                    if (k.kind() == NativeKind.POOL) {
                        st.ensureDetail(k);
                    }
                }
            }
            if (ok[0]) {
                Component t = Names.t("native.applied");
                if (restart[0] > 0) {
                    t = Component.empty().append(t).append(" · ").append(Names.t("native.applied_restart", restart[0]));
                }
                screen.toasts().show(ToastKind.OK, t);
                if (after != null) {
                    after.run();
                }
            }
            refresh();
        };
        for (Key k : dirty) {
            applying++;
            boolean sent = st.submit(k, force, r -> {
                applying = Math.max(0, applying - 1);
                if (!onReply(k, r, after)) {
                    ok[0] = false;
                } else {
                    restart[0] += r.restartPaths().size();
                }
                finish.run();
            });
            if (!sent) {
                applying = Math.max(0, applying - 1);
                ok[0] = false;
                finish.run();
            }
        }
        applyBar.refresh();
    }

    /** 处理一条回包；成功返回 true。 */
    private boolean onReply(Key k, S2CNativeEditResult r, @Nullable Runnable after) {
        NativeEditStatus s = r.status();
        if (s == NativeEditStatus.OK || s == NativeEditStatus.MERGED) {
            serverErrors.remove(k);
            return true;
        }
        if (s == NativeEditStatus.CONFLICT) {
            openConflict(k, r, after);
            return false;
        }
        if (s == NativeEditStatus.INVALID) {
            serverErrors.put(k, List.copyOf(r.errors()));
            screen.toasts().show(ToastKind.WARN, Names.t("native.edit.invalid"));
            onDraftChanged(k);
            return false;
        }
        Component t = Names.t("native.edit." + s.name().toLowerCase(Locale.ROOT));
        if (s == NativeEditStatus.BUSY && !r.by().isEmpty()) {
            // 发不出去时 NativeClientState 把原因塞在 by 里
            t = Component.literal(r.by());
        }
        screen.toasts().show(ToastKind.WARN, t);
        return false;
    }

    private void openConflict(Key k, S2CNativeEditResult r, @Nullable Runnable after) {
        Component body;
        if (r.conflictPaths().isEmpty()) {
            body = Names.t("apply.conflict_unknown");
        } else {
            List<Component> names = new ArrayList<>();
            for (String p : r.conflictPaths()) {
                names.add(NativeParamRows.label(p));
            }
            String time = r.at() > 0 ? DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
                    .format(Instant.ofEpochMilli(r.at())) : "--:--";
            body = Names.t("apply.conflict_detail", r.by().isEmpty() ? Names.t("apply.someone")
                    : Component.literal(r.by()), time, Names.joined(names, 4));
        }
        ConfirmModal.openChoice(screen, Names.t("apply.conflict"), body,
                List.of(Names.t("apply.reload"), Names.t("apply.overwrite")), -1, choice -> {
                    NativeDraft d = st.draft(k);
                    NativeDetail det = st.detail(k);
                    if (choice == 0) {
                        if (d != null && det != null) {
                            d.reset(det);
                        } else if (d != null) {
                            d.discard();
                            st.requestDetail(k);
                        }
                        st.clearConflict(k);
                        onDraftChanged(k);
                    } else if (choice == 1) {
                        if (d != null && det != null) {
                            d.rebaseKeep(det);
                        }
                        st.clearConflict(k);
                        apply(after, true);
                    }
                });
    }

    // 排版

    private Surface headerSurface() {
        Rect hr = layout.header();
        Rect tb = layout.topBar();
        boolean onBar = layout.singleColumn() && !hr.isEmpty() && !tb.isEmpty() && hr.y() < tb.bottom()
                && hr.bottom() > tb.y();
        return onBar ? Surface.CHROME : Surface.BASE;
    }

    private boolean advHead() {
        return Ui.skin() instanceof AdvancementSkin && !layout.header().isEmpty() && headerSurface() == Surface.BASE;
    }

    private boolean advBarHead() {
        return Ui.skin() instanceof AdvancementSkin && !layout.header().isEmpty()
                && headerSurface() == Surface.CHROME;
    }

    @Override
    protected void layout() {
        LibraryLayout l = layout;
        Rect h = l.header();
        float bh = Ui.metrics().buttonH();
        float right = h.right();
        menu.text(null);
        generate.square(0f);
        if (menu.visible) {
            menu.bounds(right - bh, h.y() + (h.h() - bh) / 2f, bh, bh);
            right -= bh + UiTheme.S4;
        }
        if (Ui.skin().plainControls()) {
            right += menu.visible ? UiTheme.S4 - 4f : 0f;
            generate.setMessage(Names.t("native.header.enabled"));
        } else {
            generate.setMessage(h.w() < 360f ? Component.empty() : Names.t("native.header.enabled"));
        }
        float gw = generate.visible ? generate.preferredWidth() : 0f;
        generate.bounds(right - gw, h.y() + (h.h() - bh) / 2f, gw, bh);
        float headRight = generate.visible ? right - gw - UiTheme.S4 : right;
        header.bounds(h.x(), h.y(), Math.max(0f, headRight - h.x()), h.h());
        if (advHead()) {
            // 照库的详情头：「…」14 见方离条尾 3，开关 14 在它左边 2，字到开关左 6 为止
            float by = h.y() + 6f;
            float mx = h.right() - 3f - 14f;
            menu.bounds(mx, by, 14f, 14f);
            generate.setMessage(Component.empty());
            generate.square(14f);
            generate.bounds(mx - 2f - 14f, by, 14f, 14f);
            header.bounds(h.x(), h.y(), Math.max(0f, mx - 2f - 14f - 6f - h.x()), h.h());
        } else if (advBarHead()) {
            float by = h.y() + (float) Math.floor((h.h() - 20f) / 2f);
            menu.bounds(h.right() - 20f, by, 20f, 20f);
            generate.setMessage(Component.empty());
            generate.square(20f);
            generate.bounds(h.right() - 44f, by, 20f, 20f);
            header.bounds(h.x(), h.y(), Math.max(0f, h.right() - 48f - h.x()), h.h());
        } else if (book()) {
            // 图册：右上角是「在世界中生成」方框，「…」是名字后面的一段可点文字
            float bw = (float) Math.ceil(enableBox.preferredWidth());
            enableBox.bounds(h.right() - bw, h.y(), bw, BOOK_LINE);
            header.bounds(h.x(), h.y(), Math.max(0f, h.w() - bw - UiTheme.S4), h.h());
            String name = view.selectedName();
            float nameW = Math.min(header.fw() - 40f, UiText.width(Component.literal(name == null ? "" : name),
                    TextRole.TITLE));
            Component dots = Component.literal("…");
            menu.text(dots);
            menu.bounds((float) Math.ceil(h.x() + nameW) + BOOK_MENU_GAP, h.y(),
                    (float) Math.ceil(UiText.width(dots, TextRole.BODY)), BOOK_LINE);
        }
        String fullId = view.selectedFullId();
        // ID 长了会截短，复制图标跟着截短后的宽度走，不能压到右边的开关上
        float idW = Math.min(idMaxW(header.fw()),
                UiText.width(Component.literal(fullId == null ? "" : fullId), TextRole.CAPTION));
        float nameH = UiText.lineHeight(TextRole.TITLE);
        copyId.bounds(h.x() + idW + UiTheme.S2, h.y() + nameH + 1f, 12f, 12f);

        Rect pv = previewRect();
        preview.setPlain(book() || Ui.skin().plainControls());
        preview.setToolbar(false);
        if (book() || Ui.skin().plainControls()) {
            preview.bounds(pv.x() + 1f, pv.y() + 1f, Math.max(0f, pv.w() - 2f), Math.max(0f, pv.h() - 2f));
        } else {
            preview.bounds(pv.x(), pv.y(), pv.w(), pv.h());
        }

        Rect pr = params();
        float top = paramsTop();
        float bottom = pr.bottom();
        float spare = (1f - applyBar.shownFraction()) * Math.max(0f, l.applyBar().bottom() - pr.bottom());
        Rect abr = widen(l.applyBar());
        if (!abr.isEmpty() && abr.y() < pr.bottom()) {
            spare -= applyBar.shownFraction() * (pr.bottom() - abr.y() + 2f);
        }
        Rect tr = l.tabs();
        if (tabs.visible && tr.isEmpty()) {
            tabs.bounds(pr.x(), top, pr.w(), 20f);
            top += 22f;
        } else if (tabs.visible) {
            tabs.bounds(tr.x(), tr.y(), tr.w(), tr.h());
        }
        scroll.bounds(pr.x(), top, pr.w(), Math.max(0f, bottom - top + spare));
        applyBar.bounds(abr.x(), abr.y(), abr.w(), abr.h());
        placeholder.bounds(fx(), fy(), fw(), fh());
    }

    private float idMaxW(float headerW) {
        return Math.max(0f, headerW - (copyId.visible ? 12f + UiTheme.S2 : 0f));
    }

    // 统一设置、没找到的记录没有预览：并排版式下页内容占掉预览那一列，不留一块空
    private Rect params() {
        return widen(layout.params());
    }

    private Rect widen(Rect r) {
        Rect pv = layout.preview();
        // 图册的预览在另一页，跨书脊会压到装订线
        if (book() || preview.visible || !layout.sideBySide() || pv.isEmpty() || r.isEmpty() || pv.x() >= r.x()) {
            return r;
        }
        return new Rect(pv.x(), r.y(), r.right() - pv.x(), r.h());
    }

    /**
     * 参数区上沿：叠排版式不放预览，页内容从预览那块的顶上起。图册纸窄时小图版和详情头并排、
     * 页内容本来就在双线下面，再往上提会压住详情头。
     */
    private float paramsTop() {
        Rect pr = params();
        boolean merge = !layout.sideBySide() && !layout.preview().isEmpty() && !book();
        return merge ? Math.min(pr.y(), layout.preview().y()) : pr.y();
    }

    @Override
    protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
        if (rowKey == null) {
            return;
        }
        Rect pr = params();
        try (UiBatch b = UiBatch.begin(g)) {
            float top = paramsTop() - 2f;
            Ui.paint(b, Part.PANEL, PartState.NORMAL, pr.x() - 2f, top, pr.w() + 4f, layout.applyBar().bottom() - top);
        }
    }

    private void paintHeader(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        String name = isGlobal() ? Names.t("native.global").getString() : view.selectedName();
        if (name == null) {
            return;
        }
        String id = isGlobal() ? null : view.selectedFullId();
        Surface surf = headerSurface();
        try (UiBatch b = UiBatch.begin(g)) {
            if (advHead() || advBarHead()) {
                int col = Ui.text(Tone.TITLE, surf);
                float ty = advHead() ? (float) Math.floor(y) + 9f : UiText.centerY((float) Math.floor(y), h, TextRole.BODY);
                float tx = advHead() ? x + 6f : x;
                Component idc = Component.literal(id == null ? Names.t("native.global.sub").getString() : id);
                // ID 最宽 96，长了截短（同库的详情头）
                float iw = Math.min(UiText.width(idc, TextRole.BODY), 96f);
                float ix = (float) Math.floor(x + w - iw);
                b.textEllipsized(idc, ix, ty, iw, TextRole.BODY, Ui.text(Tone.SECONDARY, surf));
                b.textEllipsized(Component.literal(name), (float) Math.floor(tx), ty, Math.max(0f, ix - 4f - tx),
                        TextRole.BODY, col);
                return;
            }
            float nameW = Math.min(w, UiText.width(Component.literal(name), TextRole.TITLE));
            b.textEllipsized(Component.literal(name), x, book() ? y + 1f : y, book() ? w - 40f : w, TextRole.TITLE,
                    Ui.text(Tone.TITLE, surf));
            if (dirty()) {
                UiDecor.dot(b, x + nameW + 4f, y + 3f, 2f, Ui.palette().issueWarn());
            }
            float idY = y + UiText.lineHeight(TextRole.TITLE) + (Ui.skin().plainControls() ? 2f : 1f);
            if (id == null) {
                b.textEllipsized(Names.t("native.global.sub"), x, book() ? y + BOOK_LINE + 1f : idY, w,
                        book() ? TextRole.BODY : TextRole.CAPTION, Ui.text(Tone.HINT, surf));
                return;
            }
            float cx;
            if (book()) {
                Component t = Names.t("book.detail.id", id);
                b.textEllipsized(t, x, y + BOOK_LINE + 1f, w, TextRole.BODY, Ui.text(Tone.SECONDARY));
                cx = x + Math.min(w, UiText.width(t, TextRole.BODY)) + UiTheme.S2;
                idY = y + BOOK_LINE + 1f;
            } else {
                Component t = Component.literal(id);
                float iw = idMaxW(w);
                b.textEllipsized(t, x, idY, iw, TextRole.CAPTION, Ui.text(Tone.HINT, surf));
                cx = x + Math.min(iw, UiText.width(t, TextRole.CAPTION)) + UiTheme.S2
                        + (copyId.visible ? 12f + UiTheme.S2 : 0f);
            }
            // ID 后面依次：模组名徽标、只读徽标，放不下就不画
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl != null) {
                Component mod = Component.literal(st.label(rl.getNamespace()));
                float mw = UiDecor.badgeWidth(mod);
                if (cx + mw <= x + w) {
                    UiDecor.badgeNeutral(b, mod, cx, idY - 1f);
                    cx += mw + UiTheme.S2;
                }
            }
            if (!canEdit()) {
                Component ro = Names.t("detail.readonly");
                float bw = UiDecor.badgeWidth(ro) + UiTheme.ICON_SMALL + 2f;
                if (cx + bw <= x + w) {
                    Ui.paint(b, Part.BADGE, PartState.NORMAL, cx, idY - 1f, bw, UiDecor.badgeHeight());
                    int fg = Ui.text(Tone.SECONDARY);
                    b.icon(UiIcon.LOCK, cx + UiTheme.S2, idY + 1f, UiTheme.ICON_SMALL, fg);
                    b.text(ro, cx + UiTheme.S2 + UiTheme.ICON_SMALL + 2f, UiText.centerY(idY - 1f,
                            UiDecor.badgeHeight(), TextRole.CAPTION), TextRole.CAPTION, fg);
                }
            }
        }
    }

    private void paintPlaceholder(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        Component t = rowKey == null ? Names.t("detail.pick") : Names.t("detail.loading");
        Rect pr = params();
        float cy = rowKey == null ? y + h / 2f - 4f : pr.y() + 60f;
        float cx0 = rowKey == null ? x : pr.x();
        float cw = rowKey == null ? w : pr.w();
        try (UiBatch b = UiBatch.begin(g)) {
            float tw = Math.min(cw, UiText.width(t, TextRole.BODY));
            b.textEllipsized(t, (float) Math.floor(cx0 + (cw - tw) / 2f), cy, cw, TextRole.BODY, Ui.text(Tone.HINT));
        }
    }
}
