package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.PlacementKind;

/** 「游戏内结构」列表的分组、搜索、筛选、排序（17.10）。纯逻辑，不碰客户端类。 */
public final class NativeQuery {
    public static final String VANILLA = "minecraft";
    /** 列表行的键：统一设置那一行、结构行、没找到的记录行。 */
    public static final String GLOBAL_ROW = "global";
    private static final String STRUCTURE_PREFIX = "s:", ORPHAN_PREFIX = "o:";

    /** 左栏最上面那四行。 */
    public enum Bucket { ALL, MODIFIED, DISABLED, ORPHANS }

    public enum Sort { NAME, SPACING, MOD }

    /** 左栏选中的是一个桶或一个命名空间（ns 非空时 bucket 不看）。 */
    public record Scope(Bucket bucket, @Nullable String ns) {
        public static final Scope ALL = new Scope(Bucket.ALL, null);

        public static Scope of(String ns) {
            return new Scope(Bucket.ALL, ns);
        }

        public static Scope of(Bucket b) {
            return new Scope(b, null);
        }

        public String key() {
            return ns != null ? "ns:" + ns : "b:" + bucket.name();
        }
    }

    public record Filter(Set<ContentClass> classes, Set<PlacementKind> placements, boolean spacingOnly,
                         boolean scaledOnly) {
        public static final Filter NONE = new Filter(Set.of(), Set.of(), false, false);

        public Filter {
            classes = classes.isEmpty() ? Set.of() : Set.copyOf(classes);
            placements = placements.isEmpty() ? Set.of() : Set.copyOf(placements);
        }

        public int activeCount() {
            return (classes.isEmpty() ? 0 : 1) + (placements.isEmpty() ? 0 : 1) + (spacingOnly ? 1 : 0)
                    + (scaledOnly ? 1 : 0);
        }

        public Filter withClasses(Set<ContentClass> v) {
            return new Filter(v, placements, spacingOnly, scaledOnly);
        }

        public Filter withPlacements(Set<PlacementKind> v) {
            return new Filter(classes, v, spacingOnly, scaledOnly);
        }

        public Filter withSpacingOnly(boolean v) {
            return new Filter(classes, placements, v, scaledOnly);
        }

        public Filter withScaledOnly(boolean v) {
            return new Filter(classes, placements, spacingOnly, v);
        }
    }

    /** 左栏一行。 */
    public record ScopeRow(Scope scope, String label, int count) {
    }

    public record Group(String ns, String label, List<NativeStructureSummary> items) {
    }

    /** 列表第二行用到的分布信息：第一个集的有效间距等。 */
    public record SpreadInfo(@Nullable NativeSetSummary set, PlacementKind kind) {
        public boolean natural() {
            return set != null;
        }
    }

    /** 一份列表要的上下文：集的摘要、命名空间的显示名、单设了倍率的集。 */
    public record Context(Map<ResourceLocation, NativeSetSummary> sets, Map<String, String> labels,
                          Set<ResourceLocation> scaledSets) {
        public String label(String ns) {
            String l = labels.get(ns);
            return l == null || l.isEmpty() ? ns : l;
        }
    }

    private NativeQuery() {
    }

    // ---- 行键 ----

    public static String structureKey(ResourceLocation id) {
        return STRUCTURE_PREFIX + id;
    }

    public static String orphanKey(OrphanInfo o) {
        return ORPHAN_PREFIX + o.kind().name() + ":" + o.id();
    }

    @Nullable
    public static ResourceLocation structureOf(String key) {
        return key.startsWith(STRUCTURE_PREFIX) ? ResourceLocation.tryParse(key.substring(STRUCTURE_PREFIX.length()))
                : null;
    }

    public static boolean isOrphanKey(String key) {
        return key.startsWith(ORPHAN_PREFIX);
    }

    // ---- 单个结构 ----

    public static boolean modified(NativeStructureSummary s, Context ctx) {
        if (ownModified(s)) {
            return true;
        }
        SpreadInfo sp = spread(s, ctx);
        return sp.set() != null && (sp.set().flags() & NativeSetSummary.FLAG_MODIFIED) != 0;
    }

    /** 结构自己的记录，或者它拼图用到的池改过。 */
    public static boolean ownModified(NativeStructureSummary s) {
        return (s.flags() & (NativeStructureSummary.FLAG_MODIFIED | NativeStructureSummary.FLAG_POOLS_MODIFIED)) != 0;
    }

    public static SpreadInfo spread(NativeStructureSummary s, Context ctx) {
        for (ResourceLocation id : s.sets()) {
            NativeSetSummary set = ctx.sets().get(id);
            if (set != null) {
                return new SpreadInfo(set, set.placement());
            }
        }
        return new SpreadInfo(null, PlacementKind.OTHER);
    }

    public static boolean gridSpread(PlacementKind k) {
        return k == PlacementKind.RANDOM_SPREAD || k == PlacementKind.RANDOM_SPREAD_OWN;
    }

    /** 稀有度徽标的档位（同 RarityBadge.tier，按有效间距和概率）；不是网格分布时返回 -1。 */
    public static int tier(NativeStructureSummary s, Context ctx) {
        SpreadInfo sp = spread(s, ctx);
        if (sp.set() == null || !gridSpread(sp.kind())) {
            return -1;
        }
        return RarityBadge.tier(Math.max(1, sp.set().effSpacing()), sp.set().frequency());
    }

    public static boolean matchesSearch(NativeStructureSummary s, List<String> tokens, Context ctx) {
        if (tokens.isEmpty()) {
            return true;
        }
        StringBuilder hay = new StringBuilder();
        hay.append(s.id()).append('\n').append(ctx.label(s.id().getNamespace()));
        for (ResourceLocation set : s.sets()) {
            hay.append('\n').append(set);
        }
        String h = hay.toString().toLowerCase(Locale.ROOT);
        for (String t : tokens) {
            if (!h.contains(t)) {
                return false;
            }
        }
        return true;
    }

    public static boolean matchesFilter(NativeStructureSummary s, Filter f, Context ctx) {
        if (!f.classes().isEmpty() && !f.classes().contains(s.klass())) {
            return false;
        }
        SpreadInfo sp = spread(s, ctx);
        if (!f.placements().isEmpty() && (sp.set() == null || !f.placements().contains(sp.kind()))) {
            return false;
        }
        if (f.spacingOnly() && (sp.set() == null || !gridSpread(sp.kind()))) {
            return false;
        }
        if (f.scaledOnly()) {
            boolean any = false;
            for (ResourceLocation set : s.sets()) {
                any |= ctx.scaledSets().contains(set);
            }
            return any;
        }
        return true;
    }

    public static boolean inScope(NativeStructureSummary s, Scope scope, Context ctx) {
        if (scope.ns() != null) {
            return s.id().getNamespace().equals(scope.ns());
        }
        return switch (scope.bucket()) {
            case ALL -> true;
            case MODIFIED -> modified(s, ctx);
            case DISABLED -> !s.enabled();
            case ORPHANS -> false;
        };
    }

    public static Comparator<NativeStructureSummary> comparator(Sort sort, boolean ascending, Context ctx) {
        Collator collator = Collator.getInstance(Locale.CHINA);
        Comparator<NativeStructureSummary> byPath = Comparator.comparing(s -> s.id().getPath());
        Comparator<NativeStructureSummary> c = switch (sort) {
            case NAME -> byPath;
            case SPACING -> Comparator.<NativeStructureSummary>comparingInt(s -> {
                SpreadInfo sp = spread(s, ctx);
                return sp.set() == null || !gridSpread(sp.kind()) ? Integer.MAX_VALUE : sp.set().effSpacing();
            }).thenComparing(byPath);
            case MOD -> Comparator.<NativeStructureSummary, String>comparing(
                    s -> ctx.label(s.id().getNamespace()), collator).thenComparing(byPath);
        };
        if (!ascending) {
            c = c.reversed();
        }
        return c.thenComparing(s -> s.id().toString());
    }

    public static List<NativeStructureSummary> apply(Collection<NativeStructureSummary> all, Scope scope,
                                                     String query, Filter f, Sort sort, boolean ascending,
                                                     Context ctx) {
        List<String> tokens = LibraryQuery.tokens(query);
        List<NativeStructureSummary> out = new ArrayList<>();
        for (NativeStructureSummary s : all) {
            if (inScope(s, scope, ctx) && matchesSearch(s, tokens, ctx) && matchesFilter(s, f, ctx)) {
                out.add(s);
            }
        }
        out.sort(comparator(sort, ascending, ctx));
        return out;
    }

    /** 命名空间的显示顺序：原版第一，其余按显示名。 */
    public static Comparator<String> nsOrder(Context ctx) {
        Collator collator = Collator.getInstance(Locale.CHINA);
        return (a, b) -> {
            if (a.equals(b)) {
                return 0;
            }
            if (a.equals(VANILLA)) {
                return -1;
            }
            if (b.equals(VANILLA)) {
                return 1;
            }
            int r = collator.compare(ctx.label(a), ctx.label(b));
            return r != 0 ? r : a.compareTo(b);
        };
    }

    /** 按模组分组；组按 {@link #nsOrder} 排，组内保持传进来的顺序，空组不出现。 */
    public static List<Group> group(List<NativeStructureSummary> sorted, Context ctx) {
        Map<String, List<NativeStructureSummary>> by = new LinkedHashMap<>();
        for (NativeStructureSummary s : sorted) {
            by.computeIfAbsent(s.id().getNamespace(), k -> new ArrayList<>()).add(s);
        }
        List<String> order = new ArrayList<>(by.keySet());
        order.sort(nsOrder(ctx));
        List<Group> out = new ArrayList<>();
        for (String ns : order) {
            out.add(new Group(ns, ctx.label(ns), by.get(ns)));
        }
        return out;
    }

    /** 左栏：四个桶，再每个命名空间一行（原版第一）。 */
    public static List<ScopeRow> scopes(Collection<NativeStructureSummary> all, int orphans, Context ctx,
                                        Function<Bucket, String> bucketName) {
        int modified = 0, disabled = 0;
        Map<String, Integer> perNs = new LinkedHashMap<>();
        for (NativeStructureSummary s : all) {
            if (modified(s, ctx)) {
                modified++;
            }
            if (!s.enabled()) {
                disabled++;
            }
            perNs.merge(s.id().getNamespace(), 1, Integer::sum);
        }
        List<ScopeRow> out = new ArrayList<>();
        out.add(new ScopeRow(Scope.ALL, bucketName.apply(Bucket.ALL), all.size()));
        out.add(new ScopeRow(Scope.of(Bucket.MODIFIED), bucketName.apply(Bucket.MODIFIED), modified));
        out.add(new ScopeRow(Scope.of(Bucket.DISABLED), bucketName.apply(Bucket.DISABLED), disabled));
        out.add(new ScopeRow(Scope.of(Bucket.ORPHANS), bucketName.apply(Bucket.ORPHANS), orphans));
        List<String> order = new ArrayList<>(perNs.keySet());
        order.sort(nsOrder(ctx));
        for (String ns : order) {
            out.add(new ScopeRow(Scope.of(ns), ctx.label(ns), perNs.get(ns)));
        }
        return out;
    }

    /** 统一设置页最下面那行的数：改过的结构、改过的集、顶替的模板、整座顶替的结构。 */
    public record Totals(int structures, int disabled, int modifiedStructures, int modifiedSets,
                         int templatesReplaced, int structuresReplaced) {
    }

    public static Totals totals(Collection<NativeStructureSummary> all, Collection<NativeSetSummary> sets) {
        int dis = 0, mod = 0, tpl = 0, rep = 0;
        for (NativeStructureSummary s : all) {
            if (!s.enabled()) {
                dis++;
            }
            if (ownModified(s)) {
                mod++;
            }
            tpl += Math.max(0, s.templatesReplaced());
            if (!s.replacedBy().isEmpty()) {
                rep++;
            }
        }
        int modSets = 0;
        for (NativeSetSummary s : sets) {
            if ((s.flags() & NativeSetSummary.FLAG_MODIFIED) != 0) {
                modSets++;
            }
        }
        return new Totals(all.size(), dis, mod, modSets, tpl, rep);
    }

    /** 筛选弹层能选的内容类别、摆放种类。 */
    public static Set<ContentClass> allClasses() {
        return EnumSet.allOf(ContentClass.class);
    }

    public static Set<PlacementKind> allPlacements() {
        return EnumSet.allOf(PlacementKind.class);
    }
}
