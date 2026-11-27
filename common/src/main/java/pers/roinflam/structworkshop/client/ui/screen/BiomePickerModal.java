package pers.roinflam.structworkshop.client.ui.screen;

import pers.roinflam.structworkshop.client.ui.theme.Tone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwLabel;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwModal;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.BiomeCoverage;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.screen.widget.Fixed;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.theme.BookLayout;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.ClassicDialog;
import pers.roinflam.structworkshop.client.ui.theme.ClassicLayout;
import pers.roinflam.structworkshop.client.ui.theme.ClassicPaint;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 群系选择器（设计 10.3）：数据全在客户端——连接的注册表里的群系和群系标签，打开时在后台线程建索引。
 * 左栏分组（常用 / 全部标签 / 按命名空间，窄屏变下拉），右边列表；搜索同时匹配译名、ID、标签 ID、模组名。
 * 顶部「包含 | 排除」决定这次点选进哪边（右键直接进另一边），标签行点左边的「›」就地展开成员（≤ 30 个）。
 * 底部是已选的 chip 和「已选 N 项，大约覆盖 M 个群系」。
 */
final class BiomePickerModal extends SwModal {
    private static final int EXPAND_LIMIT = 30;
    private static final String G_COMMON = "<common>";
    private static final String G_TAGS = "<tags>";

    /** 一行：单个群系或标签；depth = 1 是展开出来的标签成员。 */
    record Row(String ref, boolean tag, Component name, String search, int color, int count, int depth) {
    }

    /** 建好的索引。 */
    record Index(List<Row> biomes, List<Row> tags, Map<String, Set<String>> tagMembers, Set<String> all,
                 Map<String, String> modNames, Map<String, Row> byRef) {
    }

    private final Set<String> include;
    private final Set<String> exclude;
    private final BiConsumer<List<String>, List<String>> onDone;
    private boolean excludeMode;
    @Nullable
    private Index index;
    private String group = G_COMMON;
    private final Set<String> expanded = new HashSet<>();
    private SwTextField search;
    private SwList<String> groups;
    private SwDropdown<String> groupDropdown;
    private SwList<Row> list;
    private SwChipGroup<String> chips;
    private SwLabel summary;

    private BiomePickerModal(List<String> include, List<String> exclude, boolean excludeMode,
                             BiConsumer<List<String>, List<String>> onDone) {
        super(Names.t("biome.title"), 560f);
        this.include = new LinkedHashSet<>(include);
        this.exclude = new LinkedHashSet<>(exclude);
        this.excludeMode = excludeMode;
        this.onDone = onDone;
    }

    static void open(SwScreen parent, List<String> include, List<String> exclude, boolean excludeMode,
                     BiConsumer<List<String>, List<String>> onDone) {
        parent.pushModal(new BiomePickerModal(include, exclude, excludeMode, onDone));
    }

    static void open(SwScreen parent, List<String> include, List<String> exclude,
                     BiConsumer<List<String>, List<String>> onDone) {
        open(parent, include, exclude, false, onDone);
    }

    // ================================================================ 索引

    static Component biomeName(ResourceLocation id) {
        String key = Util.makeDescriptionId("biome", id);
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(Names.pretty(id.getPath()));
    }

    static Component tagName(ResourceLocation tag) {
        return Names.biome("#" + tag);
    }

    static Index buildIndex(Registry<Biome> reg) {
        Map<String, Set<String>> members = new HashMap<>();
        List<Row> tags = new ArrayList<>();
        Set<String> nether = new HashSet<>();
        Set<String> end = new HashSet<>();
        Set<String> ocean = new HashSet<>();
        reg.getTags().forEach(p -> {
            ResourceLocation t = p.getFirst().location();
            Set<String> m = new LinkedHashSet<>();
            for (Holder<Biome> h : p.getSecond()) {
                h.unwrapKey().ifPresent(k -> m.add(k.location().toString()));
            }
            members.put(t.toString(), m);
            String path = t.getPath();
            if (path.equals("is_nether")) {
                nether.addAll(m);
            } else if (path.equals("is_end")) {
                end.addAll(m);
            } else if (path.equals("is_ocean") || path.equals("is_deep_ocean")) {
                ocean.addAll(m);
            }
        });
        Map<String, String> modNames = new HashMap<>();
        List<Row> biomes = new ArrayList<>();
        Set<String> all = new LinkedHashSet<>();
        reg.holders().forEach(h -> {
            ResourceLocation id = h.key().location();
            String s = id.toString();
            all.add(s);
            Biome b = h.value();
            int color = nether.contains(s) || end.contains(s) ? b.getFogColor() : ocean.contains(s)
                    ? b.getWaterColor() : b.getGrassColor(0, 0);
            Component name = biomeName(id);
            String mod = modNames.computeIfAbsent(id.getNamespace(), BiomePickerModal::modName);
            biomes.add(new Row(s, false, name, (name.getString() + " " + s + " " + mod).toLowerCase(Locale.ROOT),
                    0xFF000000 | color, -1, 0));
        });
        biomes.sort(Comparator.comparing(r -> r.name().getString()));
        for (Map.Entry<String, Set<String>> en : members.entrySet()) {
            ResourceLocation t = ResourceLocation.tryParse(en.getKey());
            if (t == null) {
                continue;
            }
            Component name = tagName(t);
            String mod = modNames.computeIfAbsent(t.getNamespace(), BiomePickerModal::modName);
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            tags.add(new Row("#" + t, true, name, (name.getString() + " #" + t + " " + mod).toLowerCase(Locale.ROOT),
                    UiTheme.BLUEPRINT_INK, en.getValue().size(), 0));
        }
        tags.sort(Comparator.comparing(Row::ref));
        Map<String, Row> byRef = new HashMap<>();
        biomes.forEach(r -> byRef.put(r.ref(), r));
        tags.forEach(r -> byRef.put(r.ref(), r));
        return new Index(biomes, tags, members, all, modNames, byRef);
    }

    static String modName(String ns) {
        if ("minecraft".equals(ns)) {
            return "Minecraft";
        }
        return Platform.get().modDisplayName(ns).orElse(ns);
    }

    // ================================================================ 界面

    @Override
    protected void buildBody(SwPanel body) {
        if (BookPicker.book()) {
            buildBook(body);
            return;
        }
        if (Ui.skin().plainControls()) {
            buildClassic(body);
            return;
        }
        HRow top = body.add(new HRow().gap(UiTheme.S3));
        SwSegmented<Boolean> mode = top.add(new SwSegmented<>(List.of(
                SwDropdown.Option.of(false, Names.t("biome.include")),
                SwDropdown.Option.of(true, Names.t("biome.exclude"))), excludeMode, v -> excludeMode = v != null && v));
        mode.fitContent(true);
        search = top.add(new SwTextField(Names.t("biome.search"), 64, v -> refreshList()).leadingIcon(UiIcon.SEARCH)
                .clearable(true), -1f);

        boolean narrow = screenWidth() < 560f;
        groupDropdown = new SwDropdown<>(List.of(), G_COMMON, v -> {
            group = v == null ? G_COMMON : v;
            refreshList();
        });
        groups = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(String item, boolean compact) {
                return 18f;
            }

            @Override
            public void render(GuiGraphics g, String item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
                try (UiBatch b = UiBatch.begin(g)) {
                    // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                    b.textEllipsized(groupLabel(item), x + UiTheme.S3, UiText.centerY(y, h, TextRole.CAPTION),
                            w - UiTheme.S4, TextRole.CAPTION, state.selected() ? UiTheme.TEXT_PRIMARY
                                    : UiTheme.TEXT_SECONDARY);
                }
            }
        });
        groups.onClick((g, mods) -> {
            group = g;
            groups.setSelection(Set.of(g));
            refreshList();
        });
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(Row item, boolean compact) {
                return 20f;
            }

            @Override
            public void render(GuiGraphics g, Row item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
                renderRow(g, item, x, y, w, h);
            }
        });
        list.onClick((row, mods) -> clickRow(row));
        list.onContextMenu((row, at) -> {
            excludeMode = !excludeMode;
            toggle(row.ref());
            excludeMode = !excludeMode;
        });
        list.emptyState(Names.t("detail.loading"));
        if (narrow) {
            body.add(groupDropdown);
            body.add(new Fixed(list, 220f));
        } else {
            HRow cols = body.add(new HRow().gap(UiTheme.S3));
            cols.add(new Fixed(groups, 240f), 130f);
            cols.add(new Fixed(list, 240f), -1f);
        }
        chips = body.add(new SwChipGroup<String>(v -> {
        }, null, v -> {
            include.remove(v);
            exclude.remove(v);
            refreshSelection();
        }).maxRows(3));
        summary = body.add(new SwLabel(Component.empty()).role(TextRole.CAPTION).color(Tone.SECONDARY));

        var reg = SimpleGenTab.biomeRegistry();
        if (reg != null) {
            CompletableFuture.supplyAsync(() -> buildIndex(reg), Util.backgroundExecutor())
                    .thenAcceptAsync(idx -> {
                        index = idx;
                        refreshGroups();
                        refreshList();
                        refreshSelection();
                    }, Minecraft.getInstance());
        } else {
            list.emptyState(Names.t("biome.no_registry"));
        }
        refreshSelection();
    }

    private float screenWidth() {
        SwScreen s = screen();
        return s instanceof StructureLibraryScreen ls ? ls.layout().win().w() : s == null ? 800f : s.uiW();
    }

    private Component groupLabel(String g) {
        if (G_COMMON.equals(g)) {
            return Names.t("biome.group.common");
        }
        if (G_TAGS.equals(g)) {
            return Names.t("biome.group.tags");
        }
        return Component.literal(index == null ? g : index.modNames().getOrDefault(g, g));
    }

    private void refreshGroups() {
        if (index == null) {
            return;
        }
        Set<String> ns = new LinkedHashSet<>();
        ns.add("minecraft");
        index.biomes().forEach(r -> ns.add(r.ref().substring(0, r.ref().indexOf(':'))));
        List<String> all = new ArrayList<>(List.of(G_COMMON, G_TAGS));
        all.addAll(ns);
        groups.setItems(all);
        groups.setSelection(Set.of(group));
        List<SwDropdown.Option<String>> opts = new ArrayList<>();
        for (String g : all) {
            opts.add(SwDropdown.Option.of(g, groupLabel(g)));
        }
        groupDropdown.setOptions(opts);
        groupDropdown.setValue(group, false);
    }

    private void refreshList() {
        if (index == null || list == null) {
            return;
        }
        String q = search.value().trim().toLowerCase(Locale.ROOT);
        List<Row> base = new ArrayList<>();
        if (!q.isEmpty()) {
            for (Row r : index.tags()) {
                if (r.search().contains(q)) {
                    base.add(r);
                }
            }
            for (Row r : index.biomes()) {
                if (r.search().contains(q)) {
                    base.add(r);
                }
            }
        } else if (G_COMMON.equals(group)) {
            for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
                Row r = index.byRef().get(c.ref());
                if (r != null) {
                    base.add(r);
                }
            }
        } else if (G_TAGS.equals(group)) {
            base.addAll(index.tags());
        } else {
            for (Row r : index.biomes()) {
                if (r.ref().startsWith(group + ":")) {
                    base.add(r);
                }
            }
        }
        List<Row> out = new ArrayList<>();
        for (Row r : base) {
            out.add(r);
            if (r.tag() && expanded.contains(r.ref())) {
                Set<String> m = index.tagMembers().getOrDefault(r.ref().substring(1), Set.of());
                for (String id : m) {
                    Row b = index.byRef().get(id);
                    if (b != null) {
                        out.add(new Row(b.ref(), false, b.name(), b.search(), b.color(), -1, 1));
                    }
                }
            }
        }
        list.setItems(out);
        list.emptyState(Names.t("biome.no_match"));
    }

    private void refreshSelection() {
        if (chips == null) {
            return;
        }
        List<SwChipGroup.Chip<String>> c = new ArrayList<>();
        // 图册的墨字标签：包含的是褐框黑字（SELECTED 在纸上是红的），排除的红框，减号由标签自己画
        boolean bk = BookPicker.book();
        // 经典菜单的词条照原版小按钮：包含的不加亮，排除的红字，减号由词条自己画
        boolean plain = bk || Ui.skin().plainControls();
        for (String r : include) {
            c.add(new SwChipGroup.Chip<>(r, Names.biome(r), plain ? SwChipGroup.ChipState.NORMAL
                    : SwChipGroup.ChipState.SELECTED, -1, true, chipTag(r, bk)));
        }
        for (String r : exclude) {
            c.add(new SwChipGroup.Chip<>(r, plain ? Names.biome(r) : Component.literal("−").append(Names.biome(r)),
                    SwChipGroup.ChipState.EXCLUDED, -1, true, chipTag(r, bk)));
        }
        chips.setChips(c);
        chips.visible = !c.isEmpty();
        int n = include.size() + exclude.size();
        if (index == null) {
            summary.text(Names.t("biome.summary_picked", n));
        } else {
            summary.text(Names.t("biome.summary", n,
                    BiomeCoverage.count(include, exclude, index.all(), index.tagMembers())));
        }
    }

    /** 没有译名的标签显示名本身就是「#ID」，图册的标签再补一个「#」就重了。 */
    private static boolean chipTag(String ref, boolean book) {
        return ref.startsWith("#") && !(book && Names.biome(ref).getString().startsWith("#"));
    }

    private void clickRow(Row row) {
        float zone = BookPicker.book() ? (row.depth() == 0 ? BOOK_EX_W : 0f) : 16f;
        if (row.tag() && row.count() > 0 && row.count() <= EXPAND_LIMIT && screen() != null
                && screen().mouseX() < list.fx() + zone) {
            if (!expanded.remove(row.ref())) {
                expanded.add(row.ref());
            }
            refreshList();
            return;
        }
        toggle(row.ref());
    }

    private void toggle(String ref) {
        Set<String> side = excludeMode ? exclude : include;
        Set<String> other = excludeMode ? include : exclude;
        if (!side.remove(ref)) {
            side.add(ref);
            other.remove(ref);
        }
        refreshSelection();
    }

    private void renderRow(GuiGraphics g, Row item, float x, float y, float w, float h) {
        try (UiBatch b = UiBatch.begin(g)) {
            float cx = x + UiTheme.S2 + item.depth() * 14f;
            if (item.tag() && item.count() > 0 && item.count() <= EXPAND_LIMIT) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.icon(expanded.contains(item.ref()) ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT, cx,
                        y + (h - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL, UiTheme.TEXT_TERTIARY);
            }
            cx += 12f;
            if (item.tag()) {
                b.icon(UiIcon.TAG, cx, y + (h - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL, UiTheme.BLUEPRINT_INK);
            } else {
                UiDraw.roundRect(b, cx, y + (h - 8f) / 2f, 8f, 8f, 2f, item.color());
                UiDraw.roundRectStroke(b, cx, y + (h - 8f) / 2f, 8f, 8f, 2f, 1f, UiTheme.BORDER_SUBTLE);
            }
            cx += 12f;
            boolean in = include.contains(item.ref());
            boolean ex = exclude.contains(item.ref());
            float right = x + w - UiTheme.S3;
            if (in || ex) {
                UiIcon mark = in ? UiIcon.CHECK : UiIcon.CLOSE;
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                b.icon(mark, right - UiTheme.ICON_SMALL, y + (h - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL,
                        in ? UiTheme.accent() : UiTheme.DANGER);
                right -= UiTheme.ICON_SMALL + UiTheme.S2;
            }
            String idText = item.ref();
            Component sub = item.tag() ? Component.literal(idText + " · ").append(Names.t("biome.members", item.count()))
                    : Component.literal(idText);
            float subW = Math.min(UiText.width(sub, TextRole.CAPTION), (right - cx) * 0.5f);
            // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
            b.textEllipsized(sub, right - subW, UiText.centerY(y, h, TextRole.CAPTION), subW, TextRole.CAPTION,
                    UiTheme.TEXT_TERTIARY);
            b.textEllipsized(item.name(), cx, UiText.centerY(y, h, TextRole.BODY), right - subW - cx - UiTheme.S2,
                    TextRole.BODY, ex ? UiTheme.DANGER_TEXT : in ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_SECONDARY);
        }
    }

    // ================================================================ 经典菜单

    /**
     * 经典菜单照原版创造搜索 + 选择资源包排：标题区里搜索框在左、「包含 / 排除」两个 40 宽的按钮在右；暗带里左栏 100 宽分组
     * （窄窗口改下拉）、右边 24 高两行的群系行撑满；已选词条和汇总挪到底栏按钮排上方。
     */
    private static final float CLASSIC_ROW = 24f, CLASSIC_GROUP_W = 100f, CLASSIC_GROUP_ROW = 16f, CLASSIC_GAP = 8f;

    private void buildClassic(SwPanel body) {
        body.gap(4f);
        HRow top = new HRow().gap(4f);
        search = top.add(new SwTextField(Names.t("biome.search"), 64, v -> refreshList()).clearable(true), -1f);
        SwSegmented<Boolean> mode = top.add(new SwSegmented<>(List.of(
                SwDropdown.Option.of(false, Names.t("biome.include")),
                SwDropdown.Option.of(true, Names.t("biome.exclude"))), excludeMode, v -> excludeMode = v != null && v),
                82f);
        mode.fitContent(false);

        boolean narrow = screenWidth() < 560f;
        groupDropdown = new SwDropdown<>(List.of(), G_COMMON, v -> {
            group = v == null ? G_COMMON : v;
            refreshList();
        });
        groups = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(String item, boolean compact) {
                return CLASSIC_GROUP_ROW;
            }

            @Override
            public float rowGap() {
                return 0f;
            }

            @Override
            public void render(GuiGraphics g, String item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
                try (UiBatch b = UiBatch.begin(g)) {
                    b.textEllipsized(groupLabel(item), (float) Math.floor(x) + 4f, UiText.centerY(y, h, TextRole.BODY),
                            w - 8f, TextRole.BODY, Ui.text(Tone.PRIMARY));
                }
            }
        });
        // 列表本身给滚动条让 6，再让 2，选中框 92 宽
        groups.rowInsets(0f, 0f, 2f);
        groups.onClick((g, mods) -> {
            group = g;
            groups.setSelection(Set.of(g));
            refreshList();
        });
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(Row item, boolean compact) {
                return CLASSIC_ROW;
            }

            @Override
            public float rowGap() {
                return 0f;
            }

            @Override
            public void render(GuiGraphics g, Row item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
                paintClassicRow(g, item, x, y, w);
            }
        });
        // 正文给滚动条让了 8，原版列表的槽却贴着暗带：从暗带顶下 2 到底、右边到正文边；窄窗口从分组下拉顶上起
        list.rowInsets(1f, 0f, 0f).barInsets(narrow ? -2f - 4f - ClassicLayout.ROW_H : -2f, -4f, -4f);
        list.onClick((row, mods) -> clickRow(row));
        list.onContextMenu((row, at) -> {
            excludeMode = !excludeMode;
            toggle(row.ref());
            excludeMode = !excludeMode;
        });
        list.emptyState(Names.t("detail.loading"));
        Fixed listBox = new Fixed(list, 3 * CLASSIC_ROW) {
            @Override
            public float preferredHeight(float width) {
                return classicListHeight(narrow);
            }
        };
        if (narrow) {
            // 下拉右边和滚动条之间只空 1
            HRow dd = body.add(new HRow().gap(0f));
            dd.add(groupDropdown, -1f);
            dd.add(new SwLabel(Component.empty()), 4f);
            body.add(listBox);
        } else {
            HRow cols = body.add(new HRow().gap(CLASSIC_GAP));
            cols.add(new Fixed(groups, 3 * CLASSIC_GROUP_ROW) {
                @Override
                public float preferredHeight(float width) {
                    return classicListHeight(false);
                }
            }, CLASSIC_GROUP_W);
            cols.add(listBox, -1f);
        }
        chips = new SwChipGroup<String>(v -> {
        }, null, v -> {
            include.remove(v);
            exclude.remove(v);
            refreshSelection();
        }).maxRows(1);
        summary = new SwLabel(Component.empty()).color(Tone.PRIMARY);
        // 窄窗口放不下词条，原型只留汇总
        ClassicFoot foot = new ClassicFoot(narrow ? null : chips, summary);
        chromeRows(top, foot);

        var reg = SimpleGenTab.biomeRegistry();
        if (reg != null) {
            CompletableFuture.supplyAsync(() -> buildIndex(reg), Util.backgroundExecutor())
                    .thenAcceptAsync(idx -> {
                        index = idx;
                        refreshGroups();
                        refreshList();
                        refreshSelection();
                    }, Minecraft.getInstance());
        } else {
            list.emptyState(Names.t("biome.no_registry"));
        }
        refreshSelection();
    }

    /** 列表撑满暗带：正文可见高度，窄窗口再减去分组下拉和间距。 */
    private float classicListHeight(boolean narrow) {
        SwWidget sv = body().parent();
        float view = sv == null ? 0f : sv.fh();
        if (narrow) {
            view -= groupDropdown.preferredHeight(view) + 4f;
        }
        return Math.max(3 * CLASSIC_ROW, (float) Math.floor(view));
    }

    /**
     * 24 高两行字：名字在行顶下 3，灰字 ID 或「#标签 · N 个群系」在下 14；行首 9 宽三角列（只有能展开的标签画），
     * 16 见方色块带深一档的边，子群系缩进 12；选上的名字绿字、行尾绿勾，排除的红字带「−」、行尾红叉。
     */
    private void paintClassicRow(GuiGraphics g, Row item, float x, float y, float w) {
        x = (float) Math.floor(x);
        y = (float) Math.floor(y);
        boolean in = include.contains(item.ref());
        boolean ex = exclude.contains(item.ref());
        try (UiBatch b = UiBatch.begin(g)) {
            float cx = x + item.depth() * 12f;
            if (item.tag() && item.count() > 0 && item.count() <= EXPAND_LIMIT) {
                int c = Ui.text(Tone.SECONDARY);
                boolean open = expanded.contains(item.ref());
                for (int i = 0; i < 3; i++) {
                    if (open) {
                        b.quad(cx + 3f + i, y + 11f + i, cx + 8f - i, y + 12f + i, c);
                    } else {
                        b.quad(cx + 4f + i, y + 9f + i, cx + 5f + i, y + 14f - i, c);
                    }
                }
            }
            float bx = cx + 12f;
            int col = item.tag() ? tagColor(item) : item.color();
            b.quad(bx, y + 4f, bx + 16f, y + 20f, 0xFF000000 | UiTheme.lerp(col, 0xFF000000, 0.35f));
            b.quad(bx + 1f, y + 5f, bx + 15f, y + 19f, 0xFF000000 | col);
            float tx = bx + 20f;
            float right = x + w - 4f;
            if (in || ex) {
                float mx = x + w - 11f;
                ClassicPaint.mark(b, ex, mx, y, CLASSIC_ROW);
                right = mx - 4f;
            }
            Component name = ex ? Component.literal("−").append(item.name()) : item.name();
            b.textEllipsized(name, tx, y + 3f, right - tx, TextRole.BODY,
                    Ui.text(ex ? Tone.DANGER : in ? Tone.SUCCESS : Tone.PRIMARY));
            Component sub = item.tag() ? Component.literal(item.ref() + " · ").append(Names.t("biome.members", item.count()))
                    : Component.literal(item.ref());
            b.textEllipsized(sub, tx, y + 14f, right - tx, TextRole.BODY, Ui.text(Tone.SECONDARY));
        }
    }

    /** 底栏按钮排上方那一行：已选词条在左，汇总靠右。 */
    private static final class ClassicFoot extends Box {
        @Nullable
        private final SwChipGroup<String> chips;
        private final SwLabel summary;

        ClassicFoot(@Nullable SwChipGroup<String> chips, SwLabel summary) {
            this.chips = chips;
            this.summary = summary;
            if (chips != null) {
                add(chips);
            }
            add(summary);
        }

        @Override
        protected void layout() {
            float sw = (float) Math.ceil(UiText.width(summary.text(), TextRole.BODY));
            float sh = UiText.lineHeight(TextRole.BODY);
            // 按字形高 8 居中（行高 9 会偏上 1），和左边词条里的字同一行
            summary.bounds(fx() + fw() - sw, (float) Math.floor(fy() + (fh() - 8f) / 2f), sw, sh);
            if (chips != null) {
                chips.bounds(fx(), fy(), Math.max(0f, fw() - sw - 8f), fh());
            }
        }

        @Override
        public float preferredHeight(float width) {
            return ClassicDialog.FOOT_ROW_ROW;
        }
    }

    // ================================================================ 图册

    /**
     * 图册照原型排：搜索行（圈字 + 放大镜 + 横线，窄书里后面跟分组下拉），隔 2 是左栏分组（76 宽、行高 14，
     * 选中红圈）+ 竖线（左右各空 4）+ 群系列表（行高 12），列表下 4 是已选的墨字标签，再下 2 一行汇总。
     * 列表按行数收高，至少 72，书高到原型的上限 420 后列表自己滚。
     */
    private static final float BOOK_ROW = 12f, BOOK_GROUP_W = 76f, BOOK_GROUP_ROW = 14f, BOOK_RULE_GAP = 4f,
            BOOK_EX_W = 7f, BOOK_SUB_INDENT = 14f, BOOK_BOX_W = 11f, BOOK_SWATCH = 7f, BOOK_LIST_MIN = 72f,
            BOOK_CHIPS_GAP = 4f, BOOK_SUM_GAP = 2f, BOOK_LINE = 10f, BOOK_DESIGN_MAX = 420f, BOOK_WIDE_MIN = 400f;

    private final Map<String, Integer> tagColors = new HashMap<>();

    private void buildBook(SwPanel body) {
        body.gap(0f);
        SwScreen s = screen();
        float pageW = BookLayout.bookletW(s == null ? 960f : s.uiW(), preferredWidth()) - BookLayout.PAD_SINGLE_L
                - BookLayout.PAD_SINGLE_R;
        boolean wide = pageW >= BOOK_WIDE_MIN;
        SwSegmented<Boolean> mode = new SwSegmented<>(List.of(
                SwDropdown.Option.of(false, Names.t("biome.include")),
                SwDropdown.Option.of(true, Names.t("biome.exclude"))), excludeMode, v -> excludeMode = v != null && v);
        mode.fitContent(true);
        search = new SwTextField(Names.t("biome.search"), 64, v -> refreshList()).clearable(true);
        groupDropdown = new SwDropdown<>(List.of(), G_COMMON, v -> {
            group = v == null ? G_COMMON : v;
            refreshList();
        });
        groups = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(String item, boolean compact) {
                return BOOK_GROUP_ROW;
            }

            @Override
            public boolean paintsOwnRows() {
                return true;
            }

            @Override
            public float rowGap() {
                return 0f;
            }

            @Override
            public void render(GuiGraphics g, String item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
                try (UiBatch b = UiBatch.begin(g)) {
                    Ui.paint(b, Part.CATEGORY_ROW, PartState.of(state.hovered(), false, state.hovered() ? 1f : 0f, 0f,
                            false, false, state.selected()), x, y, w, h);
                    // 原型 .gcol .cat：左 4、右 2，字在行顶下 3
                    b.textEllipsized(groupLabel(item), (float) Math.floor(x) + 4f, (float) Math.floor(y) + 3f,
                            w - 6f, TextRole.BODY, Ui.text(Tone.PRIMARY));
                }
            }
        });
        groups.rowInsets(0f, 0f, -6f).barInsets(0f, 0f, 0f);
        groups.onClick((g, mods) -> {
            group = g;
            groups.setSelection(Set.of(g));
            refreshList();
        });
        list = new SwList<>(new SwList.RowRenderer<>() {
            @Override
            public float height(Row item, boolean compact) {
                return BOOK_ROW;
            }

            @Override
            public boolean paintsOwnRows() {
                return true;
            }

            @Override
            public float rowGap() {
                return 0f;
            }

            @Override
            public void render(GuiGraphics g, Row item, float x, float y, float w, float h, SwList.RowState state,
                               float mx, float my) {
                paintBookRow(g, item, x, y, w, state.hovered(), mx);
            }
        });
        list.rowInsets(0f, 0f, 0f).barInsets(0f, 0f, 0f);
        list.onClick((row, mods) -> clickRow(row));
        list.onContextMenu((row, at) -> {
            excludeMode = !excludeMode;
            toggle(row.ref());
            excludeMode = !excludeMode;
        });
        list.emptyState(Names.t("detail.loading"));
        chips = new SwChipGroup<String>(v -> {
        }, null, v -> {
            include.remove(v);
            exclude.remove(v);
            refreshSelection();
        }).maxRows(3);
        summary = new SwLabel(Component.empty());
        BookPicker.SearchRow head = new BookPicker.SearchRow(search, mode, wide ? null : groupDropdown,
                wide ? null : () -> BookPicker.linkW(groupLabel(group)));
        body.add(new BookBody(wide, head));

        var reg = SimpleGenTab.biomeRegistry();
        if (reg != null) {
            CompletableFuture.supplyAsync(() -> buildIndex(reg), Util.backgroundExecutor())
                    .thenAcceptAsync(idx -> {
                        index = idx;
                        refreshGroups();
                        refreshList();
                        refreshSelection();
                    }, Minecraft.getInstance());
        } else {
            list.emptyState(Names.t("biome.no_registry"));
        }
        refreshSelection();
    }

    private Component bookSummary() {
        int n = include.size() + exclude.size();
        return index == null ? Names.t("biome.summary_picked", n) : Names.t("biome.summary", n,
                BiomeCoverage.count(include, exclude, index.all(), index.tagMembers()));
    }

    /** 标签行的色块：常用里的取简易页群系卡的颜色，别的取第一个成员群系的颜色。 */
    private int tagColor(Row item) {
        return tagColors.computeIfAbsent(item.ref(), ref -> {
            for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
                if (c.ref().equals(ref)) {
                    return WorldColors.biomeCard(c.key());
                }
            }
            if (index != null) {
                for (String id : index.tagMembers().getOrDefault(ref.substring(1), Set.of())) {
                    Row b = index.byRef().get(id);
                    if (b != null) {
                        return b.color();
                    }
                }
            }
            return BookSkin.PALE;
        });
    }

    /**
     * 一行（原型 .brow）：展开三角占 7（成员行改成缩进 14），方框 11 在行顶下 1，隔 2 是 7×7 色块（褐框，行顶下 2），
     * 再隔 3 写名字；右边对齐写 ID（标签再加成员数），放不下时标签只写成员数、群系不写。排除的名字褪色墨加一道红线。
     */
    private void paintBookRow(GuiGraphics g, Row item, float x, float y, float w, boolean hov, float mx) {
        try (UiBatch b = UiBatch.begin(g)) {
            float x0 = (float) Math.floor(x);
            float y0 = (float) Math.floor(y);
            float cx = x0;
            if (item.depth() == 0) {
                if (item.tag() && item.count() > 0 && item.count() <= EXPAND_LIMIT) {
                    int c = Ui.text(hov && mx < x0 + BOOK_EX_W ? Tone.LINK_HOVER : Tone.LINK);
                    if (expanded.contains(item.ref())) {
                        for (int r = 0; r < 3; r++) {
                            b.quad(x0 + 1f + r, y0 + 4f + r, x0 + 6f - r, y0 + 5f + r, c);
                        }
                    } else {
                        for (int r = 0; r < 3; r++) {
                            b.quad(x0 + 2f + r, y0 + 3f + r, x0 + 3f + r, y0 + 8f - r, c);
                        }
                    }
                }
                cx += BOOK_EX_W;
            } else {
                cx += BOOK_SUB_INDENT;
            }
            boolean in = include.contains(item.ref());
            boolean ex = exclude.contains(item.ref());
            Ui.paint(b, Part.CHECKBOX, PartState.of(hov ? 1f : 0f, 0f, false, false, in).withExcluded(ex), cx,
                    y0 + 1f, BOOK_BOX_W, 10f);
            cx += BOOK_BOX_W + 4f;
            int col = item.tag() ? tagColor(item) : item.color();
            float sy = y0 + 2f;
            b.quad(cx, sy, cx + BOOK_SWATCH, sy + BOOK_SWATCH, col);
            b.quad(cx, sy, cx + BOOK_SWATCH, sy + 1f, BookSkin.SEPIA);
            b.quad(cx, sy + BOOK_SWATCH - 1f, cx + BOOK_SWATCH, sy + BOOK_SWATCH, BookSkin.SEPIA);
            b.quad(cx, sy + 1f, cx + 1f, sy + BOOK_SWATCH - 1f, BookSkin.SEPIA);
            b.quad(cx + BOOK_SWATCH - 1f, sy + 1f, cx + BOOK_SWATCH, sy + BOOK_SWATCH - 1f, BookSkin.SEPIA);
            cx += BOOK_SWATCH + 3f;
            float right = (float) Math.floor(x0 + w) - 2f;
            float nameW = (float) Math.ceil(UiText.width(item.name(), TextRole.BODY));
            Component meta = item.tag() ? Component.literal(item.ref() + " · ")
                    .append(Names.t("biome.members", item.count())) : Component.literal(item.ref());
            float metaW = (float) Math.ceil(UiText.width(meta, TextRole.BODY));
            if (cx + nameW + 6f + metaW > right) {
                meta = item.tag() ? Names.t("biome.members", item.count()) : null;
                metaW = meta == null ? 0f : (float) Math.ceil(UiText.width(meta, TextRole.BODY));
            }
            float nameRoom = Math.max(0f, (meta == null ? right : right - metaW - 6f) - cx);
            if (meta != null) {
                float mw = Math.min(metaW, Math.max(0f, right - cx));
                b.textEllipsized(meta, right - mw, y0 + 2f, mw, TextRole.BODY, Ui.text(Tone.SECONDARY));
            }
            b.textEllipsized(item.name(), cx, y0 + 2f, nameRoom, TextRole.BODY,
                    Ui.text(ex ? Tone.SECONDARY : Tone.PRIMARY));
            if (ex) {
                b.quad(cx, y0 + 6f, (float) Math.ceil(cx + Math.min(nameRoom, nameW)), y0 + 7f, Ui.text(Tone.DANGER));
            }
        }
    }

    /** 图册正文：位置全按原型算，列表和搜索行往右伸到整页宽（正文比书页窄出滚动条那 6）。 */
    private final class BookBody extends Box {
        private final boolean wide;
        private final BookPicker.SearchRow head;
        private float listTop, listH, chipsY, chipsH;

        BookBody(boolean wide, BookPicker.SearchRow head) {
            this.wide = wide;
            this.head = add(head);
            if (wide) {
                add(groups);
            }
            add(list);
            add(chips);
        }

        private float chipsHeight(float pageW) {
            return chips.visible ? Math.max(BOOK_LINE, chips.preferredHeight(pageW)) : BOOK_LINE;
        }

        private float fixedH(float pageW) {
            return BookPicker.HEAD_H + BookPicker.HEAD_GAP + BOOK_CHIPS_GAP + chipsHeight(pageW) + BOOK_SUM_GAP
                    + BOOK_LINE;
        }

        private float listHeight(float pageW) {
            // 原型的滚动区内容比行高之和多 2
            float rows = list.items().size() * BOOK_ROW + 2f;
            float cap = BookPicker.maxBodyH(BiomePickerModal.this.screen(), BOOK_DESIGN_MAX) - fixedH(pageW);
            return (float) Math.floor(Math.max(0f, Math.min(Math.max(BOOK_LIST_MIN, rows), cap)));
        }

        @Override
        public float preferredHeight(float width) {
            float pw = width + BookPicker.EXTRA;
            return fixedH(pw) + listHeight(pw);
        }

        @Override
        protected void layout() {
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            float pw = (float) Math.floor(fw() + BookPicker.EXTRA);
            head.bounds(x, y, fw(), BookPicker.HEAD_H);
            listTop = y + BookPicker.HEAD_H + BookPicker.HEAD_GAP;
            listH = listHeight(pw);
            if (wide) {
                groups.bounds(x, listTop, BOOK_GROUP_W, listH);
                float lx = x + BOOK_GROUP_W + 2f * BOOK_RULE_GAP + 1f;
                list.bounds(lx, listTop, x + pw - lx, listH);
            } else {
                list.bounds(x, listTop, pw, listH);
            }
            chipsY = listTop + listH + BOOK_CHIPS_GAP;
            chipsH = chipsHeight(pw);
            chips.bounds(x, chipsY, pw, chipsH);
        }

        @Override
        protected void drawFront(GuiGraphics g, float mx, float my, float pt) {
            float x = (float) Math.floor(fx());
            float pw = (float) Math.floor(fw() + BookPicker.EXTRA);
            try (UiBatch b = UiBatch.begin(g)) {
                if (wide) {
                    float rx = x + BOOK_GROUP_W + BOOK_RULE_GAP;
                    b.quad(rx, listTop, rx + 1f, listTop + listH, BookSkin.RULE);
                }
                if (!chips.visible) {
                    b.textEllipsized(Names.t("book.biome.none"), x, chipsY + 1f, pw, TextRole.BODY,
                            Ui.text(Tone.HINT));
                }
                b.textEllipsized(bookSummary(), x, chipsY + chipsH + BOOK_SUM_GAP + 1f, pw, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
        }
    }

    @Override
    protected List<SwButton> buildButtons() {
        return List.of(
                new SwButton(Names.t("biome.clear"), SwButton.Style.GHOST, () -> {
                    include.clear();
                    exclude.clear();
                    refreshSelection();
                }),
                new SwButton(Names.t("confirm.cancel"), SwButton.Style.SECONDARY, this::close),
                new SwButton(Names.t("confirm.ok"), SwButton.Style.PRIMARY, this::done));
    }

    @Override
    protected Component context() {
        return contextLine(screen(), Names.t(excludeMode ? "biome.context.exclude" : "biome.context.include"));
    }

    /**
     * 选择窗口标题下的上下文行：「当前结构名 · 用途」；从结构库以外的界面打开（保存框）时只写用途。
     * 选维度、选表、选结构集也用它。
     */
    static Component contextLine(SwScreen parent, @Nullable Component what) {
        String name = parent instanceof StructureLibraryScreen lib ? lib.selectedName() : null;
        if (name == null || name.isEmpty()) {
            return what == null ? Component.empty() : what;
        }
        return what == null ? Component.literal(name) : Names.t("picker.context", name, what);
    }

    @Override
    protected boolean onEnter() {
        done();
        return true;
    }

    private void done() {
        close();
        onDone.accept(new ArrayList<>(include), new ArrayList<>(exclude));
    }
}
