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

public final class LibraryQuery {
    public enum Status { ALL, ENABLED, DISABLED }

    public enum SizeClass { SMALL, MEDIUM, LARGE }

    public enum Sort { MODIFIED, CREATED, NAME, RARITY, SIZE, BLOCKS }

    public static final int TIER_FIXED = 6, TIER_RINGS = 7;

    public static final int PROBLEM_FLAGS = EntrySummary.TEMPLATE_MISSING | EntrySummary.TEMPLATE_BROKEN
            | EntrySummary.JSON_BROKEN | EntrySummary.NO_BIOME_MATCH | EntrySummary.NEWER_FORMAT
            | EntrySummary.HAS_WARNINGS | EntrySummary.MISSING_BLOCKS | EntrySummary.TOO_BIG_NATURAL
            | EntrySummary.FIXED_STALE;

    public record Filter(Set<String> categories, Status status, Set<ResourceLocation> dims, Set<Integer> tiers,
                         Set<SizeClass> sizes, boolean problemsOnly) {
        public static final Filter NONE = new Filter(Set.of(), Status.ALL, Set.of(), Set.of(), Set.of(), false);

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

    public static int tierOf(EntrySummary s) {
        if (s.mode() == PlacementMode.FIXED) {
            return TIER_FIXED;
        }
        if (s.mode() == PlacementMode.RINGS) {
            return TIER_RINGS;
        }
        return RarityBadge.tier(s.spacing(), s.chance());
    }

    public static List<String> tokens(String query) {
        List<String> out = new ArrayList<>();
        for (String t : query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    public static boolean matchesSearch(EntrySummary s, List<String> tokens) {
        return matchesSearch(s, tokens, k -> k);
    }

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

    public static boolean grouped(Sort sort) {
        return sort == Sort.NAME;
    }

    public static List<Group> group(List<EntrySummary> sorted) {
        return group(sorted, null);
    }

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
