package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.client.ui.kit.FieldRow;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwSlider;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.HeightRanges;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.data.BiomeCheck;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.SampleMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WaterRule;

/**
 * 专业页「位置」（设计 10.2、3.3）：维度、群系的包含 / 排除，群系判定点，高度模式和随模式出现的字段。
 * 改高度模式时不悄悄动别的字段，只在下面给一行「推荐：融入地形 …、补地基 … [套用]」。
 */
final class PositionTab extends DetailTab {
    private final List<SwChipGroup<?>> chipGroups = new ArrayList<>();
    private FieldRow sinkRow;
    private FieldRow offsetRow;
    private boolean groundLit;

    PositionTab(EditHost host) {
        super(host);
    }

    @Override
    boolean owns(String path) {
        return path.startsWith("where.") || path.startsWith("position.") || path.equals("morePlaces")
                || (path.startsWith("morePlaces.") && path.contains(".position."));
    }

    /** 正在看第几种放法（「放在」多选，设计 3.3a）。 */
    private int placeK() {
        return host instanceof PlaceView v ? v.k() : 0;
    }

    @Override
    String structureKey(StructureEntry e) {
        StructureEntry v = host.working();
        StructureEntry.PositionRules p = (v != null ? v : e).position();
        return p.heightMode().name() + "/" + p.autoRange() + "/" + p.water().name() + "/" + placeK();
    }

    @Override
    void build(SwPanel panel, StructureEntry e) {
        StructureEntry v = host.working();
        StructureEntry cur = v != null ? v : e;
        // 图册：放法签条在页顶单独一行（原型「位置」页最顶上），不夹在高度组里
        SwPanel top = panel;
        if (book() && host instanceof PlaceView pv) {
            top = panel.add(new SwPanel().gap(0f).padding(0f));
            top.add(PlaceView.switcher(rows, pv));
        } else if (ParamRows.adv() && host instanceof PlaceView pv) {
            PlaceView.section(panel, rows, pv);
        }
        addGroups(top, cur, List.of(
                group("dimensions", this::dimensionRows),
                group("biomes", this::biomeRows),
                group("height", body -> heightRows(body, cur)),
                group("offset", this::offsetRows)));
    }

    /** 位置页的组都不能折叠，键是「position.组」，标题是 pro.section.组。 */
    private static SettingGroup group(String key, java.util.function.Consumer<SwPanel> rows) {
        return SettingGroup.of("position." + key, Names.t("pro.section." + key), rows);
    }

    private void dimensionRows(SwPanel panel) {
        panel.add(dimChips("where.dimensions", false));
        panel.add(dimChips("where.excludeDimensions", true));
    }

    private void biomeRows(SwPanel panel) {
        panel.add(biomeChips("where.biomes", false));
        panel.add(biomeChips("where.excludeBiomes", true));
        panel.add(rows.enumSegmented("where.biomeCheck", BiomeCheck.values()));
    }

    private static boolean book() {
        return pers.roinflam.structworkshop.client.ui.theme.Ui.skin()
                instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    private void heightRows(SwPanel panel, StructureEntry e) {
        if (!book() && !ParamRows.adv() && host instanceof PlaceView pv) {
            panel.add(PlaceView.switcher(rows, pv));
        }
        panel.add(rows.enumDropdown("position.heightMode", HeightMode.values(), true));
        panel.add(recommendRow());

        StructureEntry.PositionRules p = e.position();
        HeightMode m = p.heightMode();
        if (m != HeightMode.UNDERGROUND && m != HeightMode.CAVE_FLOOR && m != HeightMode.ABSOLUTE) {
            panel.add(rows.enumSegmented("position.sample", SampleMode.values()));
        }
        if (m == HeightMode.UNDERGROUND || m == HeightMode.CAVE_FLOOR) {
            panel.add(rows.toggle("position.autoRange"));
            if (p.autoRange()) {
                panel.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION) * 2, this::paintAutoRange));
            }
        }
        boolean range = m == HeightMode.SURFACE_OFFSET || m == HeightMode.ABSOLUTE
                || ((m == HeightMode.UNDERGROUND || m == HeightMode.CAVE_FLOOR) && !p.autoRange());
        if (range) {
            int lo = m == HeightMode.SURFACE_OFFSET ? -64 : -2048;
            int hi = m == HeightMode.SURFACE_OFFSET ? 256 : 2048;
            Component unit = Names.t(m == HeightMode.SURFACE_OFFSET ? "pro.unit.above_ground" : "pro.unit.y");
            panel.add(rows.intNumber("position.minY", lo, hi, unit));
            panel.add(rows.intNumber("position.maxY", lo, hi, unit));
        }
        if (m == HeightMode.ABSOLUTE || (m == HeightMode.UNDERGROUND && !p.autoRange())) {
            panel.add(rows.toggle("position.relativeToSeaLevel"));
        }
        if (m == HeightMode.SURFACE) {
            panel.add(rows.enumSegmented("position.water", WaterRule.values()));
        }
        boolean waterDepth = m == HeightMode.WATER_SURFACE || (m == HeightMode.SURFACE && p.water() == WaterRule.UNDERWATER);
        if (waterDepth) {
            panel.add(rows.intNumber("position.minWaterDepth", 1, 256, Names.t("pro.unit.blocks")));
            panel.add(rows.intNumber("position.maxWaterDepth", 0, 256, Names.t("pro.unit.blocks")));
        }
        if (m != HeightMode.UNDERGROUND && m != HeightMode.ABSOLUTE) {
            panel.add(rows.intSlider("position.maxSlope", -1, 64, SwSlider.Scale.LINEAR, new double[] {-1, 3, 8},
                    Names.t("pro.unit.blocks")));
        }
        if (m == HeightMode.UNDERGROUND) {
            panel.add(rows.intNumber("position.minCover", 0, 64, Names.t("pro.unit.blocks")));
            panel.add(rows.percentSlider("position.solidRatio", 1, new double[] {50, 60, 80}));
        }
        if (m == HeightMode.CAVE_FLOOR) {
            panel.add(rows.toggle("position.needHeadroom"));
        }
    }

    private void offsetRows(SwPanel panel) {
        sinkRow = panel.add(rows.intSlider("position.sink", -1, 64, SwSlider.Scale.LINEAR, new double[] {-1, 0},
                Names.t("pro.unit.layers")));
        offsetRow = panel.add(rows.intSlider("position.yOffset", -64, 64, SwSlider.Scale.LINEAR, new double[] {0},
                Names.t("pro.unit.blocks")));
        panel.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION), (g, x, y, w, h, mx, my, hov) -> {
            StructureEntry en = host.working();
            if (en == null) {
                return;
            }
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(Names.t("pro.ground_delta", en.groundDelta(), en.template().groundLayer()), x, y, w,
                        TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
            }
        }));
    }

    @Override
    void tick() {
        boolean lit = false;
        if (sinkRow != null && offsetRow != null) {
            var s = host.screen();
            float mx = s.mouseX();
            float my = s.mouseY();
            lit = sinkRow.contains(mx, my) || offsetRow.contains(mx, my) || focusedInside(sinkRow)
                    || focusedInside(offsetRow);
        }
        if (lit != groundLit) {
            groundLit = lit;
            host.highlightGround(lit);
        }
    }

    private boolean focusedInside(pers.roinflam.structworkshop.client.ui.kit.SwWidget root) {
        var f = host.screen().focusedWidget();
        while (f != null) {
            if (f == root) {
                return true;
            }
            f = f.parent();
        }
        return false;
    }

    @Override
    void close() {
        if (groundLit) {
            groundLit = false;
            host.highlightGround(false);
        }
    }

    // ================================================================ 推荐

    /** 各高度模式推荐的融入地形 / 补地基（和 3.2「放在」那张表一致）。 */
    static TerrainAdjustment recommendedAdapt(HeightMode m) {
        return m == HeightMode.SURFACE ? TerrainAdjustment.BEARD_THIN : TerrainAdjustment.NONE;
    }

    static FoundationMode recommendedFoundation(HeightMode m) {
        return m == HeightMode.SURFACE ? FoundationMode.TERRAIN : FoundationMode.NONE;
    }

    private HRow recommendRow() {
        HRow r = new HRow().gap(UiTheme.S2);
        Paint text = r.add(new Paint(w -> UiText.lineHeight(TextRole.CAPTION) + 4f, (g, x, y, w, h, mx, my, hov) -> {
            StructureEntry e = host.working();
            if (e == null) {
                return;
            }
            HeightMode m = e.position().heightMode();
            try (UiBatch b = UiBatch.begin(g)) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.icon(UiIcon.INFO, x, y + 2f, UiTheme.ICON_SMALL, UiTheme.AMBER);
                b.textEllipsized(Names.t("pro.recommend", Names.enumName(recommendedAdapt(m)),
                                Names.enumName(recommendedFoundation(m))), x + 12f, y + 2f, w - 12f, TextRole.CAPTION,
                        UiTheme.TEXT_SECONDARY);
            }
        }), -1f);
        SwButton apply = r.add(new SwButton(Names.t("pro.recommend_apply"), SwButton.Style.GHOST, () -> host.edit(e -> {
            HeightMode m = e.position().heightMode();
            StructureEntry.TerrainRules t = e.terrain();
            return e.withTerrain(new StructureEntry.TerrainRules(recommendedAdapt(m), t.stage(),
                    new StructureEntry.Foundation(recommendedFoundation(m), t.foundation().block(),
                            t.foundation().maxDepth()), t.clear(), t.fit()));
        })).size(SwButton.Size.SM));
        rows.onSync(() -> {
            StructureEntry e = host.working();
            boolean show = e != null && (e.terrain().adapt() != recommendedAdapt(e.position().heightMode())
                    || e.terrain().foundation().mode() != recommendedFoundation(e.position().heightMode()));
            r.visible = show;
            apply.enabled(host.canEdit());
        });
        return r;
    }

    // ================================================================ 自动区间

    private void paintAutoRange(net.minecraft.client.gui.GuiGraphics g, float x, float y, float w, float h, float mx,
                                float my, boolean hov) {
        StructureEntry e = host.working();
        ClientLevel level = Minecraft.getInstance().level;
        try (UiBatch b = UiBatch.begin(g)) {
            if (e == null || level == null) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.textEllipsized(Names.t("pro.auto_range"), x, y, w, TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
                return;
            }
            ResourceLocation here = level.dimension().location();
            boolean cave = e.position().heightMode() == HeightMode.CAVE_FLOOR;
            DimensionType t = level.dimensionType();
            int[] r = HeightRanges.auto(t.minY(), t.logicalHeight(), t.hasCeiling(), level.getSeaLevel(), cave);
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.textEllipsized(Names.t("pro.auto_range"), x, y, w, TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
            b.textEllipsized(Names.t("pro.auto_range_here", Names.dim(here), r[0], r[1]), x,
                    y + UiText.lineHeight(TextRole.CAPTION), w, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
        }
    }

    // ================================================================ chip 行

    private FieldRow dimChips(String path, boolean exclude) {
        FieldRow row = rows.stringChips(path, () -> {
            StructureEntry e = host.working();
            if (e == null) {
                return;
            }
            List<ResourceLocation> inc = new ArrayList<>(e.where().dimensions());
            List<ResourceLocation> exc = new ArrayList<>(e.where().excludeDimensions());
            DimensionPicker.open(host.screen(), inc, exc, (in, ex) -> {
                host.edit(x -> x.withWhere(new StructureEntry.Where(in, ex, x.where().biomes(),
                        x.where().excludeBiomes(), x.where().biomeCheck())));
            }, exclude);
        }, s -> {
            ResourceLocation rl = ResourceLocation.tryParse(s);
            return rl == null ? Component.literal(s) : Names.dim(rl);
        });
        return row;
    }

    private FieldRow biomeChips(String path, boolean exclude) {
        return rows.stringChips(path, () -> {
            StructureEntry e = host.working();
            if (e == null) {
                return;
            }
            BiomePickerModal.open(host.screen(), e.where().biomes(), e.where().excludeBiomes(), exclude,
                    (in, ex) -> host.edit(x -> x.withWhere(new StructureEntry.Where(x.where().dimensions(),
                            x.where().excludeDimensions(), in, ex, x.where().biomeCheck()))));
        }, Names::biome);
    }
}
