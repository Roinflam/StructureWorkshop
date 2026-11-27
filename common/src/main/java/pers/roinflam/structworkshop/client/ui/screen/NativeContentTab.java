package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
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
import pers.roinflam.structworkshop.client.ui.kit.ConfirmModal;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwNumberField;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDraft;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Templates;
import pers.roinflam.structworkshop.client.ui.screen.widget.Fixed;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.data.TemplateState;

/**
 * 结构详情的「内容」页：用到的模板清单（拼图按池走出来的、模板结构的），选中一行后下面出操作；
 * 最后一组是整座替换。代码放方块的结构没有清单，只给生成样品和整座替换。
 */
final class NativeContentTab {
    private static final String QUERY = "";
    private static final float ROW_PAD = 4f, BTN_GAP = 4f, ROW_TOP = 3f;
    /** SwList 每行之间 1、上下各让 3。 */
    private static final float LIST_ROW_GAP = 1f, LIST_INSETS = 6f;
    private static final int LIST_MIN_ROWS = 3, LIST_MAX_ROWS = 8;

    private static final String REMOVE = "remove", WEIGHTS = "weights.";

    // 换结构、整页重建（换主题、详情刷新）都记着
    @Nullable
    private static ResourceLocation selFor, selTpl;
    private static String query = "";
    /** 结构 → 清单里出现过的池。详情面板的 keys() 靠它把池的草稿算进应用条，换了页签也不丢。 */
    private static final Map<ResourceLocation, Set<ResourceLocation>> POOLS = new HashMap<>();

    private final NativeDetailPanel panel;
    private final NativeClientState st = NativeClientState.get();
    private final NativeStructureSummary s;
    private final NativeParamRows rows;

    private SwLabel intro;
    private SwButton retry;
    private SwList<NativeTemplateInfo> list;
    private Fixed listBox;
    private SwPanel actions;
    @Nullable
    private String actionsFor;
    private boolean failed, inFlight;
    @Nullable
    private NativeTemplateInfo weightFor;
    @Nullable
    private SwNumberField weightField;
    @Nullable
    private FieldRow weightRow;

    NativeContentTab(NativeDetailPanel panel, NativeStructureSummary s) {
        this.panel = panel;
        this.s = s;
        this.rows = panel.rows(new Key(NativeKind.STRUCTURE, s.id()));
    }

    void build(SwPanel p) {
        List<NativeGroups.Group> groups = new ArrayList<>();
        if (s.klass() == ContentClass.CODE) {
            groups.add(new NativeGroups.Group("content.code", Names.t("native.section.templates"), this::codeRows));
        } else {
            groups.add(new NativeGroups.Group("content.templates", Names.t("native.section.templates"),
                    this::templateRows));
        }
        groups.add(new NativeGroups.Group("content.replace", Names.t("native.section.replace"), this::replaceRows));
        NativeGroups.add(p, groups);
        if (s.klass() != ContentClass.CODE) {
            request(false);
        }
    }

    // 模板清单

    private void templateRows(SwPanel p) {
        intro = p.add(new SwLabel(Names.t("native.loading")).color(Tone.SECONDARY));
        HRow retryRow = p.add(new HRow());
        retry = retryRow.add(new SwButton(Names.t("native.content.retry"), SwButton.Style.GHOST, () -> {
            request(true);
            panel.refresh();
        }).size(SwButton.Size.SM));
        SwTextField search = p.add(new SwTextField(Names.t("native.content.search"), 128, v -> {
            query = v.trim();
            panel.refresh();
        }).leadingIcon(UiIcon.SEARCH).clearable(true));
        search.setValue(query);
        list = new SwList<>(new Row());
        list.onClick((t, mods) -> select(t));
        list.emptyState(Names.t("native.loading"));
        listBox = p.add(new Fixed(list, listHeight(0)));
        actions = p.add(new SwPanel().gap(BTN_GAP).padding(0f));
        rows.onSync(() -> {
            sync();
            retryRow.visible = failed;
        });
    }

    private void request(boolean refresh) {
        Templates t = st.templates(s.id(), QUERY);
        if (!refresh && t != null && t.complete() || inFlight) {
            return;
        }
        failed = false;
        inFlight = true;
        st.requestTemplates(s.id(), QUERY, refresh, got -> {
            inFlight = false;
            failed = !got.complete();
        });
    }

    /** 预览用：这个结构的内容页选中的模板 ID，没选为 null。 */
    @Nullable
    static ResourceLocation selectedTemplate(ResourceLocation structure) {
        return structure.equals(selFor) ? selTpl : null;
    }

    /** 预览用：这个结构的内容页选中的模板拿进库后的条目 ID，没有是空串。 */
    static String selectedEntry(ResourceLocation structure) {
        if (!structure.equals(selFor) || selTpl == null) {
            return "";
        }
        Templates t = NativeClientState.get().templates(structure, QUERY);
        if (t != null) {
            for (NativeTemplateInfo i : t.items()) {
                if (i.id().equals(selTpl)) {
                    return i.entry();
                }
            }
        }
        return "";
    }

    static List<Key> poolKeys(ResourceLocation structure) {
        List<Key> out = new ArrayList<>();
        for (ResourceLocation p : POOLS.getOrDefault(structure, Set.of())) {
            out.add(new Key(NativeKind.POOL, p));
        }
        return out;
    }

    private void sync() {
        Templates t = st.templates(s.id(), QUERY);
        boolean ready = t != null && t.complete();
        if (t == null && !failed) {
            // 动作成功、应用了池的改动后缓存被清掉，这里补取
            request(false);
        }
        if (ready) {
            Set<ResourceLocation> pools = new LinkedHashSet<>();
            for (NativeTemplateInfo i : t.items()) {
                if (i.pool() != null) {
                    pools.add(i.pool());
                }
            }
            POOLS.put(s.id(), pools);
        }
        if (failed) {
            intro.text(Names.t("native.content.load_failed"));
        } else if (!ready) {
            intro.text(Names.t("native.loading"));
        } else if (t.items().isEmpty()) {
            intro.text(Names.t("native.content.none"));
        } else {
            intro.text(Names.t("native.content.intro", Math.max(t.total(), t.items().size())));
        }
        List<NativeTemplateInfo> shown = new ArrayList<>();
        if (ready) {
            String q = query.toLowerCase(Locale.ROOT);
            for (NativeTemplateInfo i : t.items()) {
                if (q.isEmpty() || i.id().toString().contains(q)) {
                    shown.add(i);
                }
            }
        }
        if (!shown.equals(list.items())) {
            list.setItems(shown);
        }
        list.emptyState(!ready ? Names.t(failed ? "native.content.load_failed" : "native.loading")
                : query.isEmpty() ? Names.t("native.content.none") : Names.t("native.content.no_match", query));
        listBox.height(listHeight(shown.size()));
        NativeTemplateInfo sel = selected(shown);
        list.setSelection(sel == null ? Set.of() : Set.of(sel));
        String sig = sel == null ? "-" : signature(sel);
        if (!sig.equals(actionsFor)) {
            actionsFor = sig;
            actions.clear();
            weightFor = null;
            weightField = null;
            weightRow = null;
            buildActions(actions, sel);
        }
        syncWeight();
    }

    private void syncWeight() {
        NativeTemplateInfo t = weightFor;
        if (t == null || weightField == null || weightRow == null || t.pool() == null) {
            return;
        }
        if (!weightField.isFocused()) {
            weightField.setValue(Math.max(1, weight(t)), false);
        }
        NativeDraft d = st.draft(poolKey(t.pool()));
        NativeDetail det = st.detail(poolKey(t.pool()));
        String path = WEIGHTS + t.id();
        boolean differs = d != null ? d.differsFromDefault(path) : det != null && det.overridden(path);
        weightRow.onReset(panel.canEdit() && differs ? () -> {
            NativeDraft dr = st.draftOrCreate(poolKey(t.pool()));
            if (dr != null) {
                dr.reset(path);
                panel.onDraftChanged(poolKey(t.pool()));
            }
        } : null);
        boolean edited = d != null && d.edited(path);
        Component later = edited ? null : NativeParamRows.restartLines(det, path);
        weightRow.footnote(later != null ? later : edited ? Names.t("native.restart") : null);
    }

    private static float listHeight(int n) {
        int r = Math.max(LIST_MIN_ROWS, Math.min(LIST_MAX_ROWS, n));
        return r * (rowH() + LIST_ROW_GAP) + LIST_INSETS;
    }

    // 两行字的行高随主题和缩放变，写死会叠字
    private static float rowH() {
        // 上下各留 3：进度主题每行带 1 像素边框，留少了第二行会压到底边
        return (float) Math.ceil(ROW_TOP + UiText.lineHeight(TextRole.BODY) + 1f + UiText.lineHeight(TextRole.CAPTION)
                + ROW_TOP - 1f);
    }

    @Nullable
    private NativeTemplateInfo selected(List<NativeTemplateInfo> shown) {
        if (!s.id().equals(selFor) || selTpl == null) {
            return null;
        }
        for (NativeTemplateInfo i : shown) {
            if (i.id().equals(selTpl)) {
                return i;
            }
        }
        return null;
    }

    private void select(NativeTemplateInfo t) {
        selFor = s.id();
        selTpl = t.id();
        if (t.pool() != null) {
            st.ensureDetail(poolKey(t.pool()));
        }
        panel.refresh();
    }

    /** 操作区按这些重建；权重框里的数不进来（syncWeight 单独同步），免得边输入边重建。 */
    private String signature(NativeTemplateInfo t) {
        boolean poolReady = t.pool() != null && st.detail(poolKey(t.pool())) != null;
        return t.id() + "|" + t.pool() + "|" + t.state() + "|" + t.entry() + "|" + removed(t) + "|" + poolReady
                + "|" + panel.canEdit();
    }

    private void buildActions(SwPanel p, @Nullable NativeTemplateInfo t) {
        if (t == null) {
            p.add(new SwLabel(Names.t("native.content.select_hint")).role(TextRole.CAPTION).color(Tone.HINT));
            return;
        }
        p.add(idLabel(t.id().toString(), Tone.SECONDARY));
        boolean edit = panel.canEdit();
        Component needEdit = Names.t("library.need_edit");
        List<ResourceLocation> ids = List.of(t.id());
        boolean adopted = !t.entry().isEmpty();
        HRow r = p.add(new HRow().gap(BTN_GAP).wrap(true));
        if (adopted) {
            r.add(button("native.content.open_entry", SwButton.Style.GHOST, true, null,
                    () -> openEntry(t.entry())));
        }
        switch (t.state()) {
            case ADDED -> r.add(button("native.content.revert_added", SwButton.Style.SECONDARY, edit, needEdit,
                    () -> run(NativeAction.REVERT_TEMPLATE, ids, "{}", false)));
            case REPLACED, BLOCKED, SOURCE_MISSING -> {
                if (adopted) {
                    r.add(button("native.content.update", SwButton.Style.SECONDARY, edit, needEdit,
                            () -> run(NativeAction.APPLY_TEMPLATE, ids, entryArg(t.entry()), false)));
                }
                r.add(button("native.content.revert", SwButton.Style.SECONDARY, edit, needEdit,
                        () -> run(NativeAction.REVERT_TEMPLATE, ids, "{}", false)));
            }
            default -> {
                if (adopted) {
                    r.add(button("native.content.apply", SwButton.Style.PRIMARY, edit, needEdit,
                            () -> run(NativeAction.APPLY_TEMPLATE, ids, entryArg(t.entry()), false)));
                } else {
                    r.add(button("native.content.adopt", SwButton.Style.PRIMARY, edit, needEdit,
                            () -> run(NativeAction.ADOPT_TEMPLATE, ids, "{}", false)));
                }
            }
        }
        if (t.pool() != null && t.state() != TemplateState.ADDED) {
            poolActions(p, t, edit, needEdit);
        }
    }

    private void poolActions(SwPanel p, NativeTemplateInfo t, boolean edit, Component needEdit) {
        ResourceLocation pool = t.pool();
        Key k = poolKey(pool);
        boolean ready = st.detail(k) != null;
        boolean gone = removed(t);
        p.add(idLabel(Names.t("native.content.pool", pool.toString()).getString(), Tone.HINT));
        String path = WEIGHTS + t.id();
        SwNumberField nf = new SwNumberField(1, 150, 1, true, null, v -> {
            NativeDraft d = st.draftOrCreate(k);
            if (d != null) {
                d.set(path, new JsonPrimitive((int) Math.round(v)));
                panel.onDraftChanged(k);
            }
        });
        FieldRow fr = new FieldRow(Names.t("native.param.pool_weight"), nf).showResetSlot(true).stackWhenPlain(true)
                .proColumns(ParamRows.adv());
        fr.compact(panel.libScreen().compactDensity());
        fr.help(Names.t("native.param.pool_weight.help"));
        nf.readOnly(!edit || !ready || gone);
        p.add(fr);
        weightFor = t;
        weightField = nf;
        weightRow = fr;

        HRow r = p.add(new HRow().gap(BTN_GAP).wrap(true));
        Component wait = ready ? needEdit : Names.t("native.loading");
        r.add(button(gone ? "native.content.pool_restore" : "native.content.pool_remove", SwButton.Style.SECONDARY,
                edit && ready, wait, () -> setRemoved(t, !gone)));
        JsonObject arg = new JsonObject();
        arg.addProperty("pool", pool.toString());
        r.add(button("native.content.pool_copy", SwButton.Style.GHOST, edit, needEdit,
                () -> run(NativeAction.ADOPT_TEMPLATE, List.of(t.id()), arg.toString(), false)));
        // 新加的那块照 t 的投影和处理器放；权重不填时服务端照 t 的权重
        r.add(button("native.content.pool_add", SwButton.Style.GHOST, edit, needEdit,
                () -> EntryPickerModal.openForPool(panel.libScreen(), t.id(), entry -> {
                    JsonObject a = new JsonObject();
                    a.addProperty("pool", pool.toString());
                    a.addProperty("entry", entry);
                    run(NativeAction.APPLY_TEMPLATE, List.of(t.id()), a.toString(), false);
                })));
        p.add(new SwLabel(Names.t("native.content.pool_restart")).role(TextRole.CAPTION).color(Tone.HINT));
    }

    private static SwLabel idLabel(String text, Tone tone) {
        SwLabel l = new SwLabel(Component.literal(text)).role(TextRole.CAPTION).color(tone).maxLines(1);
        l.tooltip(SwTooltip.of(Component.literal(text)));
        return l;
    }

    private static SwButton button(String key, SwButton.Style style, boolean enabled, @Nullable Component why,
                                   Runnable onClick) {
        SwButton b = new SwButton(Names.t(key), style, onClick).size(SwButton.Size.SM);
        b.enabled(enabled);
        b.tooltip(enabled || why == null ? null : SwTooltip.of(why));
        return b;
    }

    // 模板池：权重、移出、放回都记在池的草稿里，走应用条提交，重启后生效

    private static Key poolKey(ResourceLocation pool) {
        return new Key(NativeKind.POOL, pool);
    }

    /** 草稿 → 详情 → null（池的详情还没到）。 */
    @Nullable
    private JsonElement poolValue(ResourceLocation pool, String path) {
        Key k = poolKey(pool);
        NativeDraft d = st.draft(k);
        if (d != null) {
            return d.value(path);
        }
        NativeDetail det = st.detail(k);
        return det == null ? null : det.current(path);
    }

    private boolean removed(NativeTemplateInfo t) {
        if (t.pool() == null) {
            return false;
        }
        JsonElement v = poolValue(t.pool(), REMOVE);
        return v == null ? t.state() == TemplateState.REMOVED : NativeDetail.strings(v).contains(t.id().toString());
    }

    private void setRemoved(NativeTemplateInfo t, boolean remove) {
        Key k = poolKey(t.pool());
        NativeDraft d = st.draftOrCreate(k);
        if (d == null) {
            return;
        }
        List<String> cur = NativeDetail.strings(d.value(REMOVE));
        String id = t.id().toString();
        cur.remove(id);
        if (remove) {
            cur.add(id);
        }
        if (cur.isEmpty()) {
            d.set(REMOVE, JsonNull.INSTANCE);
        } else {
            JsonArray a = new JsonArray();
            cur.forEach(a::add);
            d.set(REMOVE, a);
        }
        panel.onDraftChanged(k);
    }

    // 代码放方块的结构

    private void codeRows(SwPanel p) {
        p.add(new SwLabel(Names.t("native.content.code")).color(Tone.SECONDARY));
        HRow r = p.add(new HRow().gap(BTN_GAP).wrap(true));
        SwButton sample = r.add(new SwButton(Names.t("native.menu.sample"), SwButton.Style.SECONDARY,
                () -> run(NativeAction.GENERATE_SAMPLE, List.of(s.id()), "", false)).size(SwButton.Size.SM));
        rows.onSync(() -> {
            boolean can = ClientSession.can(Perm.PLACE) && st.available();
            sample.enabled(can);
            sample.tooltip(can ? null : SwTooltip.of(Names.t("native.need_place")));
        });
    }

    // 整座替换

    private void replaceRows(SwPanel p) {
        SwLabel now = p.add(new SwLabel(Component.empty()).color(Tone.SECONDARY));
        HRow r = p.add(new HRow().gap(BTN_GAP).wrap(true));
        SwButton pick = r.add(new SwButton(Names.t("native.content.replace_pick"), SwButton.Style.SECONDARY,
                this::pickReplacement).size(SwButton.Size.SM));
        SwButton open = r.add(new SwButton(Names.t("native.content.open_entry"), SwButton.Style.GHOST,
                () -> openEntry(replacedBy())).size(SwButton.Size.SM));
        SwButton cancel = r.add(new SwButton(Names.t("native.content.replace_cancel"), SwButton.Style.GHOST,
                () -> run(NativeAction.SET_REPLACED_BY, List.of(s.id()), entryArg(""), false))
                .size(SwButton.Size.SM));
        rows.onSync(() -> {
            String by = replacedBy();
            boolean has = !by.isEmpty();
            now.text(has ? Names.t("native.content.replaced_by", entryName(by))
                    : Names.t("native.content.replace_hint"));
            pick.label(Names.t(has ? "native.content.replace_change" : "native.content.replace_pick"));
            open.visible = has;
            cancel.visible = has;
            boolean edit = panel.canEdit();
            pick.enabled(edit);
            cancel.enabled(edit);
            pick.tooltip(edit ? null : SwTooltip.of(Names.t("library.need_edit")));
            open.enabled(LibraryClientState.get().summary(by) != null);
        });
    }

    /** 详情建好后摘要可能已经被推送换过，按最新的读。 */
    private String replacedBy() {
        NativeStructureSummary cur = st.structure(s.id());
        return (cur == null ? s : cur).replacedBy();
    }

    private void pickReplacement() {
        if (!panel.canEdit()) {
            return;
        }
        EntryPickerModal.open(panel.libScreen(), s.id(),
                entry -> run(NativeAction.SET_REPLACED_BY, List.of(s.id()), entryArg(entry), false));
    }

    static Component entryName(String id) {
        EntrySummary e = LibraryClientState.get().summary(id);
        return Component.literal(e == null || e.name().isEmpty() ? id : e.name());
    }

    private void openEntry(String id) {
        if (!id.isEmpty() && LibraryClientState.get().summary(id) != null) {
            panel.libScreen().openInLibrary(id);
        }
    }

    // 发动作

    static String entryArg(String entry) {
        JsonObject o = new JsonObject();
        o.addProperty("entry", entry);
        return o.toString();
    }

    /**
     * 发一个内容动作。少了数据标记（NEED_CONFIRM）问一句再带 confirm 重发；比对不过（MISMATCH）只列差异。
     * 成功后模板清单的状态变了，清掉缓存重取。
     */
    private void run(NativeAction action, List<ResourceLocation> ids, String arg, boolean confirm) {
        st.action(action, NativeKind.STRUCTURE, ids, arg, confirm, r -> {
            if (r.status() == NativeActionStatus.NEED_CONFIRM && !confirm) {
                ConfirmModal.open(panel.libScreen(), Names.t("native.content.confirm_title"), lines(r.lines()),
                        Names.t("native.content.confirm_anyway"), false, null, c -> run(action, ids, arg, true));
                return;
            }
            if (r.status() == NativeActionStatus.MISMATCH) {
                ConfirmModal.openChoice(panel.libScreen(), Names.t("native.content.mismatch_title"),
                        lines(r.lines()), List.of(Names.t("confirm.ok")), -1, c -> {
                        });
                return;
            }
            panel.view().report(r, true);
            if (r.status() == NativeActionStatus.OK) {
                st.invalidateTemplates(s.id());
                if (s.klass() != ContentClass.CODE) {
                    request(true);
                }
                panel.refresh();
            }
        });
    }

    private static Component lines(List<Component> ls) {
        if (ls.isEmpty()) {
            return Names.t("native.action.failed");
        }
        var out = Component.empty();
        for (int i = 0; i < ls.size(); i++) {
            if (i > 0) {
                out.append("\n");
            }
            out.append(ls.get(i));
        }
        return out;
    }

    // 清单的一行：模板 ID 末段 + 状态徽标，下一行尺寸、被几个池用到、权重

    private final class Row implements SwList.RowRenderer<NativeTemplateInfo> {
        @Override
        public float height(NativeTemplateInfo item, boolean compact) {
            return rowH();
        }

        @Override
        public void render(GuiGraphics g, NativeTemplateInfo t, float x, float y, float w, float h,
                           SwList.RowState state, float mx, float my) {
            boolean gone = removed(t);
            TemplateState shown = gone ? TemplateState.REMOVED
                    : t.state() == TemplateState.REMOVED ? TemplateState.ORIGINAL : t.state();
            Component badge = badge(shown);
            float left = (float) Math.floor(x) + ROW_PAD;
            float right = (float) Math.floor(x + w) - ROW_PAD;
            // 行高下面算进了字行的空白，字往下多挪 1 看上去才上下等距
            float line1 = (float) Math.floor(y) + ROW_TOP + 1f;
            float line2 = (float) Math.floor(line1 + UiText.lineHeight(TextRole.BODY) + 1f);
            try (UiBatch b = UiBatch.begin(g)) {
                float end = right;
                if (badge != null) {
                    float bw = (float) Math.ceil(UiText.width(badge, TextRole.CAPTION));
                    float by = line1 + (float) Math.floor((UiText.lineHeight(TextRole.BODY)
                            - UiText.lineHeight(TextRole.CAPTION)) / 2f);
                    b.text(badge, right - bw, by, TextRole.CAPTION, Ui.text(badgeTone(shown)));
                    end = right - bw - ROW_PAD * 2f;
                }
                b.textEllipsized(Component.literal(tail(t.id())), left, line1, Math.max(0f, end - left),
                        TextRole.BODY, Ui.text(gone ? Tone.HINT : Tone.PRIMARY));
                b.textEllipsized(meta(t), left, line2, Math.max(0f, right - left), TextRole.CAPTION,
                        Ui.text(Tone.HINT));
            }
            if (state.hovered()) {
                panel.libScreen().offerTooltip("native-tpl:" + t.id(), SwTooltip.of(Component.literal(t.id().toString())));
            }
        }
    }

    private static String tail(ResourceLocation id) {
        String p = id.getPath();
        int i = p.lastIndexOf('/');
        return i >= 0 && i < p.length() - 1 ? p.substring(i + 1) : p;
    }

    private Component meta(NativeTemplateInfo t) {
        Component size = Names.t("native.content.size", t.sizeX(), t.sizeY(), t.sizeZ());
        int w = weight(t);
        return w < 0 ? Names.t("native.content.meta_free", size, t.pools())
                : Names.t("native.content.meta", size, t.pools(), w);
    }

    /** 清单里的权重已经叠了服务端的记录；草稿里改了的按草稿显示。 */
    private int weight(NativeTemplateInfo t) {
        if (t.pool() == null || t.weight() < 0) {
            return t.weight();
        }
        JsonElement v = poolValue(t.pool(), WEIGHTS + t.id());
        return v != null && v.isJsonPrimitive() ? NativeDetail.intOf(v, t.weight()) : t.weight();
    }

    @Nullable
    private static Component badge(TemplateState st) {
        return st == TemplateState.ORIGINAL ? null
                : Names.t("native.content.state." + st.name().toLowerCase(Locale.ROOT));
    }

    private static Tone badgeTone(TemplateState st) {
        return switch (st) {
            case REPLACED, ADDED -> Tone.ACCENT;
            case BLOCKED, SOURCE_MISSING -> Tone.WARNING;
            default -> Tone.HINT;
        };
    }
}
