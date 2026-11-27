package pers.roinflam.structworkshop.client.ui.screen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SectionHeader;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwChipGroup;
import pers.roinflam.structworkshop.client.ui.kit.SwDropdown;
import pers.roinflam.structworkshop.client.ui.kit.SwPanel;
import pers.roinflam.structworkshop.client.ui.kit.SwPopover;
import pers.roinflam.structworkshop.client.ui.kit.SwSegmented;
import pers.roinflam.structworkshop.client.ui.kit.SwToggle;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.widget.HRow;
import pers.roinflam.structworkshop.client.ui.screen.widget.Paint;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery.Filter;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 顶栏「筛选」弹层：分类、状态（全部 / 生成中 / 已停用）、维度、稀有度、尺寸，底部「只看有问题的」和「清除筛选」。
 * 改了立即生效。
 */
final class FilterPopover extends SwPopover {
    private Filter filter;
    private final Consumer<Filter> onChange;
    private final List<EntrySummary> all;
    private SwChipGroup<String> cats;
    private SwSegmented<LibraryQuery.Status> status;
    private SwChipGroup<ResourceLocation> dims;
    private SwChipGroup<Integer> tiers;
    private SwChipGroup<LibraryQuery.SizeClass> sizes;
    private SwToggle problems;
    private pers.roinflam.structworkshop.client.ui.kit.SwCheckbox problemsBox;
    private BookFilterSheet sheet;

    FilterPopover(SwWidget anchor, Filter filter, List<EntrySummary> all, Consumer<Filter> onChange) {
        super(anchor, 280f);
        this.filter = filter;
        this.all = all;
        this.onChange = onChange;
    }

    @Override
    protected void buildBody(SwPanel body) {
        if (Ui.skin() instanceof BookSkin) {
            // 图册整张纸条自己画，正文不留内边距
            body.padding(0f).gap(0f);
            sheet = body.add(new BookFilterSheet());
            refreshChips();
            return;
        }
        body.gap(classic() ? 4f : adv() ? 0f : 4f);
        // 和分类栏共用同一个集合：这里的多选就是分类栏上的 Ctrl 点（设计 15.2「客户端」）
        cats = section(body, "library.filter.category").add(new SwChipGroup<>(v -> update(filter.withCategories(CategoryModel.toggle(filter.categories(), v))),
                null, null));
        cats.maxRows(4);
        cats.buttons(adv());
        status = section(body, "library.filter.status").add(new SwSegmented<>(List.of(
                SwDropdown.Option.of(LibraryQuery.Status.ALL, Names.t("library.filter.all")),
                SwDropdown.Option.of(LibraryQuery.Status.ENABLED, Names.t("library.filter.enabled")),
                SwDropdown.Option.of(LibraryQuery.Status.DISABLED, Names.t("library.filter.disabled"))),
                filter.status(), v -> update(filter.withStatus(v == null ? LibraryQuery.Status.ALL : v))).small(adv()));
        dims = section(body, "library.filter.dimension").add(new SwChipGroup<>(v -> {
            Set<ResourceLocation> s = new HashSet<>(filter.dims());
            if (!s.remove(v)) {
                s.add(v);
            }
            update(filter.withDims(s));
        }, null, null));
        tiers = section(body, "library.filter.rarity").add(new SwChipGroup<>(v -> {
            Set<Integer> s = new HashSet<>(filter.tiers());
            if (!s.remove(v)) {
                s.add(v);
            }
            update(filter.withTiers(s));
        }, null, null));
        sizes = section(body, "library.filter.size").add(new SwChipGroup<>(v -> {
            Set<LibraryQuery.SizeClass> s = new HashSet<>(filter.sizes());
            if (!s.remove(v)) {
                s.add(v);
            }
            update(filter.withSizes(s));
        }, null, null));
        if (adv()) {
            dims.buttons(true);
            tiers.buttons(true);
            sizes.buttons(true);
            // 原型 .hr（上下各空 5 的 2 高凹线），下面一行是 14 的复选框 + 白字，「清除筛选」小按钮靠右
            body.add(Paint.fixed(12f, (g, x, y, w, h, mx, my, hov) -> {
                try (pers.roinflam.structworkshop.client.ui.kit.UiBatch b = pers.roinflam.structworkshop.client.ui.kit.UiBatch.begin(g)) {
                    float lx = (float) Math.floor(x), rx = (float) Math.floor(x + w), ly = (float) Math.floor(y) + 5f;
                    b.quad(lx, ly, rx, ly + 1f, 0xFF000000);
                    b.quad(lx, ly + 1f, rx, ly + 2f, 0xFF3A3A3A);
                }
            }));
            HRow pr = body.add(new HRow().gap(4f));
            Component pl = Names.t("library.filter.problems");
            problemsBox = pr.add(new pers.roinflam.structworkshop.client.ui.kit.SwCheckbox(pl, filter.problemsOnly(),
                    v -> update(filter.withProblemsOnly(v))).square(14f, 6f),
                    20f + (float) Math.ceil(UiText.width(pl, TextRole.BODY)));
            pr.add(Paint.fixed(0f, (g, x, y, w, h, mx, my, hov) -> {
            }), -1f);
            Component cl = Names.t("library.filter.clear");
            pr.add(new SwButton(cl, SwButton.Style.SECONDARY, () -> update(Filter.NONE)).size(SwButton.Size.SM),
                    (float) Math.ceil(UiText.width(cl, TextRole.BODY)) + 12f);
            refreshChips();
            return;
        }
        if (classic()) {
            // 原型：「只看有问题的」和靠右的「清除筛选」小按钮一行，离上面 6
            body.add(Paint.fixed(2f, (g, x, y, w, h, mx, my, hov) -> {
            }));
            HRow pr = body.add(new HRow().gap(4f));
            problems = pr.add(new SwToggle(Names.t("library.filter.problems"), filter.problemsOnly(),
                    v -> update(filter.withProblemsOnly(v))), -1f);
            Component cl = Names.t("library.filter.clear");
            pr.add(new SwButton(cl, SwButton.Style.SECONDARY, () -> update(Filter.NONE)).size(SwButton.Size.SM),
                    (float) Math.ceil(UiText.width(cl, TextRole.BODY)) + 12f);
            refreshChips();
            return;
        }
        // 工坊：「只看有问题的」和「清除筛选」并成一行，427×240 下少滚一行
        HRow pr = body.add(new HRow().gap(UiTheme.S3));
        problems = pr.add(new SwToggle(Names.t("library.filter.problems"), filter.problemsOnly(),
                v -> update(filter.withProblemsOnly(v))).small(true), -1f);
        SwButton clear = new SwButton(Names.t("library.filter.clear"), SwButton.Style.GHOST, () -> update(Filter.NONE))
                .size(SwButton.Size.SM);
        pr.add(clear, (float) Math.ceil(clear.preferredWidth()));
        refreshChips();
    }

    @Override
    protected void onOpened() {
        // 工坊的细滚动条闲置会淡出，矮窗口下弹层放不下时看不出下面还有内容
        if (Ui.skin().id() == pers.roinflam.structworkshop.client.ui.theme.UiThemeId.WORKSHOP) {
            scrollView().alwaysShowBar(true);
        }
    }

    private static boolean classic() {
        return Ui.skin().plainControls();
    }

    private static boolean adv() {
        return Ui.skin().sectionBars();
    }

    /** 每节的标题和控件：经典菜单是 10 高的灰标签紧贴控件（节之间空 4），别的主题是段头。 */
    private static SwPanel section(SwPanel body, String key) {
        if (classic()) {
            SwPanel p = body.add(new SwPanel().gap(0f).padding(0f));
            p.add(SimpleGenTab.classicLabel(Names.t(key), null));
            return p;
        }
        if (adv()) {
            // 原型 .ft：8 高灰字，上空 6（第一节不空）、下空 4
            boolean first = body.children().isEmpty();
            Component t = Names.t(key);
            body.add(Paint.fixed(first ? 12f : 18f, (g, x, y, w, h, mx, my, hov) -> UiText.draw(g, t, x,
                    y + (first ? 0f : 6f), TextRole.BODY, pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(0xFFAAAAAA))));
            return body;
        }
        body.add(header(key));
        return body;
    }

    private static SectionHeader header(String key) {
        return new SectionHeader(Names.t(key), false, true, v -> {
        });
    }

    /** 图册的纸条贴着搜索行底边（字下 1 像素的下划线再隔 1）。 */
    // 图册的纸条照原型离界面左边至少 2、右边至少 3
    @Override
    protected float edgeLeft() {
        return Ui.skin() instanceof BookSkin ? 2f : super.edgeLeft();
    }

    @Override
    protected float edgeRight() {
        return Ui.skin() instanceof BookSkin ? 3f : super.edgeRight();
    }

    // 经典菜单照原型：弹层右边和筛选钮右边对齐，内容离外框 5（边 1 + 空 4）
    @Override
    protected boolean alignRight() {
        return classic() || super.alignRight();
    }

    @Override
    protected boolean reserveOnlyWhenScrolling() {
        return classic() || adv();
    }

    @Override
    protected float padding() {
        return classic() ? 5f : adv() ? 6f : super.padding();
    }

    @Override
    protected float anchorGap() {
        return Ui.skin() instanceof BookSkin ? 0f : adv() ? 1f : super.anchorGap();
    }

    private void update(Filter f) {
        filter = f;
        onChange.accept(f);
        refreshChips();
    }

    private static SwChipGroup.ChipState on(boolean v) {
        return v ? SwChipGroup.ChipState.SELECTED : SwChipGroup.ChipState.NORMAL;
    }

    private void refreshChips() {
        if (sheet != null) {
            refreshSheet();
            return;
        }
        List<SwChipGroup.Chip<String>> c = new ArrayList<>();
        LibraryClientState st = LibraryClientState.get();
        for (CategoryModel.Category cat : CategoryModel.build(st.categoryPresets(), st.categoryCustom(), all)) {
            if (CategoryModel.ALL.equals(cat.key())) {
                continue;
            }
            c.add(new SwChipGroup.Chip<>(cat.key(), CategoryNames.display(cat.key()),
                    on(filter.categories().contains(cat.key())), cat.count(), false, false));
        }
        cats.setChips(c);
        status.setValue(filter.status(), false);

        Set<ResourceLocation> known = new LinkedHashSet<>();
        known.add(ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"));
        known.add(ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"));
        known.add(ResourceLocation.fromNamespaceAndPath("minecraft", "the_end"));
        for (EntrySummary s : all) {
            known.addAll(s.dims());
        }
        List<SwChipGroup.Chip<ResourceLocation>> d = new ArrayList<>();
        for (ResourceLocation r : known) {
            d.add(new SwChipGroup.Chip<>(r, Names.dim(r), on(filter.dims().contains(r)), -1, false, false));
        }
        dims.setChips(d);

        List<SwChipGroup.Chip<Integer>> t = new ArrayList<>();
        for (Rarity r : Rarity.values()) {
            t.add(new SwChipGroup.Chip<>(r.ordinal(), Component.translatable(r.langKey()),
                    on(filter.tiers().contains(r.ordinal())), -1, false, false));
        }
        t.add(new SwChipGroup.Chip<>(LibraryQuery.TIER_FIXED, Names.t("library.badge.fixed"),
                on(filter.tiers().contains(LibraryQuery.TIER_FIXED)), -1, false, false));
        t.add(new SwChipGroup.Chip<>(LibraryQuery.TIER_RINGS, Names.t("library.filter.rings"),
                on(filter.tiers().contains(LibraryQuery.TIER_RINGS)), -1, false, false));
        tiers.setChips(t);

        List<SwChipGroup.Chip<LibraryQuery.SizeClass>> z = new ArrayList<>();
        for (LibraryQuery.SizeClass sc : LibraryQuery.SizeClass.values()) {
            z.add(new SwChipGroup.Chip<>(sc, Names.t("library.filter.size." + sc.name().toLowerCase(
                    java.util.Locale.ROOT)), on(filter.sizes().contains(sc)), -1, false, false));
        }
        sizes.setChips(z);
        if (problems != null) {
            problems.setValue(filter.problemsOnly(), false);
        }
        if (problemsBox != null) {
            problemsBox.setValue(filter.problemsOnly(), false);
        }
    }

    private void refreshSheet() {
        List<BookFilterSheet.Section> secs = new ArrayList<>();
        List<BookFilterSheet.Item> c = new ArrayList<>();
        LibraryClientState st = LibraryClientState.get();
        for (CategoryModel.Category cat : CategoryModel.build(st.categoryPresets(), st.categoryCustom(), all)) {
            if (CategoryModel.ALL.equals(cat.key())) {
                continue;
            }
            String key = cat.key();
            c.add(new BookFilterSheet.Item(CategoryNames.display(key), Component.literal(String.valueOf(cat.count())),
                    filter.categories().contains(key),
                    () -> update(filter.withCategories(CategoryModel.toggle(filter.categories(), key)))));
        }
        secs.add(new BookFilterSheet.Section(Names.t("library.filter.category"), c, false));

        List<BookFilterSheet.Item> s = new ArrayList<>();
        for (LibraryQuery.Status v : new LibraryQuery.Status[]{LibraryQuery.Status.ALL, LibraryQuery.Status.ENABLED,
                LibraryQuery.Status.DISABLED}) {
            String k = switch (v) {
                case ENABLED -> "library.filter.enabled";
                case DISABLED -> "library.filter.disabled";
                default -> "library.filter.all";
            };
            s.add(new BookFilterSheet.Item(Names.t(k), null, filter.status() == v, () -> update(filter.withStatus(v))));
        }
        secs.add(new BookFilterSheet.Section(Names.t("library.filter.status"), s, true));

        Set<ResourceLocation> known = new LinkedHashSet<>();
        known.add(ResourceLocation.fromNamespaceAndPath("minecraft", "overworld"));
        known.add(ResourceLocation.fromNamespaceAndPath("minecraft", "the_nether"));
        known.add(ResourceLocation.fromNamespaceAndPath("minecraft", "the_end"));
        for (EntrySummary e : all) {
            known.addAll(e.dims());
        }
        List<BookFilterSheet.Item> d = new ArrayList<>();
        for (ResourceLocation r : known) {
            d.add(new BookFilterSheet.Item(Names.dim(r), null, filter.dims().contains(r), () -> {
                Set<ResourceLocation> n = new HashSet<>(filter.dims());
                if (!n.remove(r)) {
                    n.add(r);
                }
                update(filter.withDims(n));
            }));
        }
        secs.add(new BookFilterSheet.Section(Names.t("library.filter.dimension"), d, false));

        List<BookFilterSheet.Item> t = new ArrayList<>();
        List<Integer> tierKeys = new ArrayList<>();
        List<Component> tierNames = new ArrayList<>();
        for (Rarity r : Rarity.values()) {
            tierKeys.add(r.ordinal());
            tierNames.add(Component.translatable(r.langKey()));
        }
        tierKeys.add(LibraryQuery.TIER_FIXED);
        tierNames.add(Names.t("library.badge.fixed"));
        tierKeys.add(LibraryQuery.TIER_RINGS);
        tierNames.add(Names.t("library.filter.rings"));
        for (int i = 0; i < tierKeys.size(); i++) {
            int key = tierKeys.get(i);
            t.add(new BookFilterSheet.Item(tierNames.get(i), null, filter.tiers().contains(key), () -> {
                Set<Integer> n = new HashSet<>(filter.tiers());
                if (!n.remove(key)) {
                    n.add(key);
                }
                update(filter.withTiers(n));
            }));
        }
        secs.add(new BookFilterSheet.Section(Names.t("library.filter.rarity"), t, false));

        List<BookFilterSheet.Item> z = new ArrayList<>();
        for (LibraryQuery.SizeClass sc : LibraryQuery.SizeClass.values()) {
            z.add(new BookFilterSheet.Item(Names.t("library.filter.size." + sc.name().toLowerCase(java.util.Locale.ROOT)),
                    null, filter.sizes().contains(sc), () -> {
                Set<LibraryQuery.SizeClass> n = new HashSet<>(filter.sizes());
                if (!n.remove(sc)) {
                    n.add(sc);
                }
                update(filter.withSizes(n));
            }));
        }
        secs.add(new BookFilterSheet.Section(Names.t("library.filter.size"), z, false));
        sheet.set(secs, Names.t("library.filter.problems"), filter.problemsOnly(),
                () -> update(filter.withProblemsOnly(!filter.problemsOnly())), Names.t("library.filter.clear"),
                !filter.equals(Filter.NONE), () -> update(Filter.NONE));
    }
}
