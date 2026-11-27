package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwIconButton;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Choice;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Row;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerPage;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Card;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.StructureEntry.LootRules;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;

/**
 * 详情「容器」页（规格 7.2，设计 15.3）：整体设置、默认战利品表，下面每个容器一张卡（四选一、选表、在预览里定位），
 * 页底统计。清单由服务端给，状态全在草稿的 loot.* 和 {@link ContainerModel} 里，这一页不另存。
 */
final class ContainersTab extends DetailTab {
    /** 清单要不到的结构（id|hash → 原因）：不放在页里，页重建时才不会反复发包；点「重试」或模板换了再问。 */
    private static final Map<String, ReqError> FAILED = new HashMap<>();

    private final DetailPanel panel;
    private final LibraryClientState st = LibraryClientState.get();
    private String builtState = "";
    @Nullable
    private S2CContainers list;
    private final List<CardUi> cards = new ArrayList<>();
    private final List<ClassicCit> clCards = new ArrayList<>();
    private List<Row> modelRows = List.of();

    ContainersTab(DetailPanel panel) {
        super(panel);
        this.panel = panel;
    }

    @Override
    boolean owns(String path) {
        return path.startsWith("loot.");
    }

    @Override
    String structureKey(StructureEntry e) {
        return e.template().containers().isEmpty() ? "none" : e.template().hash() + "|" + state(e);
    }

    private String state(StructureEntry e) {
        if (st.containers(e.id(), e.template().hash()) != null) {
            return "ok";
        }
        return FAILED.containsKey(key(e)) ? "err" : "wait";
    }

    private static String key(StructureEntry e) {
        return e.id() + "|" + e.template().hash();
    }

    @Override
    void build(SwPanel page, StructureEntry e) {
        if (book()) {
            buildBook(page, e);
            return;
        }
        boolean adv = Ui.skin().sectionBars();
        if (adv) {
            // 原型第一段也有标题条「容器内容」，说明字是白字
            page.add(section(Names.t("container.content")));
        }
        SwLabel intro = new SwLabel(Names.t("detail.containers.intro")).color(adv ? Tone.PRIMARY : Tone.SECONDARY)
                .maxLines(3);
        if (!adv && Ui.skin().plainControls()) {
            // 原型说明到「整体设置」比块距多 1
            SwPanel introBox = page.add(new SwPanel().gap(0f).padding(0f));
            introBox.add(intro);
            introBox.add(Paint.fixed(1f, (g, x, y, w, h, mx, my, hov) -> {
            }));
        } else {
            page.add(intro);
        }
        if (e.template().containers().isEmpty()) {
            builtState = "none";
            page.add(new SwLabel(Names.t("container.none")).role(TextRole.CAPTION).color(Tone.HINT).maxLines(2));
            return;
        }
        buildOverall(page);
        String hash = e.template().hash();
        list = st.containers(e.id(), hash);
        if (list == null && !FAILED.containsKey(key(e))) {
            String k = key(e);
            // 回调可能当场就来（离线、发包失败）：只记结果，重建交给 tick 发现状态变了再做，不在建页中途重入
            st.requestContainers(e.id(), hash, reply -> {
                if (reply.list() != null) {
                    FAILED.remove(k);
                } else {
                    FAILED.put(k, reply.error() == null ? ReqError.ERROR : reply.error());
                }
            });
            list = st.containers(e.id(), hash);
        }
        builtState = state(e);
        // 经典菜单原型里容器一个挨一个排在默认表下面，没有段头
        boolean classic = !adv && Ui.skin().plainControls();
        SectionHeader head = classic ? null : page.add(section(Names.t("container.section")));
        if (list != null) {
            if (head != null) {
                head.trailing(Names.t("container.count", list.total()));
            }
            SwPanel group = page.add(new SwPanel().gap(adv || classic ? 0f : UiTheme.S4));
            for (ContainerInfo c : list.items()) {
                if (classic) {
                    clCards.add(group.add(new ClassicCit(c)));
                    continue;
                }
                if (adv && !cards.isEmpty()) {
                    group.add(Paint.fixed(12f, ContainersTab::paintRule));
                }
                cards.add(new CardUi(group, c));
            }
            page.add(new Paint(this::footerHeight, this::paintFooter));
        } else if (FAILED.containsKey(key(e))) {
            ReqError err = FAILED.get(key(e));
            page.add(new SwLabel(Names.t(switch (err) {
                case DENIED -> "container.denied";
                case BUSY -> "container.busy";
                default -> "container.unreadable";
            })).role(TextRole.CAPTION).color(Tone.HINT).maxLines(2));
            HRow retry = page.add(new HRow());
            retry.add(new SwButton(Names.t("container.retry"), SwButton.Style.SECONDARY, () -> {
                FAILED.remove(key(e));
                panel.rebuildTab();
            }));
            retry.add(new Paint(w -> 0f, (g, x, y, w, h, mx, my, hov) -> {
            }), -1f);
        } else {
            page.add(new SwLabel(Names.t("container.loading")).role(TextRole.CAPTION).color(Tone.HINT));
        }
        rows.onSync(this::syncAll);
    }

    // ================================================================ 整体设置、默认战利品表

    private SwSegmented<LootMode> overall;
    private FieldRow defaultRow;
    private TableField defaultField;
    private SwButton defaultPick;

    private void buildOverall(SwPanel page) {
        List<SwDropdown.Option<LootMode>> opts = new ArrayList<>();
        for (LootMode m : LootMode.values()) {
            opts.add(SwDropdown.Option.of(m, Names.enumName(m)));
        }
        overall = new SwSegmented<>(opts, null, v -> {
            if (v != null) {
                host.set("loot.mode", new JsonPrimitive(Names.serialized(v)));
            }
        });
        boolean adv = Ui.skin().sectionBars();
        if (adv) {
            overall.separate(true);
            page.add(new AdvancementField(Names.t("container.overall"), overall));
        } else {
            page.add(new FieldRow(Names.t("container.overall"), overall).compact(host.screen().compactDensity())
                    .stackWhenPlain(true));
        }
        Runnable pick = () -> {
            StructureEntry w = host.working();
            LootTablePicker.open(host.screen(), w == null ? null : w.loot().table(), Names.param("loot.table"),
                    t -> host.set("loot.table", new JsonPrimitive(t.toString())));
        };
        HRow row = new HRow().gap(UiTheme.S2);
        defaultField = row.add(new TableField(pick), -1f);
        // 经典菜单原型的「选表…」是 60 宽的定宽按钮
        defaultPick = row.add(pickButton(pick), !adv && Ui.skin().plainControls() ? 60f : pickWidth());
        if (adv) {
            // 原型这一行只有标签和表名框；出错、警告另起一行写在控件列下面
            page.add(new AdvancementField(Names.param("loot.table"), row));
            page.add(new Paint(w -> advTableNote == null ? 0f : 10f, (g, x, y, w, h, mx, my, hov) -> {
                if (advTableNote != null) {
                    UiText.draw(g, advTableNote, x + AdvancementField.LABEL_W + AdvancementField.LABEL_GAP, y + 1f,
                            TextRole.BODY, pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(advTableNoteColor));
                }
            }));
            defaultRow = null;
        } else {
            defaultRow = page.add(new FieldRow(Names.param("loot.table"), row).compact(host.screen().compactDensity())
                    .stackWhenPlain(true));
        }
    }

    @Nullable
    private Component advTableNote;
    private int advTableNoteColor;

    /** 原型 .hr：上下各空 5、2 高凹线（上黑下 #3a3a3a）。 */
    private static void paintRule(net.minecraft.client.gui.GuiGraphics g, float x, float y, float w, float h, float mx,
                                  float my, boolean hov) {
        try (pers.roinflam.structworkshop.client.ui.kit.UiBatch b = pers.roinflam.structworkshop.client.ui.kit.UiBatch.begin(g)) {
            float lx = (float) Math.floor(x), rx = (float) Math.floor(x + w), ly = (float) Math.floor(y) + 5f;
            b.quad(lx, ly, rx, ly + 1f, 0xFF000000);
            b.quad(lx, ly + 1f, rx, ly + 2f, 0xFF3A3A3A);
        }
    }

    private static SwButton pickButton(Runnable r) {
        return new SwButton(Names.t("container.pick"), SwButton.Style.GHOST, r);
    }

    /** 「选表…」只按字宽，不套按钮的最小宽。 */
    private static float pickWidth() {
        return UiText.width(Names.t("container.pick"), TextRole.BODY) + 2f * UiTheme.S4;
    }

    // ================================================================ 同步

    private void syncAll() {
        StructureEntry w = host.working();
        if (w == null) {
            return;
        }
        boolean can = host.canEdit();
        LootRules rules = w.loot();
        if (overall != null) {
            overall.setValue(rules.mode(), false);
            overall.readOnly(!can);
            modelRows = list == null ? List.of() : ContainerModel.rows(rules, list.items());
            boolean used = ContainerPage.defaultTableUsed(rules, modelRows);
            defaultField.set(rules.table().toString(), false);
            defaultField.enabled(used);
            defaultPick.enabled(used && can);
            List<pers.roinflam.structworkshop.data.FieldError> errs = host.errorsFor("loot.table");
            Component err = ParamRows.errorText(errs, pers.roinflam.structworkshop.data.Severity.ERROR);
            Component warn = ParamRows.errorText(errs, pers.roinflam.structworkshop.data.Severity.WARNING);
            if (defaultRow == null) {
                advTableNote = err != null ? err : warn;
                advTableNoteColor = err != null ? 0xFFFF5555 : 0xFFFFFF55;
            } else {
                defaultRow.error(err);
                // 经典菜单原型这里没有说明行，用不上时输入框灰掉已经看得出
                Component note = rules.mode() == LootMode.TABLE || Ui.skin().plainControls() ? null
                        : Names.t(used ? "container.default_used" : "container.default_note");
                defaultRow.footnote(warn != null ? warn : note);
            }
        }
        for (int i = 0; i < cards.size() && i < modelRows.size(); i++) {
            cards.get(i).sync(rules, modelRows.get(i), can);
        }
        for (int i = 0; i < clCards.size() && i < modelRows.size(); i++) {
            clCards.get(i).sync(rules, modelRows.get(i), can);
        }
    }

    @Override
    void tick() {
        StructureEntry w = host.working();
        if (w == null) {
            return;
        }
        if (!builtState.equals(w.template().containers().isEmpty() ? "none" : state(w))) {
            panel.refresh();
            return;
        }
        BlockPos at = panel.located();
        for (CardUi c : cards) {
            c.locate.toggled(c.info.pos().equals(at));
        }
        BlockPos want = panel.pendingContainer();
        if (want != null && list != null) {
            int i = ContainerPage.indexOf(list.items(), want);
            SwWidget anchor = i < 0 ? null : !bkCards.isEmpty() ? bkCards.get(i)
                    : !clCards.isEmpty() ? clCards.get(i) : cards.get(i).card;
            if (anchor == null) {
                panel.clearPendingContainer();
            } else if (anchor.fh() > 0f) {
                panel.clearPendingContainer();
                panel.scrollParamsTo(anchor);
                panel.locate(want);
            }
        }
    }

    @Override
    void close() {
        panel.locate(null);
    }

    private float footerHeight(float w) {
        StructureEntry e = host.working();
        if (e == null || list == null) {
            return 0f;
        }
        return footerLines(e).size() * UiText.lineHeight(TextRole.CAPTION);
    }

    private List<Component> footerLines(StructureEntry e) {
        ContainerModel.Stats s = ContainerModel.stats(e.loot(), list.items(), list.total(),
                e.template().containers().size());
        List<Component> out = new ArrayList<>();
        for (ContainerPage.Line l : ContainerPage.footer(e.loot(), s, S2CContainers.MAX_ITEMS)) {
            out.add(Names.t(l.key(), l.args()));
        }
        return out;
    }

    private void paintFooter(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null || list == null) {
            return;
        }
        List<Component> lines = footerLines(e);
        float lh = UiText.lineHeight(TextRole.CAPTION);
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < lines.size(); i++) {
                float ly = y + i * lh;
                float shown = b.textEllipsized(lines.get(i), x, ly, w, TextRole.CAPTION, Ui.text(Tone.HINT));
                if (hov && my >= ly && my < ly + lh && shown < UiText.width(lines.get(i), TextRole.CAPTION) - 0.5f) {
                    host.screen().offerTooltip(lines.get(i), SwTooltip.of(lines.get(i)));
                }
            }
        }
    }

    // ================================================================ 一个容器

    private final class CardUi {
        final ContainerInfo info;
        final Card card;
        final SwIconButton locate;
        final SwSegmented<Choice> seg;
        final HRow tableRow;
        final TableField tableField;
        final SwButton pick;
        @Nullable
        private Component now;

        CardUi(SwPanel group, ContainerInfo info) {
            this.info = info;
            boolean adv = Ui.skin().sectionBars();
            card = group.add(new Card().bare(adv));
            SwPanel body = card.content();
            if (adv) {
                // 原型 .ci：一行 20 高（进度框里的方块、白字名称、灰字坐标和「现在」、指南针方钮），
                // 下面的控件缩进 26、各隔 2
                body.gap(2f);
                HRow head = body.add(new HRow().gap(4f));
                head.add(Paint.fixed(20f, this::paintHeadAdv), -1f);
                locate = head.add(new SwIconButton(UiIcon.LOCATE, Names.t("container.locate"), this::toggleLocate)
                        .side(20f), 20f);
                HRow indent = body.add(new HRow().gap(0f));
                indent.add(Paint.fixed(0f, (g, x, y, w, h, mx, my, hov) -> {
                }), 26f);
                body = indent.add(new SwPanel().gap(2f), -1f);
            } else {
                HRow head = body.add(new HRow().gap(UiTheme.S3));
                head.add(Paint.fixed(16f, this::paintHead), -1f);
                locate = head.add(new SwIconButton(UiIcon.LOCATE, Names.t("container.locate"), this::toggleLocate));
                body.add(new Paint(w -> UiText.lineHeight(TextRole.BODY), this::paintNow));
            }
            List<SwDropdown.Option<Choice>> opts = new ArrayList<>();
            for (Choice c : Choice.values()) {
                opts.add(SwDropdown.Option.of(c, Names.t("container.choice." + c.name().toLowerCase(java.util.Locale.ROOT))));
            }
            seg = body.add(new SwSegmented<>(opts, null, this::choose).separate(adv));
            if (!info.lootable()) {
                seg.setDisabled(Choice.TABLE, Names.t("container.no_table"));
                body.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION), this::paintReason));
            }
            Runnable pickTable = this::pickTable;
            tableRow = body.add(new HRow().gap(UiTheme.S2));
            tableField = tableRow.add(new TableField(pickTable), -1f);
            pick = tableRow.add(pickButton(pickTable), pickWidth());
            tableRow.visible = false;
        }

        void sync(LootRules rules, Row row, boolean can) {
            ContainerPage.Card v = ContainerPage.card(rules, row);
            seg.setValue(v.choice(), false);
            seg.readOnly(!can);
            Component full = v.full() ? Names.t("container.full", LootRules.MAX_OVERRIDES) : null;
            seg.setDisabled(Choice.KEEP, full);
            seg.setDisabled(Choice.EMPTY, full);
            seg.setDisabled(Choice.TABLE, v.tableAllowed() ? full : Names.t("container.no_table"));
            tableRow.visible = v.showTable();
            tableField.set(v.table(), v.defaultTable());
            pick.enabled(can);
            now = Names.t("container.now", ContainerModel.nowText(row.now()));
        }

        private void choose(Choice c) {
            BlockPos pos = info.pos();
            host.edit(x -> {
                LootRules r = ContainerModel.choose(x.loot(), pos, c);
                return r == null ? x : x.withLoot(r);
            });
        }

        private void pickTable() {
            StructureEntry w = host.working();
            if (w == null) {
                return;
            }
            ResourceLocation cur = ResourceLocation.tryParse(tableField.text);
            BlockPos pos = info.pos();
            Component what = Names.t("picker.context.container", BuiltInRegistries.BLOCK.get(info.block()).getName(),
                    pos.getX(), pos.getY(), pos.getZ());
            LootTablePicker.open(host.screen(), cur, what, t -> host.edit(x -> {
                LootRules r = ContainerModel.pickTable(x.loot(), pos, t);
                return r == null ? x : x.withLoot(r);
            }));
        }

        private void toggleLocate() {
            if (info.pos().equals(panel.located())) {
                panel.locate(null);
            } else {
                panel.locate(info.pos());
            }
            locate.toggled(info.pos().equals(panel.located()));
        }

        private void paintHead(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
            var block = BuiltInRegistries.BLOCK.get(info.block());
            Component name = block.getName();
            Component pos = Component.literal("(" + info.pos().getX() + ", " + info.pos().getY() + ", "
                    + info.pos().getZ() + ")");
            ItemStack stack = new ItemStack(block.asItem());
            float icon = 16f;
            float tx = x + icon + UiTheme.S3;
            float posW = UiText.width(pos, TextRole.BODY);
            float nameMax = Math.max(0f, x + w - tx - posW - UiTheme.S3);
            float ty = UiText.centerY(y, h, TextRole.BODY);
            float shown;
            try (UiBatch b = UiBatch.begin(g)) {
                if (stack.isEmpty()) {
                    b.icon(UiIcon.CHEST, x + (icon - UiTheme.ICON) / 2f, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON,
                            Ui.text(Tone.SECONDARY));
                } else {
                    b.item(stack, x, y + (h - icon) / 2f);
                }
                shown = b.textEllipsized(name, tx, ty, nameMax, TextRole.BODY, Ui.text(Tone.PRIMARY));
                b.textEllipsized(pos, tx + shown + UiTheme.S3, ty, Math.max(0f, x + w - tx - shown - UiTheme.S3),
                        TextRole.BODY, Ui.text(Tone.HINT));
            }
            if (hov && mx < tx + shown) {
                host.screen().offerTooltip(info, new SwTooltip(name, Component.literal(info.block().toString()), null));
            }
        }

        private void paintHeadAdv(GuiGraphics g, float x0, float y0, float w, float h, float mx, float my, boolean hov) {
            var block = BuiltInRegistries.BLOCK.get(info.block());
            Component name = block.getName();
            Component pos = Component.literal(info.pos().getX() + ", " + info.pos().getY() + ", " + info.pos().getZ());
            ItemStack stack = new ItemStack(block.asItem());
            float x = (float) Math.floor(x0);
            float y = (float) Math.floor(y0);
            float right = (float) Math.floor(x0 + w);
            float ty = y + 6f;
            float nameX = x + 26f;
            float shown;
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, pers.roinflam.structworkshop.client.ui.theme.Part.SLOT,
                        pers.roinflam.structworkshop.client.ui.theme.PartState.NORMAL
                                .withSelected(info.pos().equals(panel.located())), x, y, 20f, 20f);
                if (!stack.isEmpty()) {
                    b.item(stack, x + 2f, y + 2f);
                }
                shown = b.textEllipsized(name, nameX, ty, Math.max(0f, right - nameX), TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
                float px = nameX + shown + 6f;
                float pw = b.textEllipsized(pos, px, ty, Math.max(0f, right - px), TextRole.BODY, Ui.text(Tone.SECONDARY));
                float nx = px + pw + 8f;
                if (now != null && nx < right) {
                    b.textEllipsized(now, nx, ty, right - nx, TextRole.BODY, Ui.text(Tone.SECONDARY));
                }
            }
            if (hov && mx >= nameX && mx < nameX + shown) {
                host.screen().offerTooltip(info, new SwTooltip(name, Component.literal(info.block().toString()), null));
            } else if (hov && now != null && mx >= nameX + shown) {
                host.screen().offerTooltip(now, SwTooltip.of(now));
            }
        }

        private void paintNow(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
            if (now == null) {
                return;
            }
            float shown;
            try (UiBatch b = UiBatch.begin(g)) {
                shown = b.textEllipsized(now, x, y, w, TextRole.BODY, Ui.text(Tone.SECONDARY));
            }
            if (hov && shown < UiText.width(now, TextRole.BODY) - 0.5f) {
                host.screen().offerTooltip(now, SwTooltip.of(now));
            }
        }

        private void paintReason(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
            try (UiBatch b = UiBatch.begin(g)) {
                int c = Ui.text(Tone.HINT);
                b.icon(UiIcon.INFO, x, y + (h - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL, c);
                float tx = x + UiTheme.ICON_SMALL + UiTheme.S1 + 1f;
                b.textEllipsized(Names.t("container.no_table"), tx, UiText.centerY(y, h, TextRole.CAPTION),
                        Math.max(0f, x + w - tx), TextRole.CAPTION, c);
            }
        }
    }

    // ================================================================ 经典菜单的一个容器

    /**
     * 照原版列表行排，一个 60 高：左边 32 的物品图标从 (3, 3) 起，右边三行字从 x = 38 起、y = 4 / 15 / 26
     * （名字白字紧跟灰字坐标；灰字「现在装着什么」；选了战利品表的写表 ID + 隔 4 的黄字「[选表…]」，不支持的写原因），
     * 右上角「在预览中定位」小按钮（y = 3、离右边 2），下面 y = 37 一排四个按钮从 x = 38 到离右边 2。
     * 正在定位的那个画成选中行（黑底白边），小按钮同时按选中画。
     */
    private final class ClassicCit extends Box {
        private static final float H = 60f, TEXT_X = 38f, PAD = 2f, LINE1 = 4f, LINE2 = 15f, LINE3 = 26f, OPTS_Y = 37f;

        final ContainerInfo info;
        @Nullable
        private ContainerPage.Card view;
        @Nullable
        private Component now;
        private final SwButton locate;
        private final SwSegmented<Choice> seg;
        private final Paint third;

        ClassicCit(ContainerInfo info) {
            this.info = info;
            locate = add(new SwButton(Names.t("container.locate"), SwButton.Style.SECONDARY, this::toggleLocate)
                    .size(SwButton.Size.SM));
            List<SwDropdown.Option<Choice>> opts = new ArrayList<>();
            for (Choice c : Choice.values()) {
                opts.add(SwDropdown.Option.of(c, Names.t("container.choice." + c.name().toLowerCase(java.util.Locale.ROOT))));
            }
            seg = add(new SwSegmented<>(opts, null, this::choose));
            if (!info.lootable()) {
                seg.setDisabled(Choice.TABLE, Names.t("container.no_table"));
            }
            third = add(new Paint(w -> UiText.lineHeight(TextRole.BODY), null) {
                @Override
                protected boolean clickable() {
                    return showTable() && host.canEdit();
                }

                @Override
                protected Cursor hoverCursor(float mx, float my) {
                    return clickable() && mx >= linkX() ? Cursor.HAND : null;
                }

                @Override
                public void onClick(double mx, double my) {
                    if (mx >= linkX()) {
                        pickTable();
                    }
                }

                @Override
                protected void draw(GuiGraphics g, float mx, float my, float pt) {
                    paintThird(g, isHovered && mx >= linkX());
                }
            });
        }

        private boolean located() {
            return info.pos().equals(panel.located());
        }

        private boolean showTable() {
            return view != null && view.showTable();
        }

        private Component pickLink() {
            return Component.literal("[").append(Names.t("container.pick")).append("]");
        }

        private float linkX() {
            float x = third.fx();
            float right = x + third.fw();
            float lw = (float) Math.ceil(UiText.width(pickLink(), TextRole.BODY));
            float tw = view == null ? 0f : (float) Math.ceil(UiText.width(Component.literal(view.table()), TextRole.BODY));
            return (float) Math.floor(x + Math.min(tw, Math.max(0f, right - x - 4f - lw)) + 4f);
        }

        void sync(LootRules rules, Row row, boolean can) {
            view = ContainerPage.card(rules, row);
            seg.setValue(view.choice(), false);
            seg.readOnly(!can);
            Component full = view.full() ? Names.t("container.full", LootRules.MAX_OVERRIDES) : null;
            seg.setDisabled(Choice.KEEP, full);
            seg.setDisabled(Choice.EMPTY, full);
            seg.setDisabled(Choice.TABLE, view.tableAllowed() ? full : Names.t("container.no_table"));
            now = Names.t("container.now", ContainerModel.nowText(row.now()));
        }

        @Override
        public float preferredHeight(float width) {
            return H;
        }

        @Override
        protected void layout() {
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            float right = (float) Math.floor(fx() + fw()) - PAD;
            float lw = (float) Math.ceil(UiText.width(Names.t("container.locate"), TextRole.BODY)) + 12f;
            locate.selected(located());
            locate.bounds(right - lw, y + 3f, lw, 16f);
            seg.bounds(x + TEXT_X, y + OPTS_Y, Math.max(0f, right - x - TEXT_X), 20f);
            third.bounds(x + TEXT_X, y + LINE3, Math.max(0f, right - x - TEXT_X), UiText.lineHeight(TextRole.BODY));
        }

        @Override
        protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            float w = (float) Math.floor(fx() + fw()) - x;
            var block = BuiltInRegistries.BLOCK.get(info.block());
            ItemStack stack = new ItemStack(block.asItem());
            Component name = block.getName();
            Component pos = Component.literal("(" + info.pos().getX() + ", " + info.pos().getY() + ", "
                    + info.pos().getZ() + ")");
            float tx = x + TEXT_X;
            float textR = locate.fx() - 4f;
            float shown;
            try (UiBatch b = UiBatch.begin(g)) {
                if (located()) {
                    Ui.paint(b, Part.LIST_ROW, PartState.NORMAL.withSelected(true).withFocused(true), x, y, w, H);
                }
                if (!stack.isEmpty()) {
                    // 物品图标是 16 格，放大一倍画成 32；矩阵在登记时取，所以放大只管这一个
                    g.pose().pushPose();
                    g.pose().translate(x + 3f, y + 3f, 0f);
                    g.pose().scale(2f, 2f, 1f);
                    b.item(stack, 0f, 0f);
                    g.pose().popPose();
                }
                shown = b.textEllipsized(name, tx, y + LINE1, Math.max(0f, textR - tx), TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
                float px = tx + shown;
                if (px < textR) {
                    b.textEllipsized(pos, px, y + LINE1, textR - px, TextRole.BODY, Ui.text(Tone.SECONDARY));
                }
                if (now != null) {
                    b.textEllipsized(now, tx, y + LINE2, Math.max(0f, textR - tx), TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                }
            }
            if (isHovered && my < y + LINE2 && mx >= tx && mx < tx + shown) {
                host.screen().offerTooltip(info, new SwTooltip(name, Component.literal(info.block().toString()), null));
            }
        }

        private void paintThird(GuiGraphics g, boolean overLink) {
            float x = (float) Math.floor(third.fx());
            float y = (float) Math.floor(third.fy());
            float right = (float) Math.floor(third.fx() + third.fw());
            try (UiBatch b = UiBatch.begin(g)) {
                if (showTable()) {
                    float lx = linkX();
                    b.textEllipsized(Component.literal(view.table()), x, y, Math.max(0f, lx - 4f - x), TextRole.BODY,
                            Ui.text(Tone.PRIMARY));
                    boolean can = host.canEdit();
                    b.textEllipsized(pickLink(), lx, y, Math.max(0f, right - lx), TextRole.BODY,
                            Ui.text(!can ? Tone.DISABLED : overLink ? Tone.LINK_HOVER : Tone.LINK));
                } else if (!info.lootable()) {
                    b.textEllipsized(Names.t("container.no_table"), x, y, Math.max(0f, right - x), TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                }
            }
        }

        private void choose(Choice c) {
            BlockPos pos = info.pos();
            host.edit(x -> {
                LootRules r = ContainerModel.choose(x.loot(), pos, c);
                return r == null ? x : x.withLoot(r);
            });
        }

        private void pickTable() {
            StructureEntry w = host.working();
            if (w == null || view == null) {
                return;
            }
            ResourceLocation cur = ResourceLocation.tryParse(view.table());
            BlockPos pos = info.pos();
            Component what = Names.t("picker.context.container", BuiltInRegistries.BLOCK.get(info.block()).getName(),
                    pos.getX(), pos.getY(), pos.getZ());
            LootTablePicker.open(host.screen(), cur, what, t -> host.edit(x -> {
                LootRules r = ContainerModel.pickTable(x.loot(), pos, t);
                return r == null ? x : x.withLoot(r);
            }));
        }

        private void toggleLocate() {
            panel.locate(located() ? null : info.pos());
        }
    }

    // ================================================================ 只读的表 ID 框

    /** 只读的表 ID：输入框的底和边，前面箱子图标，放不下截短、悬停给全名；默认表在右端标「默认」。点一下同「选表…」。 */
    private final class TableField extends SwWidget {
        private final Runnable onPress;
        String text = "";
        private boolean isDefault;

        TableField(Runnable onPress) {
            super(Component.empty());
            this.onPress = onPress;
        }

        void set(String t, boolean def) {
            this.text = t;
            this.isDefault = def;
        }

        @Override
        public float preferredHeight(float width) {
            return Ui.metrics().inputH();
        }

        @Override
        protected boolean clickable() {
            return true;
        }

        @Override
        public boolean focusable() {
            return false;
        }

        @Override
        protected Cursor hoverCursor(float mx, float my) {
            return interactive() && host.canEdit() ? Cursor.HAND : null;
        }

        @Override
        public void onClick(double mx, double my) {
            if (host.canEdit()) {
                onPress.run();
            }
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            float hover = hoverAmount();
            float x = fx(), y = fy(), w = fw(), h = fh();
            Component value = Component.literal(text);
            Component tag = isDefault ? Names.t("container.default_tag") : null;
            float tagW = tag == null ? 0f : UiText.width(tag, TextRole.CAPTION) + UiTheme.S3;
            // 经典菜单照原版输入框：不画箱子图标，字离左边 4
            boolean plain = Ui.skin().plainControls();
            float tx = plain ? x + 4f : x + UiTheme.S3 + UiTheme.ICON + UiTheme.S2;
            float max = Math.max(0f, x + w - UiTheme.S3 - tagW - tx);
            float shown;
            try (UiBatch b = UiBatch.begin(g)) {
                PartState s = partState(hover, 0f);
                Ui.paint(b, Part.INPUT, s, x, y, w, h);
                Ui.paint(b, Part.INPUT_EDGE, s, x, y, w, h);
                if (!plain) {
                    b.icon(UiIcon.CHEST, x + UiTheme.S3, y + (h - UiTheme.ICON) / 2f, UiTheme.ICON, Ui.text(Tone.HINT));
                }
                shown = b.textEllipsized(value, tx, UiText.centerY(y, h, TextRole.BODY), max, TextRole.BODY,
                        plain ? stateColor(Ui.text(Tone.PRIMARY)) : Ui.text(Tone.PRIMARY));
                if (tag != null) {
                    float tw = UiText.width(tag, TextRole.CAPTION);
                    b.text(tag, x + w - UiTheme.S3 - tw, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                            Ui.text(Tone.HINT));
                }
            }
            if (isHovered && screen() != null && shown < UiText.width(value, TextRole.BODY) - 0.5f) {
                screen().offerTooltip(this, SwTooltip.of(value));
            }
        }
    }
    // ================================================================ 图册

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    private final List<BookCit> bkCards = new ArrayList<>();
    @Nullable
    private SwSegmented<LootMode> bkOverallSeg;

    /**
     * 图册「容器」页照原型 pageContainers 排：说明一段；「整体设置」圈字；「默认表」一行（用不上时整行铅笔灰）；
     * 每个容器一块（上面一条淡线，左边物品图标，右边名字、坐标、现在装着什么、行尾「在预览中定位」，下面四个圈字，
     * 不支持战利品表的写一行原因，选了战利品表的再一行表 ID +「选表…」）；页底一行统计。
     */
    private void buildBook(SwPanel page, StructureEntry e) {
        SwPanel p = page.add(new SwPanel().gap(0f).padding(0f));
        p.add(BookPaper.para(() -> Names.t("detail.containers.intro"), Tone.SECONDARY, 0f));
        if (e.template().containers().isEmpty()) {
            builtState = "none";
            p.add(BookPaper.gap(4f));
            p.add(BookPaper.para(() -> Names.t("container.none"), Tone.SECONDARY, 0f));
            return;
        }
        Runnable pickDefault = () -> {
            StructureEntry w = host.working();
            LootTablePicker.open(host.screen(), w == null ? null : w.loot().table(), Names.param("loot.table"),
                    t -> host.set("loot.table", new JsonPrimitive(t.toString())));
        };
        p.add(BookPaper.gap(2f));
        List<Component> modes = new ArrayList<>();
        for (LootMode m : LootMode.values()) {
            modes.add(Names.enumName(m));
        }
        p.add(BookPaper.labeled(Names.t("container.overall"), host::canEdit, BookPaper.options(() -> modes, i -> {
            StructureEntry w = host.working();
            return w != null && w.loot().mode() == LootMode.values()[i];
        }, i -> host.set("loot.mode", new JsonPrimitive(Names.serialized(LootMode.values()[i]))), host::canEdit)));
        p.add(tableLine(Names.t("container.default_short"), () -> {
            StructureEntry w = host.working();
            return w == null ? "" : w.loot().table().toString();
        }, pickDefault, this::defaultUsed));
        p.add(BookPaper.para(() -> {
            List<pers.roinflam.structworkshop.data.FieldError> errs = host.errorsFor("loot.table");
            Component err = ParamRows.errorText(errs, pers.roinflam.structworkshop.data.Severity.ERROR);
            return err != null ? err : ParamRows.errorText(errs, pers.roinflam.structworkshop.data.Severity.WARNING);
        }, Tone.DANGER, BookPaper.LABEL_W));

        String hash = e.template().hash();
        list = st.containers(e.id(), hash);
        if (list == null && !FAILED.containsKey(key(e))) {
            String k = key(e);
            st.requestContainers(e.id(), hash, reply -> {
                if (reply.list() != null) {
                    FAILED.remove(k);
                } else {
                    FAILED.put(k, reply.error() == null ? ReqError.ERROR : reply.error());
                }
            });
            list = st.containers(e.id(), hash);
        }
        builtState = state(e);
        if (list != null) {
            p.add(BookPaper.gap(4f));
            for (ContainerInfo c : list.items()) {
                bkCards.add(p.add(new BookCit(c)));
            }
            p.add(BookPaper.gap(4f));
            p.add(new Paint(w -> {
                StructureEntry x = host.working();
                return x == null || list == null ? 0f : footerLines(x).size() * BookPaper.LINE_H;
            }, (g, x, y, w, h, mx, my, hov) -> {
                StructureEntry en = host.working();
                if (en == null || list == null) {
                    return;
                }
                try (UiBatch b = UiBatch.begin(g)) {
                    float ly = (float) Math.floor(y) + 1f;
                    for (Component l : footerLines(en)) {
                        b.textEllipsized(l, (float) Math.floor(x), ly, w, TextRole.BODY, Ui.text(Tone.SECONDARY));
                        ly += BookPaper.LINE_H;
                    }
                }
            }));
        } else if (FAILED.containsKey(key(e))) {
            ReqError err = FAILED.get(key(e));
            p.add(BookPaper.gap(4f));
            p.add(BookPaper.para(() -> Names.t(switch (err) {
                case DENIED -> "container.denied";
                case BUSY -> "container.busy";
                default -> "container.unreadable";
            }), Tone.SECONDARY, 0f));
            p.add(BookPaper.linkLine(() -> Names.t("container.retry"), () -> {
                FAILED.remove(key(e));
                panel.rebuildTab();
            }, () -> true, 0f, 1f, BookPaper.LINE_H));
        } else {
            p.add(BookPaper.gap(4f));
            p.add(BookPaper.para(() -> Names.t("container.loading"), Tone.SECONDARY, 0f));
        }
        rows.onSync(this::syncBook);
    }

    private boolean defaultUsed() {
        StructureEntry w = host.working();
        return w != null && ContainerPage.defaultTableUsed(w.loot(), modelRows);
    }

    private void syncBook() {
        StructureEntry w = host.working();
        if (w == null) {
            return;
        }
        LootRules rules = w.loot();
        modelRows = list == null ? List.of() : ContainerModel.rows(rules, list.items());
        for (int i = 0; i < bkCards.size() && i < modelRows.size(); i++) {
            BookCit c = bkCards.get(i);
            c.row = modelRows.get(i);
            c.view = ContainerPage.card(rules, c.row);
        }
    }

    /**
     * 一行表 ID +「选表…」：label 不为空时前面是 42 宽的标签；ID 放不下截短补「…」，「选表…」跟在 ID 后面隔 6；
     * on 为假时整行铅笔灰、点不了。
     */
    private Paint tableLine(@Nullable Component label, java.util.function.Supplier<String> table, Runnable pick,
            java.util.function.BooleanSupplier on) {
        Component pk = Names.t("container.pick");
        return new Paint(w -> BookPaper.LINE_H, null) {
            private float textX() {
                return (float) Math.floor(fx()) + (label == null ? 0f : BookPaper.LABEL_W);
            }

            private float linkX() {
                float tw = BookPaper.width(Component.literal(table.get()));
                float room = fx() + fw() - textX() - 6f - BookPaper.width(pk);
                return (float) Math.floor(textX() + Math.min(tw, Math.max(0f, room)) + 6f);
            }

            @Override
            protected boolean clickable() {
                return on.getAsBoolean() && host.canEdit();
            }

            @Override
            protected Cursor hoverCursor(float mx, float my) {
                return clickable() && mx >= textX() ? Cursor.HAND : null;
            }

            @Override
            public void onClick(double mx, double my) {
                if (mx >= textX()) {
                    pick.run();
                }
            }

            @Override
            protected void draw(GuiGraphics g, float mx, float my, float pt) {
                boolean ok = on.getAsBoolean();
                Component t = Component.literal(table.get());
                float lx = linkX();
                float shown;
                try (UiBatch b = UiBatch.begin(g)) {
                    float ty = (float) Math.floor(fy()) + 1f;
                    if (label != null) {
                        b.textEllipsized(label, (float) Math.floor(fx()), ty, BookPaper.LABEL_W, TextRole.BODY,
                                Ui.text(ok ? Tone.SECONDARY : Tone.DISABLED));
                    }
                    shown = b.textEllipsized(t, textX(), ty, Math.max(0f, lx - 6f - textX()), TextRole.BODY,
                            Ui.text(ok ? Tone.PRIMARY : Tone.DISABLED));
                    BookPaper.link(b, pk, lx, ty, isHovered && mx >= lx, ok && host.canEdit(), Tone.LINK);
                }
                if (isHovered && mx < lx && screen() != null && shown < UiText.width(t, TextRole.BODY) - 0.5f) {
                    screen().offerTooltip(this, SwTooltip.of(t));
                }
            }
        };
    }

    /** 一个容器：上面一条淡线，上空 4、下空 3；左边 16 的物品图标（顶下 2、右隔 4），右边一栏。 */
    private final class BookCit extends Box {
        final ContainerInfo info;
        @Nullable
        Row row;
        @Nullable
        ContainerPage.Card view;
        private final Paint head;
        private final Paint opts;
        private final Paint reason;
        private final Paint table;

        BookCit(ContainerInfo info) {
            this.info = info;
            head = add(new Paint(w -> BookPaper.LINE_H, null) {
                private float linkX() {
                    return (float) Math.floor(fx() + fw() - BookPaper.width(Names.t("container.locate")));
                }

                @Override
                protected boolean clickable() {
                    return true;
                }

                @Override
                protected Cursor hoverCursor(float mx, float my) {
                    return mx >= linkX() ? Cursor.HAND : null;
                }

                @Override
                public void onClick(double mx, double my) {
                    if (mx >= linkX()) {
                        toggleLocate();
                    }
                }

                @Override
                protected void draw(GuiGraphics g, float mx, float my, float pt) {
                    paintHead(g, fx(), fy(), fw(), linkX(), isHovered && mx >= linkX());
                }
            });
            List<Component> labels = new ArrayList<>();
            for (Choice c : Choice.values()) {
                labels.add(Names.t("container.choice." + c.name().toLowerCase(java.util.Locale.ROOT)));
            }
            opts = add(BookPaper.options(() -> labels, i -> view != null && view.choice() == Choice.values()[i],
                    i -> view == null || (Choice.values()[i] == Choice.TABLE ? !view.tableAllowed() || view.full()
                            : Choice.values()[i] != Choice.FOLLOW && view.full()),
                    i -> choose(Choice.values()[i]), host::canEdit));
            reason = add(BookPaper.para(() -> info.lootable() ? Component.empty() : Names.t("container.no_table"),
                    Tone.SECONDARY, 0f));
            table = add(tableLine(null, () -> view == null ? "" : view.table(), this::pickTable, () -> true));
        }

        private boolean showTable() {
            return view != null && view.showTable();
        }

        private float colH(float w) {
            return BookPaper.LINE_H + BookPaper.OPT_H + reason.preferredHeight(w)
                    + (showTable() ? BookPaper.LINE_H : 0f);
        }

        @Override
        public float preferredHeight(float width) {
            return 4f + colH(Math.max(0f, width - 20f)) + 3f;
        }

        @Override
        protected void layout() {
            float x = (float) Math.floor(fx()) + 20f;
            float w = Math.max(0f, fw() - 20f);
            float y = (float) Math.floor(fy()) + 4f;
            head.bounds(x, y, w, BookPaper.LINE_H);
            y += BookPaper.LINE_H;
            // 原型 .citt .opts 往左挪 4：圈字的字和上面的名字对齐
            opts.bounds(x - 4f, y, w + 4f, BookPaper.OPT_H);
            y += BookPaper.OPT_H;
            float rh = reason.preferredHeight(w);
            reason.bounds(x, y, w, rh);
            y += rh;
            table.visible = showTable();
            table.bounds(x, y, w, BookPaper.LINE_H);
        }

        @Override
        protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
            var block = BuiltInRegistries.BLOCK.get(info.block());
            ItemStack stack = new ItemStack(block.asItem());
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            try (UiBatch b = UiBatch.begin(g)) {
                b.quad(x, y, (float) Math.floor(fx() + fw()), y + 1f, BookSkin.RULE);
                if (!stack.isEmpty()) {
                    b.item(stack, x, y + 6f);
                }
            }
        }

        private void paintHead(GuiGraphics g, float x, float y, float w, float linkX, boolean overLink) {
            var block = BuiltInRegistries.BLOCK.get(info.block());
            Component name = block.getName();
            Component pos = Component.literal("(" + info.pos().getX() + ", " + info.pos().getY() + ", "
                    + info.pos().getZ() + ")");
            Component nowT = row == null ? Component.empty()
                    : Component.literal("· ").append(ContainerModel.nowText(row.now()));
            float x0 = (float) Math.floor(x);
            float ty = (float) Math.floor(y) + 1f;
            try (UiBatch b = UiBatch.begin(g)) {
                float cx = x0 + b.textEllipsized(name, x0, ty, Math.max(0f, linkX - 6f - x0), TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
                cx = (float) Math.ceil(cx) + 5f;
                if (cx < linkX - 6f) {
                    cx += b.textEllipsized(pos, cx, ty, linkX - 6f - cx, TextRole.BODY, Ui.text(Tone.SECONDARY));
                    cx = (float) Math.ceil(cx) + 5f;
                }
                if (cx < linkX - 6f) {
                    b.textEllipsized(nowT, cx, ty, linkX - 6f - cx, TextRole.BODY, Ui.text(Tone.SECONDARY));
                }
                boolean located = info.pos().equals(panel.located());
                BookPaper.link(b, Names.t("container.locate"), linkX, ty, overLink, true,
                        located ? Tone.DANGER : Tone.LINK);
            }
        }

        private void choose(Choice c) {
            BlockPos pos = info.pos();
            host.edit(x -> {
                LootRules r = ContainerModel.choose(x.loot(), pos, c);
                return r == null ? x : x.withLoot(r);
            });
        }

        private void pickTable() {
            StructureEntry w = host.working();
            if (w == null || view == null) {
                return;
            }
            ResourceLocation cur = ResourceLocation.tryParse(view.table());
            BlockPos pos = info.pos();
            Component what = Names.t("picker.context.container", BuiltInRegistries.BLOCK.get(info.block()).getName(),
                    pos.getX(), pos.getY(), pos.getZ());
            LootTablePicker.open(host.screen(), cur, what, t -> host.edit(x -> {
                LootRules r = ContainerModel.pickTable(x.loot(), pos, t);
                return r == null ? x : x.withLoot(r);
            }));
        }

        private void toggleLocate() {
            panel.locate(info.pos().equals(panel.located()) ? null : info.pos());
        }
    }
}
