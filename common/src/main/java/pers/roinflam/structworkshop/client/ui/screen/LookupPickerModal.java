package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Fixed;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementDialog;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.LookupKind;

/**
 * 从服务端列表里挑一个 ID 的对话框（战利品表、结构集）：上面搜索，中间列表（服务端已按常用程度排好），
 * 搜索框里是合法 ID 但列表里没有时，第一行给「使用 xxx」（别的整合包里的表也能填，校验只警告）。
 */
class LookupPickerModal extends SwModal {
    private static final String CUSTOM_PREFIX = "<custom>";

    @Nullable
    private final LookupKind kind;
    @Nullable
    private final ResourceLocation current;
    private final Consumer<ResourceLocation> onPick;
    private final Component countUnit;
    private List<LookupEntry> all = List.of();
    private boolean loading = true;
    private SwTextField search;
    private SwList<LookupEntry> list;
    private SwButton ok;
    @Nullable
    private LookupEntry chosen;
    @Nullable
    private Component purpose;

    LookupPickerModal(Component title, @Nullable LookupKind kind, @Nullable ResourceLocation current, Component countUnit,
                      Consumer<ResourceLocation> onPick) {
        super(title, 420f);
        this.kind = kind;
        this.current = current;
        this.onPick = onPick;
        this.countUnit = countUnit;
    }

    @Override
    protected void buildBody(SwPanel body) {
        if (BookPicker.book()) {
            buildBook(body);
            return;
        }
        search = body.add(new SwTextField(Names.t("pro.lookup.search"), 128, v -> refresh()).leadingIcon(UiIcon.SEARCH)
                .clearable(true));
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(LookupEntry item, boolean compact) {
                // 上 3 下 2：进度主题每行带边框，留少了两行字会贴着上下边
                return Math.max(22f, (float) Math.ceil(3f + UiText.lineHeight(TextRole.BODY) + 1f
                        + UiText.lineHeight(TextRole.CAPTION) + 2f));
            }

            @Override
            public void render(GuiGraphics g, LookupEntry item, float x, float y, float w, float h,
                               SwList.RowState state, float mx, float my) {
                try (UiBatch b = UiBatch.begin(g)) {
                    boolean custom = item.id().startsWith(CUSTOM_PREFIX);
                    String id = custom ? item.id().substring(CUSTOM_PREFIX.length()) : item.id();
                    Component main = custom ? Names.t("pro.lookup.use", id)
                            : Component.literal(item.label().isEmpty() ? id : item.label());
                    float cw = 0f;
                    if (!custom && item.count() > 0) {
                        Component c = Component.literal(Names.shortCount(item.count())).append(" ").append(countUnit);
                        cw = UiText.width(c, TextRole.CAPTION) + UiTheme.S3;
                        // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                        b.text(c, x + w - cw, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                                UiTheme.TEXT_TERTIARY);
                    }
                    boolean twoLines = !custom && !item.label().isEmpty();
                    // 没有第二行（战利品表只有 ID）时单行居中，不按两行的位置贴顶
                    float my0 = twoLines ? y + 3f : UiText.centerY(y, h, TextRole.BODY);
                    b.textEllipsized(main, x + UiTheme.S3, my0, w - cw - UiTheme.S4, TextRole.BODY,
                            custom ? UiTheme.accentHover() : UiTheme.TEXT_PRIMARY);
                    if (twoLines) {
                        b.textEllipsized(Component.literal(id), x + UiTheme.S3,
                                (float) Math.floor(y + 4f + UiText.lineHeight(TextRole.BODY)), w - cw - UiTheme.S4, TextRole.CAPTION,
                                UiTheme.TEXT_TERTIARY);
                    }
                }
            }
        });
        list.onClick((item, mods) -> {
            chosen = item;
            list.setSelection(Set.of(item));
            ok.enabled(true);
        });
        list.onDoubleClick(item -> {
            chosen = item;
            confirm();
        });
        list.emptyState(Names.t("detail.loading"));
        if (Ui.skin().plainControls()) {
            // 经典菜单的弹窗是整屏的，列表撑到正文区底，不留一大块空
            body.add(new Fixed(list, 260f) {
                @Override
                public float preferredHeight(float width) {
                    SwWidget sv = body().parent();
                    float view = sv == null ? 0f : sv.fh();
                    return Math.max(3 * 22f, (float) Math.floor(view - search.preferredHeight(width) - UiTheme.S4));
                }
            });
        } else if (Ui.skin() instanceof AdvancementSkin) {
            // 列表收进弹窗正文能显示的高度，否则矮屏上整个弹窗外层在滚，滚到当前项的那一下落在屏外
            body.add(new Fixed(list, 260f) {
                @Override
                public float preferredHeight(float width) {
                    SwScreen s = LookupPickerModal.this.screen();
                    if (s == null) {
                        return 260f;
                    }
                    float view = s.uiH() - ADV_DIALOG_CHROME - search.preferredHeight(width) - UiTheme.S4
                            - belowList(width);
                    return Math.max(3 * 22f, Math.min(260f, (float) Math.floor(view)));
                }
            });
        } else {
            // 工坊：同进度，矮屏上列表收进弹窗正文能显示的高度（外框的算法见 WorkshopDialog）
            body.add(new Fixed(list, 260f) {
                @Override
                public float preferredHeight(float width) {
                    SwScreen s = LookupPickerModal.this.screen();
                    if (s == null) {
                        return 260f;
                    }
                    var m = pers.roinflam.structworkshop.client.ui.theme.WorkshopSkin.INSTANCE.metrics();
                    float chrome = 16f + m.dialogHeaderH() + m.dialogFooterH() + 2f * m.dialogPadY();
                    float view = s.uiH() - chrome - search.preferredHeight(width) - UiTheme.S4 - belowList(width);
                    return Math.max(3 * 22f, Math.min(260f, (float) Math.floor(view)));
                }
            });
        }
        load(entries -> {
            all = entries;
            loading = false;
            refresh();
        });
        refresh();
    }

    /** 子类在列表下面另加的东西要占多高；矮屏上列表让出这么多，不把它挤出弹窗。 */
    protected float belowList(float width) {
        return 0f;
    }

    /** 列表从哪来：默认问服务端要 kind 的清单；子类可以换成本地的。 */
    protected void load(Consumer<List<LookupEntry>> done) {
        if (kind != null) {
            LibraryClientState.get().lookup(kind, false, done);
        }
    }

    /** 搜索框里填的合法 ID 不在列表里时，要不要给「使用 xxx」那一行。 */
    protected boolean allowCustom() {
        return true;
    }

    /** 选定后交出去；默认按资源 ID 解析，解析不了不关弹窗。 */
    protected boolean picked(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) {
            return false;
        }
        close();
        onPick.accept(rl);
        return true;
    }

    /** 进度弹窗正文以外占的高：上下各让 4、标题 18、凹槽内边距 7 × 2、按钮排 30（AdvancementDialog）。 */
    private static final float ADV_DIALOG_CHROME = 8f + AdvancementDialog.TITLE_TOP + 2 * AdvancementDialog.WELL_PAD
            + AdvancementDialog.FOOTER;

    // ================================================================ 图册

    /**
     * 图册照原型（drawPick）：放大镜 + 搜索横线一行 16，隔 2 是一行一个 ID（高 14，字左 4、行顶下 3），选中红圈，
     * 双击直接确定。列表按行数收高，至少 112，书高到原型的上限 400 后自己滚。用到的次数照旧写在行尾。
     */
    private static final float BOOK_ROW = 14f, BOOK_LIST_MIN = 112f, BOOK_DESIGN_MAX = 400f;

    private void buildBook(SwPanel body) {
        body.gap(0f);
        search = new SwTextField(Names.t("pro.lookup.search"), 128, v -> refresh()).clearable(true);
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(LookupEntry item, boolean compact) {
                return BOOK_ROW;
            }

            @Override
            public float rowGap() {
                return 0f;
            }

            @Override
            public void render(GuiGraphics g, LookupEntry item, float x, float y, float w, float h,
                               SwList.RowState state, float mx, float my) {
                paintBookRow(g, item, x, y, w);
            }
        });
        list.rowInsets(0f, 0f, 0f).barInsets(0f, 0f, 0f);
        list.onClick((item, mods) -> {
            chosen = item;
            list.setSelection(Set.of(item));
            ok.enabled(true);
        });
        list.onDoubleClick(item -> {
            chosen = item;
            confirm();
        });
        list.emptyState(Names.t("detail.loading"));
        BookPicker.SearchRow head = new BookPicker.SearchRow(search, null, null, null);
        body.add(new Box() {
            {
                add(head);
                add(list);
            }

            private float listH() {
                float rows = list.items().size() * BOOK_ROW + 2f;
                float cap = BookPicker.maxBodyH(LookupPickerModal.this.screen(), BOOK_DESIGN_MAX) - BookPicker.HEAD_H
                        - BookPicker.HEAD_GAP;
                return (float) Math.floor(Math.max(0f, Math.min(Math.max(BOOK_LIST_MIN, rows), cap)));
            }

            @Override
            public float preferredHeight(float width) {
                return BookPicker.HEAD_H + BookPicker.HEAD_GAP + listH();
            }

            @Override
            protected void layout() {
                float x = (float) Math.floor(fx());
                float y = (float) Math.floor(fy());
                head.bounds(x, y, fw(), BookPicker.HEAD_H);
                list.bounds(x, y + BookPicker.HEAD_H + BookPicker.HEAD_GAP,
                        (float) Math.floor(fw() + BookPicker.EXTRA), listH());
            }
        });
        load(entries -> {
            all = entries;
            loading = false;
            refresh();
        });
        refresh();
    }

    private void paintBookRow(GuiGraphics g, LookupEntry item, float x, float y, float w) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x) + 4f;
            float ty = (float) Math.floor(y) + 3f;
            float right = (float) Math.floor(x + w) - 4f;
            boolean custom = item.id().startsWith(CUSTOM_PREFIX);
            String id = custom ? item.id().substring(CUSTOM_PREFIX.length()) : item.id();
            Component main = custom ? Names.t("pro.lookup.use", id) : Component.literal(id);
            float mainW = (float) Math.ceil(UiText.width(main, TextRole.BODY));
            float end = right;
            if (!custom && item.count() > 0) {
                Component c = Component.literal(Names.shortCount(item.count())).append(" ").append(countUnit);
                float cw = (float) Math.ceil(UiText.width(c, TextRole.BODY));
                // 放不下 ID 时先让出计数
                if (x0 + mainW + 6f + cw <= right) {
                    b.text(c, right - cw, ty, TextRole.BODY, Ui.text(Tone.SECONDARY));
                    end = right - cw - 6f;
                }
            }
            b.textEllipsized(main, x0, ty, Math.max(0f, end - x0), TextRole.BODY,
                    Ui.text(custom ? Tone.LINK : Tone.PRIMARY));
        }
    }

    private void refresh() {
        if (list == null) {
            return;
        }
        String q = search == null ? "" : search.value().trim().toLowerCase(Locale.ROOT);
        List<LookupEntry> out = new ArrayList<>();
        boolean exact = false;
        for (LookupEntry e : all) {
            if (q.isEmpty() || e.id().toLowerCase(Locale.ROOT).contains(q)
                    || e.label().toLowerCase(Locale.ROOT).contains(q)) {
                out.add(e);
            }
            exact |= e.id().equals(q);
        }
        ResourceLocation typed = q.isEmpty() ? null : ResourceLocation.tryParse(q);
        if (allowCustom() && typed != null && q.contains(":") && !exact) {
            out.add(0, new LookupEntry(CUSTOM_PREFIX + typed, 0, ""));
        }
        list.setItems(out);
        list.emptyState(loading ? Names.t("detail.loading") : Names.t("pro.lookup.none"));
        if (chosen == null && current != null) {
            for (LookupEntry e : out) {
                if (e.id().equals(current.toString())) {
                    chosen = e;
                    list.setSelection(Set.of(e));
                    list.ensureVisible(e, false);
                    break;
                }
            }
        }
        if (ok != null) {
            ok.enabled(chosen != null);
        }
    }

    @Override
    protected List<SwButton> buildButtons() {
        ok = new SwButton(Names.t("confirm.ok"), SwButton.Style.PRIMARY, this::confirm);
        ok.enabled(chosen != null);
        return List.of(new SwButton(Names.t("confirm.cancel"), SwButton.Style.SECONDARY, this::close), ok);
    }

    /** 上下文行里结构名后面那一段（「箱子 (3, 1, 4)」「远离规则第 2 条」）。 */
    LookupPickerModal purpose(@Nullable Component what) {
        this.purpose = what;
        return this;
    }

    @Override
    protected Component context() {
        return BiomePickerModal.contextLine(screen(), purpose);
    }

    @Override
    protected boolean onEnter() {
        if (chosen == null && list != null && !list.items().isEmpty()) {
            chosen = list.items().get(0);
        }
        confirm();
        return true;
    }

    private void confirm() {
        if (chosen == null) {
            return;
        }
        String id = chosen.id().startsWith(CUSTOM_PREFIX) ? chosen.id().substring(CUSTOM_PREFIX.length()) : chosen.id();
        picked(id);
    }

    static void open(SwScreen parent, LookupPickerModal m) {
        parent.pushModal(m);
    }
}
