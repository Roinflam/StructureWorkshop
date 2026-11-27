package pers.roinflam.structworkshop.overrides.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasBinding;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.overrides.ContentClassifier;
import pers.roinflam.structworkshop.overrides.access.mixin.JigsawStructureAccessor;

/**
 * 列一个结构用到的模板。拼图类从起始池往下走（池的内容用公开的 codec 编成 JSON 读），
 * 按模板摆的原版结构按模板目录前缀取，代码生成的没有模板。结果只存摘要，数据包重载时清掉。
 */
public final class TemplateIndex {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation EMPTY = ResourceLocation.fromNamespaceAndPath("minecraft", "empty");

    /** pool 是清单按哪个池列出它的，weight 是在那个池里的权重（同一个池里出现几次就加起来），-1 = 不在池里。 */
    public record Row(ResourceLocation id, @Nullable TemplateReader.Summary summary, @Nullable ResourceLocation pool,
                      int weight) {
    }

    /** pools 是拼图类清单走过的池（按走到的顺序），新加进池里的小块按它补行。 */
    public record Listing(ContentClass klass, List<Row> rows, boolean truncated, List<ResourceLocation> pools) {
        public Listing {
            rows = List.copyOf(rows);
            pools = List.copyOf(pools);
        }

        public Listing(ContentClass klass, List<Row> rows, boolean truncated) {
            this(klass, rows, truncated, List.of());
        }
    }

    public record PoolEntry(ResourceLocation template, int weight) {
    }

    private static final Map<ResourceLocation, Listing> LISTINGS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, Optional<TemplateReader.Summary>> SUMMARIES = new ConcurrentHashMap<>();
    private static volatile @Nullable Map<ResourceLocation, Integer> poolRefs;
    // 拼图结构 → 拼的时候会走到的池。要读遍所有拼图模板，只在有池的改动时后台扫一次
    private static volatile @Nullable Map<ResourceLocation, Set<ResourceLocation>> structurePools;
    private static final AtomicBoolean SCANNING = new AtomicBoolean();
    // clear() 时加一，扫到一半被清掉的结果不再写回
    private static final AtomicInteger GENERATION = new AtomicInteger();

    private TemplateIndex() {
    }

    public static void clear() {
        GENERATION.incrementAndGet();
        LISTINGS.clear();
        SUMMARIES.clear();
        poolRefs = null;
        structurePools = null;
    }

    /** 这个结构拼的时候会走到的池；还没扫完时用已经列过的清单，都没有是空的。 */
    public static Set<ResourceLocation> poolsOf(ResourceLocation structure) {
        Map<ResourceLocation, Set<ResourceLocation>> m = structurePools;
        if (m != null) {
            return m.getOrDefault(structure, Set.of());
        }
        Listing l = LISTINGS.get(structure);
        return l == null ? Set.of() : Set.copyOf(l.pools());
    }

    public static boolean poolsScanned() {
        return structurePools != null;
    }

    /** 后台扫一遍所有拼图结构走到的池，扫完在服务端线程上调 done。已经扫过或正在扫时什么也不做。 */
    public static void scanPools(MinecraftServer server, Runnable done) {
        if (structurePools != null || !SCANNING.compareAndSet(false, true)) {
            return;
        }
        int gen = GENERATION.get();
        int limit = SwConfig.NATIVES_TEMPLATE_SCAN_LIMIT.get();
        RegistryAccess access = server.registryAccess();
        CompletableFuture.runAsync(() -> {
            Map<ResourceLocation, Set<ResourceLocation>> out = new HashMap<>();
            Registry<Structure> reg = access.registryOrThrow(Registries.STRUCTURE);
            for (Map.Entry<ResourceKey<Structure>, Structure> e : reg.entrySet()) {
                if (GENERATION.get() != gen) {
                    return;
                }
                ResourceLocation id = e.getKey().location();
                Listing l = LISTINGS.get(id);
                if (l == null) {
                    if (ContentClassifier.classify(e.getValue(), access) != ContentClass.JIGSAW) {
                        continue;
                    }
                    l = jigsaw(server, e.getValue(), limit);
                }
                if (!l.pools().isEmpty()) {
                    out.put(id, Set.copyOf(l.pools()));
                }
            }
            if (GENERATION.get() == gen) {
                structurePools = Map.copyOf(out);
            }
        }, Util.backgroundExecutor()).whenComplete((v, ex) -> {
            SCANNING.set(false);
            if (ex != null) {
                LOGGER.warn("structworkshop: cannot scan template pools: {}", ex.toString());
            } else if (GENERATION.get() == gen && structurePools != null) {
                server.execute(done);
            }
        });
    }

    /** 模板内容换过（顶替、撤销、开服同步）之后调。 */
    public static void forget(ResourceLocation template) {
        SUMMARIES.remove(template);
        LISTINGS.clear();
    }

    public static @Nullable ContentClass classify(MinecraftServer server, ResourceLocation structure) {
        Structure s = server.registryAccess().registryOrThrow(Registries.STRUCTURE).get(structure);
        return s == null ? null : ContentClassifier.classify(s, server.registryAccess());
    }

    /** 结构不存在时结果是 null。重活在后台线程上做，回调前别碰世界。 */
    public static CompletableFuture<Listing> list(MinecraftServer server, ResourceLocation structure) {
        Listing cached = LISTINGS.get(structure);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }
        RegistryAccess access = server.registryAccess();
        Structure s = access.registryOrThrow(Registries.STRUCTURE).get(structure);
        if (s == null) {
            return CompletableFuture.completedFuture(null);
        }
        ContentClass klass = ContentClassifier.classify(s, access);
        int limit = SwConfig.NATIVES_TEMPLATE_SCAN_LIMIT.get();
        return CompletableFuture.supplyAsync(() -> {
            Listing l = switch (klass) {
                case JIGSAW -> jigsaw(server, s, limit);
                case TEMPLATE -> byPrefix(server, s, limit);
                case CODE -> new Listing(ContentClass.CODE, List.of(), false);
            };
            LISTINGS.put(structure, l);
            return l;
        }, Util.backgroundExecutor());
    }

    /** 按模板 ID 查找：每个词都要出现在 ID 里；给认不出类别的模组结构、地物用的模板用。 */
    public static CompletableFuture<Listing> search(MinecraftServer server, String query) {
        int limit = SwConfig.NATIVES_TEMPLATE_SCAN_LIMIT.get();
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        return CompletableFuture.supplyAsync(() -> {
            List<ResourceLocation> ids = server.getStructureManager().listTemplates()
                    .filter(id -> matches(id.toString(), words))
                    .distinct().sorted().collect(Collectors.toList());
            boolean truncated = ids.size() > limit;
            List<Row> rows = new ArrayList<>();
            for (ResourceLocation id : truncated ? ids.subList(0, limit) : ids) {
                rows.add(new Row(id, summary(server, id), null, -1));
            }
            return new Listing(ContentClass.TEMPLATE, rows, truncated);
        }, Util.backgroundExecutor());
    }

    private static boolean matches(String id, String[] words) {
        for (String w : words) {
            if (!w.isEmpty() && !id.contains(w)) {
                return false;
            }
        }
        return true;
    }

    public static @Nullable TemplateReader.Summary summary(MinecraftServer server, ResourceLocation id) {
        return SUMMARIES.computeIfAbsent(id, k -> {
            try {
                TemplateReader.Raw raw = TemplateReader.read(server, k);
                return raw == null ? Optional.empty()
                        : Optional.of(TemplateReader.summarize(TemplateReader.upgrade(raw.tag())));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: cannot read template {}: {}", k, e.toString());
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static Listing byPrefix(MinecraftServer server, Structure s, int limit) {
        ResourceLocation type = BuiltInRegistries.STRUCTURE_TYPE.getKey(s.type());
        String prefix = type == null ? null : ContentClassifier.templatePrefix(type);
        if (prefix == null) {
            return new Listing(ContentClass.TEMPLATE, List.of(), false);
        }
        // 别的模组放在同名目录下的模板不算这个结构的
        List<ResourceLocation> ids = server.getStructureManager().listTemplates()
                .filter(id -> id.getNamespace().equals("minecraft") && id.getPath().startsWith(prefix))
                .distinct().sorted().collect(Collectors.toList());
        boolean truncated = ids.size() > limit;
        List<Row> rows = new ArrayList<>();
        for (ResourceLocation id : truncated ? ids.subList(0, limit) : ids) {
            rows.add(new Row(id, summary(server, id), null, -1));
        }
        return new Listing(ContentClass.TEMPLATE, rows, truncated);
    }

    private static Listing jigsaw(MinecraftServer server, Structure s, int limit) {
        RegistryAccess access = server.registryAccess();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
        ResourceLocation start = ContentClassifier.startPool(s, access);
        Map<ResourceLocation, Row> rows = new LinkedHashMap<>();
        if (start == null) {
            return new Listing(ContentClass.JIGSAW, List.of(), false);
        }
        Registry<StructureTemplatePool> pools = access.registryOrThrow(Registries.TEMPLATE_POOL);
        Deque<ResourceLocation> queue = new ArrayDeque<>();
        Set<ResourceLocation> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        boolean truncated = false;
        List<ResourceLocation> visited = new ArrayList<>();
        Map<ResourceLocation, Set<ResourceLocation>> aliases = aliasTargets(s);
        while (!queue.isEmpty()) {
            ResourceLocation poolId = queue.poll();
            // 生成时拼图块里的池名先过别名，别名指向的池都可能用到，全部入队
            Set<ResourceLocation> redirect = aliases.get(poolId);
            if (redirect == null && !aliases.isEmpty() && !pools.containsKey(poolId)) {
                redirect = aliases.getOrDefault(ANY_ALIAS, Set.of());
            }
            if (redirect != null) {
                for (ResourceLocation t : redirect) {
                    if (seen.add(t)) {
                        queue.add(t);
                    }
                }
                continue;
            }
            StructureTemplatePool pool = pools.get(poolId);
            if (pool == null) {
                continue;
            }
            JsonObject json = encode(pool, ops);
            if (json == null) {
                continue;
            }
            ResourceLocation fallback = idOf(json.get("fallback"));
            if (fallback != null && seen.add(fallback)) {
                queue.add(fallback);
            }
            visited.add(poolId);
            Map<ResourceLocation, Integer> weights = new LinkedHashMap<>();
            // 开服时按 pools.* 重排过的池按原样列，拿掉的、改过的权重由清单那边叠上去
            for (PoolEntry e : PoolEditor.baselineEntries(poolId, pool, ops)) {
                weights.merge(e.template(), e.weight(), Integer::sum);
            }
            for (Map.Entry<ResourceLocation, Integer> w : weights.entrySet()) {
                ResourceLocation t = w.getKey();
                if (rows.containsKey(t)) {
                    continue;
                }
                if (rows.size() >= limit) {
                    truncated = true;
                    break;
                }
                TemplateReader.Summary sum = summary(server, t);
                rows.put(t, new Row(t, sum, poolId, w.getValue()));
                if (sum != null) {
                    for (ResourceLocation child : sum.childPools()) {
                        if (seen.add(child)) {
                            queue.add(child);
                        }
                    }
                }
            }
            if (truncated) {
                break;
            }
        }
        return new Listing(ContentClass.JIGSAW, new ArrayList<>(rows.values()), truncated, visited);
    }

    private static final ResourceLocation ANY_ALIAS = ResourceLocation.fromNamespaceAndPath("structworkshop", "any_alias");

    /**
     * 别名 → 可能指向的池。随机组里每组绑的别名可以不同，抽几次把出现过的别名都收进来；
     * 认不出是哪个别名的池名按 {@link #ANY_ALIAS} 取全部目标。
     */
    private static Map<ResourceLocation, Set<ResourceLocation>> aliasTargets(Structure s) {
        if (!(s instanceof JigsawStructure)) {
            return Map.of();
        }
        List<PoolAliasBinding> bindings;
        try {
            bindings = ((JigsawStructureAccessor) s).structworkshop$poolAliases();
        } catch (RuntimeException | LinkageError e) {
            return Map.of();
        }
        if (bindings.isEmpty()) {
            return Map.of();
        }
        Map<ResourceLocation, Set<ResourceLocation>> out = new HashMap<>();
        Set<ResourceLocation> all = new LinkedHashSet<>();
        for (PoolAliasBinding b : bindings) {
            Set<ResourceLocation> targets = new LinkedHashSet<>();
            b.allTargets().forEach(k -> targets.add(k.location()));
            all.addAll(targets);
            Set<ResourceLocation> names = new HashSet<>();
            for (long seed = 0; seed < 16; seed++) {
                b.forEachResolved(RandomSource.create(seed), (from, to) -> names.add(from.location()));
            }
            for (ResourceLocation n : names) {
                out.computeIfAbsent(n, k -> new LinkedHashSet<>()).addAll(targets);
            }
        }
        out.put(ANY_ALIAS, all);
        return out;
    }

    static @Nullable JsonObject encode(StructureTemplatePool pool, RegistryOps<JsonElement> ops) {
        try {
            Optional<JsonElement> j = StructureTemplatePool.DIRECT_CODEC.encodeStart(ops, pool).result();
            return j.isPresent() && j.get().isJsonObject() ? j.get().getAsJsonObject() : null;
        } catch (RuntimeException e) {
            // 带运行时模板对象的元素编不出来，这种池跳过
            return null;
        }
    }

    /** 池里每个元素用到的模板；列表元素里的每个都算，地物、空元素没有模板。 */
    public static List<PoolEntry> entries(JsonObject poolJson) {
        List<PoolEntry> out = new ArrayList<>();
        JsonElement els = poolJson.get("elements");
        if (els == null || !els.isJsonArray()) {
            return out;
        }
        for (JsonElement e : els.getAsJsonArray()) {
            if (!e.isJsonObject()) {
                continue;
            }
            JsonObject o = e.getAsJsonObject();
            int weight = o.has("weight") && o.get("weight").isJsonPrimitive() ? o.get("weight").getAsInt() : 1;
            List<ResourceLocation> locs = new ArrayList<>();
            collect(o.get("element"), locs, 0);
            for (ResourceLocation l : locs) {
                out.add(new PoolEntry(l, weight));
            }
        }
        return out;
    }

    // 别的模组自己的元素类型多半也是 location / elements 这两个键，按键找比按类型认更宽
    private static void collect(@Nullable JsonElement el, List<ResourceLocation> out, int depth) {
        if (el == null || !el.isJsonObject() || depth > 8) {
            return;
        }
        JsonObject o = el.getAsJsonObject();
        ResourceLocation loc = idOf(o.get("location"));
        // minecraft:empty 是空元素的占位名，不是模板（莫氏修道院的池里有）
        if (loc != null && !loc.equals(EMPTY)) {
            out.add(loc);
        }
        JsonElement children = o.get("elements");
        if (children != null && children.isJsonArray()) {
            JsonArray arr = children.getAsJsonArray();
            for (JsonElement c : arr) {
                collect(c, out, depth + 1);
            }
        }
    }

    static @Nullable ResourceLocation idOf(@Nullable JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()
                ? ResourceLocation.tryParse(e.getAsString()) : null;
    }

    /** 每个模板被几个池引用（全部模板池一起数，一次算好缓存着）。 */
    public static Map<ResourceLocation, Integer> poolRefs(MinecraftServer server) {
        Map<ResourceLocation, Integer> m = poolRefs;
        if (m != null) {
            return m;
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        Map<ResourceLocation, Integer> out = new HashMap<>();
        for (StructureTemplatePool pool : server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL)) {
            JsonObject json = encode(pool, ops);
            if (json == null) {
                continue;
            }
            Set<ResourceLocation> distinct = new HashSet<>();
            for (PoolEntry e : entries(json)) {
                distinct.add(e.template());
            }
            for (ResourceLocation t : distinct) {
                out.merge(t, 1, Integer::sum);
            }
        }
        m = Map.copyOf(out);
        poolRefs = m;
        return m;
    }
}
