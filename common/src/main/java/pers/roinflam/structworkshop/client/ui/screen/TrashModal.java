package pers.roinflam.structworkshop.client.ui.screen;

import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.SaveIds;
import pers.roinflam.structworkshop.client.ui.screen.widget.Fixed;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;

/**
 * 回收站（设计 10.3）：每行「名称 · ID · 删除时间 · 还剩 N 天」，选中后底部 [恢复]（edit）/ [彻底删除]（admin，红，先确认），
 * 另有 [清空回收站]（admin）。恢复时原 ID 已被占用，服务端回 id_taken，这里弹框换一个新 ID 再发。
 * 数据来自 {@code C2SLookup TRASH}：id 是回收站键（yyyyMMdd-HHmmss_原ID），count 是剩余天数，label 是名称。
 */
final class TrashModal extends SwModal {
    private final StructureLibraryScreen parent;
    private SwList<LookupEntry> list;
    private SwButton restore;
    private SwButton purge;
    private SwButton empty;
    @Nullable
    private LookupEntry chosen;
    private boolean loading = true;

    private TrashModal(StructureLibraryScreen parent) {
        super(Names.t("trash.title"), 480f);
        this.parent = parent;
    }

    static void open(StructureLibraryScreen parent) {
        parent.pushModal(new TrashModal(parent));
    }

    /** 回收站键里的原 ID（下划线后面那段）。 */
    static String idOf(String key) {
        int i = key.indexOf('_');
        return i < 0 ? key : key.substring(i + 1);
    }

    /** 回收站键里的删除时间，按 yyyy-MM-dd HH:mm 显示；格式不对就原样。 */
    static String timeOf(String key) {
        int i = key.indexOf('_');
        String t = i < 0 ? "" : key.substring(0, i);
        if (t.length() != 15 || t.charAt(8) != '-') {
            return t;
        }
        return t.substring(0, 4) + "-" + t.substring(4, 6) + "-" + t.substring(6, 8) + " " + t.substring(9, 11) + ":"
                + t.substring(11, 13);
    }

    @Override
    protected boolean bareHeader() {
        return true;
    }

    @Override
    protected boolean bareWell() {
        return adv();
    }

    @Override
    protected void buildBody(SwPanel body) {
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(LookupEntry item, boolean compact) {
                return book() ? BOOK_ROW : 30f;
            }

            @Override
            public float rowGap() {
                return book() ? 0f : adv() ? 2f : SwList.RowRenderer.super.rowGap();
            }

            @Override
            public boolean paintsOwnRows() {
                return adv();
            }

            @Override
            public void render(GuiGraphics g, LookupEntry item, float x, float y, float w, float h,
                               SwList.RowState state, float mx, float my) {
                if (book()) {
                    renderBook(g, item, x, y, w);
                    return;
                }
                if (adv()) {
                    try (UiBatch b = UiBatch.begin(g)) {
                        // 两行的列表行照原型只是一条暗条（选中蓝条），不带进度框
                        PartState ps = PartState.of(state.hovered(), false, state.hovered() ? 1f : 0f, 0f, false,
                                false, state.selected());
                        pers.roinflam.structworkshop.client.ui.theme.Ui.paint(b, Part.CHIP, ps, x, y, w, h);
                    }
                    renderAdv(g, item, x, y, w);
                    return;
                }
                try (UiBatch b = UiBatch.begin(g)) {
                    Component left = Names.t("trash.left", item.count());
                    float lw = UiText.width(left, TextRole.CAPTION);
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    int leftColor = item.count() <= 3 ? UiTheme.AMBER : UiTheme.TEXT_TERTIARY;
                    b.text(left, x + w - lw - UiTheme.S3, y + 3f, TextRole.CAPTION, leftColor);
                    String name = item.label().isEmpty() ? idOf(item.id()) : item.label();
                    b.textEllipsized(Component.literal(name), x + UiTheme.S3, y + 2f, w - lw - UiTheme.S5,
                            TextRole.BODY, UiTheme.TEXT_PRIMARY);
                    b.textEllipsized(Names.t("trash.row_meta", idOf(item.id()), timeOf(item.id())), x + UiTheme.S3,
                            y + 2f + UiText.lineHeight(TextRole.BODY), w - UiTheme.S4, TextRole.CAPTION,
                            UiTheme.TEXT_SECONDARY);
                }
            }
        });
        list.onClick((item, mods) -> {
            chosen = item;
            list.setSelection(Set.of(item));
            refreshButtons();
        });
        list.emptyState(Names.t("detail.loading"));
        if (book()) {
            // 行宽 = 正文宽 − 6（滚动条位），列表默认已经让出 6，这里不再另让
            list.rowInsets(0f, 0f, -6f);
            body.add(new Fixed(list, BOOK_MIN_H) {
                @Override
                public float preferredHeight(float width) {
                    return Math.max(BOOK_MIN_H, list.items().size() * BOOK_ROW);
                }
            });
        } else if (adv()) {
            // 列表不自己滚（放不下时弹窗正文滚），行从左上角起排满宽
            list.rowInsets(0f, 0f, -6f);
            // 进度主题的弹窗高跟内容走：一行 30、行间 2（列表把最后一行下面的间隔也算进内容高），空着时留一行放提示
            body.add(new Fixed(list, ADV_ROW) {
                @Override
                public float preferredHeight(float width) {
                    int n = list.items().size();
                    return n == 0 ? ADV_ROW : n * (ADV_ROW + 2f);
                }
            });
        } else {
            body.add(new Fixed(list, 240f));
        }
        reload();
    }

    /** 图册：一行 26，上下留 3、左右留 4；上面名字、行尾「还剩 N 天」（三天以内前面隔 3 一个橙色记号），下面原 ID 和删除时间。 */
    private static final float BOOK_ROW = 26f, BOOK_MIN_H = 52f;

    private static boolean book() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    private static final float ADV_ROW = 30f;

    private static boolean adv() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin().sectionBars();
    }

    /** 进度主题：行内边距 6，上一行白字名称、行尾「还剩 N 天」（三天以内橙色），下一行灰字原 ID 和删除时间，两行隔 10。 */
    private static void renderAdv(GuiGraphics g, LookupEntry item, float x, float y, float w) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x) + 6f;
            float x1 = (float) Math.floor(x + w) - 6f;
            float y0 = (float) Math.floor(y) + 6f;
            int white = pers.roinflam.structworkshop.client.ui.theme.Ui.text(
                    pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY);
            int gray = pers.roinflam.structworkshop.client.ui.theme.Ui.text(
                    pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY);
            Component left = Names.t("trash.left", item.count());
            float lx = (float) Math.floor(x1 - UiText.width(left, TextRole.BODY));
            if (item.count() <= 3) {
                // 原版的金色字（§6）
                b.text(left, lx, y0, TextRole.BODY, pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(0xFFFFAA00));
            } else {
                b.text(left, lx, y0, TextRole.BODY, gray);
            }
            String name = item.label().isEmpty() ? idOf(item.id()) : item.label();
            b.textEllipsized(Component.literal(name), x0, y0, lx - 6f - x0, TextRole.BODY, white);
            b.textEllipsized(Names.t("trash.row_meta", idOf(item.id()), timeOf(item.id())), x0, y0 + 10f, x1 - x0,
                    TextRole.BODY, gray);
        }
    }

    private static void renderBook(GuiGraphics g, LookupEntry item, float x, float y, float w) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x) + 4f;
            float x1 = (float) Math.floor(x + w) - 4f;
            float y0 = (float) Math.floor(y) + 3f;
            int ink = pers.roinflam.structworkshop.client.ui.theme.Ui.text(
                    pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY);
            int sepia = pers.roinflam.structworkshop.client.ui.theme.Ui.text(
                    pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY);
            Component left = Names.t("trash.left", item.count());
            float lx = (float) Math.floor(x1 - UiText.width(left, TextRole.BODY));
            b.text(left, lx, y0 + 1f, TextRole.BODY, ink);
            float nameEnd = lx - 6f;
            if (item.count() <= 3) {
                pers.roinflam.structworkshop.client.ui.theme.BookChrome.flag(b, false, lx - 12f, y0);
                nameEnd = lx - 12f - 6f;
            }
            String name = item.label().isEmpty() ? idOf(item.id()) : item.label();
            b.textEllipsized(Component.literal(name), x0, y0 + 1f, nameEnd - x0, TextRole.BODY, ink);
            b.textEllipsized(Names.t("trash.row_meta", idOf(item.id()), timeOf(item.id())), x0, y0 + 11f, x1 - x0,
                    TextRole.BODY, sepia);
        }
    }

    private void reload() {
        loading = true;
        chosen = null;
        LibraryClientState.get().lookup(LookupKind.TRASH, true, entries -> {
            loading = false;
            list.setItems(entries);
            if (adv()) {
                setTitle(Names.t("trash.title_count", entries.size()));
            }
            list.setSelection(Set.of());
            list.emptyState(Names.t("trash.empty_state"));
            refreshButtons();
        });
        refreshButtons();
    }

    private void refreshButtons() {
        if (restore == null) {
            return;
        }
        boolean edit = ClientSession.can(Perm.EDIT);
        boolean admin = ClientSession.can(Perm.ADMIN);
        restore.enabled(edit && chosen != null);
        restore.tooltip(edit ? null : SwTooltip.of(Names.t("library.need_edit")));
        purge.enabled(admin && chosen != null);
        purge.tooltip(admin ? null : SwTooltip.of(Names.t("library.need_admin")));
        empty.enabled(admin && !loading && !list.items().isEmpty());
        empty.tooltip(admin ? null : SwTooltip.of(Names.t("library.need_admin")));
    }

    @Override
    protected int leftButtons() {
        // 进度主题照原型：清空 / 彻底删除靠左，关闭 / 恢复靠右
        return adv() ? 2 : 0;
    }

    @Override
    protected List<SwButton> buildButtons() {
        empty = new SwButton(Names.t("trash.empty"), SwButton.Style.DANGER_GHOST, this::confirmEmpty);
        purge = new SwButton(Names.t("trash.purge"), SwButton.Style.DANGER, this::confirmPurge);
        restore = new SwButton(Names.t("trash.restore"), SwButton.Style.PRIMARY, () -> restore(null));
        refreshButtons();
        if (book() || pers.roinflam.structworkshop.client.ui.theme.Ui.skin().plainControls()) {
            // 图册的小册子、经典菜单的整屏窗口都没有右上角的关闭钮，按钮排多一个「关闭」
            return List.of(empty, purge, restore,
                    new SwButton(Names.t("library.close"), SwButton.Style.SECONDARY, this::close));
        }
        if (adv()) {
            // 进度主题的弹窗有按钮时标题栏没有关闭钮，照原型在「恢复」前面放一个「关闭」
            return List.of(empty, purge, new SwButton(Names.t("library.close"), SwButton.Style.SECONDARY, this::close),
                    restore);
        }
        return List.of(empty, purge, restore);
    }

    private void restore(@Nullable String newId) {
        LookupEntry e = chosen;
        if (e == null) {
            return;
        }
        String key = e.id();
        parent.entryAction(EntryAction.RESTORE, List.of(key), newId == null ? "" : newId, () -> {
            parent.toasts().show(ToastKind.OK, Names.t("toast.restored", e.label().isEmpty() ? idOf(key) : e.label()));
            reload();
        }, res -> onRestoreFailed(res, key));
    }

    private void onRestoreFailed(S2CEditResult res, String key) {
        boolean taken = false;
        for (FieldError fe : res.errors()) {
            taken |= fe.key().endsWith("id_taken");
        }
        if (!taken) {
            parent.toasts().show(ToastKind.ERROR, Names.t("toast.edit." + res.status().getSerializedName()));
            return;
        }
        String old = idOf(key);
        java.util.Set<String> ids = new java.util.HashSet<>();
        LibraryClientState.get().summaries().forEach(s -> ids.add(s.id()));
        TextPromptModal.open(parent, Names.t("trash.restore"), Names.t("detail.new_id"),
                SaveIds.suggest(old, ids), Names.t("trash.id_taken", old), List.of(), v -> {
                    if (!SaveIds.validId(v)) {
                        return Component.translatable("structworkshop.valid.bad_id");
                    }
                    return ids.contains(v) ? Names.t("detail.id_taken") : null;
                }, this::restore);
    }

    private void confirmPurge() {
        LookupEntry e = chosen;
        if (e == null) {
            return;
        }
        ConfirmModal.open(parent, Names.t("trash.purge"), Names.t("trash.purge_body",
                e.label().isEmpty() ? idOf(e.id()) : e.label()), Names.t("trash.purge"), true, null,
                checked -> parent.entryAction(EntryAction.PURGE, List.of(e.id()), "", this::reload));
        bookletWidth();
    }

    private void confirmEmpty() {
        ConfirmModal.open(parent, Names.t("trash.empty"), Names.t("trash.empty_body", list.items().size()),
                Names.t("trash.empty"), true, null,
                checked -> parent.entryAction(EntryAction.PURGE, List.of(), "", this::reload));
        bookletWidth();
    }

    /** 回收站里的两种确认比别处的确认宽一点，名字长的结构折行少些。 */
    private void bookletWidth() {
        SwModal top = parent.topModal();
        if (top != null && top != this) {
            top.widthFor(UiThemeId.BOOK, 232f);
        }
    }
}
