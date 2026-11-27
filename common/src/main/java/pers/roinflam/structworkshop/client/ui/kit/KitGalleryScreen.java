package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Palette;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.data.ToastKind;

/**
 * 控件陈列页（/swclient kit）：每种控件的各种状态摆在一屏里，开发时看效果、截图验收时对照（设计 12.3 UK 的验收清单）。
 * 顶栏可以切界面倍数（auto / follow / 1~6）、舒适 / 紧凑两种密度、减少动效，右上角显示这一页每帧的绘制耗时。
 * 悬停、按下、焦点这些平时要动手才看得到的状态，用定格的副本并排摆出来。
 */
public final class KitGalleryScreen extends SwScreen {
    private static boolean compact;

    private float winX;
    private float winY;
    private float winW;
    private float winH;
    private float barH;
    private double frameMs;
    private boolean nestedCheckPending;

    public KitGalleryScreen() {
        super(t("title"));
    }

    static Component t(String key, Object... args) {
        return Component.translatable("structworkshop.ui.gallery." + key, args);
    }

    // ================================================================ 排版

    @Override
    protected void buildLayout(float w, float h) {
        float margin = w < 480 ? 4 : w < 720 ? 8 : 12;
        winW = Math.min(w - 2 * margin, 1100f);
        winH = Math.min(h - 2 * margin, 680f);
        int s = uiScale();
        winX = LayoutMath.snap((w - winW) / 2f, s);
        winY = LayoutMath.snap((h - winH) / 2f, s);
        barH = compact ? 22f : 28f;

        // 顶栏右侧：关闭、减少动效、倍数、密度
        float by = winY + (barH - UiTheme.H_MD) / 2f + 1f;
        float x = winX + winW - 8f;
        SwIconButton close = addSw(new SwIconButton(UiIcon.CLOSE, t("close"), this::onClose));
        x -= 16f;
        close.bounds(x, winY + (barH - 16f) / 2f + 1f, 16f, 16f);

        boolean narrow = winW < 520f;
        SwToggle motion = addSw(new SwToggle(t("reduce_motion"), reduceMotion(), v -> {
            try {
                SwClientConfig.UI_REDUCE_MOTION.set(v);
            } catch (RuntimeException ignored) {
                // 配置没加载（理论上不会），开关只是不生效
            }
        }).small(true));
        float mw = narrow ? 24f : motion.preferredWidth();
        if (narrow) {
            motion.setMessage(Component.empty());
        }
        x -= mw + UiTheme.S5;
        motion.bounds(x, by, mw, UiTheme.H_MD);

        List<SwDropdown.Option<String>> scales = new ArrayList<>();
        scales.add(SwDropdown.Option.of("auto", t("scale_auto")));
        scales.add(SwDropdown.Option.of("follow", t("scale_follow")));
        for (int i = 1; i <= 6; i++) {
            scales.add(SwDropdown.Option.of(Integer.toString(i), Component.literal("s = " + i)));
        }
        SwDropdown<String> scale = addSw(new SwDropdown<>(scales, scaleSetting(), v -> {
            try {
                SwClientConfig.UI_SCALE.set(v);
            } catch (RuntimeException ignored) {
                // 同上
            }
        }));
        x -= 72f + UiTheme.S3;
        scale.bounds(x, by, 72f, UiTheme.H_MD);

        SwSegmented<Boolean> density = addSw(new SwSegmented<>(List.of(
                SwDropdown.Option.of(false, t("comfortable")), SwDropdown.Option.of(true, t("compact"))),
                compact, v -> {
                    compact = v;
                    rebuildWidgets();
                }).fitContent(true));
        float dw = density.preferredWidth();
        x -= dw + UiTheme.S3;
        density.bounds(x, by, dw, UiTheme.H_MD);
        if (x < winX + 140f) {
            density.visible = false;
        }

        // 内容：按宽度分一到三栏
        float innerW = winW - 2f;
        int cols = innerW >= 900f ? 3 : innerW >= 580f ? 2 : 1;
        Columns columns = new Columns(cols, UiTheme.S5);
        List<SwPanel> sections = buildSections();
        float colW = (innerW - 2f * UiTheme.S5 - 6f - (cols - 1) * UiTheme.S5) / cols;
        float[] heights = new float[cols];
        for (SwPanel sec : sections) {
            int best = 0;
            for (int i = 1; i < cols; i++) {
                if (heights[i] < heights[best] - 1f) {
                    best = i;
                }
            }
            columns.column(best).add(sec);
            heights[best] += sec.preferredHeight(colW) + UiTheme.S6;
        }
        SwPanel root = new SwPanel().padding(UiTheme.S5);
        root.add(columns);
        SwScrollView scroll = addSw(new SwScrollView(root));
        scroll.bounds(winX + 1f, winY + barH + 1f, winW - 2f, winH - barH - 2f);
    }

    private static boolean reduceMotion() {
        return LayoutMath.reduceMotion();
    }

    private static String scaleSetting() {
        try {
            return SwClientConfig.UI_SCALE.get();
        } catch (RuntimeException e) {
            return "auto";
        }
    }

    private SwPanel section(Component title) {
        SwPanel p = new SwPanel().gap(compact ? UiTheme.S2 : UiTheme.S3);
        p.add(new SectionHeader(title, true, true, v -> {
            for (SwWidget c : p.children()) {
                if (!(c instanceof SectionHeader)) {
                    c.visible = v;
                }
            }
        }));
        return p;
    }

    private List<SwPanel> buildSections() {
        List<SwPanel> out = new ArrayList<>();
        out.add(buttons());
        out.add(toggles());
        out.add(choices());
        out.add(inputs());
        out.add(sliders());
        out.add(tabsAndRows());
        out.add(chips());
        out.add(list());
        out.add(text());
        out.add(decor());
        out.add(icons());
        out.add(feedback());
        return out;
    }

    // ================================================================ 各分组

    private SwPanel buttons() {
        SwPanel p = section(t("sec.buttons"));
        Runnable noop = () -> { };
        SwButton.Style[] styles = SwButton.Style.values();
        String[] names = {"primary", "secondary", "ghost", "danger", "danger_ghost"};
        for (int i = 0; i < styles.length; i++) {
            Demo d = p.add(new Demo(t("style." + names[i])));
            Component label = t("btn." + names[i]);
            d.add(new SwButton(label, styles[i], noop));
            d.add(new SwButton(label, styles[i], noop).demoState(1f, 0f, false, false));
            d.add(new SwButton(label, styles[i], noop).demoState(1f, 1f, false, false));
            d.add(new SwButton(label, styles[i], noop).demoState(-1f, -1f, true, false));
            d.add(new SwButton(label, styles[i], noop).enabled(false));
        }
        Demo legend = p.add(new Demo(Component.empty()));
        legend.add(new SwLabel(t("legend.buttons")).role(TextRole.CAPTION).color(UiTheme.TEXT_TERTIARY), 260f);
        Demo sizes = p.add(new Demo(t("sizes")));
        sizes.add(new SwButton(t("btn.small"), SwButton.Style.SECONDARY, noop).size(SwButton.Size.SM));
        sizes.add(new SwButton(t("btn.medium"), SwButton.Style.SECONDARY, noop));
        sizes.add(new SwButton(t("btn.large"), SwButton.Style.PRIMARY, noop).size(SwButton.Size.LG));
        Demo extra = p.add(new Demo(t("icon_loading")));
        extra.add(new SwButton(t("btn.apply"), SwButton.Style.PRIMARY, noop).icon(UiIcon.REFRESH));
        extra.add(new SwButton(t("btn.import"), SwButton.Style.SECONDARY, noop).icon(UiIcon.IMPORT));
        extra.add(new SwButton(t("btn.saving"), SwButton.Style.PRIMARY, noop).loading(true));
        extra.add(new SwButton(t("btn.long"), SwButton.Style.SECONDARY, noop), 110f);
        Demo icons = p.add(new Demo(t("icon_buttons")));
        icons.add(new SwIconButton(UiIcon.FILTER, t("tip.filter"), noop));
        icons.add(new SwIconButton(UiIcon.GRID, t("tip.grid"), noop).demoState(1f, 0f, false, false));
        icons.add(new SwIconButton(UiIcon.EYE, t("tip.toggled"), noop).toggled(true));
        icons.add(new SwIconButton(UiIcon.ROTATE, t("tip.rotate"), noop).demoState(-1f, -1f, true, false));
        icons.add(new SwIconButton(UiIcon.TRASH, t("tip.disabled"), noop).enabled(false));
        icons.add(new SwIconButton(UiIcon.SLIDERS, t("tip.small"), noop).size(SwButton.Size.SM));
        icons.add(new SwIconButton(UiIcon.MORE, t("tip.large"), noop).size(SwButton.Size.LG));
        return p;
    }

    private SwPanel toggles() {
        SwPanel p = section(t("sec.toggles"));
        Demo a = p.add(new Demo(t("toggle")));
        a.add(new SwToggle(Component.empty(), false, v -> { }));
        a.add(new SwToggle(Component.empty(), true, v -> { }));
        a.add(new SwToggle(Component.empty(), true, v -> { }).demoState(1f, 1f, false, false));
        a.add(new SwToggle(Component.empty(), false, v -> { }).demoState(-1f, -1f, true, false));
        a.add(new SwToggle(Component.empty(), true, v -> { }).enabled(false));
        a.add(new SwToggle(Component.empty(), true, v -> { }).small(true));
        a.add(new SwToggle(Component.empty(), false, v -> { }).small(true));
        Demo b = p.add(new Demo(t("toggle_row")));
        b.add(new SwToggle(t("sample.generate"), true, v -> { }), 200f);
        Demo c = p.add(new Demo(t("checkbox")));
        c.add(new SwCheckbox(t("sample.dont_ask"), false, v -> { }));
        c.add(new SwCheckbox(t("sample.checked"), true, v -> { }));
        c.add(new SwCheckbox(t("sample.disabled"), true, v -> { }).enabled(false));
        return p;
    }

    private SwPanel choices() {
        SwPanel p = section(t("sec.choices"));
        List<SwDropdown.Option<Integer>> ground = List.of(SwDropdown.Option.of(0, t("ground.flat")),
                SwDropdown.Option.of(1, t("ground.normal")), SwDropdown.Option.of(2, t("ground.any")));
        Demo a = p.add(new Demo(t("segmented")));
        a.add(new SwSegmented<>(ground, 1, v -> { }).fitContent(true));
        SwSegmented<Integer> dis = new SwSegmented<>(ground, 0, v -> { }).fitContent(true);
        dis.setDisabled(2, t("reason.disabled"));
        a.add(dis);
        Demo b = p.add(new Demo(t("segmented_full")));
        b.add(new SwSegmented<>(List.of(SwDropdown.Option.of(0, t("mode.simple")),
                SwDropdown.Option.of(1, t("mode.pro"))), 0, v -> { }), 160f);
        b.add(new SwSegmented<>(ground, 2, v -> { }), 70f);
        b.add(new SwSegmented<>(ground, 1, v -> { }).demoState(-1f, -1f, true, false), 150f);

        List<SwDropdown.Option<String>> sort = new ArrayList<>();
        for (String k : new String[] {"modified", "created", "name", "rarity", "size", "blocks"}) {
            sort.add(SwDropdown.Option.of(k, t("sort." + k)));
        }
        List<SwDropdown.Option<String>> many = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            many.add(new SwDropdown.Option<>("b" + i, t("biome." + (i % 8)), Component.literal("minecraft:b" + i),
                    i % 3 == 0 ? UiIcon.LEAF : i % 3 == 1 ? UiIcon.MOUNTAIN : UiIcon.GLOBE));
        }
        Demo c = p.add(new Demo(t("dropdown")));
        c.add(new SwDropdown<>(sort, "modified", v -> { }), 110f);
        c.add(new SwDropdown<>(sort, null, v -> { }).placeholder(t("placeholder")), 110f);
        Demo d = p.add(new Demo(t("dropdown_states")));
        d.add(new SwDropdown<>(many, "b3", v -> { }).searchable(true), 120f);
        d.add(new SwDropdown<>(sort, "name", v -> { }).demoState(1f, 0f, true, false), 100f);
        SwDropdown<String> err = new SwDropdown<>(sort, "size", v -> { });
        err.error(t("error.sample"));
        d.add(err, 90f);
        d.add(new SwDropdown<>(sort, "rarity", v -> { }).enabled(false), 90f);
        return p;
    }

    private SwPanel inputs() {
        SwPanel p = section(t("sec.inputs"));
        Demo a = p.add(new Demo(t("text_field")));
        a.add(new SwTextField(t("hint.name"), 64, v -> { }), 130f);
        SwTextField filled = new SwTextField(t("hint.name"), 64, v -> { });
        filled.setValue(t("sample.tower").getString());
        a.add(filled, 130f);
        SwTextField focused = new SwTextField(t("hint.name"), 64, v -> { });
        focused.setValue(t("sample.tower").getString());
        a.add(focused.demoState(-1f, -1f, false, true), 130f);
        Demo b = p.add(new Demo(t("text_field_states")));
        SwTextField err = new SwTextField(t("hint.id"), 64, v -> { });
        err.setValue("Bad ID!");
        err.error(t("error.sample"));
        b.add(err, 110f);
        SwTextField search = new SwTextField(t("hint.search"), 64, v -> { }).leadingIcon(UiIcon.SEARCH).clearable(true);
        search.setValue(t("sample.search").getString());
        b.add(search, 130f);
        SwTextField ro = new SwTextField(t("hint.id"), 64, v -> { });
        ro.setValue("seaside_hut");
        b.add(ro.readOnly(true), 90f);
        SwTextField off = new SwTextField(t("hint.disabled"), 64, v -> { });
        b.add(off.enabled(false), 90f);
        Demo c = p.add(new Demo(t("text_long")));
        SwTextField longText = new SwTextField(t("hint.name"), 256, v -> { });
        longText.setValue(t("sample.long").getString());
        c.add(longText, 180f);
        Demo d = p.add(new Demo(t("number")));
        SwNumberField n1 = new SwNumberField(0, 1023, 1, true, t("unit.blocks"), v -> { });
        n1.setValue(32, false);
        d.add(n1, 96f);
        SwNumberField n2 = new SwNumberField(0, 1023, 1, true, null, v -> { });
        n2.setValue(1200, false);
        n2.demoEditing("1200");
        n2.demoState(-1f, -1f, false, true);
        d.add(n2, 96f);
        SwNumberField n3 = new SwNumberField(0, 100, 0.5, false, Component.literal("%"), v -> { });
        n3.setValue(12.5, false);
        d.add(n3.enabled(false), 96f);
        Demo e = p.add(new Demo(t("text_area")));
        SwTextArea area = new SwTextArea(t("hint.desc"), 512, v -> { }).minLines(3).maxLines(4);
        area.setValue(t("sample.desc").getString());
        e.add(area, 220f);
        SwTextArea empty = new SwTextArea(t("hint.desc"), 512, v -> { }).minLines(2).maxLines(4);
        e.add(empty, 140f);
        return p;
    }

    private SwPanel sliders() {
        SwPanel p = section(t("sec.sliders"));
        Demo a = p.add(new Demo(t("slider")));
        a.add(new SwSlider(0, 100, 40, SwSlider.Scale.LINEAR, 1, new double[0],
                v -> Component.literal(Math.round(v) + "%"), v -> { }, v -> { }), 160f);
        a.add(new SwSlider(0, 100, 75, SwSlider.Scale.LINEAR, 1, new double[] {0, 25, 50, 75, 100},
                v -> Component.literal(Math.round(v) + "%"), v -> { }, v -> { }).demoState(1f, 0f, true, false), 160f);
        Demo b = p.add(new Demo(t("slider_field")));
        b.add(new SwSlider(1, 4096, 512, SwSlider.Scale.LOG, 1, new double[] {16, 64, 256, 1024},
                v -> Component.literal(Long.toString(Math.round(v))), v -> { }, v -> { })
                .withNumberField(t("unit.blocks"), true), 240f);
        Demo c = p.add(new Demo(t("slider_disabled")));
        c.add(new SwSlider(0, 1, 0.3, SwSlider.Scale.LINEAR, 0.01, new double[0],
                v -> Component.literal(String.format(Locale.ROOT, "%.2f", v)), v -> { }, v -> { }).enabled(false),
                160f);
        Demo d = p.add(new Demo(t("range")));
        d.add(new SwRangeSlider(-64, 320, 40, 120, 1, v -> Component.literal(Long.toString(Math.round(v))),
                (lo, hi) -> { }), 240f);
        List<Component> rar = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            rar.add(t("rarity." + i));
        }
        Demo e = p.add(new Demo(t("step")));
        e.add(new SwStepSlider(rar, UiTheme.RARITY, 2, i -> { }), 240f);
        Demo f = p.add(new Demo(t("step_custom")));
        f.add(new SwStepSlider(rar, UiTheme.RARITY, -1, i -> { }), 240f);
        return p;
    }

    private SwPanel tabsAndRows() {
        SwPanel p = section(t("sec.rows"));
        SwTabs tabs = new SwTabs(List.of(t("tab.overview"), t("tab.generate"), t("tab.blocks"), t("tab.loot")), 1,
                i -> { });
        tabs.setErrorDot(2, true);
        p.add(tabs);
        SwNumberField spacing = new SwNumberField(1, 4096, 1, true, t("unit.chunks"), v -> { });
        spacing.setValue(32, false);
        p.add(new FieldRow(t("row.spacing"), spacing).help(t("row.spacing_help")).onReset(() -> { })
                .compact(compact));
        SwNumberField sep = new SwNumberField(0, 4096, 1, true, t("unit.chunks"), v -> { });
        sep.setValue(8, false);
        p.add(new FieldRow(t("row.separation"), sep).showResetSlot(true).compact(compact));
        SwTextField id = new SwTextField(t("hint.id"), 64, v -> { });
        id.setValue("Seaside Hut");
        p.add(new FieldRow(t("row.id"), id).error(t("error.id")).showResetSlot(true).compact(compact));
        p.add(new FieldRow(t("row.dropdown"), new SwDropdown<>(List.of(SwDropdown.Option.of(0, t("ground.flat")),
                SwDropdown.Option.of(1, t("ground.normal"))), 0, v -> { })).footnote(t("row.footnote"))
                .compact(compact));
        p.add(new FieldRow(t("row.stacked"), new SwSlider(0, 100, 60, SwSlider.Scale.LINEAR, 1, new double[0],
                v -> Component.literal(Math.round(v) + "%"), v -> { }, v -> { }).withNumberField(Component.literal("%"),
                true)).layout(FieldRow.Layout.STACKED).help(t("row.spacing_help")).compact(compact));
        p.add(new SectionHeader(t("row.fixed_header"), false, true, v -> { }).trailing(Component.literal("3")));
        return p;
    }

    private SwPanel chips() {
        SwPanel p = section(t("sec.chips"));
        SwChipGroup<String> g = new SwChipGroup<>(v -> { }, v -> { }, v -> { });
        g.setChips(List.of(
                new SwChipGroup.Chip<>("plains", t("biome.0"), SwChipGroup.ChipState.NORMAL, -1, false, false),
                new SwChipGroup.Chip<>("beach", t("biome.1"), SwChipGroup.ChipState.SELECTED, -1, false, false),
                new SwChipGroup.Chip<>("snow", t("biome.2"), SwChipGroup.ChipState.EXCLUDED, -1, false, false),
                new SwChipGroup.Chip<>("mush", t("biome.3"), SwChipGroup.ChipState.DISABLED, 0, false, false),
                new SwChipGroup.Chip<>("forest", Component.literal("minecraft:is_forest"),
                        SwChipGroup.ChipState.NORMAL, 12, true, true)));
        g.addButton(null, () -> { });
        p.add(g);
        SwChipGroup<Integer> many = new SwChipGroup<>(v -> { }, null, null);
        List<SwChipGroup.Chip<Integer>> list = new ArrayList<>();
        for (int i = 0; i < 18; i++) {
            list.add(new SwChipGroup.Chip<>(i, t("biome." + (i % 8)), i % 5 == 0 ? SwChipGroup.ChipState.SELECTED
                    : SwChipGroup.ChipState.NORMAL, i, false, false));
        }
        many.setChips(list);
        many.maxRows(2);
        Demo overflow = p.add(new Demo(t("chips_overflow")));
        overflow.add(many, 0f);
        return p;
    }

    private record Entry(Component name, String size, int rarity, boolean enabled) {
    }

    private SwPanel list() {
        SwPanel p = section(t("sec.list"));
        SwList<Entry> l = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(Entry item, boolean c) {
                return c ? 22f : 30f;
            }

            @Override
            public void render(GuiGraphics g, Entry e, float x, float y, float w, float h, SwList.RowState st,
                               float mx, float my) {
                try (UiBatch b = UiBatch.begin(g)) {
                    float th = h - 6f;
                    // 图纸底是工坊的装饰（UiDecor），还没有对应的主题部件，样张照工坊的圆角画
                    UiDecor.blueprint(b, x + 5f, y + 3f, th, th, UiTheme.R_SM, 3f, 0f);
                    UiDecor.isoCube(b, x + 5f + th / 2f, y + 3f + th / 2f + 1f, th * 0.62f,
                            e.enabled() ? 0xFFA0703F : 0xFF6C625A);
                    float tx = x + 5f + th + UiTheme.S3;
                    float badgeW = UiDecor.badgeWidth(t("rarity." + e.rarity()));
                    float right = x + w - UiTheme.S3 - badgeW - UiTheme.S3;
                    float nameY = st.compact() ? UiText.centerY(y, h, TextRole.BODY) : y + 5f;
                    b.textEllipsized(e.name(), tx, nameY, right - tx, TextRole.BODY,
                            e.enabled() ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY);
                    if (!st.compact()) {
                        b.text(Component.literal(e.size()), tx, y + 5f + UiText.lineHeight(TextRole.BODY),
                                TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                    }
                    UiDecor.rarityBadge(b, t("rarity." + e.rarity()), x + w - UiTheme.S3 - badgeW,
                            UiText.centerY(y, h, TextRole.CAPTION) - 2f, e.rarity());
                }
            }
        });
        List<Entry> village = List.of(new Entry(t("sample.well"), "5×6×5 · 96", 0, true),
                new Entry(t("sample.hut"), "12×8×15 · 1.2k", 2, true),
                new Entry(t("sample.stall"), "6×5×4 · 74", 1, false),
                new Entry(t("sample.tower"), "7×21×7 · 640", 3, true));
        List<Entry> ocean = List.of(new Entry(t("sample.wreck"), "14×10×6 · 520", 2, true),
                new Entry(t("sample.temple"), "21×12×21 · 3.9k", 5, true),
                new Entry(t("sample.long"), "9×9×9 · 729", 4, true));
        l.setGroups(List.of(new SwList.Group<>(t("group.village"), village),
                new SwList.Group<>(t("group.ocean"), ocean)));
        l.setSelection(List.of(village.get(1)));
        l.compact(compact);
        l.onClick((e, mods) -> l.setSelection(List.of(e)));
        p.add(new Fixed(l, compact ? 120f : 150f));
        SwList<Entry> empty = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(Entry item, boolean c) {
                return 20f;
            }

            @Override
            public void render(GuiGraphics g, Entry item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
            }
        });
        empty.emptyState(t("empty"));
        p.add(new Fixed(empty, 40f));
        return p;
    }

    private SwPanel text() {
        SwPanel p = section(t("sec.text"));
        p.add(new SwLabel(t("text.display")).role(TextRole.DISPLAY).color(UiTheme.TEXT_PRIMARY));
        p.add(new SwLabel(t("text.title")).role(TextRole.TITLE).color(UiTheme.TEXT_PRIMARY));
        p.add(new SwLabel(t("text.body")).role(TextRole.BODY).color(UiTheme.TEXT_PRIMARY));
        p.add(new SwLabel(t("text.caption")).role(TextRole.CAPTION).color(UiTheme.TEXT_SECONDARY));
        p.add(new SwLabel(t("text.mixed")).color(UiTheme.TEXT_SECONDARY));
        Demo ell = p.add(new Demo(t("ellipsis")));
        ell.add(new SwLabel(t("sample.long")).maxLines(1).color(UiTheme.TEXT_PRIMARY), 120f);
        p.add(new SwLabel(t("tone.info")).tone(SwLabel.Tone.INFO));
        p.add(new SwLabel(t("tone.warning")).tone(SwLabel.Tone.WARNING));
        p.add(new SwLabel(t("tone.danger")).tone(SwLabel.Tone.DANGER));
        return p;
    }

    private SwPanel decor() {
        SwPanel p = section(t("sec.decor"));
        p.add(new DecorDemo());
        return p;
    }

    private SwPanel icons() {
        SwPanel p = section(t("sec.icons"));
        p.add(new IconGrid());
        return p;
    }

    private SwPanel feedback() {
        SwPanel p = section(t("sec.feedback"));
        Demo a = p.add(new Demo(t("modals")));
        a.add(new SwButton(t("btn.confirm"), SwButton.Style.SECONDARY, () -> ConfirmModal.open(this,
                t("confirm.title"), t("confirm.body"), t("confirm.ok"), false, null, v -> { })));
        a.add(new SwButton(t("btn.danger_confirm"), SwButton.Style.DANGER_GHOST, () -> ConfirmModal.open(this,
                t("confirm.delete_title"), t("confirm.delete_body"), t("confirm.delete"), true,
                t("sample.dont_ask"), v -> { })));
        a.add(new SwButton(t("btn.choice"), SwButton.Style.SECONDARY, () -> ConfirmModal.openChoice(this,
                t("choice.title"), t("choice.body"), List.of(t("choice.keep"), t("choice.discard"),
                        t("choice.apply")), 1, i -> { })));
        a.add(new SwButton(t("btn.form_modal"), SwButton.Style.SECONDARY, () -> pushModal(new FormModal())));
        Demo b = p.add(new Demo(t("popover")));
        SwButton[] holder = new SwButton[1];
        holder[0] = new SwButton(t("btn.popover"), SwButton.Style.SECONDARY, () -> showPopover(new SwPopover(
                holder[0], 180f) {
            @Override
            protected void buildBody(SwPanel body) {
                body.gap(UiTheme.S2).padding(UiTheme.S3);
                body.add(new SectionHeader(t("popover.title"), false, true, v -> { }));
                body.add(new SwToggle(t("popover.only_enabled"), true, v -> { }));
                body.add(new SwToggle(t("popover.has_loot"), false, v -> { }));
                body.add(new SwCheckbox(t("popover.mine"), false, v -> { }));
            }
        })).icon(UiIcon.FILTER);
        b.add(holder[0]);
        Demo c = p.add(new Demo(t("toasts")));
        c.add(new SwButton(t("toast.ok_btn"), SwButton.Style.GHOST, () -> toasts().show(ToastKind.OK, t("toast.ok"))));
        c.add(new SwButton(t("toast.info_btn"), SwButton.Style.GHOST,
                () -> toasts().show(ToastKind.INFO, t("toast.info"))));
        c.add(new SwButton(t("toast.warn_btn"), SwButton.Style.GHOST,
                () -> toasts().show(ToastKind.WARN, t("toast.warn"))));
        c.add(new SwButton(t("toast.error_btn"), SwButton.Style.GHOST,
                () -> toasts().show(ToastKind.ERROR, t("toast.error"), t("toast.retry"), () -> { })));
        c.add(new SwButton(t("toast.world_btn"), SwButton.Style.GHOST,
                () -> SwWorldToast.show(ToastKind.OK, t("toast.world_title"), t("toast.world_body"))));
        Demo d = p.add(new Demo(t("render_rules")));
        d.add(new SwButton(t("btn.nested"), SwButton.Style.SECONDARY, () -> nestedCheckPending = true));
        d.add(new RenderCheck(), 120f);
        return p;
    }

    // ================================================================ 绘制

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        long t0 = System.nanoTime();
        super.render(g, mouseX, mouseY, pt);
        double ms = (System.nanoTime() - t0) / 1_000_000.0;
        frameMs = frameMs <= 0 ? ms : frameMs * 0.95 + ms * 0.05;
    }

    @Override
    protected void drawContent(GuiGraphics g, float mx, float my, float pt) {
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.WINDOW, PartState.NORMAL, winX, winY, winW, winH);
            b.quad(winX + 1f, winY + barH, winX + winW - 1f, winY + barH + b.px(), Ui.palette().divider());
        }
        UiDecor.titleBarGrain(g, winX, winY, winW, barH);
        try (UiBatch b = UiBatch.begin(g)) {
            float x = winX + UiTheme.S4;
            float iy = winY + (barH - 12f) / 2f + 1f;
            b.icon(UiIcon.LOGO, x, iy, 12f, 0xFFFFFFFF);
            x += 12f + UiTheme.S3;
            float tw = b.textEllipsized(getTitle(), x, UiText.centerY(winY + 1f, barH, TextRole.TITLE),
                    winW * 0.3f, TextRole.TITLE, UiTheme.TEXT_PRIMARY);
            x += tw + UiTheme.S3;
            UiCanvas cv = UiCanvas.current();
            Component meta = t("meta", cv.s(), String.format(Locale.ROOT, "%.2f", cv.f()),
                    (int) Math.round(cv.guiScale()), String.format(Locale.ROOT, "%.2f", frameMs));
            b.textEllipsized(meta, x, UiText.centerY(winY + 1f, barH, TextRole.CAPTION), winW * 0.32f,
                    TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
        }
    }

    // ================================================================ 陈列用的小容器

    /** 几栏并排，每栏一个纵向面板。 */
    private static final class Columns extends SwWidget {
        private final List<SwPanel> cols = new ArrayList<>();
        private final float gap;

        Columns(int n, float gap) {
            super(Component.empty());
            this.gap = gap;
            for (int i = 0; i < n; i++) {
                SwPanel p = new SwPanel().gap(UiTheme.S6);
                cols.add(p);
                adopt(p);
            }
        }

        SwPanel column(int i) {
            return cols.get(i);
        }

        private float colW(float w) {
            return (w - (cols.size() - 1) * gap) / cols.size();
        }

        @Override
        public List<SwWidget> swChildren() {
            return new ArrayList<>(cols);
        }

        @Override
        public float preferredHeight(float width) {
            float h = 0f;
            for (SwPanel p : cols) {
                h = Math.max(h, p.preferredHeight(colW(width)));
            }
            return h;
        }

        @Override
        public SwWidget bounds(float x, float y, float w, float h) {
            super.bounds(x, y, w, h);
            float cw = colW(w);
            for (int i = 0; i < cols.size(); i++) {
                cols.get(i).bounds(x + i * (cw + gap), y, cw, cols.get(i).preferredHeight(cw));
            }
            return this;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            bounds(fx(), fy(), fw(), fh());
            for (SwPanel p : cols) {
                p.renderSw(g, mx, my, pt);
            }
        }
    }

    /** 一行演示：左边一个小标题，右边若干控件自动换行。宽度给 0 时按控件自己想要的宽度。 */
    private static final class Demo extends SwWidget {
        private static final float CAP_W = 58f;
        private final List<SwWidget> items = new ArrayList<>();
        private final List<Float> widths = new ArrayList<>();

        Demo(Component caption) {
            super(caption);
        }

        <W extends SwWidget> W add(W w) {
            return add(w, 0f);
        }

        <W extends SwWidget> W add(W w, float width) {
            items.add(w);
            widths.add(width);
            adopt(w);
            return w;
        }

        private float capW() {
            return getMessage().getString().isEmpty() ? 0f : CAP_W;
        }

        private float itemW(int i, float avail) {
            float w = widths.get(i);
            if (w <= 0f) {
                w = items.get(i).preferredWidth();
            }
            if (w <= 0f) {
                w = avail;
            }
            return Math.min(w, avail);
        }

        /** 排版；apply 为真时顺带设好子控件的位置。返回总高。 */
        private float flow(float x0, float y0, float width, boolean apply) {
            float avail = Math.max(20f, width - capW());
            float x = 0f;
            float y = 0f;
            float lineH = 0f;
            for (int i = 0; i < items.size(); i++) {
                SwWidget w = items.get(i);
                float iw = itemW(i, avail);
                float ih = w.preferredHeight(iw);
                if (x > 0f && x + iw > avail) {
                    x = 0f;
                    y += lineH + UiTheme.S3;
                    lineH = 0f;
                }
                if (apply) {
                    w.bounds(x0 + capW() + x, y0 + y, iw, ih);
                }
                x += iw + UiTheme.S3;
                lineH = Math.max(lineH, ih);
            }
            return y + lineH;
        }

        @Override
        public List<SwWidget> swChildren() {
            return items;
        }

        @Override
        public float preferredHeight(float width) {
            return Math.max(UiTheme.H_MD, flow(0f, 0f, width, false));
        }

        @Override
        public SwWidget bounds(float x, float y, float w, float h) {
            super.bounds(x, y, w, h);
            flow(x, y, w, true);
            return this;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            flow(fx(), fy(), fw(), true);
            if (capW() > 0f) {
                try (UiBatch b = UiBatch.begin(g)) {
                    b.textEllipsized(getMessage(), fx(), UiText.centerY(fy(), UiTheme.H_MD, TextRole.CAPTION),
                            CAP_W - UiTheme.S2, TextRole.CAPTION, UiTheme.TEXT_TERTIARY);
                }
            }
            for (SwWidget w : items) {
                w.renderSw(g, mx, my, pt);
            }
        }
    }

    /** 固定高度地放一个控件（列表这类自己滚动的东西）。 */
    private static final class Fixed extends SwWidget {
        private final SwWidget child;
        private final float height;

        Fixed(SwWidget child, float height) {
            super(Component.empty());
            this.child = child;
            this.height = height;
            adopt(child);
        }

        @Override
        public List<SwWidget> swChildren() {
            return List.of(child);
        }

        @Override
        public float preferredHeight(float width) {
            return height;
        }

        @Override
        public SwWidget bounds(float x, float y, float w, float h) {
            super.bounds(x, y, w, h);
            child.bounds(x, y, w, h);
            return this;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            try (UiBatch b = UiBatch.begin(g)) {
                Ui.paint(b, Part.PANEL, PartState.NORMAL, fx(), fy(), fw(), fh());
            }
            child.renderSw(g, mx, my, pt);
        }
    }

    /** 装饰件：品牌线、木纹、图纸底 + 括号 + 等轴方块 + 尺寸线、徽标、维度卡片。 */
    private static final class DecorDemo extends SwWidget {
        DecorDemo() {
            super(Component.empty());
        }

        @Override
        public float preferredHeight(float width) {
            return 196f;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            float x = fx();
            float y = fy();
            float w = fw();
            // 木纹条（顶栏同款）
            try (UiBatch b = UiBatch.begin(g)) {
                UiDecor.panel(b, x, y, w, 20f, Ui.metrics().radius());
                UiDecor.brandLine(b, x, y, w);
            }
            UiDecor.woodGrain(g, x, y, w, 20f, Ui.metrics().radius(), Ui.metrics().radius());
            try (UiBatch b = UiBatch.begin(g)) {
                b.text(t("decor.wood"), x + UiTheme.S4, UiText.centerY(y, 20f, TextRole.CAPTION), TextRole.CAPTION,
                        UiTheme.TEXT_SECONDARY);
                // 图纸底 + 括号 + 方块 + 尺寸线
                float py = y + 26f;
                float pw = Math.min(150f, w * 0.5f);
                float ph = 96f;
                // 预览框以后走 PREVIEW_FRAME；现在演示的是工坊自己的图纸底，圆角照工坊
                UiDecor.blueprint(b, x, py, pw, ph, UiTheme.R_LG);
                UiDecor.cornerBrackets(b, x, py, pw, ph, 4f, 7f, 2f, Ui.palette().accent());
                float cx = x + pw / 2f;
                float cy = py + ph / 2f + 6f;
                UiDecor.isoCube(b, cx, cy, 44f, 0xFFB98A55, 0xFF8E6238, 0xFF6E4A2A);
                UiDraw.line(b, cx - 22f, cy + 22f, cx, cy + 33f, 1f, UiTheme.AXIS_X);
                UiDraw.line(b, cx, cy + 33f, cx + 22f, cy + 22f, 1f, UiTheme.AXIS_Z);
                UiDraw.line(b, cx - 28f, cy - 11f, cx - 28f, cy + 15f, 1f, UiTheme.AXIS_Y);
                drawPill(b, Component.literal("12 × 8 × 15"), x + 8f, py + 8f);
                // 徽标
                float bx = x + pw + UiTheme.S5;
                float by = py;
                for (int i = 0; i < 6; i++) {
                    float bw = UiDecor.rarityBadge(b, t("rarity." + i), bx, by, i);
                    bx += bw + UiTheme.S2;
                    if (bx > x + w - 40f) {
                        bx = x + pw + UiTheme.S5;
                        by += UiDecor.badgeHeight() + UiTheme.S2;
                    }
                }
                by += UiDecor.badgeHeight() + UiTheme.S3;
                float bx2 = x + pw + UiTheme.S5;
                UiDecor.badgeNeutral(b, t("decor.ring"), bx2, by);
                by += UiDecor.badgeHeight() + UiTheme.S4;
                // 维度卡片：选中 / 未选
                float cw = Math.max(40f, (x + w - bx2 - UiTheme.S3) / 2f);
                card(b, bx2, by, cw, 22f, t("dim.overworld"), 0xFF8FBF5A, true);
                card(b, bx2 + cw + UiTheme.S3, by, cw, 22f, t("dim.nether"), 0xFFC2503A, false);
                by += 22f + UiTheme.S2;
                card(b, bx2, by, cw, 22f, t("dim.end"), 0xFFE8DFA0, false);
                float ey = by;
                UiDraw.roundRect(b, bx2 + cw + UiTheme.S3, ey, cw, 22f, Ui.metrics().radius() + 1f, Ui.palette().dangerSoft());
                UiDraw.roundRectStroke(b, bx2 + cw + UiTheme.S3, ey, cw, 22f, Ui.metrics().radius() + 1f, 1f, 0x8CE5574B);
                b.text(t("decor.excluded"), bx2 + cw + UiTheme.S3 + UiTheme.S3,
                        UiText.centerY(ey, 22f, TextRole.BODY), TextRole.BODY, UiTheme.DANGER_TEXT);
                // 分组标记 + 虚线
                float sy = py + ph + UiTheme.S5;
                UiDecor.sectionMark(b, x, sy, 3f);
                b.text(t("decor.section"), x + 6f, sy - 3f, TextRole.BODY, UiTheme.TEXT_SECONDARY);
                UiDecor.dashedHLine(b, x + 6f + UiText.width(t("decor.section"), TextRole.BODY) + UiTheme.S3,
                        x + w, sy + 1.5f, 1.5f, 1.5f, UiDecor.SECTION_RULE);
                // 选区两点
                float dy = sy + 14f;
                UiDraw.roundRect(b, x, dy, 6f, 6f, 1.5f, UiTheme.SEL_P1);
                b.text(t("decor.p1"), x + 9f, dy - 1f, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                UiDraw.roundRect(b, x + 60f, dy, 6f, 6f, 1.5f, UiTheme.SEL_P2);
                b.text(t("decor.p2"), x + 69f, dy - 1f, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                b.text(Component.literal("1,234"), x + 120f, dy - 1f, TextRole.BODY, UiTheme.HIGHLIGHT);
            }
        }

        private static void drawPill(UiBatch b, Component text, float x, float y) {
            float h = UiText.glyphHeight(TextRole.CAPTION) + 5f;
            float w = UiText.width(text, TextRole.CAPTION) + 10f;
            UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.PILL_ON_PREVIEW);
            b.text(text, x + 5f, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
        }

        private static void card(UiBatch b, float x, float y, float w, float h, Component label, int cube,
                                 boolean selected) {
            if (selected) {
                UiDecor.selectedCard(b, x, y, w, h, Ui.metrics().radius() + 1f);
            } else {
                Palette p = Ui.palette();
                UiDraw.roundRect(b, x, y, w, h, Ui.metrics().radius() + 1f, p.surface2());
                UiDraw.roundRectStroke(b, x, y, w, h, Ui.metrics().radius() + 1f, 1f, p.border());
            }
            UiDecor.isoCube(b, x + 11f, y + h / 2f + 1f, 11f, cube);
            b.textEllipsized(label, x + 20f, UiText.centerY(y, h, TextRole.BODY), w - 24f, TextRole.BODY,
                    selected ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY);
            if (selected) {
                UiDraw.disc(b, x + w - 6f, y + 6f, 3.5f, Ui.palette().accent());
                b.icon(UiIcon.CHECK, x + w - 9f, y + 3f, 6f, UiTheme.onAccent());
            }
        }
    }

    /** 全部 48 个图标，悬停显示名字；最后一行是同一个图标在几种颜色下的样子。 */
    private static final class IconGrid extends SwWidget {
        private static final float CELL = 18f;

        IconGrid() {
            super(Component.empty());
        }

        private int perRow(float width) {
            return Math.max(4, (int) (width / CELL));
        }

        @Override
        public float preferredHeight(float width) {
            int rows = (UiIcon.values().length + perRow(width) - 1) / perRow(width);
            return rows * CELL + CELL;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            int n = perRow(fw());
            UiIcon hovered = null;
            try (UiBatch b = UiBatch.begin(g)) {
                UiIcon[] all = UiIcon.values();
                for (int i = 0; i < all.length; i++) {
                    float x = fx() + (i % n) * CELL;
                    float y = fy() + (i / n) * CELL;
                    boolean hov = isHovered && mx >= x && mx < x + CELL && my >= y && my < y + CELL;
                    if (hov) {
                        hovered = all[i];
                        // 图标格只在这张样张页上有，悬停底照工坊画
                        UiDraw.roundRect(b, x + 1f, y + 1f, CELL - 2f, CELL - 2f, UiTheme.R_SM,
                                UiTheme.withAlpha(UiTheme.HOVER_OVERLAY, 1.6f));
                    }
                    b.icon(all[i], x + (CELL - UiTheme.ICON) / 2f, y + (CELL - UiTheme.ICON) / 2f, UiTheme.ICON,
                            all[i] == UiIcon.LOGO ? 0xFFFFFFFF : hov ? UiTheme.TEXT_PRIMARY
                                    : UiTheme.TEXT_SECONDARY);
                }
                float y = fy() + ((all.length + n - 1) / n) * CELL + 2f;
                Palette p = Ui.palette();
                int[] colors = {Ui.text(Tone.PRIMARY), Ui.text(Tone.HINT), p.accent(), p.success(),
                        p.warning(), p.danger(), p.info()};
                for (int i = 0; i < colors.length; i++) {
                    b.icon(UiIcon.SPARKLE, fx() + i * CELL + 4f, y + 2f, UiTheme.ICON, colors[i]);
                }
            }
            if (hovered != null && screen() != null) {
                screen().offerTooltip(hovered, SwTooltip.of(Component.literal(hovered.name()
                        .toLowerCase(Locale.ROOT))));
            }
        }
    }

    /**
     * 绘制规则的现场检查：批里登记的字和图标画在形状之上；批关掉之后原版 blit（物品图标）照常画；
     * 点「嵌套检查」后下一帧故意在开着的批里再 begin 一次，把抛出的说明用提示条显示出来。
     */
    private final class RenderCheck extends SwWidget {
        RenderCheck() {
            super(Component.empty());
        }

        @Override
        public float preferredHeight(float width) {
            return 22f;
        }

        @Override
        protected void draw(GuiGraphics g, float mx, float my, float pt) {
            try (UiBatch b = UiBatch.begin(g)) {
                UiDraw.roundRect(b, fx(), fy(), fw(), fh(), Ui.metrics().radius(), Ui.palette().surface3());
                b.icon(UiIcon.CHECK, fx() + 4f, fy() + 6f, UiTheme.ICON, UiTheme.SUCCESS);
                b.text(t("render.over_shape"), fx() + 18f, UiText.centerY(fy(), fh(), TextRole.CAPTION),
                        TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
                // 文字登记之后再加的形状，照样压在字下面
                UiDraw.roundRect(b, fx() + fw() - 30f, fy() + 4f, 8f, fh() - 8f, 2f, Ui.palette().accent());
                if (nestedCheckPending) {
                    nestedCheckPending = false;
                    try {
                        UiBatch.begin(g).close();
                        toasts().show(ToastKind.ERROR, t("render.nested_missing"));
                    } catch (IllegalStateException e) {
                        toasts().show(ToastKind.OK, Component.literal(e.getMessage()));
                    }
                }
            }
            // 批外画原版物品图标（走 GuiGraphics 的 blit / 物品渲染），不能崩
            g.pose().pushPose();
            float s = Math.min(1f, (fh() - 4f) / 16f);
            g.pose().translate(fx() + fw() - 18f, fy() + 2f, 0f);
            g.pose().scale(s, s, 1f);
            g.renderItem(new ItemStack(Items.CHEST), 0, 0);
            g.pose().popPose();
        }
    }

    /** 表单型模态框：几个参数行，看模态框里的控件、滚动和按钮。 */
    private static final class FormModal extends SwModal {
        FormModal() {
            super(t("form.title"), 300f);
        }

        @Override
        protected void buildBody(SwPanel body) {
            SwTextField name = new SwTextField(t("hint.name"), 64, v -> { });
            name.setValue(t("sample.hut").getString());
            body.add(new FieldRow(t("row.name"), name).layout(FieldRow.Layout.STACKED));
            body.add(new FieldRow(t("row.category"), new SwDropdown<>(List.of(
                    SwDropdown.Option.of(0, t("group.village")), SwDropdown.Option.of(1, t("group.ocean"))), 0,
                    v -> { })).layout(FieldRow.Layout.STACKED));
            List<Component> rar = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                rar.add(t("rarity." + i));
            }
            body.add(new SwStepSlider(rar, UiTheme.RARITY, 2, i -> { }));
            body.add(new SwLabel(t("tone.info")).tone(SwLabel.Tone.INFO));
            body.add(new SwTextArea(t("hint.desc"), 256, v -> { }).minLines(3));
        }

        @Override
        protected List<SwButton> buildButtons() {
            return List.of(new SwButton(t("btn.cancel"), SwButton.Style.GHOST, this::close),
                    new SwButton(t("btn.save"), SwButton.Style.PRIMARY, this::close));
        }

        @Override
        protected boolean onEnter() {
            close();
            return true;
        }
    }

}
