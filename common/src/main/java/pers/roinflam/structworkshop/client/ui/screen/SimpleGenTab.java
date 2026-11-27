package pers.roinflam.structworkshop.client.ui.screen;

import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.BookChrome;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwCheckbox;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwRangeSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwStepSlider;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Card;
import pers.roinflam.structworkshop.client.ui.screen.widget.CardGrid;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.data.GroundReq;
import pers.roinflam.structworkshop.data.IntegrityTier;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.SimpleFit;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 简易页「生成」（设计 10.2、3.2）：在世界中生成；稀有度六档 + 出现概率 + 估算 + 密度示意图；出现在（维度、群系卡片）；
 * 放在（六选一，空中多一行区间）；贴合地形；地面要求；外观（完整度、随机朝向、箱子）；底部引导去专业页。
 * 控件对不上任何档位时显示「自定义（在专业模式里设置）」，点了切专业页。
 */
final class SimpleGenTab extends DetailTab {
    static final ResourceLocation OVERWORLD = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
    static final ResourceLocation NETHER = ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether");
    static final ResourceLocation END = ResourceLocation.fromNamespaceAndPath("minecraft", "the_end");
    private static final String MORE = "<more>";

    private SwToggle generate;
    private SwStepSlider rarity;
    private Paint rarityCustom;
    private SwSlider chance;
    private CardGrid<ResourceLocation> dims;
    private CardGrid<String> biomes;
    private CardGrid<SimplePlace> place;
    private Paint placeCustom;
    private SwLabel placeMulti;
    private FieldRow skyRow;
    private SwRangeSlider sky;
    private SwLabel autoRange;
    private SwSegmented<SimpleFit> fit;
    private FieldRow fitRow;
    private Paint fitCustom;
    private SwSegmented<GroundReq> ground;
    private Paint groundCustom;
    private SwSegmented<IntegrityTier> integrity;
    private Paint integrityCustom;
    private SwToggle rotation;

    SimpleGenTab(EditHost host) {
        super(host);
    }

    @Override
    boolean owns(String path) {
        return !path.startsWith("meta.") && !path.startsWith("loot.");
    }

    private String id() {
        StructureEntry e = host.working();
        return e == null ? "" : e.id();
    }

    /** 「自定义（在专业模式里设置）」小条，点了切到专业页的对应标签。 */
    private Paint customChip(int proTab) {
        Paint p = Paint.fixed(16f, (g, x, y, w, h, mx, my, hov) -> {
            Component t = Names.t("simple.custom");
            float tw = UiText.width(t, TextRole.CAPTION) + 2 * UiTheme.S3 + UiTheme.ICON_SMALL + 2f;
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                UiDraw.roundRect(b, x, y, tw, h, h / 2f, hov ? UiTheme.accentSoft() : UiTheme.SURFACE_3);
                UiDraw.roundRectStroke(b, x, y, tw, h, h / 2f, 1f, UiTheme.ACCENT_BORDER);
                b.text(t, x + UiTheme.S3, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                        UiTheme.accentHover());
                b.icon(UiIcon.CHEVRON_RIGHT, x + tw - UiTheme.S3 - UiTheme.ICON_SMALL + 2f,
                        y + (h - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL, UiTheme.accentHover());
            }
        }).onClick(() -> host.switchToPro(proTab));
        p.visible = false;
        return p;
    }

    private FieldRow row(Component label, SwWidget control) {
        FieldRow r = new FieldRow(label, control).compact(host.screen().compactDensity());
        // 经典菜单：标签在上一行，按钮排占满整行
        return Ui.skin().plainControls() ? r.layout(FieldRow.Layout.STACKED) : r;
    }

    @Override
    float classicTopInset() {
        return 0f;
    }

    @Override
    void build(SwPanel panel, StructureEntry e) {
        advGenerate = null;
        if (book()) {
            buildBook(panel, e);
            rows.onSync(this::syncBook);
            return;
        }
        if (Ui.skin().sectionBars()) {
            buildAdvancement(panel, e);
            rows.onSync(this::syncAll);
            return;
        }
        // 经典菜单的摘要在概览页顶上，生成页不再重复
        if (!host.screen().layout().sideBySide() && !Ui.skin().plainControls()) {
            panel.add(new Paint(w -> summaryHeight(w), this::paintSummary));
        }
        // 在世界中生成
        Card gen = panel.add(new Card());
        if (Ui.skin().plainControls()) {
            // 原型复选框离页签 10、离下面的说明 4；页面本身已经给了 6
            gen.pad(0f);
            gen.content().gap(3f);
            gen.content().add(Paint.fixed(1f, (g, x, y, w, h, mx, my, hov) -> {
            }));
            generate = gen.content().add(new SwToggle(Names.t("detail.generate"), e.enabled(),
                    v -> host.screen().setEnabled(List.of(id()), v)));
            gen.content().add(new SwLabel(Names.t("simple.generate_hint")).role(TextRole.CAPTION)
                    .color(Tone.SECONDARY));
        } else {
            genRows(gen, e);
        }

        // 经典菜单的稀有度两条滑条自己带标签，原型里紧跟在开关下面、不另起段头
        List<SettingGroup> groups = new ArrayList<>();
        if (Ui.skin().plainControls()) {
            rarityRows(panel);
        } else {
            groups.add(group("rarity", this::rarityRows));
        }
        if (Ui.skin().plainControls()) {
            // 原型只有「出现在」「外观」两个段头，放在、贴合地形、地面要求接在群系下面
            groups.addAll(List.of(
                    group("where", body -> {
                        whereRows(body);
                        placeRows(body);
                    }),
                    group("look", body -> lookRows(body, e))));
        } else {
            groups.addAll(List.of(
                    group("where", this::whereRows),
                    group("place", this::placeRows),
                    group("look", body -> lookRows(body, e))));
        }
        if (Ui.skin().plainControls()) {
            // 原型段头字下面到下一个标签只空 6，比公共段头矮 4
            for (SettingGroup g : SettingGroup.shown(groups, e)) {
                Component t = g.title();
                panel.add(new Paint(w -> 12f, (gg, x, y, w, h, mx, my, hov) -> {
                    try (UiBatch b = UiBatch.begin(gg)) {
                        float tw = Math.min(UiText.width(t, TextRole.BODY), w);
                        b.textEllipsized(t, (float) Math.floor(x + (w - tw) / 2f), y + 4f, w, TextRole.BODY,
                                Ui.text(Tone.ACCENT));
                    }
                }));
                g.rows().accept(panel);
            }
        } else {
            addGroups(panel, e, groups);
        }

        if (Ui.skin().plainControls()) {
            // 原型这颗按钮离上面的复选框比块距多 2
            panel.add(Paint.fixed(2f, (g, x, y, w, h, mx, my, hov) -> {
            }));
            panel.add(new SwButton(Names.t("simple.topro"), SwButton.Style.SECONDARY,
                    () -> host.switchToPro(DetailPanel.TAB_PRO_SPREAD)));
            rows.onSync(this::syncAll);
            return;
        }
        Card toPro = panel.add(new Card().dashed(true));
        toPro.content().add(Paint.fixed(UiText.lineHeight(TextRole.BODY), (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(Names.t("simple.topro"), x, y, w, TextRole.BODY,
                        hov ? UiTheme.accentHover() : UiTheme.accent());
            }
        }).onClick(() -> host.switchToPro(DetailPanel.TAB_PRO_SPREAD)));
        rows.onSync(this::syncAll);
    }

    /**
     * 进度主题照原型 pageGen 的「生成」一节：20 见方复选框 + 白字、灰字说明、凹线，
     * 「稀有度」六个进度框（标签上空 9）下面一行档名，「出现概率」，再是密度示意图 + 估算。后面几节照公共分组。
     */
    private void buildAdvancement(SwPanel panel, StructureEntry e) {
        panel.add(section(Names.t("tab.generation")));
        advGenerate = panel.add(new SwCheckbox(Names.t("detail.generate"), e.enabled(),
                v -> host.screen().setEnabled(List.of(id()), v)).square(20f, 6f));
        panel.add(new Paint(w -> UiText.wrap(Names.t("simple.generate_hint"), w, TextRole.BODY).size() * 10f,
                (g, x, y, w, h, mx, my, hov) -> {
                    try (UiBatch b = UiBatch.begin(g)) {
                        float ly = (float) Math.floor(y) + 1f;
                        for (var line : UiText.wrap(Names.t("simple.generate_hint"), w, TextRole.BODY)) {
                            b.text(line, (float) Math.floor(x), ly, TextRole.BODY, Ui.text(Tone.SECONDARY));
                            ly += 10f;
                        }
                    }
                }));
        // 原型 .hr：上下各空 5、2 高凹线；块距 4 已占掉 4
        panel.add(Paint.fixed(4f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                float lx = (float) Math.floor(x), rx = (float) Math.floor(x + w), ly = (float) Math.floor(y) + 1f;
                b.quad(lx, ly, rx, ly + 1f, 0xFF000000);
                b.quad(lx, ly + 1f, rx, ly + 2f, 0xFF3A3A3A);
            }
        }));

        List<Component> labels = new ArrayList<>();
        for (Rarity r : Rarity.values()) {
            labels.add(Component.translatable(r.langKey()));
        }
        SwPanel rar = new SwPanel().gap(4f).padding(0f);
        rarity = rar.add(new SwStepSlider(labels, paletteRarity(), -1, i -> {
            if (i >= 0) {
                host.edit(x -> SimpleMappings.withRarity(x, Rarity.values()[i]));
            }
        }).cellName(false));
        rar.add(Paint.fixed(8f, (g, x, y, w, h, mx, my, hov) -> {
            StructureEntry w0 = host.working();
            if (w0 == null || w0.placement().mode() != PlacementMode.GRID) {
                return;
            }
            Optional<Rarity> r = SimpleMappings.rarityOf(w0);
            Component line = r.isPresent()
                    ? Component.translatable(r.get().langKey()).append(" · ").append(Names.t("simple.density",
                    SummaryText.effectiveBlocks(w0.placement().spacing(), w0.placement().chance())))
                    : SummaryText.densityLine(w0);
            int c = r.isPresent() ? Ui.palette().rarity(r.get().ordinal()) : Ui.text(Tone.PRIMARY);
            try (UiBatch b = UiBatch.begin(g)) {
                b.textEllipsized(line, (float) Math.floor(x), (float) Math.floor(y), w, TextRole.BODY, c);
            }
        }));
        rarityCustom = rar.add(customChip(DetailPanel.TAB_PRO_SPREAD));
        panel.add(new AdvancementField(Names.t("simple.rarity"), rar).labelTop(9f));

        chance = new SwSlider(0, 100, 100, SwSlider.Scale.LINEAR, 1, new double[] {25, 50, 100},
                v -> Component.literal(Math.round(v) + "%"), v -> {
        }, v -> host.set("placement.chance", new JsonPrimitive(ParamRows.roundTo(v / 100.0, 2))));
        chance.withNumberField(Component.literal("%"), true).barTrack(true);
        panel.add(new AdvancementField(Names.t("simple.chance"), chance));

        // 示意图（页宽 300 以上 64 见方，否则 48）离左边和顶 1，字从图右 7 起、顶对齐；这一行离上一行 6（块距 4 再补 2）
        DensityMap map = new DensityMap(host::working);
        panel.add(new Paint(w -> 2f + Math.max(mapSize() + 2f, estimateHeight(w - mapSize() - 8f)),
                (g, x, y, w, h, mx, my, hov) -> {
                    int n = (int) mapSize();
                    float x0 = (float) Math.floor(x), y0 = (float) Math.floor(y) + 2f;
                    map.paintAdvancement(g, x0 + 1f, y0 + 1f, n);
                    paintEstimate(g, x0 + n + 8f, y0, w - n - 8f, h - 2f, mx, my, hov);
                }));

        addGroups(panel, e, List.of(
                group("where", this::whereRows),
                group("place", this::placeRows),
                group("look", body -> lookRows(body, e))));
        HRow pro = panel.add(new HRow().gap(0f));
        pro.add(new SwButton(Names.t("simple.topro"), SwButton.Style.PRIMARY,
                () -> host.switchToPro(DetailPanel.TAB_PRO_SPREAD)));
    }

    @Nullable
    private SwCheckbox advGenerate;

    private float mapSize() {
        return host.screen().layout().params().w() >= 300f ? DensityMap.SIZE : 48f;
    }

    private void genRows(Card gen, StructureEntry e) {
        HRow genRow = gen.content().add(new HRow());
        genRow.add(Paint.fixed(UiText.lineHeight(TextRole.BODY) + UiText.lineHeight(TextRole.CAPTION),
                (g, x, y, w, h, mx, my, hov) -> {
                    try (UiBatch b = UiBatch.begin(g)) {
                        // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                        b.text(Names.t("detail.generate"), x, y, TextRole.BODY, UiTheme.TEXT_PRIMARY);
                        b.textEllipsized(Names.t("simple.generate_hint"), x, y + UiText.lineHeight(TextRole.BODY), w,
                                TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
                    }
                }), -1f);
        generate = genRow.add(new SwToggle(Component.empty(), e.enabled(),
                v -> host.screen().setEnabled(List.of(id()), v)));
    }

    /** 简易「生成」页的组都不能折叠，键是「simple.组」，标题用同名的语言键。 */
    private static SettingGroup group(String key, java.util.function.Consumer<SwPanel> rows) {
        return SettingGroup.of("simple." + key, Names.t("simple." + key), rows);
    }

    private static int[] paletteRarity() {
        int[] c = new int[Rarity.values().length];
        for (int i = 0; i < c.length; i++) {
            c[i] = Ui.palette().rarity(i);
        }
        return c;
    }

    private void rarityRows(SwPanel panel) {
        // 经典菜单：滑条占满整行，密度示意挪到概率条下面、文字在它右边
        boolean plain = Ui.skin().plainControls();
        HRow rarityRow = plain ? null : panel.add(new HRow().gap(UiTheme.S5));
        // 经典菜单：原型稀有度条离上面的说明 8、图例到估算行 13，比页里的块距 6 各差一点，单独包一层
        SwPanel left = plain ? panel.add(new SwPanel().gap(4f).padding(0f, 1f))
                : rarityRow.add(new SwPanel().gap(UiTheme.S3), -1f);
        List<Component> labels = new ArrayList<>();
        for (Rarity r : Rarity.values()) {
            labels.add(Component.translatable(r.langKey()));
        }
        rarity = left.add(new SwStepSlider(labels, plain ? paletteRarity() : UiTheme.RARITY, -1, i -> {
            if (i >= 0) {
                host.edit(x -> SimpleMappings.withRarity(x, Rarity.values()[i]));
            }
        }).captioned(Names.t("simple.rarity")));
        rarityCustom = left.add(customChip(DetailPanel.TAB_PRO_SPREAD));
        left.add(new Paint(w -> UiText.lineHeight(TextRole.BODY), (g, x, y, w, h, mx, my, hov) -> {
            StructureEntry w0 = host.working();
            if (w0 == null || w0.placement().mode() != PlacementMode.GRID) {
                return;
            }
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(SummaryText.densityLine(w0), x, y, w, TextRole.BODY, UiTheme.TEXT_SECONDARY);
            }
        }));
        chance = new SwSlider(0, 100, 100, SwSlider.Scale.LINEAR, 1, new double[] {25, 50, 100},
                v -> Component.literal(Math.round(v) + "%"), v -> {
        }, v -> host.set("placement.chance", new JsonPrimitive(ParamRows.roundTo(v / 100.0, 2))));
        chance.withNumberField(Component.literal("%"), true);
        if (plain) {
            panel.add(chance.captioned(Names.t("simple.chance")));
            HRow est = panel.add(new HRow().gap(UiTheme.S4));
            if (host.screen().layout().params().w() >= 300f) {
                est.add(new DensityMap(host::working), DensityMap.CLASSIC_SIZE);
            }
            est.add(new Paint(this::estimateHeight, this::paintEstimate), -1f);
            return;
        }
        left.add(row(Names.t("simple.chance"), chance));
        left.add(new Paint(this::estimateHeight, this::paintEstimate));
        if (host.screen().layout().params().w() >= 300f) {
            rarityRow.add(new DensityMap(host::working), DensityMap.SIZE);
        }

    }

    /** 经典菜单的灰标签：10 高、#A0A0A0（和那套的禁用字同色），紧贴下面的控件；right 不为空时灰字靠右。 */
    static Paint classicLabel(Component text, @Nullable Component right) {
        return new Paint(w -> 10f, (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                b.text(text, x, y, TextRole.BODY, Ui.text(Tone.DISABLED));
                if (right != null) {
                    b.text(right, x + w - UiText.width(right, TextRole.BODY), y, TextRole.BODY,
                            Ui.text(Tone.SECONDARY));
                }
            }
        });
    }

    /** 标签和控件包成一块、中间不留空，块和块之间照页里的块距。 */
    private static SwPanel labeled(SwPanel panel, Component text, @Nullable Component right) {
        SwPanel p = panel.add(new SwPanel().gap(0f).padding(0f));
        p.add(classicLabel(text, right));
        return p;
    }

    private void whereRows(SwPanel panel) {
        if (Ui.skin().plainControls()) {
            dims = labeled(panel, Names.t("simple.dimension"), null).add(new CardGrid<>(this::toggleDim, null)
                    .minCardWidth(84f).cardHeight(26f).checkboxRow(true));
            // 原型网格下面空 4 接「本世界里有 N 个群系」
            SwPanel bp = labeled(panel, Names.t("simple.biome"), Names.t("simple.biome_hint"));
            biomes = bp.add(new CardGrid<>(this::includeBiome, this::excludeBiome).minCardWidth(92f).cardHeight(20f));
            bp.add(Paint.fixed(4f, (g, x, y, w, h, mx, my, hov) -> {
            }));
            HRow foot = bp.add(new HRow().gap(UiTheme.S2));
            foot.add(new Paint(w -> 20f, (g, x, y, w, h, mx, my, hov) -> {
                Registry<Biome> reg = biomeRegistry();
                if (reg == null) {
                    return;
                }
                try (UiBatch b = UiBatch.begin(g)) {
                    b.textEllipsized(Names.t("simple.biome_count", reg.size()), x,
                            UiText.centerY(y, h, TextRole.BODY), w, TextRole.BODY, Ui.text(Tone.SECONDARY));
                }
            }), -1f);
            foot.add(new SwButton(Names.t("simple.more_biomes"), SwButton.Style.SECONDARY, this::openBiomePicker), 80f);
            return;
        }
        panel.add(new SwLabel(Names.t("simple.dimension")).role(TextRole.CAPTION).color(Tone.SECONDARY));
        dims = panel.add(new CardGrid<>(this::toggleDim, null).minCardWidth(84f).cardHeight(26f).checkboxRow(true));
        panel.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION), (g, x, y, w, h, mx, my, hov) -> {
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.text(Names.t("simple.biome"), x, y, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                Component hint = Names.t("simple.biome_hint");
                b.text(hint, x + w - UiText.width(hint, TextRole.CAPTION), y, TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
            }
        }));
        biomes = panel.add(new CardGrid<>(this::includeBiome, this::excludeBiome).minCardWidth(92f).cardHeight(20f));

    }

    private void placeRows(SwPanel panel) {
        if (Ui.skin().plainControls()) {
            // 原型：按钮之间空 2，说明行离按钮 3、离下一个标签 7
            SwPanel pp = labeled(panel, Names.t("simple.place"), null);
            place = pp.add(new CardGrid<SimplePlace>(p -> host.edit(x -> SimpleMappings.togglePlace(x, p)), null)
                    .minCardWidth(48f).cardHeight(44f).tall(true).plainGap(2f));
            pp.add(Paint.fixed(3f, (g, x, y, w, h, mx, my, hov) -> {
            }));
            placeMulti = pp.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.SECONDARY));
            pp.add(Paint.fixed(1f, (g, x, y, w, h, mx, my, hov) -> {
            }));
        } else {
            place = panel.add(new CardGrid<SimplePlace>(p -> host.edit(x -> SimpleMappings.togglePlace(x, p)), null)
                    .minCardWidth(48f).cardHeight(44f).tall(true));
            placeMulti = panel.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.HINT));
        }
        placeCustom = panel.add(customChip(DetailPanel.TAB_PRO_POSITION));
        sky = new SwRangeSlider(0, 128, 20, 60, 1, v -> Names.t("simple.blocks_above", Math.round(v)),
                (lo, hi) -> host.edit(y -> SimpleMappings.mapPlaces(y, sp -> sp == SimplePlace.SKY, x -> {
                    StructureEntry.PositionRules p = x.position();
                    return x.withPosition(new StructureEntry.PositionRules(p.heightMode(), p.sample(),
                            (int) Math.round(lo), (int) Math.round(hi), p.autoRange(), p.relativeToSeaLevel(),
                            p.sink(), p.yOffset(), p.water(), p.minWaterDepth(), p.maxWaterDepth(), p.maxSlope(),
                            p.minCover(), p.solidRatio(), p.needHeadroom()));
                })));
        skyRow = panel.add(row(Names.t("simple.sky_range"), sky));
        autoRange = panel.add(new SwLabel(Names.t("simple.range_auto")).role(TextRole.CAPTION)
                .color(Tone.HINT));
        fit = new SwSegmented<>(options(SimpleFit.values(), Names::fit), null,
                v -> host.edit(x -> SimpleMappings.withFitPlaces(x, v)));
        fitRow = panel.add(row(Names.t("simple.fit"), fit));
        fitCustom = panel.add(customChip(DetailPanel.TAB_PRO_PLACING));
        ground = new SwSegmented<>(options(GroundReq.values(), Names::ground), null,
                v -> host.edit(x -> SimpleMappings.withGroundPlaces(x, v)));
        panel.add(row(Names.t("simple.ground"), ground));
        groundCustom = panel.add(customChip(DetailPanel.TAB_PRO_POSITION));

    }

    private void lookRows(SwPanel panel, StructureEntry e) {
        integrity = new SwSegmented<>(options(IntegrityTier.values(), Names::integrity), null,
                v -> host.edit(x -> SimpleMappings.withIntegrity(x, v)));
        panel.add(row(Names.t("simple.integrity"), integrity));
        integrityCustom = panel.add(customChip(DetailPanel.TAB_PRO_PLACING));
        if (Ui.skin().plainControls()) {
            rotation = panel.add(new SwToggle(Names.t("simple.rotation"), true,
                    v -> host.edit(x -> SimpleMappings.withRandomRotation(x, v))));
            return;
        }
        rotation = new SwToggle(Component.empty(), true, v -> host.edit(x -> SimpleMappings.withRandomRotation(x, v)));
        panel.add(row(Names.t("simple.rotation"), rotation));
    }

    private static <E extends Enum<E>> List<SwDropdown.Option<E>> options(E[] values,
                                                                          java.util.function.Function<E, Component> name) {
        List<SwDropdown.Option<E>> out = new ArrayList<>();
        for (E v : values) {
            out.add(SwDropdown.Option.of(v, name.apply(v)));
        }
        return out;
    }

    private void syncAll() {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        boolean can = host.canEdit();
        boolean on = host.summary() != null ? host.summary().enabled() : e.enabled();
        if (advGenerate != null) {
            advGenerate.setValue(on, false);
            advGenerate.enabled(can);
        } else {
            generate.setValue(on, false);
            generate.enabled(can);
        }

        Optional<Rarity> r = SimpleMappings.rarityOf(e);
        rarity.setIndex(r.map(Enum::ordinal).orElse(-1), false);
        rarity.readOnly(!can);
        rarity.enabled(e.placement().mode() == PlacementMode.GRID);
        rarityCustom.visible = r.isEmpty();
        chance.setValue(e.placement().chance() * 100.0, false);
        chance.readOnly(!can);
        chance.enabled(e.placement().mode() == PlacementMode.GRID);

        syncDims(e);
        syncBiomes(e);

        Optional<List<SimplePlace>> pl = SimpleMappings.placesOf(e);
        List<SimplePlace> chosen = pl.orElse(List.of());
        List<CardGrid.Item<SimplePlace>> pi = new ArrayList<>();
        for (SimplePlace p : SimplePlace.values()) {
            pi.add(CardGrid.Item.cube(p, Names.place(p), chosen.contains(p) ? CardGrid.State.SELECTED
                    : CardGrid.State.NORMAL, WorldColors.place(p), -1));
        }
        place.setItems(pi);
        place.readOnly(!can);
        placeCustom.visible = pl.isEmpty();
        placeMulti.text(Names.t(chosen.size() >= 2 ? "simple.place_multi" : "simple.place_multi_hint",
                chosen.size()));
        Optional<StructureEntry> skyPlace = SimpleMappings.firstPlace(e, sp -> sp == SimplePlace.SKY);
        skyRow.visible = skyPlace.isPresent();
        skyPlace.ifPresent(v -> sky.setRange(v.position().minY(), v.position().maxY(), false));
        sky.readOnly(!can);
        autoRange.visible = SimpleMappings.firstPlace(e, sp -> sp == SimplePlace.UNDERGROUND
                || sp == SimplePlace.CAVE).filter(v -> v.position().autoRange()).isPresent();

        boolean fitUsable = SimpleMappings.firstPlace(e, SimpleMappings::fitApplies).isPresent();
        Optional<SimpleFit> f = SimpleMappings.fitOfPlaces(e);
        fit.setValue(f.orElse(null), false);
        fit.enabled(fitUsable);
        fit.readOnly(!can);
        fitCustom.visible = fitUsable && f.isEmpty();
        fitRow.tooltip(fitUsable ? null : DetailPanel.tip(Names.t("simple.fit_disabled")));

        Optional<GroundReq> gr = SimpleMappings.groundOfPlaces(e);
        ground.setValue(gr.orElse(null), false);
        ground.readOnly(!can);
        groundCustom.visible = gr.isEmpty();

        Optional<IntegrityTier> it = SimpleMappings.integrityOf(e);
        integrity.setValue(it.orElse(null), false);
        integrity.readOnly(!can);
        integrityCustom.visible = it.isEmpty();

        rotation.setValue(SimpleMappings.randomRotation(e), false);
        rotation.readOnly(!can);

    }

    // ================================================================ 维度

    private void syncDims(StructureEntry e) {
        List<ResourceLocation> sel = e.where().dimensions();
        Set<ResourceLocation> shown = new LinkedHashSet<>(List.of(OVERWORLD, NETHER, END));
        shown.addAll(sel);
        List<CardGrid.Item<ResourceLocation>> items = new ArrayList<>();
        for (ResourceLocation d : shown) {
            items.add(CardGrid.Item.cube(d, Names.dim(d), sel.contains(d) ? CardGrid.State.SELECTED
                    : CardGrid.State.NORMAL, WorldColors.dimension(d), -1));
        }
        items.add(CardGrid.Item.more(ResourceLocation.fromNamespaceAndPath("structworkshop", "more"), Names.t("simple.more_dims")));
        dims.setItems(items);
        dims.readOnly(!host.canEdit());
    }

    private void toggleDim(ResourceLocation d) {
        if ("structworkshop".equals(d.getNamespace())) {
            StructureEntry e = host.working();
            DimensionPicker.open(host.screen(), e == null ? List.of() : e.where().dimensions(), List.of(),
                    (inc, exc) -> host.edit(x -> x.withWhere(new StructureEntry.Where(inc, x.where()
                            .excludeDimensions(), x.where().biomes(), x.where().excludeBiomes(),
                            x.where().biomeCheck()))), false);
            return;
        }
        host.edit(x -> {
            List<ResourceLocation> list = new ArrayList<>(x.where().dimensions());
            if (!list.remove(d)) {
                list.add(d);
            }
            return x.withWhere(new StructureEntry.Where(list, x.where().excludeDimensions(), x.where().biomes(),
                    x.where().excludeBiomes(), x.where().biomeCheck()));
        });
    }

    // ================================================================ 群系

    @Nullable
    static Registry<Biome> biomeRegistry() {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        return c == null ? null : c.registryAccess().registry(Registries.BIOME).orElse(null);
    }

    /** 「本世界里有 N 个群系」：客户端注册表里这个标签的成员数；不知道时 -1。 */
    static int tagCount(@Nullable Registry<Biome> reg, String tagRef) {
        if (reg == null) {
            return -1;
        }
        ResourceLocation id = ResourceLocation.tryParse(tagRef.substring(1));
        if (id == null) {
            return 0;
        }
        return reg.getTag(TagKey.create(Registries.BIOME, id)).map(s -> s.size()).orElse(0);
    }

    private void syncBiomes(StructureEntry e) {
        Registry<Biome> reg = biomeRegistry();
        List<String> inc = e.where().biomes();
        List<String> exc = e.where().excludeBiomes();
        List<CardGrid.Item<String>> items = new ArrayList<>();
        Set<String> cardTags = new LinkedHashSet<>();
        for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
            cardTags.add(c.ref());
            int n = tagCount(reg, c.ref());
            CardGrid.State st = inc.contains(c.ref()) ? CardGrid.State.SELECTED : exc.contains(c.ref())
                    ? CardGrid.State.EXCLUDED : n == 0 ? CardGrid.State.DISABLED : CardGrid.State.NORMAL;
            items.add(CardGrid.Item.cube(c.ref(), Names.t("biome.card." + c.key()), st,
                    WorldColors.biomeCard(c.key()), n).withTooltip(
                    DetailPanel.tip(Names.t("simple.biome_count", Math.max(0, n)))));
        }
        // 卡片以外另选的（单个群系或别的标签）也列出来，方便直接点掉
        for (String ref : inc) {
            if (!cardTags.contains(ref)) {
                items.add(CardGrid.Item.cube(ref, Names.biome(ref), CardGrid.State.SELECTED,
                        WorldColors.PICKED_BIOME, -1));
            }
        }
        for (String ref : exc) {
            if (!cardTags.contains(ref)) {
                items.add(CardGrid.Item.cube(ref, Names.biome(ref), CardGrid.State.EXCLUDED,
                        WorldColors.PICKED_BIOME, -1));
            }
        }
        if (!Ui.skin().plainControls()) {
            items.add(CardGrid.Item.more(MORE, Names.t("simple.more_biomes")));
        }
        biomes.setItems(items);
        biomes.readOnly(!host.canEdit());
    }

    private void includeBiome(String ref) {
        if (MORE.equals(ref)) {
            openBiomePicker();
            return;
        }
        host.edit(x -> {
            List<String> in = new ArrayList<>(x.where().biomes());
            List<String> ex = new ArrayList<>(x.where().excludeBiomes());
            if (!in.remove(ref)) {
                in.add(ref);
                ex.remove(ref);
            }
            return x.withWhere(new StructureEntry.Where(x.where().dimensions(), x.where().excludeDimensions(), in, ex,
                    x.where().biomeCheck()));
        });
    }

    private void excludeBiome(String ref) {
        if (MORE.equals(ref)) {
            openBiomePicker();
            return;
        }
        host.edit(x -> {
            List<String> in = new ArrayList<>(x.where().biomes());
            List<String> ex = new ArrayList<>(x.where().excludeBiomes());
            if (!ex.remove(ref)) {
                ex.add(ref);
                in.remove(ref);
            }
            return x.withWhere(new StructureEntry.Where(x.where().dimensions(), x.where().excludeDimensions(), in, ex,
                    x.where().biomeCheck()));
        });
    }

    private void openBiomePicker() {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        BiomePickerModal.open(host.screen(), e.where().biomes(), e.where().excludeBiomes(), (in, ex) -> host.edit(x ->
                x.withWhere(new StructureEntry.Where(x.where().dimensions(), x.where().excludeDimensions(), in, ex,
                        x.where().biomeCheck()))));
    }

    // ================================================================ 估算、摘要

    private List<Component> estimateLines() {
        StructureEntry e = host.working();
        List<Component> out = new ArrayList<>();
        if (e == null) {
            return out;
        }
        if (e.placement().mode() != PlacementMode.GRID) {
            out.add(SummaryText.rarityText(e));
            return out;
        }
        out.add(SummaryText.estimateLine(e));
        int sq = SummaryText.squeezePercent(e, LibraryClientState.get().summaries());
        if (sq > 0) {
            out.add(Names.t("simple.squeeze", sq));
        }
        if (SummaryText.enabledCount(LibraryClientState.get().summaries()) > SummaryText.CROWDED) {
            out.add(Names.t("simple.crowded"));
        }
        return out;
    }

    private float estimateHeight(float w) {
        if (Ui.skin().plainControls() || Ui.skin().sectionBars()) {
            float lh = Ui.skin().sectionBars() ? 10f : UiText.lineHeight(TextRole.BODY);
            float h = UiText.lineHeight(TextRole.BODY) + 2f;
            for (Component c : estimateLines()) {
                h += UiText.wrap(c, w, TextRole.BODY).size() * lh;
            }
            return h;
        }
        float h = 0f;
        for (Component c : estimateLines()) {
            h += UiText.wrap(c, w - 14f, TextRole.CAPTION).size() * UiText.lineHeight(TextRole.CAPTION);
        }
        return Math.max(h, UiText.lineHeight(TextRole.CAPTION));
    }

    private void paintEstimate(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        if (Ui.skin().plainControls() || Ui.skin().sectionBars()) {
            // 经典菜单：标题「密度示意 · 2048 格」白灰两段，下面空 2 接灰字估算
            try (UiBatch b = UiBatch.begin(g)) {
                Component title = Names.t("simple.map.title");
                b.text(title, x, y, TextRole.BODY, Ui.text(Tone.PRIMARY));
                b.text(Component.literal(" · ").append(Names.t("simple.map.caption")),
                        x + UiText.width(title, TextRole.BODY), y, TextRole.BODY, Ui.text(Tone.SECONDARY));
                float cy = y + UiText.lineHeight(TextRole.BODY) + 2f;
                // 进度主题的灰字段落行高 10（原型 .par）
                float lh = Ui.skin().sectionBars() ? 10f : UiText.lineHeight(TextRole.BODY);
                for (Component c : estimateLines()) {
                    for (var line : UiText.wrap(c, w, TextRole.BODY)) {
                        b.text(line, x, cy, TextRole.BODY, Ui.text(Tone.SECONDARY));
                        cy += lh;
                    }
                }
            }
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.icon(UiIcon.INFO, x, y + 1f, UiTheme.ICON_SMALL, UiTheme.BLUEPRINT_INK);
            float cy = y;
            boolean first = true;
            for (Component c : estimateLines()) {
                var lines = UiText.wrap(c, w - 14f, TextRole.CAPTION);
                b.lines(lines, x + 12f, cy, TextRole.CAPTION, first ? UiTheme.TEXT_SECONDARY : UiTheme.TEXT_TERTIARY);
                cy += lines.size() * UiText.lineHeight(TextRole.CAPTION);
                first = false;
            }
        }
    }

    private float summaryHeight(float w) {
        StructureEntry e = host.working();
        if (e == null) {
            return 20f;
        }
        return UiText.wrap(SummaryText.sentence(e), w - 2 * UiTheme.S4, TextRole.BODY).size()
                * UiText.lineHeight(TextRole.BODY) + 2 * UiTheme.S3;
    }

    private void paintSummary(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        try (UiBatch b = UiBatch.begin(g)) {
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            UiDraw.roundRect(b, x, y, w, h, UiTheme.R_MD, UiTheme.SURFACE_2);
            b.quad(x, y + 2f, x + 2f * b.px(), y + h - 2f, UiTheme.accent());
            b.lines(UiText.wrap(SummaryText.sentence(e), w - 2 * UiTheme.S4, TextRole.BODY), x + UiTheme.S4,
                    y + UiTheme.S3, TextRole.BODY, UiTheme.TEXT_PRIMARY);
        }
    }

    static SectionHeader header(Component t) {
        return section(t);
    }
    // ================================================================ 图册

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    private SwCheckbox bkGenerate;
    private BookRuler bkChance;
    private SwCheckbox bkRotation;

    private boolean grid() {
        StructureEntry w = host.working();
        return w != null && w.placement().mode() == PlacementMode.GRID;
    }

    /**
     * 图册「生成」页照原型 pageGen 排：方框「在世界中生成」+ 说明；稀有度六个火漆印格；出现概率刻度尺 + 估算，右边密度示意；
     * 「出现在」维度方框、群系卡片；淡线下「放在」圈字多选、贴合地形、地面要求；「外观」完整度、随机朝向；淡线下切到专业模式。
     * 行高都是原型的：选项行 14、文字行 10，标签列 42。
     */
    private void buildBook(SwPanel panel, StructureEntry e) {
        SwPanel p = panel.add(new SwPanel().gap(0f).padding(0f));
        java.util.function.BooleanSupplier can = host::canEdit;

        bkGenerate = new SwCheckbox(Names.t("detail.generate"), e.enabled(),
                v -> host.screen().setEnabled(List.of(id()), v));
        HRow genRow = p.add(BookPaper.line(BookPaper.OPT_H));
        genRow.add(BookPaper.cell(bkGenerate, BookPaper.OPT_H, 2f, 10f), bkGenerate.preferredWidth());
        p.add(BookPaper.para(() -> Names.t("simple.generate_hint"), Tone.SECONDARY, 13f));

        p.add(BookPaper.gap(6f));
        HRow rarityRow = p.add(BookPaper.line(BookPaper.LINE_H));
        rarityRow.add(BookPaper.text(() -> Names.t("simple.rarity"), () -> grid() ? Tone.SECONDARY : Tone.DISABLED,
                1f, BookPaper.LINE_H), BookPaper.LABEL_W);
        rarityRow.add(BookPaper.text(() -> {
            StructureEntry w = host.working();
            Optional<Rarity> r = w == null ? Optional.empty() : SimpleMappings.rarityOf(w);
            return r.<Component>map(x -> Component.translatable(x.langKey())).orElse(Names.t("simple.custom"));
        }, () -> grid() ? Tone.PRIMARY : Tone.DISABLED, 1f, BookPaper.LINE_H), 0f);
        p.add(BookPaper.gap(2f));
        p.add(new Paint(w -> 26f, this::paintBookSeals) {
            @Override
            protected boolean clickable() {
                return host.canEdit() && grid();
            }

            @Override
            public void onClick(double mx, double my) {
                int i = (int) Math.floor((mx - Math.floor(fx())) / BK_SEAL_W);
                if (i >= 0 && i < Rarity.values().length) {
                    host.edit(x -> SimpleMappings.withRarity(x, Rarity.values()[i]));
                }
            }
        });
        p.add(BookPaper.gap(2f));
        p.add(BookPaper.para(() -> grid() && host.working() != null ? SummaryText.densityLine(host.working())
                : Component.empty(), Tone.SECONDARY, 0f));
        p.add(customLine(DetailPanel.TAB_PRO_SPREAD, () -> {
            StructureEntry w = host.working();
            return w != null && SimpleMappings.rarityOf(w).isEmpty();
        }));

        p.add(BookPaper.gap(4f));
        SwPanel left = new SwPanel().gap(0f).padding(0f);
        bkChance = new BookRuler(0, 100, false, true, Component.literal("%"), 2f, 0f,
                v -> host.set("placement.chance", new JsonPrimitive(ParamRows.roundTo(v / 100.0, 2))));
        // 尺子上下各有 2 的边距，这一行比别的选项行高 2
        left.add(BookPaper.labeled(Names.t("simple.chance"), this::grid, BookPaper.cell(bkChance, 16f, 0f,
                BookPaper.OPT_H)));
        left.add(BookPaper.gap(2f));
        for (int i = 0; i < 4; i++) {
            int k = i;
            left.add(BookPaper.para(() -> estimatePart(k), Tone.SECONDARY, 0f));
        }
        p.add(BookPaper.columns(left, new DensityMap(host::working), DensityMap.BOOK_SIZE, 6f));

        p.add(BookPaper.section(Names.t("simple.where")));
        p.add(new Paint(w -> BookPaper.OPT_H, this::paintBookDims) {
            @Override
            protected boolean clickable() {
                return host.canEdit();
            }

            @Override
            public void onClick(double mx, double my) {
                ResourceLocation d = bookDimAt(fx(), mx);
                if (d != null) {
                    toggleDim(d);
                }
            }
        });
        HRow biomeHead = p.add(BookPaper.line(BookPaper.OPT_H));
        biomeHead.add(BookPaper.label(Names.t("simple.biome")), BookPaper.LABEL_W);
        biomeHead.add(BookPaper.text(() -> Names.t("simple.biome_hint"), () -> Tone.SECONDARY, 3f, BookPaper.OPT_H),
                0f);
        p.add(BookPaper.gap(2f));
        p.add(new Paint(this::bookCardsHeight, this::paintBookCards) {
            @Override
            protected boolean clickable() {
                return host.canEdit();
            }

            @Override
            public void onClick(double mx, double my) {
                String ref = bookCardAt(fx(), fy(), fw(), mx, my);
                if (ref != null) {
                    includeBiome(ref);
                }
            }

            @Override
            protected boolean onMouseDown(double mx, double my, int button) {
                if (button == 1 && host.canEdit()) {
                    String ref = bookCardAt(fx(), fy(), fw(), mx, my);
                    if (ref != null) {
                        playClickSound();
                        excludeBiome(ref);
                    }
                    return true;
                }
                return super.onMouseDown(mx, my, button);
            }
        });
        p.add(BookPaper.gap(2f));
        Paint moreBiomes = BookPaper.linkLine(() -> Names.t("simple.more_biomes"), this::openBiomePicker, can,
                BookPaper.LABEL_W, 1f, BookPaper.LINE_H);
        p.add(new Box() {
            {
                add(moreBiomes);
            }

            @Override
            protected void layout() {
                moreBiomes.bounds(fx(), fy(), fw(), BookPaper.LINE_H);
            }

            @Override
            public float preferredHeight(float width) {
                return BookPaper.LINE_H;
            }

            @Override
            protected void drawFront(GuiGraphics g, float mx, float my, float pt) {
                Registry<Biome> reg = biomeRegistry();
                if (reg == null) {
                    return;
                }
                Component t = Names.t("simple.biome_count", reg.size());
                try (UiBatch b = UiBatch.begin(g)) {
                    b.text(t, (float) Math.floor(fx() + fw() - BookPaper.width(t)), (float) Math.floor(fy()) + 1f,
                            TextRole.BODY, Ui.text(Tone.SECONDARY));
                }
            }
        });

        p.add(BookPaper.rule());
        p.add(BookPaper.labeled(Names.t("simple.place"), can, BookPaper.options(() -> {
            List<Component> out = new ArrayList<>();
            for (SimplePlace sp : SimplePlace.values()) {
                out.add(Names.place(sp));
            }
            return out;
        }, i -> {
            StructureEntry w = host.working();
            return w != null && SimpleMappings.placesOf(w).orElse(List.of()).contains(SimplePlace.values()[i]);
        }, i -> host.edit(x -> SimpleMappings.togglePlace(x, SimplePlace.values()[i])), can)));
        p.add(BookPaper.para(() -> {
            StructureEntry w = host.working();
            int n = w == null ? 0 : SimpleMappings.placesOf(w).orElse(List.of()).size();
            return Names.t(n >= 2 ? "simple.place_multi" : "simple.place_multi_hint", n);
        }, Tone.SECONDARY, BookPaper.LABEL_W));
        p.add(customLine(DetailPanel.TAB_PRO_POSITION, () -> {
            StructureEntry w = host.working();
            return w != null && SimpleMappings.placesOf(w).isEmpty();
        }));
        sky = new SwRangeSlider(0, 128, 20, 60, 1, v -> Names.t("simple.blocks_above", Math.round(v)),
                (lo, hi) -> host.edit(y -> SimpleMappings.mapPlaces(y, sp -> sp == SimplePlace.SKY, x -> {
                    StructureEntry.PositionRules q = x.position();
                    return x.withPosition(new StructureEntry.PositionRules(q.heightMode(), q.sample(),
                            (int) Math.round(lo), (int) Math.round(hi), q.autoRange(), q.relativeToSeaLevel(),
                            q.sink(), q.yOffset(), q.water(), q.minWaterDepth(), q.maxWaterDepth(), q.maxSlope(),
                            q.minCover(), q.solidRatio(), q.needHeadroom()));
                })));
        Box skyCell = BookPaper.cell(sky, BookPaper.OPT_H, 1f, 12f);
        p.add(BookPaper.labeled(Names.t("simple.sky_range"), can, skyCell));
        p.add(BookPaper.para(() -> {
            StructureEntry w = host.working();
            boolean auto = w != null && SimpleMappings.firstPlace(w, sp -> sp == SimplePlace.UNDERGROUND
                    || sp == SimplePlace.CAVE).filter(v -> v.position().autoRange()).isPresent();
            return auto ? Names.t("simple.range_auto") : Component.empty();
        }, Tone.SECONDARY, BookPaper.LABEL_W));

        fit = new SwSegmented<>(options(SimpleFit.values(), Names::fit), null,
                v -> host.edit(x -> SimpleMappings.withFitPlaces(x, v))).fitContent(true);
        p.add(BookPaper.labeled(Names.t("simple.fit"), this::fitUsable, BookPaper.cell(fit, BookPaper.OPT_H, 0f,
                BookPaper.OPT_H)));
        p.add(customLine(DetailPanel.TAB_PRO_PLACING, () -> {
            StructureEntry w = host.working();
            return w != null && fitUsable() && SimpleMappings.fitOfPlaces(w).isEmpty();
        }));
        ground = new SwSegmented<>(options(GroundReq.values(), Names::ground), null,
                v -> host.edit(x -> SimpleMappings.withGroundPlaces(x, v))).fitContent(true);
        p.add(BookPaper.labeled(Names.t("simple.ground"), can, BookPaper.cell(ground, BookPaper.OPT_H, 0f,
                BookPaper.OPT_H)));
        p.add(customLine(DetailPanel.TAB_PRO_POSITION, () -> {
            StructureEntry w = host.working();
            return w != null && SimpleMappings.groundOfPlaces(w).isEmpty();
        }));

        p.add(BookPaper.section(Names.t("simple.look")));
        integrity = new SwSegmented<>(options(IntegrityTier.values(), Names::integrity), null,
                v -> host.edit(x -> SimpleMappings.withIntegrity(x, v))).fitContent(true);
        p.add(BookPaper.labeled(Names.t("simple.integrity"), can, BookPaper.cell(integrity, BookPaper.OPT_H, 0f,
                BookPaper.OPT_H)));
        p.add(customLine(DetailPanel.TAB_PRO_PLACING, () -> {
            StructureEntry w = host.working();
            return w != null && SimpleMappings.integrityOf(w).isEmpty();
        }));
        bkRotation = new SwCheckbox(Component.empty(), true,
                v -> host.edit(x -> SimpleMappings.withRandomRotation(x, v)));
        HRow rotRow = p.add(BookPaper.line(BookPaper.OPT_H));
        rotRow.add(BookPaper.label(Names.t("simple.rotation"), can), BookPaper.LABEL_W);
        rotRow.add(BookPaper.cell(bkRotation, BookPaper.OPT_H, 2f, 10f), 11f);

        p.add(BookPaper.rule());
        p.add(BookPaper.linkLine(() -> Names.t("simple.topro"), () -> host.switchToPro(DetailPanel.TAB_PRO_SPREAD),
                () -> true, 0f, 1f, BookPaper.LINE_H));
    }

    /** 缩进到控件列的「自定义（在专业模式里设置）」一行，不需要时高 0。 */
    private SwWidget customLine(int proTab, java.util.function.BooleanSupplier shown) {
        Paint link = BookPaper.linkLine(() -> Names.t("simple.custom"), () -> host.switchToPro(proTab), () -> true,
                BookPaper.LABEL_W, 1f, BookPaper.LINE_H);
        return new Box() {
            {
                add(link);
            }

            @Override
            protected void layout() {
                link.visible = shown.getAsBoolean();
                link.bounds(fx(), fy(), fw(), BookPaper.LINE_H);
            }

            @Override
            public float preferredHeight(float width) {
                return shown.getAsBoolean() ? BookPaper.LINE_H : 0f;
            }
        };
    }

    private boolean fitUsable() {
        StructureEntry w = host.working();
        return w != null && host.canEdit() && SimpleMappings.firstPlace(w, SimpleMappings::fitApplies).isPresent();
    }

    /** 估算的第 k 段：估算句按括号拆成两行（原型括号里那半句单起一行），后面接被挤掉、太挤两条。 */
    private Component estimatePart(int k) {
        List<Component> parts = new ArrayList<>();
        for (Component c : estimateLines()) {
            String s = c.getString();
            int at = s.indexOf('（');
            if (at < 0) {
                at = s.indexOf(" (");
            }
            if (parts.isEmpty() && at > 0) {
                parts.add(Component.literal(s.substring(0, at)));
                parts.add(Component.literal(s.substring(at).trim()));
            } else {
                parts.add(c);
            }
        }
        return k < parts.size() ? parts.get(k) : Component.empty();
    }

    private static final float BK_SEAL_W = 38f;

    /** 六个火漆印格 38×26：印在格里水平居中、顶下 4，名字在印下 1；选中红圈、悬停灰圈。 */
    private void paintBookSeals(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        boolean on = grid();
        Optional<Rarity> cur = e == null ? Optional.empty() : SimpleMappings.rarityOf(e);
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float y0 = (float) Math.floor(y);
            Rarity[] all = Rarity.values();
            for (int i = 0; i < all.length; i++) {
                float cx = x0 + i * BK_SEAL_W;
                boolean sel = on && cur.isPresent() && cur.get() == all[i];
                boolean over = on && host.canEdit() && hov && mx >= cx && mx < cx + BK_SEAL_W;
                if (sel || over) {
                    Ui.paint(b, Part.SEGMENT, PartState.of(over ? 1f : 0f, 0f, false, false, sel), cx, y0,
                            BK_SEAL_W, 26f);
                }
                BookChrome.seal(b, i, !on, cx + (float) Math.floor((BK_SEAL_W - 9f) / 2f), y0 + 4f);
                Component n = Component.translatable(all[i].langKey());
                b.text(n, cx + (float) Math.floor((BK_SEAL_W - BookPaper.width(n)) / 2f), y0 + 15f, TextRole.BODY,
                        Ui.text(on ? Tone.PRIMARY : Tone.DISABLED));
            }
        }
    }

    private List<ResourceLocation> bookDims() {
        StructureEntry e = host.working();
        List<ResourceLocation> sel = e == null ? List.of() : e.where().dimensions();
        Set<ResourceLocation> shown = new LinkedHashSet<>(List.of(OVERWORLD, NETHER, END));
        shown.addAll(sel);
        return new ArrayList<>(shown);
    }

    /** 维度一行每项的起点 x，最后一个是「更多…」的起点：方框 11 + 隔 2 + 字，项间隔 8，「更多…」前隔 10。 */
    private float[] bookDimXs(float x) {
        List<ResourceLocation> ds = bookDims();
        float[] xs = new float[ds.size() + 1];
        float cx = (float) Math.floor(x) + BookPaper.LABEL_W;
        for (int i = 0; i < ds.size(); i++) {
            xs[i] = cx;
            cx += 13f + BookPaper.width(Names.dim(ds.get(i))) + (i == ds.size() - 1 ? 10f : 8f);
        }
        xs[ds.size()] = cx;
        return xs;
    }

    @Nullable
    private ResourceLocation bookDimAt(float x, double mx) {
        List<ResourceLocation> ds = bookDims();
        float[] xs = bookDimXs(x);
        for (int i = 0; i < ds.size(); i++) {
            if (mx >= xs[i] && mx < xs[i] + 13f + BookPaper.width(Names.dim(ds.get(i)))) {
                return ds.get(i);
            }
        }
        float lx = xs[ds.size()];
        if (mx >= lx && mx < lx + BookPaper.width(Names.t("simple.more_dims"))) {
            return ResourceLocation.fromNamespaceAndPath("structworkshop", "more");
        }
        return null;
    }

    private void paintBookDims(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        StructureEntry e = host.working();
        List<ResourceLocation> sel = e == null ? List.of() : e.where().dimensions();
        List<ResourceLocation> ds = bookDims();
        float[] xs = bookDimXs(x);
        boolean can = host.canEdit();
        ResourceLocation over = hov && can ? bookDimAt(x, mx) : null;
        try (UiBatch b = UiBatch.begin(g)) {
            float y0 = (float) Math.floor(y);
            b.text(Names.t("simple.dimension"), (float) Math.floor(x), y0 + 3f, TextRole.BODY,
                    Ui.text(Tone.SECONDARY));
            for (int i = 0; i < ds.size(); i++) {
                ResourceLocation d = ds.get(i);
                boolean o = d.equals(over);
                Ui.paint(b, Part.CHECKBOX, PartState.of(o ? 1f : 0f, 0f, !can, false, false)
                        .withSelectT(sel.contains(d) ? 1f : 0f), xs[i], y0 + 2f, 11f, 10f);
                b.text(Names.dim(d), xs[i] + 13f, y0 + 3f, TextRole.BODY,
                        Ui.text(can ? Tone.PRIMARY : Tone.DISABLED));
            }
            ResourceLocation more = ResourceLocation.fromNamespaceAndPath("structworkshop", "more");
            BookPaper.link(b, Names.t("simple.more_dims"), xs[ds.size()], y0 + 3f, more.equals(over), can, Tone.LINK);
        }
    }

    private record BookCard(String ref, Component name, int state, int count) {
    }

    /** 群系卡片：0 没选、1 选中、-1 排除、2 本世界没有（铅笔灰）。卡片以外另选 / 排除的也列出来。 */
    private List<BookCard> bookCards() {
        StructureEntry e = host.working();
        List<BookCard> out = new ArrayList<>();
        if (e == null) {
            return out;
        }
        Registry<Biome> reg = biomeRegistry();
        List<String> inc = e.where().biomes();
        List<String> exc = e.where().excludeBiomes();
        Set<String> tags = new LinkedHashSet<>();
        for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
            tags.add(c.ref());
            int n = tagCount(reg, c.ref());
            int st = inc.contains(c.ref()) ? 1 : exc.contains(c.ref()) ? -1 : n == 0 ? 2 : 0;
            out.add(new BookCard(c.ref(), Names.t("biome.card." + c.key()), st, n));
        }
        for (String ref : inc) {
            if (!tags.contains(ref)) {
                out.add(new BookCard(ref, Names.biome(ref), 1, -1));
            }
        }
        for (String ref : exc) {
            if (!tags.contains(ref)) {
                out.add(new BookCard(ref, Names.biome(ref), -1, -1));
            }
        }
        return out;
    }

    private static final float BK_CARD_W = 62f, BK_CARD_GAP = 4f, BK_CARD_ROW = 12f;

    private static int bookCardCols(float w) {
        return Math.max(1, (int) Math.floor((w - BookPaper.LABEL_W + BK_CARD_GAP) / (BK_CARD_W + BK_CARD_GAP)));
    }

    private float bookCardsHeight(float w) {
        int n = bookCards().size();
        int rowsN = (n + bookCardCols(w) - 1) / bookCardCols(w);
        return rowsN == 0 ? 0f : rowsN * BK_CARD_ROW - 2f;
    }

    @Nullable
    private String bookCardAt(float x, float y, float w, double mx, double my) {
        List<BookCard> cs = bookCards();
        int cols = bookCardCols(w);
        float x0 = (float) Math.floor(x) + BookPaper.LABEL_W;
        float y0 = (float) Math.floor(y);
        for (int i = 0; i < cs.size(); i++) {
            float cx = x0 + (i % cols) * (BK_CARD_W + BK_CARD_GAP);
            float cy = y0 + (i / cols) * BK_CARD_ROW;
            if (mx >= cx && mx < cx + BK_CARD_W && my >= cy && my < cy + 10f) {
                return cs.get(i).state() == 2 ? null : cs.get(i).ref();
            }
        }
        return null;
    }

    private void paintBookCards(GuiGraphics g, float x, float y, float w, float h, float mx, float my, boolean hov) {
        List<BookCard> cs = bookCards();
        int cols = bookCardCols(w);
        boolean can = host.canEdit();
        String over = hov && can ? bookCardAt(x, y, w, mx, my) : null;
        float x0 = (float) Math.floor(x) + BookPaper.LABEL_W;
        float y0 = (float) Math.floor(y);
        try (UiBatch b = UiBatch.begin(g)) {
            for (int i = 0; i < cs.size(); i++) {
                BookCard c = cs.get(i);
                float cx = x0 + (i % cols) * (BK_CARD_W + BK_CARD_GAP);
                float cy = y0 + (i / cols) * BK_CARD_ROW;
                boolean dis = !can || c.state() == 2;
                PartState st = PartState.of(c.ref().equals(over) ? 1f : 0f, 0f, dis, false, false)
                        .withSelectT(c.state() == 1 ? 1f : 0f).withExcluded(c.state() == -1);
                Ui.paint(b, Part.CHECKBOX, st, cx, cy, 11f, 10f);
                float nx = cx + 13f;
                float room = BK_CARD_W - 13f;
                float nw = BookPaper.width(c.name());
                int nc = Ui.text(dis ? Tone.DISABLED : c.state() == -1 ? Tone.SECONDARY : Tone.PRIMARY);
                b.textEllipsized(c.name(), nx, cy + 1f, room, TextRole.BODY, nc);
                if (c.state() == -1) {
                    b.quad(nx, cy + 5f, nx + Math.min(nw, room), cy + 6f, BookSkin.RED);
                }
                if (c.count() >= 0 && nw + 3f < room) {
                    b.textEllipsized(Component.literal(String.valueOf(c.count())), nx + nw + 3f, cy + 1f,
                            room - nw - 3f, TextRole.BODY, Ui.text(dis ? Tone.DISABLED : Tone.SECONDARY));
                }
            }
        }
    }

    private void syncBook() {
        StructureEntry e = host.working();
        if (e == null) {
            return;
        }
        boolean can = host.canEdit();
        bkGenerate.setValue(host.summary() != null ? host.summary().enabled() : e.enabled(), false);
        bkGenerate.enabled(can);
        bkChance.setValue(e.placement().chance() * 100.0);
        bkChance.readOnly(!can);
        bkChance.enabled(e.placement().mode() == PlacementMode.GRID);
        Optional<StructureEntry> skyPlace = SimpleMappings.firstPlace(e, sp -> sp == SimplePlace.SKY);
        sky.visible = skyPlace.isPresent();
        skyPlace.ifPresent(v -> sky.setRange(v.position().minY(), v.position().maxY(), false));
        sky.readOnly(!can);
        fit.setValue(SimpleMappings.fitOfPlaces(e).orElse(null), false);
        fit.enabled(fitUsable());
        fit.readOnly(!can);
        ground.setValue(SimpleMappings.groundOfPlaces(e).orElse(null), false);
        ground.readOnly(!can);
        integrity.setValue(SimpleMappings.integrityOf(e).orElse(null), false);
        integrity.readOnly(!can);
        bkRotation.setValue(SimpleMappings.randomRotation(e), false);
        bkRotation.enabled(can);
    }
}
