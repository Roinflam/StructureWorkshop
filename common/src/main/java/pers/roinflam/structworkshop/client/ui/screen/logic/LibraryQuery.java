package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;

/**
 * 结构库列表的搜索、筛选、排序和分组（设计 10.2 顶栏）。纯数据，不碰客户端类。
 */
public final class LibraryQuery {
    public enum Status { ALL, ENABLED, DISABLED }

    public enum SizeClass { SMALL, MEDIUM, LARGE }

    public enum Sort { MODIFIED, CREATED, NAME, RARITY, SIZE, BLOCKS }

    /** 徽标档位之外的两种：固定坐标、环形。 */
    public static final int TIER_FIXED = 6, TIER_RINGS = 7;

    /** 有问题的状态位：列表上挂琥珀点、「只看有问题的」按它筛。 */
    public static final int PROBLEM_FLAGS = EntrySummary.TEMPLATE_MISSING | EntrySummary.TEMPLATE_BROKEN
            | EntrySummary.JSON_BROKEN | EntrySummary.NO_BIOME_MATCH | EntrySummary.NEWER_FORMAT
            | EntrySummary.HAS_WARNINGS | EntrySummary.MISSING_BLOCKS | EntrySummary.TOO_BIG_NATURAL
            | EntrySummary.FIXED_STALE;

    public record Filter(Set<String> categories, Status status, Set<ResourceLocation> dims, Set<Integer> tiers,
                         Set<SizeClass> sizes, boolean problemsOnly) {
        public static final Filter NONE = new Filter(Set.of(), Status.ALL, Set.of(), Set.of(), Set.of(), false);

        /** 生效的条件组数（筛选按钮上的角标）。 */
        public int activeCount() {
            int n = 0;
            n += categories.isEmpty() ? 0 : 1;
            n += status == Status.ALL ? 0 : 1;
            n += dims.isEmpty() ? 0 : 1;
            n += tiers.isEmpty() ? 0 : 1;
            n += sizes.isEmpty() ? 0 : 1;
            n += problemsOnly ? 1 : 0;
            return n;
        }

        public Filter withCategories(Set<String> v) {
            return new Filter(Set.copyOf(v), status, dims, tiers, sizes, problemsOnly);
        }

        public Filter withStatus(Status v) {
            return new Filter(categories, v, dims, tiers, sizes, problemsOnly);
        }

        public Filter withDims(Set<ResourceLocation> v) {
            return new Filter(categories, status, Set.copyOf(v), tiers, sizes, problemsOnly);
        }

        public Filter withTiers(Set<Integer> v) {
            return new Filter(categories, status, dims, Set.copyOf(v), sizes, problemsOnly);
        }

        public Filter withSizes(Set<SizeClass> v) {
            return new Filter(categories, status, dims, tiers, Set.copyOf(v), problemsOnly);
        }

        public Filter withProblemsOnly(boolean v) {
            return new Filter(categories, status, dims, tiers, sizes, v);
        }
    }

    public record Group(String category, List<EntrySummary> items) {
    }

    private LibraryQuery() {
    }

    public static boolean hasProblem(EntrySummary s) {
        return (s.flags() & PROBLEM_FLAGS) != 0;
    }

    public static SizeClass sizeClass(EntrySummary s) {
        int longest = Math.max(s.size().getX(), Math.max(s.size().getY(), s.size().getZ()));
        return longest <= 16 ? SizeClass.SMALL : longest <= 64 ? SizeClass.MEDIUM : SizeClass.LARGE;
    }

    /** 筛选用的档位：网格按徽标档 0..5，固定坐标 6，环形 7。 */
    public static int tierOf(EntrySummary s) {
        if (s.mode() == PlacementMode.FIXED) {
            return TIER_FIXED;
        }
        if (s.mode() == PlacementMode.RINGS) {
            return TIER_RINGS;
        }
        return RarityBadge.tier(s.spacing(), s.chance());
    }

    /** 把搜索框文字切成小写关键词，空白分隔。 */
    public static List<String> tokens(String query) {
        List<String> out = new ArrayList<>();
        for (String t : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    /** 每个关键词都要在名称 / 分类 / ID / 标签 / 作者里出现。 */
    public static boolean matchesSearch(EntrySummary s, List<String> tokens) {
        return matchesSearch(s, tokens, k -> k);
    }

    /**
     * 同上，分类同时按键和显示名匹配（catName 按当前语言给出分类键的显示名，自带分类搜「民居」也能搜到）。
     */
    public static boolean matchesSearch(EntrySummary s, List<String> tokens, Function<String, String> catName) {
        if (tokens.isEmpty()) {
            return true;
        }
        StringBuilder hay = new StringBuilder();
        hay.append(s.name()).append('\n').append(s.category()).append('\n')
                .append(catName.apply(CategoryKeys.shown(s.category()))).append('\n').append(s.id()).append('\n')
                .append(s.author());
        for (String t : s.tags()) {
            hay.append('\n').append(t);
        }
        String h = hay.toString().toLowerCase(Locale.ROOT);
        for (String t : tokens) {
            if (!h.contains(t)) {
                return false;
            }
        }
        return true;
    }

    public static boolean matchesFilter(EntrySummary s, Filter f) {
        if (!f.categories().isEmpty() && !f.categories().contains(CategoryKeys.shown(s.category()))) {
            return false;
        }
        if (f.status() == Status.ENABLED && !s.enabled() || f.status() == Status.DISABLED && s.enabled()) {
            return false;
        }
        if (!f.dims().isEmpty() && !s.dims().isEmpty()) {
            boolean any = false;
            for (ResourceLocation d : s.dims()) {
                if (f.dims().contains(d)) {
                    any = true;
                    break;
                }
            }
            if (!any) {
                return false;
            }
        }
        if (!f.tiers().isEmpty() && !f.tiers().contains(tierOf(s))) {
            return false;
        }
        if (!f.sizes().isEmpty() && !f.sizes().contains(sizeClass(s))) {
            return false;
        }
        return !f.problemsOnly() || hasProblem(s);
    }

    public static Comparator<EntrySummary> comparator(Sort sort, boolean ascending) {
        Collator collator = Collator.getInstance(Locale.CHINA);
        Comparator<EntrySummary> byName = (a, b) -> collator.compare(a.name(), b.name());
        Comparator<EntrySummary> c = switch (sort) {
            case MODIFIED -> Comparator.comparingLong(EntrySummary::modified);
            case CREATED -> Comparator.comparingLong(EntrySummary::created);
            case NAME -> byName;
            case RARITY -> Comparator.comparingInt(LibraryQuery::tierOf);
            case SIZE -> Comparator.comparingLong(s -> (long) s.size().getX() * s.size().getY() * s.size().getZ());
            case BLOCKS -> Comparator.comparingInt(EntrySummary::blocks);
        };
        if (!ascending) {
            c = c.reversed();
        }
        // 相同时按 ID 定序，免得刷新时行乱跳
        return c.thenComparing(EntrySummary::id);
    }

    public static List<EntrySummary> apply(Collection<EntrySummary> all, String query, Filter f, Sort sort,
                                           boolean ascending) {
        return apply(all, query, f, sort, ascending, k -> k);
    }

    public static List<EntrySummary> apply(Collection<EntrySummary> all, String query, Filter f, Sort sort,
                                           boolean ascending, Function<String, String> catName) {
        List<String> tokens = tokens(query);
        List<EntrySummary> out = new ArrayList<>();
        for (EntrySummary s : all) {
            if (matchesSearch(s, tokens, catName) && matchesFilter(s, f)) {
                out.add(s);
            }
        }
        out.sort(comparator(sort, ascending));
        return out;
    }

    /** 按名称排序时按分类分组。 */
    public static boolean grouped(Sort sort) {
        return sort == Sort.NAME;
    }

    /** 不知道分类表时的分组：有名字的分类按名称排，未分类放最后；组内保持传进来的顺序。 */
    public static List<Group> group(List<EntrySummary> sorted) {
        return group(sorted, null);
    }

    /**
     * 按分类分组（键先过 {@link CategoryKeys#shown}）。order 是分类的显示顺序（{@code CategoryModel.order}）：
     * 组按它排，不在里面的键按名称排在它们后面；为 null 时有名字的按名称排。未分类一律放最后；空组不出现；
     * 组内保持传进来的顺序。
     */
    public static List<Group> group(List<EntrySummary> sorted, List<String> order) {
        Collator collator = Collator.getInstance(Locale.CHINA);
        Map<String, List<EntrySummary>> byKey = new LinkedHashMap<>();
        for (EntrySummary s : sorted) {
            byKey.computeIfAbsent(CategoryKeys.shown(s.category()), k -> new ArrayList<>()).add(s);
        }
        List<Group> out = new ArrayList<>();
        if (order != null) {
            for (String k : order) {
                List<EntrySummary> items = k.isEmpty() ? null : byKey.remove(k);
                if (items != null) {
                    out.add(new Group(k, items));
                }
            }
        }
        Map<String, List<EntrySummary>> rest = new TreeMap<>((a, b) -> {
            int r = collator.compare(a, b);
            return r != 0 ? r : a.compareTo(b);
        });
        for (Map.Entry<String, List<EntrySummary>> e : byKey.entrySet()) {
            if (!e.getKey().isEmpty()) {
                rest.put(e.getKey(), e.getValue());
            }
        }
        for (Map.Entry<String, List<EntrySummary>> e : rest.entrySet()) {
            out.add(new Group(e.getKey(), e.getValue()));
        }
        List<EntrySummary> none = byKey.get("");
        if (none != null) {
            out.add(new Group("", none));
        }
        return out;
    }
}
