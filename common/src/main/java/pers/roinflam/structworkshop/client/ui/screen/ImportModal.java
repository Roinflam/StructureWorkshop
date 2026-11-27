package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapDraft;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView.Choice;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Fixed;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.data.ProbeItem;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;

/**
 * 导入框（设计 10.3、15.4，规格 7.3），也是库里结构的「处理缺失方块」框。
 *
 * <p>导入：列出服务端 import/ 里的 .nbt / .schem 和只读的 WorldEdit schematics，勾选后点「导入」先探测缺失方块；
 * 都没有就直接导，有就换成逐种处理的一屏（每种保留 / 换成 / 清空，默认取服务端记住的规则），点「导入」应用。
 * 处理库里的结构：打开就探测，接着同一屏，主按钮是「应用」。
 *
 * <p>探测和应用期间显示服务端发来的进度，「取消」让服务端跳过还没轮到的项（已经做完的不撤回）；关框也会取消。
 * 选择全存在 {@link RemapDraft} 里，界面不另存状态。
 */
final class ImportModal extends SwModal {
    private enum Phase { FILES, PROBING, REMAP, RESULT }

    private final StructureLibraryScreen parent;
    private final RemapSource source;
    @Nullable
    private final String preselect;
    /** 处理库里的结构时：结构 ID 和名称。 */
    @Nullable
    private final String entryId;
    private final String entryName;

    private Phase phase;
    private final Set<LookupEntry> picked = new LinkedHashSet<>();
    private SwList<LookupEntry> list;
    private SwButton primary;
    private SwLabel notice;

    /** 这一批的名字（文件名或结构 ID）、探测结果和草稿。 */
    private List<String> names = List.of();
    @Nullable
    private S2CRemapProbe probe;
    @Nullable
    private RemapDraft draft;
    private final List<RowWidget> rows = new ArrayList<>();
    private Component resultSummary = Component.empty();
    private List<Component> resultLines = List.of();

    /** 正在跑的探测 / 应用；token 每次发起或取消都加一，迟到的回调对不上就丢掉。 */
    private int req;
    private int token;
    private boolean running;
    private float progress;
    @Nullable
    private Component progressText;

    private ImportModal(StructureLibraryScreen parent, @Nullable String preselect) {
        super(Names.t("import.title"), 460f);
        // 图册：选文件那一步是 460 的选文件册子，往后（缺方块逐种处理、结果）是 372 的导入册子
        widthFor(UiThemeId.BOOK, 460f);
        this.parent = parent;
        this.source = RemapSource.IMPORT_FILES;
        this.preselect = preselect;
        this.entryId = null;
        this.entryName = "";
        this.phase = Phase.FILES;
    }

    private ImportModal(StructureLibraryScreen parent, String entryId, String entryName) {
        super(Names.t("remap.title_entry", entryName), 460f);
        widthFor(UiThemeId.BOOK, 372f);
        this.parent = parent;
        this.source = RemapSource.ENTRIES;
        this.preselect = null;
        this.entryId = entryId;
        this.entryName = entryName;
        this.phase = Phase.PROBING;
        this.names = List.of(entryId);
    }

    static void open(StructureLibraryScreen parent, @Nullable String preselect) {
        parent.pushModal(new ImportModal(parent, preselect));
    }

    /** 详情「…」→「处理缺失方块…」。 */
    static void openEntry(StructureLibraryScreen parent, String id, String name) {
        ImportModal m = new ImportModal(parent, id, name);
        parent.pushModal(m);
        m.startProbe();
    }

    /** 列表里显示的文件名（去掉 worldedit/ 前缀）。 */
    static String displayName(String id) {
        int i = id.lastIndexOf('/');
        return i < 0 ? id : id.substring(i + 1);
    }

    /** 1536 KB → 1.5 MB。 */
    static String size(int kb) {
        if (kb < 1024) {
            return kb + " KB";
        }
        return SummaryText.fmt1(kb / 1024.0) + " MB";
    }

    private boolean importing() {
        return source == RemapSource.IMPORT_FILES;
    }

    private String shown(String name) {
        return importing() ? displayName(name) : name.equals(entryId) ? entryName : name;
    }

    // ================================================================ 正文

    @Override
    protected void buildBody(SwPanel body) {
        notice = new SwLabel(Component.empty()).tone(SwLabel.Tone.WARNING).maxLines(4);
        notice.visible = false;
        rows.clear();
        body.gap(UiTheme.S4);
        switch (phase) {
            case FILES -> buildFiles(body);
            case PROBING -> {
                body.add(notice);
                body.add(progressLine());
            }
            case REMAP -> buildRemap(body);
            case RESULT -> buildResult(body);
        }
    }

    private void buildFiles(SwPanel body) {
        boolean local = Minecraft.getInstance().hasSingleplayerServer();
        Component hint = local ? Names.t("import.local_hint") : Names.t("import.dedicated_hint");
        if (book()) {
            // 说明一段（行高 10、字在行顶下 1），隔 4 是文件列表
            body.gap(0f);
            body.add(new pers.roinflam.structworkshop.client.ui.screen.widget.Paint(
                    w -> UiText.wrap(hint, w, TextRole.BODY).size() * 10f + 4f, (g, x, y, w, h, mx, my, hov) -> {
                        try (UiBatch b = UiBatch.begin(g)) {
                            var lines = UiText.wrap(hint, w, TextRole.BODY);
                            for (int i = 0; i < lines.size(); i++) {
                                b.text(lines.get(i), (float) Math.floor(x), (float) Math.floor(y) + 1f + i * 10f,
                                        TextRole.BODY, Ui.text(Tone.SECONDARY));
                            }
                        }
                    }));
        } else {
            body.add(new SwLabel(hint).role(TextRole.CAPTION).color(Tone.SECONDARY).maxLines(3));
        }
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(LookupEntry item, boolean compact) {
                return book() ? BOOK_FILE_ROW : adv() ? ADV_FILE_ROW : 24f;
            }

            @Override
            public boolean paintsOwnRows() {
                return book() || adv();
            }

            @Override
            public float rowGap() {
                return book() ? 0f : adv() ? 2f : SwList.RowRenderer.super.rowGap();
            }

            @Override
            public void render(GuiGraphics g, LookupEntry item, float x, float y, float w, float h,
                               SwList.RowState state, float mx, float my) {
                if (book()) {
                    renderBookFile(g, item, picked.contains(item), state.hovered(), x, y, w);
                    return;
                }
                if (adv()) {
                    renderAdvFile(g, item, picked.contains(item), state.hovered(), x, y, w, h);
                    return;
                }
                try (UiBatch b = UiBatch.begin(g)) {
                    boolean on = picked.contains(item);
                    float bx = x + UiTheme.S3;
                    float by = y + (h - 10f) / 2f;
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    UiDraw.roundRect(b, bx, by, 10f, 10f, 2f, on ? UiTheme.accent() : UiTheme.SURFACE_WELL);
                    UiDraw.roundRectStroke(b, bx, by, 10f, 10f, 2f, 1f, on ? UiTheme.ACCENT_BORDER
                            : UiTheme.BORDER_STRONG);
                    if (on) {
                        b.icon(UiIcon.CHECK, bx + 1f, by + 1f, UiTheme.ICON_SMALL, UiTheme.TEXT_PRIMARY);
                    }
                    Component meta = Component.literal(size(item.count()) + " · " + item.label());
                    float mw = UiText.width(meta, TextRole.CAPTION);
                    b.text(meta, x + w - mw - UiTheme.S3, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                            UiTheme.TEXT_TERTIARY);
                    b.textEllipsized(Component.literal(displayName(item.id())), bx + 16f,
                            UiText.centerY(y, h, TextRole.BODY), w - mw - 40f, TextRole.BODY, UiTheme.TEXT_PRIMARY);
                }
            }
        });
        list.onClick((item, mods) -> {
            if (running) {
                return;
            }
            if (!picked.remove(item)) {
                picked.add(item);
            }
            list.setSelection(picked);
            refreshButtons();
        });
        list.emptyState(Names.t("detail.loading"));
        if (book()) {
            // 行宽 = 正文宽 − 6（滚动条位），列表默认已经让出 6，这里不再另让
            list.rowInsets(0f, 0f, -6f);
            body.add(new Fixed(list, BOOK_FILE_ROW) {
                @Override
                public float preferredHeight(float width) {
                    return Math.max(BOOK_FILE_ROW, list.items().size() * BOOK_FILE_ROW);
                }
            });
        } else if (adv()) {
            // 列表不自己滚，高跟行数走（一行 20、行间 2，列表把最后一行下面的间隔也算进内容高）
            list.rowInsets(0f, 0f, -6f);
            body.add(new Fixed(list, ADV_FILE_ROW) {
                @Override
                public float preferredHeight(float width) {
                    return Math.max(1, list.items().size()) * (ADV_FILE_ROW + 2f);
                }
            });
        } else {
            body.add(new Fixed(list, 220f));
        }
        body.add(notice);
        body.add(progressLine());
        reload();
    }

    private void buildRemap(SwPanel body) {
        RemapDraft d = draft;
        S2CRemapProbe p = probe;
        if (d == null || p == null) {
            return;
        }
        body.add(Paint.fixed(headerH(), (g, x, y, w, h, mx, my, hov) -> paintHeader(g, x, y, w, h)));
        body.add(notice);
        failedProbeNotice();
        RemapDraft.Stats st = d.stats();
        String lead = importing() ? names.size() > 1 ? "remap.lead_files" : "remap.lead_file" : "remap.lead_entry";
        body.add(new SwLabel(Names.t(lead, d.size() + d.moreKinds(), st.blocks())).color(Tone.SECONDARY).maxLines(3));
        SwPanel cards = body.add(new SwPanel().gap(RemapView.LINE_GAP));
        for (int i = 0; i < d.size(); i++) {
            rows.add(cards.add(new RowWidget(i)));
        }
        if (d.moreKinds() > 0) {
            body.add(new SwLabel(Names.t("remap.more", d.moreKinds())).role(TextRole.CAPTION).color(Tone.HINT));
        }
        body.add(new BulkRow());
        body.add(new SwLabel(Names.t("remap.note")).icon(UiIcon.INFO).role(TextRole.CAPTION).color(Tone.HINT)
                .maxLines(3));
        body.add(progressLine());
    }

    private void buildResult(SwPanel body) {
        body.add(new SwLabel(resultSummary).maxLines(3));
        for (Component c : resultLines) {
            body.add(new SwLabel(c).role(TextRole.CAPTION).tone(SwLabel.Tone.DANGER).maxLines(3));
        }
    }

    private void failedProbeNotice() {
        S2CRemapProbe p = probe;
        if (p == null) {
            return;
        }
        List<Component> bad = new ArrayList<>();
        for (ProbeItem it : p.items()) {
            if (!it.ok()) {
                bad.add(Names.t("remap.unreadable", shown(it.name()),
                        Component.translatable("structworkshop." + it.error())));
            }
        }
        if (!bad.isEmpty()) {
            MutableComponent c = Component.empty();
            for (int i = 0; i < bad.size(); i++) {
                c.append(i == 0 ? Component.empty() : Component.literal("\n")).append(bad.get(i));
            }
            showNotice(c);
        }
    }

    private void showNotice(@Nullable Component c) {
        if (notice != null) {
            notice.text(c == null ? Component.empty() : c);
            notice.visible = c != null;
        }
    }

    /** 图册的文件行：高 14，上下留 2；方框，隔 3 文件名，行尾褪色墨写大小和来源。不画圈，勾上的打勾。 */
    private static final float BOOK_FILE_ROW = 14f;

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    private static final float ADV_FILE_ROW = 20f;

    private static boolean adv() {
        return Ui.skin().sectionBars();
    }

    /** 进度主题的文件行：暗条（勾上的蓝条），左 4 一个 12 的复选，名称白字离左 22，大小和来源灰字靠右 6。 */
    private static void renderAdvFile(GuiGraphics g, LookupEntry item, boolean on, boolean hovered, float x, float y,
                                      float w, float h) {
        try (UiBatch b = UiBatch.begin(g)) {
            PartState ps = PartState.of(hovered, false, hovered ? 1f : 0f, 0f, false, false, on);
            Ui.paint(b, Part.CHIP, ps, x, y, w, h);
            float fx = (float) Math.floor(x);
            float cy = (float) Math.floor(y + (h - 12f) / 2f);
            Ui.paint(b, Part.CHECKBOX, PartState.of(false, false, 0f, 0f, false, false, on), fx + 4f, cy, 12f, 12f);
            float ty = (float) Math.floor(UiText.centerY(y, h, TextRole.BODY));
            Component meta = Component.literal(size(item.count()) + " · " + item.label());
            float mx = (float) Math.floor(x + w - 6f - UiText.width(meta, TextRole.BODY));
            b.text(meta, mx, ty, TextRole.BODY, Ui.style(Tone.SECONDARY, pers.roinflam.structworkshop.client.ui.theme.Surface.BASE));
            b.textEllipsized(Component.literal(displayName(item.id())), fx + 22f, ty, mx - 6f - fx - 22f, TextRole.BODY,
                    Ui.text(Tone.PRIMARY));
        }
    }

    private static void renderBookFile(GuiGraphics g, LookupEntry item, boolean on, boolean hovered, float x, float y,
            float w) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float y0 = (float) Math.floor(y) + 2f;
            Ui.paint(b, Part.CHECKBOX, pers.roinflam.structworkshop.client.ui.theme.PartState.of(hovered ? 1f : 0f, 0f,
                    false, false, on), x0, y0, 11f, 10f);
            Component meta = Component.literal(size(item.count()) + " · " + item.label());
            float mx = (float) Math.floor(x0 + w - UiText.width(meta, TextRole.BODY));
            b.text(meta, mx, y0 + 1f, TextRole.BODY, Ui.text(Tone.SECONDARY));
            b.textEllipsized(Component.literal(displayName(item.id())), x0 + 14f, y0 + 1f, mx - 6f - x0 - 14f,
                    TextRole.BODY, Ui.text(Tone.PRIMARY));
        }
    }

    private float headerH() {
        return (float) Math.ceil(UiText.lineHeight(TextRole.BODY) + UiTheme.S1 + UiText.lineHeight(TextRole.CAPTION));
    }

    /** 头部两行：文件名（或「N 个文件」、结构名）；尺寸 · 方块数 · 来源（或结构 ID）。 */
    private void paintHeader(GuiGraphics g, float x, float y, float w, float h) {
        S2CRemapProbe p = probe;
        if (p == null) {
            return;
        }
        Component title;
        Component info;
        List<ProbeItem> ok = new ArrayList<>();
        for (ProbeItem it : p.items()) {
            if (it.ok()) {
                ok.add(it);
            }
        }
        if (ok.size() == 1) {
            ProbeItem it = ok.get(0);
            title = Component.literal(shown(it.name()));
            String from = importing() ? sourceLabel(it.name()) : it.name();
            info = Names.t(importing() ? "remap.info_file" : "remap.info_entry", it.sizeX(), it.sizeY(), it.sizeZ(),
                    Names.shortCount(it.blocks()), from);
        } else {
            long blocks = 0;
            for (ProbeItem it : ok) {
                blocks += it.blocks();
            }
            title = Names.t("remap.files_n", ok.size());
            info = Names.t("remap.info_files", Names.shortCount(blocks));
        }
        try (UiBatch b = UiBatch.begin(g)) {
            float is = UiTheme.ICON;
            b.icon(importing() ? UiIcon.IMPORT : UiIcon.WAND, x, y + (UiText.lineHeight(TextRole.BODY) - is) / 2f, is,
                    Ui.text(Tone.ACCENT));
            float tx = x + is + RemapView.GAP;
            b.textEllipsized(title, tx, y, w - (tx - x), TextRole.BODY, Ui.text(Tone.PRIMARY));
            b.textEllipsized(info, tx, y + UiText.lineHeight(TextRole.BODY) + UiTheme.S1, w - (tx - x),
                    TextRole.CAPTION, Ui.text(Tone.HINT));
        }
    }

    private String sourceLabel(String name) {
        for (LookupEntry e : picked) {
            if (e.id().equals(name)) {
                return e.label();
            }
        }
        return "";
    }

    /** 进度：一行服务端给的字 + 一条 2 高的进度条；不在跑时不占位置。 */
    private SwWidget progressLine() {
        float lh = UiText.lineHeight(TextRole.CAPTION);
        Paint p = new Paint(w -> running ? lh + UiTheme.S2 + 2f : 0f, (g, x, y, w, h, mx, my, hov) -> {
            if (!running) {
                return;
            }
            try (UiBatch b = UiBatch.begin(g)) {
                Component t = progressText != null ? progressText
                        : Names.t(phase == Phase.REMAP ? "remap.applying" : "remap.probing");
                b.textEllipsized(t, x, y, w, TextRole.CAPTION, Ui.text(Tone.SECONDARY));
                float by = y + lh + UiTheme.S2;
                b.quad(x, by, x + w, by + 2f, Ui.palette().divider());
                b.quad(x, by, x + w * Math.max(0f, Math.min(1f, progress)), by + 2f, Ui.palette().accent());
            }
        });
        return p;
    }

    // ================================================================ 按钮

    @Override
    protected boolean centeredShell() {
        // 进度主题选文件那屏照原型：说明框离凹槽 7，字和列表在框里再空 6（同确认框）
        return adv() && phase == Phase.FILES;
    }

    @Override
    protected int leftButtons() {
        // 进度主题照原型：选文件那一屏「刷新 / 打开文件夹」靠左
        if (!adv() || phase != Phase.FILES) {
            return 0;
        }
        return Minecraft.getInstance().hasSingleplayerServer() ? 2 : 1;
    }

    @Override
    protected List<SwButton> buildButtons() {
        List<SwButton> out = new ArrayList<>();
        switch (phase) {
            case FILES -> {
                // 图册书下面是原版按钮，不带图标；小册子没有关闭钮，「取消」放在「导入」左边
                // 进度主题照原型也只写字，有「取消」
                boolean bk = book() || adv();
                out.add(new SwButton(Names.t("import.refresh"), SwButton.Style.GHOST, this::reload)
                        .icon(bk ? null : UiIcon.REFRESH));
                if (Minecraft.getInstance().hasSingleplayerServer()) {
                    out.add(new SwButton(Names.t("import.open_folder"), SwButton.Style.GHOST,
                            () -> parent.openConfigFolder("import")).icon(bk ? null : UiIcon.FOLDER));
                }
                if (bk) {
                    out.add(new SwButton(Names.t("remap.cancel"), SwButton.Style.SECONDARY, this::close));
                }
                primary = new SwButton(Names.t("import.import"), SwButton.Style.PRIMARY, this::startProbe)
                        .icon(bk ? null : UiIcon.IMPORT);
                out.add(primary);
            }
            case PROBING -> {
                out.add(new SwButton(Names.t("remap.cancel"), SwButton.Style.SECONDARY, this::cancel));
                primary = null;
            }
            case REMAP -> {
                out.add(new SwButton(Names.t("remap.cancel"), SwButton.Style.SECONDARY, this::cancel));
                primary = new SwButton(Names.t(importing() ? "import.import" : "remap.apply"), SwButton.Style.PRIMARY,
                        this::startApply);
                out.add(primary);
            }
            case RESULT -> out.add(new SwButton(Names.t("remap.done"), SwButton.Style.PRIMARY, this::finish));
        }
        refreshButtons();
        return out;
    }

    private void refreshButtons() {
        if (primary == null) {
            return;
        }
        boolean edit = ClientSession.can(Perm.EDIT);
        primary.loading(running);
        primary.tooltip(edit ? null : SwTooltip.of(Names.t("library.need_edit")));
        if (phase == Phase.FILES) {
            primary.enabled(edit && !picked.isEmpty() && !running);
            primary.label(picked.size() > 1 ? Names.t("import.import_n", picked.size()) : Names.t("import.import"));
        } else {
            primary.enabled(edit && !running);
        }
    }

    private void go(Phase p) {
        phase = p;
        widthFor(UiThemeId.BOOK, p == Phase.FILES ? 460f : 372f);
        setTitle(importing() ? Names.t("import.title") : Names.t("remap.title_entry", entryName));
        rebuild();
    }

    // ================================================================ 流程

    private void reload() {
        picked.clear();
        LibraryClientState.get().lookup(LookupKind.IMPORT_FILES, true, entries -> {
            if (list == null || phase != Phase.FILES) {
                return;
            }
            list.setItems(entries);
            list.emptyState(Names.t("import.empty_state"));
            if (preselect != null) {
                for (LookupEntry e : entries) {
                    if (displayName(e.id()).equals(preselect)) {
                        picked.add(e);
                        list.ensureVisible(e, false);
                    }
                }
            }
            list.setSelection(picked);
            refreshButtons();
        });
        refreshButtons();
    }

    private void begin() {
        running = true;
        progress = 0f;
        progressText = null;
        showNotice(null);
        refreshButtons();
    }

    private void end() {
        running = false;
        req = 0;
        refreshButtons();
    }

    private void onProgress(int t, S2CProgress p) {
        if (t == token) {
            progress = p.fraction();
            progressText = p.detail();
        }
    }

    void startProbe() {
        if (running) {
            return;
        }
        if (importing()) {
            if (picked.isEmpty()) {
                return;
            }
            List<String> n = new ArrayList<>();
            for (LookupEntry e : picked) {
                n.add(e.id());
            }
            names = List.copyOf(n);
        }
        int t = ++token;
        begin();
        req = LibraryClientState.get().probeRemap(source, names, p -> onProgress(t, p), reply -> {
            if (t != token) {
                return;
            }
            end();
            if (reply.result() == null) {
                showNotice(reply.message() != null ? reply.message() : Names.t("remap.failed"));
                return;
            }
            onProbed(reply.result());
        });
    }

    private void onProbed(S2CRemapProbe p) {
        List<String> ok = new ArrayList<>();
        for (ProbeItem it : p.items()) {
            if (it.ok()) {
                ok.add(it.name());
            }
        }
        probe = p;
        if (ok.isEmpty()) {
            failedProbeNotice();
            return;
        }
        names = List.copyOf(ok);
        RemapDraft d = RemapDraft.of(p);
        if (d.empty()) {
            if (importing()) {
                draft = null;
                startApply();
            } else {
                parent.toasts().show(ToastKind.OK, Names.t("remap.none_entry"));
                close();
            }
            return;
        }
        draft = d;
        go(Phase.REMAP);
    }

    private void startApply() {
        if (running) {
            return;
        }
        RemapDraft d = draft;
        int t = ++token;
        begin();
        req = LibraryClientState.get().applyRemap(source, names, d, p -> onProgress(t, p), reply -> {
            if (t != token) {
                return;
            }
            end();
            if (reply.result() == null) {
                showNotice(reply.message() != null ? reply.message() : Names.t("remap.failed"));
                return;
            }
            var r = reply.result();
            if (r.status() == RemapStatus.INVALID_RULE) {
                showNotice(Names.t("remap.invalid", r.badRule()));
                return;
            }
            if (r.status() == RemapStatus.TOO_MANY_RULES) {
                showNotice(Names.t("remap.too_many", RemapRule.MAX_RULES));
                return;
            }
            onApplied(RemapView.outcome(r));
        });
    }

    private void onApplied(RemapView.Outcome o) {
        Component summary = importing()
                ? o.replaced() + o.voided() == 0 ? Names.t("remap.done_import_plain", o.ok())
                : Names.t("remap.done_import", o.ok(), o.replaced(), o.voided())
                : Names.t("remap.done_entry", entryName, o.replaced(), o.voided());
        if (o.commandBlocks() > 0) {
            summary = Component.empty().append(summary).append(Names.t("remap.stripped", o.commandBlocks()));
        }
        if (o.allOk()) {
            parent.toasts().show(ToastKind.OK, summary);
            finish();
            return;
        }
        resultSummary = Names.t("remap.result", o.ok(), o.failed(), o.replaced(), o.voided());
        List<Component> lines = new ArrayList<>();
        for (RemapItem it : o.failures()) {
            // 原因里已经带了文件名（读不了的文件）就不再在前面重复一遍
            Component why = reason(it);
            String name = shown(it.name());
            lines.add(why.getString().contains(name) ? why : Names.t("remap.result_line", name, why));
        }
        resultLines = lines;
        go(Phase.RESULT);
    }

    private static Component reason(RemapItem it) {
        List<String> a = it.args();
        if ("msg.remap_bad_target".equals(it.error()) && a.size() >= 3) {
            return Component.translatable("structworkshop.msg.remap_bad_target", a.get(0), a.get(1),
                    Component.translatable("structworkshop." + a.get(2)));
        }
        return Component.translatable("structworkshop." + it.error(), a.toArray());
    }

    /** 做完（或结果页点完成）：导入回到选文件、刷新列表；处理结构直接关。 */
    private void finish() {
        if (importing()) {
            probe = null;
            draft = null;
            go(Phase.FILES);
        } else {
            close();
        }
    }

    /** 「取消」：在跑就让服务端停下，回到选文件（处理结构时关框）；没在跑时同样退回。 */
    private void cancel() {
        boolean wasRunning = running && phase == Phase.REMAP;
        stopRequest();
        if (wasRunning) {
            parent.toasts().show(ToastKind.WARN, Names.t("remap.cancelled"));
        }
        if (importing() && phase == Phase.REMAP) {
            probe = null;
            draft = null;
            go(Phase.FILES);
        } else {
            close();
        }
    }

    private void stopRequest() {
        token++;
        if (req != 0) {
            LibraryClientState.get().cancelRemap(req);
        }
        running = false;
        req = 0;
    }

    @Override
    protected boolean onEscape() {
        if (running) {
            stopRequest();
        }
        return false;
    }

    private void openPicker(int row, @Nullable ResourceLocation initial) {
        RemapDraft d = draft;
        SwScreen s = screen();
        if (d == null || s == null) {
            return;
        }
        if (row < 0) {
            RemapDraft.Stats st = d.stats();
            BlockPickerModal.open(s, Names.t("remap.pick.all", d.size()), st.blocks(), initial, rl -> {
                d.allReplace(rl);
                syncRows();
            });
        } else {
            RemapDraft.Row r = d.row(row);
            BlockPickerModal.open(s, Component.literal(r.name()), r.blocks(), initial, rl -> {
                d.replace(row, rl);
                syncRows();
            });
        }
    }

    private void syncRows() {
        for (RowWidget r : rows) {
            r.sync();
        }
    }

    // ================================================================ 一种缺失方块一张卡

    private final class RowWidget extends Box {
        private final int index;
        private final SwSegmented<Choice> seg;
        private final Target target;

        RowWidget(int index) {
            this.index = index;
            seg = add(new SwSegmented<>(List.of(
                    SwDropdown.Option.of(Choice.KEEP, Names.t("remap.keep")),
                    SwDropdown.Option.of(Choice.REPLACE, Names.t("remap.replace")),
                    SwDropdown.Option.of(Choice.CLEAR, Names.t("remap.clear"))), current(), this::choose));
            seg.fitContent(true);
            target = add(new Target(this));
            sync();
        }

        private Choice current() {
            RemapDraft d = draft;
            return d == null ? Choice.KEEP : Choice.of(d.row(index).choice());
        }

        @Nullable
        ResourceLocation targetId() {
            RemapDraft d = draft;
            return d == null ? null : d.row(index).choice().to();
        }

        private void choose(Choice c) {
            RemapDraft d = draft;
            if (d == null) {
                return;
            }
            switch (c) {
                case KEEP -> d.keep(index);
                case CLEAR -> d.clear(index);
                case REPLACE -> {
                    // 「换成」一定带目标：先退回原来的选择，选好方块才算换成
                    seg.setValue(current(), false);
                    openPicker(index, targetId());
                    return;
                }
            }
            sync();
        }

        void sync() {
            seg.setValue(current(), false);
        }

        private Component countText() {
            RemapDraft d = draft;
            return Names.t("remap.count", d == null ? 0 : Names.shortCount(d.row(index).blocks()));
        }

        private RemapView.Row geometry(float w) {
            return RemapView.row(w, UiText.width(countText(), TextRole.BODY), seg.preferredWidth());
        }

        @Override
        public float preferredHeight(float width) {
            return geometry(width).height();
        }

        @Override
        protected void layout() {
            RemapView.Row r = geometry(fw());
            set(seg, r.segment());
            target.visible = current() == Choice.REPLACE;
            set(target, r.trail());
            if (!target.visible) {
                target.bounds(0f, 0f, 0f, 0f);
            }
        }

        private void set(SwWidget w, RemapView.Box b) {
            w.bounds(fx() + b.x(), fy() + b.y(), b.w(), b.h());
        }

        @Override
        protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
            RemapDraft d = draft;
            if (d == null) {
                return;
            }
            RemapDraft.Row row = d.row(index);
            boolean bad = row.name().equals(d.invalid());
            RemapView.Row r = geometry(fw());
            float x = fx();
            float y = fy();
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.SECTION_BODY, PartState.NORMAL.withTint(bad ? Ui.palette().danger() : 0), x, y,
                        fw(), fh());
                BlockPickerModal.paintMissing(b, x + r.icon().x(), y + r.icon().y(), r.icon().w());
                float ty = UiText.centerY(y + r.id().y(), r.id().h(), TextRole.BODY);
                Component id = Component.literal(row.name());
                b.textEllipsized(id, x + r.id().x(), ty, r.id().w(), TextRole.BODY,
                        Ui.text(bad ? Tone.DANGER : Tone.PRIMARY));
                b.text(countText(), x + r.count().x(), ty, TextRole.BODY, Ui.text(Tone.HINT));
                Choice c = Choice.of(row.choice());
                if (c != Choice.REPLACE) {
                    RemapView.Box t = r.trail();
                    b.textEllipsized(Names.t(c == Choice.CLEAR ? "remap.hint_clear" : "remap.hint_keep"), x + t.x(),
                            UiText.centerY(y + t.y(), t.h(), TextRole.BODY), t.w(), TextRole.BODY, Ui.text(Tone.HINT));
                }
                SwScreen s = screen();
                boolean overId = mx >= x + r.id().x() && mx < x + r.id().right() && my >= y + r.id().y()
                        && my < y + r.id().bottom();
                if (s != null && overId && (UiText.width(id, TextRole.BODY) > r.id().w() || row.sources() > 1)) {
                    s.offerTooltip(List.of(this, row.name()), new SwTooltip(id,
                            row.sources() > 1 ? Names.t("remap.sources", row.sources()) : null, null));
                }
            }
        }
    }

    /** 「换成」时跟着的目标方块：图标 + 名字 + 下拉箭头，点一下打开选方块弹窗。 */
    private final class Target extends SwWidget {
        private final RowWidget row;

        Target(RowWidget row) {
            super(Component.empty());
            this.row = row;
        }

        @Override
        protected boolean clickable() {
            return true;
        }

        @Override
        public void onClick(double mx, double my) {
            openPicker(row.index, row.targetId());
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            float x = fx();
            float y = fy();
            float w = fw();
            float h = fh();
            BlockPickerModal.Entry e = BlockPickerModal.find(row.targetId());
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.DROPDOWN, partState(hoverAmount(), pressAmount()), x, y, w, h);
                if (showFocusRing()) {
                    drawFocus(b, Part.DROPDOWN, x, y, w, h);
                }
                float is = 12f;
                float ix = x + UiTheme.S3;
                BlockPickerModal.paintBlock(g, b, e, ix, y + (float) Math.floor((h - is) / 2f), is);
                float tx = ix + is + UiTheme.S2;
                float right = x + w - UiTheme.S3 - UiTheme.ICON - UiTheme.S2;
                ResourceLocation id = row.targetId();
                Component name = e != null ? e.name() : Component.literal(id == null ? "" : id.toString());
                b.textEllipsized(name, tx, UiText.centerY(y, h, TextRole.BODY), right - tx, TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
                b.icon(UiIcon.CHEVRON_DOWN, x + w - UiTheme.S3 - UiTheme.ICON, y + (h - UiTheme.ICON) / 2f,
                        UiTheme.ICON, Ui.text(Tone.HINT));
            }
            SwScreen s = screen();
            if (s != null && isMouseOver(mx, my) && id() != null) {
                s.offerTooltip(this, SwTooltip.of(Component.literal(id().toString())));
            }
        }

        @Nullable
        private ResourceLocation id() {
            return row.targetId();
        }
    }

    // ================================================================ 批量行

    private final class BulkRow extends Box {
        private final SwButton[] buttons;

        BulkRow() {
            buttons = new SwButton[] {
                    add(new SwButton(Names.t("remap.all_keep"), SwButton.Style.GHOST, () -> bulk(Choice.KEEP))
                            .size(SwButton.Size.SM)),
                    add(new SwButton(Names.t("remap.all_clear"), SwButton.Style.GHOST, () -> bulk(Choice.CLEAR))
                            .size(SwButton.Size.SM)),
                    add(new SwButton(Names.t("remap.all_replace"), SwButton.Style.GHOST, () -> bulk(Choice.REPLACE))
                            .size(SwButton.Size.SM))};
        }

        private void bulk(Choice c) {
            RemapDraft d = draft;
            if (d == null) {
                return;
            }
            switch (c) {
                case KEEP -> d.allKeep();
                case CLEAR -> d.allClear();
                case REPLACE -> {
                    openPicker(-1, null);
                    return;
                }
            }
            syncRows();
        }

        private Component stats() {
            RemapDraft d = draft;
            RemapDraft.Stats s = d == null ? new RemapDraft.Stats(0, 0, 0, 0, 0) : d.stats();
            return Names.t("remap.stats", s.replaced(), s.voided(), s.kept());
        }

        private RemapView.Bulk geometry(float w) {
            float[] bw = new float[buttons.length];
            for (int i = 0; i < bw.length; i++) {
                bw[i] = buttons[i].preferredWidth();
            }
            return RemapView.bulk(w, bw, buttons[0].preferredHeight(w), UiText.width(stats(), TextRole.BODY),
                    UiText.lineHeight(TextRole.BODY));
        }

        @Override
        public float preferredHeight(float width) {
            return geometry(width).height();
        }

        @Override
        protected void layout() {
            RemapView.Bulk g = geometry(fw());
            for (int i = 0; i < buttons.length; i++) {
                RemapView.Box b = g.buttons().get(i);
                buttons[i].bounds(fx() + b.x(), fy() + b.y(), b.w(), b.h());
            }
        }

        @Override
        protected void drawFront(GuiGraphics g, float mx, float my, float pt) {
            RemapView.Bulk geo = geometry(fw());
            try (UiBatch b = UiBatch.begin(g)) {
                RemapView.Box s = geo.stats();
                b.text(stats(), fx() + s.x(), UiText.centerY(fy() + s.y(), s.h(), TextRole.BODY), TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
        }
    }
}
