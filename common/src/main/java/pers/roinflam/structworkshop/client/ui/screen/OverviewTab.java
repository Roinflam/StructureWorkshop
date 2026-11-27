package pers.roinflam.structworkshop.client.ui.screen;

import com.google.gson.JsonPrimitive;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.client.preview.ClientTemplateCache;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwTextArea;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Card;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 概览页（设计 10.2）：四格数据卡、生成摘要、主要材料前 8 种、分类、备注、测试区、元信息、问题列表。
 */
final class OverviewTab extends DetailTab {
    private static final int MATERIALS = 8;

    /** 每个模板哈希的材料统计（后台算一次）。 */
    private static final Map<String, CompletableFuture<List<Material>>> MATERIAL_CACHE = new HashMap<>();

    record Material(Block block, long count) {
    }

    private TestPlaceCard test;
    private SwDropdown<String> category;
    private SwTextArea notes;

    OverviewTab(EditHost host) {
        super(host);
    }

    @Override
    boolean owns(String path) {
        return path.startsWith("meta.");
    }

    @Override
    float classicTopInset() {
        return 0f;
    }

    @Override
    void build(SwPanel panel, StructureEntry e) {
        if (book()) {
            buildBook(panel);
            return;
        }
        if (Ui.skin().sectionBars()) {
            buildAdvancement(panel);
            return;
        }
        // 经典菜单的四个数写在预览下面（DetailPanel 的摘要位），页里不再画数据卡，摘要放页顶
        boolean classic = Ui.skin().plainControls();
        if (!classic) {
            panel.add(Paint.fixed(book() ? BOOK_STATS_H : 40f, this::paintStats));
        }
        // 图册摊开时没有右边那张生成摘要卡，摘要照原型写在四格下面
        if (!host.screen().layout().sideBySide() || book() || classic) {
            panel.add(new Paint(w -> summaryHeight(w), this::paintSummary));
        }
        panel.add(section(Names.t("overview.materials")));
        panel.add(new Paint(this::materialsHeight, this::paintMaterials));

        panel.add(section(Names.t("overview.info")));
        category = newCategoryDropdown();
        panel.add(rows.row("meta.category", category).layout(FieldRow.Layout.AUTO));
        rows.onSync(this::syncCategory);
        notes = new SwTextArea(Names.t("overview.notes_hint"), 500, v -> host.set("meta.notes", new JsonPrimitive(v)))
                .minLines(2).maxLines(6);
        panel.add(rows.row("meta.notes", notes).layout(FieldRow.Layout.STACKED));
        rows.onSync(this::syncEditable);
        rows.onSync(() -> {
            if (!notes.isFocused() && !notes.value().equals(rows.stringValue("meta.notes"))) {
                notes.setValue(rows.stringValue("meta.notes"));
            }
        });

        test = panel.add(new TestPlaceCard(host));
        rows.onSync(test::refresh);

        panel.add(section(Names.t("overview.meta")));
        panel.add(new Paint(w -> 5 * UiText.lineHeight(TextRole.CAPTION), this::paintMeta));
        panel.add(new Paint(this::problemsHeight, this::paintProblems));
    }

    /**
     * 图册照原型 pageOverview 排：四格、摘要、分类（标签列 32 同一行）、备注、主要材料、测试、文件。
     * 块距按原型逐个给（面板不加间距），纸上的小标题 7 + 8 + 4。
     */
    private void buildBook(SwPanel panel) {
        panel.gap(0f);
        panel.add(Paint.fixed(BOOK_STATS_H, this::paintStats));
        // 纸窄时摘要写在详情头里（图版右边），页里不再写
        if (host.screen().layout().sideBySide()) {
            panel.add(gap(4f));
            panel.add(new Paint(w -> summaryHeight(w), this::paintSummary));
        }
        panel.add(gap(6f));
        category = newCategoryDropdown();
        var cr = panel.add(TestPlaceCard.line(BOOK_LINE));
        cr.add(new pers.roinflam.structworkshop.client.ui.kit.SwLabel(Names.param("meta.category"))
                .color(pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY), BOOK_LABEL_W);
        cr.add(category, 0f);
        rows.onSync(this::syncCategory);
        rows.onSync(() -> category.readOnly(!host.canEdit()));

        panel.add(bookSection(Names.param("meta.notes")));
        notes = new SwTextArea(Names.t("overview.notes_hint"), 500, v -> host.set("meta.notes", new JsonPrimitive(v)))
                .minLines(2).maxLines(6);
        panel.add(notes);
        rows.onSync(this::syncEditable);
        rows.onSync(() -> {
            notes.readOnly(!host.canEdit());
            if (!notes.isFocused() && !notes.value().equals(rows.stringValue("meta.notes"))) {
                notes.setValue(rows.stringValue("meta.notes"));
            }
        });

        panel.add(bookSection(Names.t("overview.materials")));
        panel.add(new Paint(this::materialsHeight, this::paintMaterials));

        panel.add(bookSection(Names.t("test.title")));
        test = panel.add(new TestPlaceCard(host));
        rows.onSync(test::refresh);

        panel.add(bookSection(Names.t("overview.meta")));
        panel.add(new Paint(w -> META_LINES * BOOK_LINE, this::paintMeta));
        panel.add(new Paint(this::problemsHeight, this::paintProblems));
    }

    /**
     * 进度主题照原型 pageOverview 一节一块：概况（标签 56 + 值，一行 8 隔 2）、生成（摘要白字一行 10）、
     * 分类与备注（表单行）、文件（灰字四行 + 导出 / 删除）、主要材料、测试。节与节之间的条和框由页面按节画。
     */
    private void buildAdvancement(SwPanel panel) {
        panel.add(DetailTab.section(Names.t("overview.adv.stats")));
        panel.add(Paint.fixed(5 * ADV_KV - ADV_KV_GAP, this::paintAdvStats));

        panel.add(DetailTab.section(Names.t("tab.generation")));
        panel.add(new Paint(this::advSummaryHeight, this::paintAdvSummary));

        panel.add(DetailTab.section(Names.t("overview.adv.category")));
        category = newCategoryDropdown();
        panel.add(new AdvancementField(Names.param("meta.category"), category));
        rows.onSync(this::syncCategory);
        rows.onSync(() -> category.readOnly(!host.canEdit()));
        panel.add(new AdvancementField(Names.param("meta.tags"), new Paint(this::advTagsHeight, this::paintAdvTags))
                .labelTop(3f));
        notes = new SwTextArea(Names.t("overview.notes_hint"), 500, v -> host.set("meta.notes", new JsonPrimitive(v)))
                .minLines(2).maxLines(6);
        panel.add(new AdvancementField(Names.param("meta.notes"), notes));
        rows.onSync(this::syncEditable);
        rows.onSync(() -> {
            notes.readOnly(!host.canEdit());
            if (!notes.isFocused() && !notes.value().equals(rows.stringValue("meta.notes"))) {
                notes.setValue(rows.stringValue("meta.notes"));
            }
        });

        panel.add(DetailTab.section(Names.t("overview.meta")));
        // 四行灰字，按钮排离末行 6（面板块距 4 再补 2）
        panel.add(Paint.fixed(META_LINES * ADV_KV - ADV_KV_GAP + 2f, this::paintMeta));
        pers.roinflam.structworkshop.client.ui.screen.widget.HRow fr =
                panel.add(new pers.roinflam.structworkshop.client.ui.screen.widget.HRow().gap(4f));
        pers.roinflam.structworkshop.client.ui.kit.SwButton[] exportRef = new pers.roinflam.structworkshop.client.ui.kit.SwButton[1];
        pers.roinflam.structworkshop.client.ui.kit.SwButton export = fr.add(new pers.roinflam.structworkshop.client.ui.kit.SwButton(
                Names.t("overview.adv.export"), pers.roinflam.structworkshop.client.ui.kit.SwButton.Style.SECONDARY,
                () -> exportMenu(exportRef[0])));
        exportRef[0] = export;
        pers.roinflam.structworkshop.client.ui.kit.SwButton del = fr.add(new pers.roinflam.structworkshop.client.ui.kit.SwButton(
                Names.t("detail.menu.delete"), pers.roinflam.structworkshop.client.ui.kit.SwButton.Style.DANGER, () -> {
                    StructureEntry e = host.working();
                    if (e != null) {
                        host.screen().confirmDelete(List.of(e.id()));
                    }
                }));
        rows.onSync(() -> {
            boolean edit = pers.roinflam.structworkshop.core.ClientSession.can(pers.roinflam.structworkshop.core.Perm.EDIT);
            export.enabled(edit);
            del.enabled(edit);
        });

        panel.add(DetailTab.section(Names.t("overview.materials")));
        panel.add(new Paint(this::materialsHeight, this::paintMaterials));

        panel.add(DetailTab.section(Names.t("test.title")));
        test = panel.add(new TestPlaceCard(host));
        rows.onSync(test::refresh);
    }

    private static final float ADV_KV = 10f, ADV_KV_GAP = 2f, ADV_LINE = 10f, ADV_TAG_H = 14f, ADV_TAG_GAP = 2f,
            ADV_MAT_BAR = 48f, ADV_MAT_PCT = 24f;

    private static boolean adv() {
        return Ui.skin().sectionBars();
    }

    private void exportMenu(pers.roinflam.structworkshop.client.ui.kit.SwButton anchor) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        String id = e.id();
        host.screen().showPopover(new pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover(anchor, 132f, List.of(
                pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover.Item.of(Names.t("detail.menu.export_nbt"),
                        pers.roinflam.structworkshop.client.ui.kit.UiIcon.EXPORT, () -> host.screen().entryAction(
                                pers.roinflam.structworkshop.data.EntryAction.EXPORT_NBT, List.of(id), "", null)),
                pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover.Item.of(Names.t("detail.menu.export_schem"),
                        pers.roinflam.structworkshop.client.ui.kit.UiIcon.EXPORT, () -> host.screen().entryAction(
                                pers.roinflam.structworkshop.data.EntryAction.EXPORT_SCHEM, List.of(id), "", null)))));
    }

    private void paintAdvStats(GuiGraphics g, float x0, float y0, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        StructureEntry.TemplateInfo t = e.template();
        Component[] labels = {Names.t("overview.stat.size"), Names.t("overview.stat.blocks"),
                Names.t("overview.stat.block_entities"), Names.t("overview.stat.entities"), Names.t("simple.rarity")};
        Component[] values = {Component.literal(t.size().getX() + "×" + t.size().getY() + "×" + t.size().getZ()),
                Component.literal(Names.grouped(t.blocks())), Component.literal(Names.grouped(t.blockEntities())),
                Component.literal(Names.grouped(t.entities())), null};
        int rarColor = Ui.text(Tone.PRIMARY);
        StructureEntry.PlacementRules p = e.placement();
        if (p.mode() == pers.roinflam.structworkshop.data.PlacementMode.FIXED
                || p.mode() == pers.roinflam.structworkshop.data.PlacementMode.RINGS) {
            values[4] = SummaryText.rarityText(e);
        } else {
            var badge = pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge.of(p.mode(), p.spacing(),
                    p.chance(), 0);
            values[4] = Component.translatable(badge.rarity().langKey()).append(" · ")
                    .append(Names.t("simple.density", SummaryText.effectiveBlocks(p.spacing(), p.chance())));
            rarColor = Ui.palette().rarity(badge.tier());
        }
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float vx = x + AdvancementField.LABEL_W + AdvancementField.LABEL_GAP;
        float vw = Math.max(0f, (float) Math.floor(x0 + w) - vx);
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < labels.length; i++) {
                float ly = y + i * ADV_KV;
                b.textEllipsized(labels[i], x, ly, AdvancementField.LABEL_W, TextRole.BODY, Ui.text(Tone.SECONDARY));
                b.textEllipsized(values[i], vx, ly, vw, TextRole.BODY, i == 4 ? rarColor : Ui.text(Tone.PRIMARY));
            }
        }
    }

    private float advSummaryHeight(float w) {
        StructureEntry e = host.working();
        if (e == null) {
            return ADV_LINE;
        }
        int n = UiText.wrap(SummaryText.sentence(e), w, TextRole.BODY).size();
        for (Component c : problemLines()) {
            n += UiText.wrap(c, w, TextRole.BODY).size();
        }
        return n * ADV_LINE;
    }

    /** 摘要白字、问题黄字，行高 10、字顶下 1（原型 .par）。 */
    private void paintAdvSummary(GuiGraphics g, float x0, float y0, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        float x = (float) Math.floor(x0);
        float ly = (float) Math.floor(y0) + 1f;
        try (UiBatch b = UiBatch.begin(g)) {
            for (var line : UiText.wrap(SummaryText.sentence(e), w, TextRole.BODY)) {
                b.text(line, x, ly, TextRole.BODY, Ui.text(Tone.PRIMARY));
                ly += ADV_LINE;
            }
            for (Component c : problemLines()) {
                for (var line : UiText.wrap(c, w, TextRole.BODY)) {
                    b.text(line, x, ly, TextRole.BODY, Ui.text(Tone.WARNING));
                    ly += ADV_LINE;
                }
            }
        }
    }

    private List<String> advTags() {
        StructureEntry e = host.working();
        return e == null ? List.of() : e.meta().tags();
    }

    /** 标签一个金条 14 高、字左右空 5，隔 2 排开，放不下折行；没有时灰字「没有标签」（字顶下 3）。 */
    private float advTagsHeight(float w) {
        List<String> tags = advTags();
        if (tags.isEmpty()) {
            return ADV_TAG_H;
        }
        int lines = 1;
        float cx = 0f;
        for (String s : tags) {
            float tw = AdvancementField.width(Component.literal(s)) + 10f;
            if (cx > 0f && cx + tw > w) {
                lines++;
                cx = 0f;
            }
            cx += tw + ADV_TAG_GAP;
        }
        return lines * ADV_TAG_H + (lines - 1) * ADV_TAG_GAP;
    }

    private void paintAdvTags(GuiGraphics g, float x0, float y0, float w, float h, float mx, float my, boolean hov) {
        List<String> tags = advTags();
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        try (UiBatch b = UiBatch.begin(g)) {
            if (tags.isEmpty()) {
                b.text(Names.t("overview.adv.no_tags"), x, y + 3f, TextRole.BODY, Ui.text(Tone.HINT));
                return;
            }
            float cx = 0f, cy = 0f;
            for (String s : tags) {
                Component c = Component.literal(s);
                float tw = AdvancementField.width(c) + 10f;
                if (cx > 0f && cx + tw > w) {
                    cx = 0f;
                    cy += ADV_TAG_H + ADV_TAG_GAP;
                }
                pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint.tag(b, x + cx, y + cy, tw);
                b.text(c, x + cx + 5f, y + cy + 3f, TextRole.BODY, Ui.text(Tone.PRIMARY));
                cx += tw + ADV_TAG_GAP;
            }
        }
    }

    /** 原型主要材料：名称白字占满，数量灰字，48×6 黑槽里 4 高蓝条（顶上一行亮蓝），百分比右对齐在 24 宽里。 */
    private void paintMaterialsAdv(GuiGraphics g, float x0, float y0, float w, float my, boolean hov,
                                   List<Material> m, long total) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float right = (float) Math.floor(x0 + w);
        float barX = right - ADV_MAT_PCT - ADV_MAT_BAR;
        int n = Math.min(MATERIALS, m.size());
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < n; i++) {
                Material mt = m.get(i);
                float ry = y + i * ADV_KV;
                float frac = total == 0 ? 0f : mt.count() / (float) total;
                Component pct = Component.literal(Math.round(frac * 100) + "%");
                b.text(pct, right - AdvancementField.width(pct), ry, TextRole.BODY, Ui.text(Tone.SECONDARY));
                b.quad(barX, ry + 1f, barX + ADV_MAT_BAR, ry + 7f, 0xFF000000);
                float fw = Math.round((ADV_MAT_BAR - 2f) * frac);
                if (fw > 0f) {
                    b.quad(barX + 1f, ry + 2f, barX + 1f + fw, ry + 6f, 0xFF0F5F7C);
                    b.quad(barX + 1f, ry + 2f, barX + 1f + fw, ry + 3f, 0xFF1D8FB8);
                }
                Component cnt = Component.literal(Names.grouped(mt.count()));
                float cntX = barX - 6f - AdvancementField.width(cnt);
                b.text(cnt, cntX, ry, TextRole.BODY, Ui.text(Tone.SECONDARY));
                Component name = mt.block().getName();
                b.textEllipsized(name, x, ry, Math.max(0f, cntX - 6f - x), TextRole.BODY, Ui.text(Tone.PRIMARY));
                if (hov && my >= ry && my < ry + ADV_KV) {
                    host.screen().offerTooltip(mt.block(), new SwTooltip(name, Names.t("overview.material_tip",
                            Names.grouped(mt.count()), Math.round(frac * 1000) / 10.0), null));
                }
            }
            if (m.size() > MATERIALS) {
                b.text(Names.t("overview.more_materials", m.size() - MATERIALS), x, y + n * ADV_KV - ADV_KV_GAP + 4f,
                        TextRole.BODY, Ui.text(Tone.HINT));
            }
        }
    }

    private static final float BOOK_LABEL_W = 32f, BOOK_SECTION_H = 19f;
    /** 图册的「文件」照原型四行（作者、保存于、文件、修订号），不写模板哈希。 */
    private static final int META_LINES = 4;

    private static Paint gap(float h) {
        return Paint.fixed(h, (g, x, y, w, hh, mx, my, hov) -> {
        });
    }

    /** 纸上的小标题：上空 7，褪色墨字，字后隔 4 一条淡线拉到头（线在字顶下 4），下空 4。 */
    private static Paint bookSection(Component title) {
        return Paint.fixed(BOOK_SECTION_H, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float tx = (float) Math.floor(x);
                float ty = (float) Math.floor(y) + 7f;
                b.text(title, tx, ty, TextRole.BODY, pers.roinflam.structworkshop.client.ui.theme.Ui.text(
                        pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY));
                float lx = (float) Math.ceil(tx + UiText.width(title, TextRole.BODY)) + 4f;
                b.quad(lx, ty + 4f, (float) Math.floor(x + w), ty + 5f, BookSkin.RULE);
            }
        });
    }

    private SwDropdown<String> newCategoryDropdown() {
        SwDropdown<String> d = new SwDropdown<>(List.of(), "", v -> {
            if (CategoryNames.NEW.equals(v)) {
                newCategory();
            } else if (v != null) {
                host.set("meta.category", new JsonPrimitive(v));
            }
        });
        d.searchable(true);
        return d;
    }

    /** 只读时分类和备注照同页别的不能用的控件整体变淡，光设 readOnly 看不出来。 */
    private void syncEditable() {
        category.enabled(host.canEdit());
        notes.enabled(host.canEdit());
    }

    private void syncCategory() {
        String cur = rows.stringValue("meta.category");
        category.setOptions(CategoryNames.options(cur));
        category.setValue(cur, false);
    }

    /** 「新建分类…」：先在分类表里建出来（设计 15.2），回来的键再写进这个结构。 */
    private void newCategory() {
        syncCategory();
        TextPromptModal.open(host.screen(), Names.t("overview.new_category"), Names.param("meta.category"), "",
                null, List.of(), v -> CategoryNames.check(v, null), v -> CategoryNames.create(v, key -> {
                    host.set("meta.category", new JsonPrimitive(key));
                    syncCategory();
                }));
    }

    @Override
    void close() {
        if (test != null) {
            test.close();
        }
    }

    // ================================================================ 数据卡、摘要

    private void paintStats(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        StructureEntry.TemplateInfo t = e.template();
        if (book()) {
            paintStatsBook(g, x, y, t);
            return;
        }
        Component[] labels = {Names.t("overview.stat.size"), Names.t("overview.stat.blocks"),
                Names.t("overview.stat.block_entities"), Names.t("overview.stat.entities")};
        String[] values = {t.size().getX() + "×" + t.size().getY() + "×" + t.size().getZ(), Names.grouped(t.blocks()),
                Names.grouped(t.blockEntities()), Names.grouped(t.entities())};
        float gap = UiTheme.S3;
        float cw = (w - gap * 3) / 4f;
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < 4; i++) {
                float cx = x + i * (cw + gap);
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                UiDraw.roundRect(b, cx, y, cw, h, UiTheme.R_MD, UiTheme.SURFACE_2);
                UiDraw.roundRectStroke(b, cx, y, cw, h, UiTheme.R_MD, 1f, UiTheme.BORDER_SUBTLE);
                b.textEllipsized(labels[i], cx + UiTheme.S3, y + UiTheme.S3, cw - 2 * UiTheme.S3, TextRole.CAPTION,
                        UiTheme.TEXT_TERTIARY);
                // 窄的时候（SM 下一张卡约 48 宽）「11×10×9」放不下：先一级级收窄内边距，再不行换小一号字，最后才省略
                Component v = Component.literal(values[i]);
                float pad = UiTheme.S3;
                TextRole role = TextRole.BODY;
                for (float p : new float[]{UiTheme.S2, UiTheme.S1}) {
                    if (UiText.width(v, role) > cw - 2 * pad) {
                        pad = p;
                    }
                }
                if (UiText.width(v, role) > cw - 2 * pad) {
                    role = TextRole.CAPTION;
                }
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(v, cx + pad, y + h - UiText.lineHeight(role) - UiTheme.S2, cw - 2 * pad, role,
                        UiTheme.HIGHLIGHT);
            }
        }
    }

    private float summaryHeight(float w) {
        StructureEntry e = host.working();
        if (e == null) {
            return 20f;
        }
        if (book() || Ui.skin().plainControls()) {
            return (book() ? BOOK_GAP : CLASSIC_TOP) + UiText.wrap(SummaryText.sentence(e), w, TextRole.BODY).size() * BOOK_LINE;
        }
        return UiText.wrap(SummaryText.sentence(e), w - 2 * UiTheme.S4, TextRole.BODY).size()
                * UiText.lineHeight(TextRole.BODY) + UiText.lineHeight(TextRole.CAPTION) + 2f + 2 * UiTheme.S4;
    }

    private void paintSummary(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        if (book() || Ui.skin().plainControls()) {
            // 经典菜单同图册：不套卡片，白字一行 10 直接写
            boolean bk = book();
            try (UiBatch b = UiBatch.begin(g)) {
                float ly = (float) Math.floor(y) + (bk ? BOOK_GAP : CLASSIC_TOP);
                for (var line : UiText.wrap(SummaryText.sentence(e), w, TextRole.BODY)) {
                    b.text(line, (float) Math.floor(x), ly + (bk ? 1f : 0f), TextRole.BODY, Ui.text(Tone.PRIMARY));
                    ly += BOOK_LINE;
                }
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            UiDecor.panel(b, x, y, w, h, UiTheme.R_MD);
            float capY = y + UiTheme.S4 - 1f;
            // 方块按小字字形高居中：倍数 3、4 时小字按整数物理像素缩，固定偏移会压到下面的正文
            float mark = UiDecor.SECTION_MARK;
            UiDecor.sectionMark(b, x + UiTheme.S4, capY + (UiText.glyphHeight(TextRole.CAPTION) - mark) / 2f, mark);
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.text(Names.t("overview.summary.title"), x + UiTheme.S4 + UiDecor.sectionMarkAdvance(), capY, TextRole.CAPTION,
                    UiTheme.TEXT_TERTIARY);
            b.lines(UiText.wrap(SummaryText.sentence(e), w - 2 * UiTheme.S4, TextRole.BODY), x + UiTheme.S4,
                    y + UiTheme.S4 + UiText.lineHeight(TextRole.CAPTION) + 2f, TextRole.BODY, UiTheme.TEXT_PRIMARY);
        }
    }

    // ================================================================ 主要材料

    @Nullable
    private List<Material> materials() {
        EntrySummary s = host.summary();
        String hash = s != null ? s.hash() : host.working() == null ? "" : host.working().template().hash();
        if (hash.isEmpty()) {
            return null;
        }
        CompletableFuture<List<Material>> f = MATERIAL_CACHE.get(hash);
        if (f == null) {
            SwTemplate t = ClientTemplateCache.get().getNow(hash);
            if (t == null) {
                return null;
            }
            if (MATERIAL_CACHE.size() > 32) {
                MATERIAL_CACHE.clear();
            }
            f = CompletableFuture.supplyAsync(() -> count(t), Util.backgroundExecutor());
            MATERIAL_CACHE.put(hash, f);
        }
        return f.isDone() && !f.isCompletedExceptionally() ? f.join() : null;
    }

    /** 按调色板计数，再按方块合并（不同朝向的楼梯算一种），空气和结构空位不算。 */
    static List<Material> count(SwTemplate t) {
        long[] perIndex = new long[t.paletteSize()];
        long vol = t.volume();
        for (int i = 0; i < vol; i++) {
            int idx = t.indexAt(i);
            if (idx > 0 && idx < perIndex.length) {
                perIndex[idx]++;
            }
        }
        Map<Block, Long> byBlock = new LinkedHashMap<>();
        for (int i = 1; i < perIndex.length; i++) {
            if (perIndex[i] == 0) {
                continue;
            }
            BlockState st = t.state(i);
            if (st == null || st.isAir()) {
                continue;
            }
            byBlock.merge(t.missing(i) ? Blocks.BARRIER : st.getBlock(), perIndex[i], Long::sum);
        }
        List<Material> out = new ArrayList<>();
        for (Map.Entry<Block, Long> e : byBlock.entrySet()) {
            out.add(new Material(e.getKey(), e.getValue()));
        }
        out.sort((a, b) -> Long.compare(b.count(), a.count()));
        return out;
    }

    private float materialsHeight(float w) {
        List<Material> m = materials();
        float lh = book() ? BOOK_LINE : 14f;
        if (m == null) {
            return book() ? BOOK_LINE : UiText.lineHeight(TextRole.CAPTION);
        }
        if (book()) {
            return (Math.min(MATERIALS, m.size()) + (m.size() > MATERIALS ? 1 : 0)) * lh;
        }
        if (adv()) {
            return Math.min(MATERIALS, m.size()) * ADV_KV - ADV_KV_GAP + (m.size() > MATERIALS ? 12f : 0f);
        }
        if (Ui.skin().plainControls()) {
            return Math.min(MATERIALS, m.size()) * CLASSIC_MAT_ROW + (m.size() > MATERIALS ? BOOK_LINE : 0f);
        }
        int n = Math.min(MATERIALS, m.size());
        return n * lh + (m.size() > MATERIALS ? UiText.lineHeight(TextRole.CAPTION) : 0f);
    }

    private void paintMaterials(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        List<Material> m = materials();
        if (m == null) {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.text(Names.t("overview.materials_wait"), x, y, TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
            }
            return;
        }
        long total = 0;
        for (Material mt : m) {
            total += mt.count();
        }
        if (book()) {
            paintMaterialsBook(g, x, y, w, my, hov, m, total);
            return;
        }
        if (adv()) {
            paintMaterialsAdv(g, x, y, w, my, hov, m, total);
            return;
        }
        if (Ui.skin().plainControls()) {
            paintMaterialsClassic(g, x, y, w, my, hov, m, total);
            return;
        }
        float lh = 14f;
        int n = Math.min(MATERIALS, m.size());
        for (int i = 0; i < n; i++) {
            Material mt = m.get(i);
            ItemStack stack = new ItemStack(mt.block().asItem());
            if (!stack.isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(x, y + i * lh + 1f, 0f);
                g.pose().scale(0.75f, 0.75f, 1f);
                g.renderItem(stack, 0, 0);
                g.pose().popPose();
            }
        }
        try (UiBatch b = UiBatch.begin(g)) {
            float barX = x + w * 0.62f;
            float barW = w * 0.38f - 2f;
            for (int i = 0; i < n; i++) {
                Material mt = m.get(i);
                float ry = y + i * lh;
                Component name = mt.block().getName();
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(name, x + 16f, UiText.centerY(ry, lh, TextRole.CAPTION), barX - x - 70f,
                        TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
                Component cnt = Component.literal(Names.grouped(mt.count()));
                b.text(cnt, barX - 6f - UiText.width(cnt, TextRole.CAPTION), UiText.centerY(ry, lh, TextRole.CAPTION),
                        TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                float frac = total == 0 ? 0f : mt.count() / (float) total;
                UiDraw.roundRect(b, barX, ry + lh / 2f - 2f, barW, 4f, 2f, UiTheme.SURFACE_WELL);
                UiDraw.roundRect(b, barX, ry + lh / 2f - 2f, Math.max(2f, barW * frac), 4f, 2f, UiTheme.accent());
                if (hov && my >= ry && my < ry + lh) {
                    host.screen().offerTooltip(mt.block(), new SwTooltip(name, Names.t("overview.material_tip",
                            Names.grouped(mt.count()), Math.round(frac * 1000) / 10.0), null));
                }
            }
            if (m.size() > MATERIALS) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.text(Names.t("overview.more_materials", m.size() - MATERIALS), x + 16f, y + n * lh,
                        TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
            }
        }
    }

    // ================================================================ 图册的画法

    /** 图册：四格并排、共用 1 像素淡线框，每格宽 = 字宽 + 左 5 右 6，高 24；上面褪色墨标签，下面黑字数值。
     * 摘要离四格 6：正文块间距 4 再加 BOOK_GAP。 */
    static final float BOOK_STATS_H = 24f, BOOK_LINE = 10f, BOOK_GAP = 2f;
    private static final float CELL_PAD_L = 5f, CELL_PAD_R = 6f, CELL_PAD_T = 3f, CELL_LINE_GAP = 2f;
    /** 占比那一列右对齐、宽 26；点线和两边各隔 3、最短 4，每 2 像素一点、从右往左排。 */
    private static final float SHARE_W = 26f, LEADER_PAD = 3f, LEADER_MIN = 4f;

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    private void paintStatsBook(GuiGraphics g, float x0, float y0, StructureEntry.TemplateInfo t) {
        Component[] labels = {Names.t("overview.stat.size"), Names.t("overview.stat.blocks"),
                Names.t("overview.stat.block_entities"), Names.t("overview.stat.entities")};
        String[] values = {t.size().getX() + "×" + t.size().getY() + "×" + t.size().getZ(), Names.grouped(t.blocks()),
                Names.grouped(t.blockEntities()), Names.grouped(t.entities())};
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float h = BOOK_STATS_H;
        int sepia = Ui.text(Tone.SECONDARY), ink = Ui.text(Tone.PRIMARY);
        try (UiBatch b = UiBatch.begin(g)) {
            float cx = x;
            for (int i = 0; i < 4; i++) {
                Component v = Component.literal(values[i]);
                float cw = (float) Math.ceil(Math.max(UiText.width(labels[i], TextRole.BODY),
                        UiText.width(v, TextRole.BODY))) + CELL_PAD_L + CELL_PAD_R;
                b.quad(cx, y, cx + 1f, y + h, BookSkin.RULE);
                // 原型 .st：上空 3，字行 8，两行隔 2
                b.text(labels[i], cx + CELL_PAD_L, y + CELL_PAD_T, TextRole.BODY, sepia);
                b.text(v, cx + CELL_PAD_L, y + CELL_PAD_T + 8f + CELL_LINE_GAP, TextRole.BODY, ink);
                cx += cw;
            }
            b.quad(x, y, cx, y + 1f, BookSkin.RULE);
            b.quad(x, y + h - 1f, cx, y + h, BookSkin.RULE);
            b.quad(cx - 1f, y, cx, y + h, BookSkin.RULE);
        }
    }

    /** 经典菜单：一行 20，左边 18 的物品格放 16 的物品，名字在格右 4，右端灰字「N 块 · P%」。 */
    private static final float CLASSIC_MAT_ROW = 20f, CLASSIC_SLOT = 18f;
    /** 原型里概览首行比页顶低 5。 */
    private static final float CLASSIC_TOP = 5f;

    private void paintMaterialsClassic(GuiGraphics g, float x0, float y0, float w, float my, boolean hov,
                                       List<Material> m, long total) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        int n = Math.min(MATERIALS, m.size());
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < n; i++) {
                Ui.paint(b, Part.SLOT, PartState.NORMAL, x, y + i * CLASSIC_MAT_ROW, CLASSIC_SLOT, CLASSIC_SLOT);
                ItemStack stack = new ItemStack(m.get(i).block().asItem());
                if (!stack.isEmpty()) {
                    b.item(stack, x + 1f, y + i * CLASSIC_MAT_ROW + 1f);
                }
            }
            for (int i = 0; i < n; i++) {
                Material mt = m.get(i);
                float ry = y + i * CLASSIC_MAT_ROW;
                float ty = (float) Math.floor(UiText.centerY(ry, CLASSIC_SLOT, TextRole.BODY));
                float frac = total == 0 ? 0f : mt.count() / (float) total;
                Component right = Names.t("classic.material", Names.grouped(mt.count()), Math.round(frac * 100));
                float rw = UiText.width(right, TextRole.BODY);
                b.text(right, x + w - rw, ty, TextRole.BODY, Ui.text(Tone.SECONDARY));
                Component name = mt.block().getName();
                float nx = x + CLASSIC_SLOT + 4f;
                b.textEllipsized(name, nx, ty, Math.max(0f, x + w - rw - 8f - nx), TextRole.BODY,
                        Ui.text(Tone.PRIMARY));
                if (hov && my >= ry && my < ry + CLASSIC_MAT_ROW) {
                    host.screen().offerTooltip(mt.block(), new SwTooltip(name, Names.t("overview.material_tip",
                            Names.grouped(mt.count()), Math.round(frac * 1000) / 10.0), null));
                }
            }
            if (m.size() > MATERIALS) {
                b.text(Names.t("overview.more_materials", m.size() - MATERIALS), x, y + n * CLASSIC_MAT_ROW,
                        TextRole.BODY, Ui.text(Tone.SECONDARY));
            }
        }
    }

    private void paintMaterialsBook(GuiGraphics g, float x0, float y0, float w, float my, boolean hov,
                                    List<Material> m, long total) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float right = (float) Math.floor(x0 + w);
        int n = Math.min(MATERIALS, m.size());
        int sepia = Ui.text(Tone.SECONDARY), ink = Ui.text(Tone.PRIMARY);
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < n; i++) {
                Material mt = m.get(i);
                float ry = y + i * BOOK_LINE;
                long pct = total == 0 ? 0 : Math.round(mt.count() * 100.0 / total);
                Component share = Names.t("book.overview.share", pct);
                Component cnt = Names.t("book.overview.count", Names.grouped(mt.count()));
                float shareW = UiText.width(share, TextRole.BODY);
                float cntW = (float) Math.ceil(UiText.width(cnt, TextRole.BODY));
                float cntX = right - SHARE_W - cntW;
                b.text(share, (float) Math.floor(right - shareW), ry + 1f, TextRole.BODY, ink);
                b.text(cnt, cntX, ry + 1f, TextRole.BODY, sepia);
                Component name = mt.block().getName();
                float nameRoom = cntX - 2 * LEADER_PAD - LEADER_MIN - x;
                float nameW = Math.min(nameRoom, (float) Math.ceil(UiText.width(name, TextRole.BODY)));
                b.textEllipsized(name, x, ry + 1f, nameRoom, TextRole.BODY, ink);
                float l0 = x + nameW + LEADER_PAD;
                for (float dx = cntX - LEADER_PAD - 2f; dx >= l0; dx -= 2f) {
                    b.quad(dx, ry + 6f, dx + 1f, ry + 7f, BookSkin.PALE);
                }
                if (hov && my >= ry && my < ry + BOOK_LINE) {
                    host.screen().offerTooltip(mt.block(), new SwTooltip(name, Names.t("overview.material_tip",
                            Names.grouped(mt.count()), Math.round(mt.count() * 1000.0 / Math.max(1, total)) / 10.0),
                            null));
                }
            }
            if (m.size() > MATERIALS) {
                b.text(Names.t("overview.more_materials", m.size() - MATERIALS), x, y + n * BOOK_LINE + 1f,
                        TextRole.BODY, sepia);
            }
        }
    }

    // ================================================================ 元信息、问题

    private void paintMeta(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());
        Instant mod = e.meta().modified();
        Component[] lines = {
                Names.t("overview.meta.author", e.meta().author().isEmpty() ? "—" : e.meta().author()),
                Names.t("overview.meta.saved", mod.equals(Instant.EPOCH) ? "—" : fmt.format(mod),
                        e.meta().modifiedBy().isEmpty() ? "—" : e.meta().modifiedBy()),
                Names.t("overview.meta.file", e.id() + ".json", e.id() + ".swt"),
                Names.t("overview.meta.revision", e.revision()),
                Names.t("overview.meta.hash", e.template().hash().isEmpty() ? "—" : e.template().hash())};
        try (UiBatch b = UiBatch.begin(g)) {
            if (adv()) {
                for (int i = 0; i < META_LINES; i++) {
                    b.textEllipsized(lines[i], (float) Math.floor(x), (float) Math.floor(y) + i * ADV_KV, w,
                            TextRole.BODY, Ui.text(Tone.SECONDARY));
                }
                return;
            }
            boolean bk = book();
            float lh = bk ? BOOK_LINE : UiText.lineHeight(TextRole.CAPTION);
            int c = bk ? pers.roinflam.structworkshop.client.ui.theme.Ui.text(
                    pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY) : UiTheme.TEXT_SECONDARY;
            for (int i = 0; i < (bk ? META_LINES : lines.length); i++) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(lines[i], (float) Math.floor(x), (float) Math.floor(y) + i * lh + (bk ? 1f : 0f), w,
                        bk ? TextRole.BODY : TextRole.CAPTION, c);
            }
        }
    }

    private List<Component> problemLines() {
        List<Component> out = new ArrayList<>();
        EntrySummary s = host.summary();
        if (s != null) {
            Component p = EntryRowRenderer.problems(s);
            if (p != null) {
                out.add(p);
            }
        }
        StructureEntry e = host.working();
        if (e != null && !e.template().missingBlocks().isEmpty()) {
            out.add(Names.t("overview.missing_blocks", String.join(", ", e.template().missingBlocks().subList(0,
                    Math.min(5, e.template().missingBlocks().size())))));
        }
        if (host instanceof DetailPanel dp) {
            for (FieldError fe : dp.allErrors()) {
                if (fe.severity() == Severity.WARNING) {
                    out.add(Component.literal("⚠ ").append(ParamRows.text(fe)));
                }
            }
        }
        return out;
    }

    private float problemsHeight(float w) {
        List<Component> lines = problemLines();
        if (lines.isEmpty()) {
            return 0f;
        }
        float h = 2 * UiTheme.S3;
        for (Component c : lines) {
            h += UiText.wrap(c, w - 2 * UiTheme.S4, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION);
        }
        return h;
    }

    private void paintProblems(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        List<Component> lines = problemLines();
        if (lines.isEmpty()) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.WARNING_SOFT);
            UiDraw.roundRectStroke(b, x, y, w, h, UiTheme.R_MD, 1f, UiTheme.withAlpha(UiTheme.AMBER, 0.5f));
            float cy = y + UiTheme.S3;
            for (Component c : lines) {
                var wrapped = UiText.wrap(c, w - 2 * UiTheme.S4, TextRole.CAPTION);
                b.lines(wrapped, x + UiTheme.S4, cy, TextRole.CAPTION, UiTheme.AMBER);
                cy += wrapped.size() * UiText.lineHeight(TextRole.CAPTION);
            }
        }
    }

    static Card card() {
        return new Card();
    }
}
