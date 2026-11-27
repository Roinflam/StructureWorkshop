package pers.roinflam.structworkshop.overrides.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TemplateState;
import pers.roinflam.structworkshop.library.Ids;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesModule;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolAdd;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolRecord;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.service.OverridesApi;

/**
 * 模板池：改权重、拿掉一种小块、照同池的一个小块新加一种。池的元素表在生成时无锁地读，运行中不能动，
 * 只在开服时（还没有世界、没有生成线程）按 pools.* 重建；运行中改的记进表里，提示重启后生效。
 */
public final class PoolEditor {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String ADDED_PREFIX = "pool/";
    public static final int MIN_WEIGHT = 1, MAX_WEIGHT = 150;

    /** 池里原来的一项：元素的 JSON、权重、用到的模板（列表元素可能有几个）、原来那个元素对象。 */
    public record BaseEntry(JsonObject element, int weight, List<ResourceLocation> templates,
                            @Nullable StructurePoolElement object) {
        public boolean single(ResourceLocation template) {
            return templates.size() == 1 && templates.get(0).equals(template) && element.has("location");
        }
    }

    // 开服重建前记下的原样，池 ID → 元素表；清单按它列（拿掉的也列出来、权重显示原值）
    private static final Map<ResourceLocation, List<BaseEntry>> BASELINE = new ConcurrentHashMap<>();
    // 这次开服时实际套上的记录，和改动表里现在的比就知道有没有在等重启
    private static final Map<ResourceLocation, PoolRecord> APPLIED = new ConcurrentHashMap<>();

    private PoolEditor() {
    }

    public static void clear() {
        BASELINE.clear();
        APPLIED.clear();
    }

    public static ResourceLocation addedTemplateId(String entryId) {
        return SwIds.id(ADDED_PREFIX + entryId);
    }

    public static boolean isAddedTemplate(ResourceLocation id) {
        return id.getNamespace().equals(SwIds.MODID) && id.getPath().startsWith(ADDED_PREFIX);
    }

    // ---- 读池 ----

    public static List<BaseEntry> entries(StructureTemplatePool pool, RegistryOps<JsonElement> ops) {
        JsonObject json = TemplateIndex.encode(pool, ops);
        if (json == null) {
            return List.of();
        }
        // 原来的元素对象按编码结果对上号：重建时没动过的项用原对象，不靠再解一遍（别的模组的元素类型未必解得回来）
        Map<JsonElement, StructurePoolElement> objects = new HashMap<>();
        Map<StructurePoolElement, Boolean> seen = new IdentityHashMap<>();
        for (StructurePoolElement e : pool.getShuffledTemplates(RandomSource.create(0L))) {
            if (seen.put(e, Boolean.TRUE) == null) {
                StructurePoolElement.CODEC.encodeStart(ops, e).result().ifPresent(j -> objects.putIfAbsent(j, e));
            }
        }
        List<BaseEntry> out = new ArrayList<>();
        JsonElement els = json.get("elements");
        if (els == null || !els.isJsonArray()) {
            return out;
        }
        for (JsonElement e : els.getAsJsonArray()) {
            if (!e.isJsonObject() || !e.getAsJsonObject().has("element")
                    || !e.getAsJsonObject().get("element").isJsonObject()) {
                continue;
            }
            JsonObject o = e.getAsJsonObject();
            JsonObject el = o.getAsJsonObject("element");
            int w = o.has("weight") && o.get("weight").isJsonPrimitive() ? o.get("weight").getAsInt() : 1;
            JsonObject single = new JsonObject();
            single.add("elements", wrap(el));
            List<ResourceLocation> templates = new ArrayList<>();
            for (TemplateIndex.PoolEntry pe : TemplateIndex.entries(single)) {
                templates.add(pe.template());
            }
            out.add(new BaseEntry(el, w, List.copyOf(templates), objects.get(el)));
        }
        return out;
    }

    private static JsonArray wrap(JsonObject element) {
        JsonObject o = new JsonObject();
        o.add("element", element);
        o.addProperty("weight", 1);
        JsonArray a = new JsonArray();
        a.add(o);
        return a;
    }

    /** 清单用：开服时重建过的池给原样，其余直接读现在的。 */
    public static List<BaseEntry> baseline(ResourceLocation poolId, StructureTemplatePool pool,
                                           RegistryOps<JsonElement> ops) {
        List<BaseEntry> b = BASELINE.get(poolId);
        return b != null ? b : entries(pool, ops);
    }

    public static List<TemplateIndex.PoolEntry> baselineEntries(ResourceLocation poolId, StructureTemplatePool pool,
                                                                RegistryOps<JsonElement> ops) {
        List<TemplateIndex.PoolEntry> out = new ArrayList<>();
        for (BaseEntry e : baseline(poolId, pool, ops)) {
            for (ResourceLocation t : e.templates()) {
                out.add(new TemplateIndex.PoolEntry(t, e.weight()));
            }
        }
        return out;
    }

    /** 每个模板的权重，同一个模板在表里出现几次就加起来（和清单的口径一样）。 */
    public static Map<ResourceLocation, Integer> weightsOf(List<BaseEntry> entries) {
        Map<ResourceLocation, Integer> out = new LinkedHashMap<>();
        for (BaseEntry e : entries) {
            for (ResourceLocation t : e.templates()) {
                out.merge(t, e.weight(), Integer::sum);
            }
        }
        return out;
    }

    // ---- 按记录算出新的元素表 ----

    public record Built(List<Pair<StructurePoolElement, Integer>> raw, List<String> warnings) {
    }

    /** 拿掉之后一项都不剩时 raw 是空的，调用方别套用（空池会让生成线程崩）。 */
    public static Built build(List<BaseEntry> base, PoolRecord rec, RegistryOps<JsonElement> ops) {
        List<String> warn = new ArrayList<>();
        Map<ResourceLocation, Integer> origSum = weightsOf(base);
        for (ResourceLocation t : rec.weights().keySet()) {
            if (!origSum.containsKey(t)) {
                warn.add("weights." + t + ": not in this pool");
            }
        }
        List<Pair<StructurePoolElement, Integer>> raw = new ArrayList<>();
        for (BaseEntry e : base) {
            if (!Collections.disjoint(e.templates(), rec.remove())) {
                continue;
            }
            int w = entryWeight(e, rec, origSum);
            StructurePoolElement el = e.object() != null ? e.object() : decode(e.element(), ops);
            if (el == null) {
                warn.add("element " + e.templates() + ": cannot be rebuilt, dropped");
                continue;
            }
            raw.add(Pair.of(el, w));
        }
        for (PoolAdd a : rec.add()) {
            BaseEntry like = null;
            for (BaseEntry e : base) {
                if (e.single(a.like())) {
                    like = e;
                    break;
                }
            }
            if (like == null) {
                warn.add("add " + a.template() + ": " + a.like() + " is not a single template in this pool");
                continue;
            }
            JsonObject copy = like.element().deepCopy();
            copy.addProperty("location", a.template().toString());
            StructurePoolElement el = decode(copy, ops);
            if (el == null) {
                warn.add("add " + a.template() + ": cannot build the element");
                continue;
            }
            raw.add(Pair.of(el, clamp(a.weight())));
        }
        return new Built(raw, warn);
    }

    private static int entryWeight(BaseEntry e, PoolRecord rec, Map<ResourceLocation, Integer> origSum) {
        for (ResourceLocation t : e.templates()) {
            Integer want = rec.weights().get(t);
            if (want != null) {
                // 同一个模板在池里出现几次时按原来的比例分，加起来等于设的值；常见的只出现一次，就是设的值
                return clamp(Math.round((float) want * e.weight() / origSum.get(t)));
            }
        }
        return e.weight();
    }

    /** 按记录重建后每个模板的权重，拿掉的不在里面；新加的小块不算（它们没有原来的权重可比）。 */
    public static Map<ResourceLocation, Integer> targetWeights(List<BaseEntry> base, PoolRecord rec) {
        Map<ResourceLocation, Integer> origSum = weightsOf(base);
        Map<ResourceLocation, Integer> out = new LinkedHashMap<>();
        for (BaseEntry e : base) {
            if (!Collections.disjoint(e.templates(), rec.remove())) {
                continue;
            }
            int w = entryWeight(e, rec, origSum);
            for (ResourceLocation t : e.templates()) {
                out.merge(t, w, Integer::sum);
            }
        }
        return out;
    }

    private static int clamp(int w) {
        return Math.max(MIN_WEIGHT, Math.min(MAX_WEIGHT, w));
    }

    private static @Nullable StructurePoolElement decode(JsonObject json, RegistryOps<JsonElement> ops) {
        try {
            return StructurePoolElement.CODEC.parse(ops, json).result().orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- 开服时套用 ----

    /** ServerAboutToStartEvent 里、模板顶替同步之后调：新加的小块那时已经写进存档 generated/。 */
    public static void applyAtStart(MinecraftServer server) {
        clear();
        OverridesApi api = SwServices.overrides();
        if (api == OverridesApi.NOOP || !SwConfig.NATIVES_ENABLED.get()) {
            return;
        }
        OverridesSnapshot snap = api.snapshot();
        if (snap.pools().isEmpty()) {
            return;
        }
        VanillaAccess access = VanillaAccess.get();
        // 开服时 OverridesModule 已经自检过一遍，拿它的结果，免得自检那行日志打两次
        OverridesModule.Runtime rt = OverridesModule.runtime();
        VanillaAccess.Check check = rt != null ? rt.check : access.selfCheck();
        if (!check.pools()) {
            LOGGER.warn("structworkshop: template pool fields not found, {} pool changes not applied", snap.pools().size());
            return;
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        var reg = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        int applied = 0;
        for (Map.Entry<ResourceLocation, PoolRecord> e : snap.pools().entrySet()) {
            StructureTemplatePool pool = reg.get(e.getKey());
            if (pool == null || e.getValue().isEmpty()) {
                continue;
            }
            List<BaseEntry> base = entries(pool, ops);
            PoolRecord rec = e.getValue();
            // 新加的小块要已经写进 generated/，不然池里引用的是个空模板
            List<PoolAdd> ready = new ArrayList<>();
            for (PoolAdd a : rec.add()) {
                if (TemplateSubstitution.state(a.template()) == TemplateState.REPLACED) {
                    ready.add(a);
                } else {
                    LOGGER.warn("structworkshop: pool {}: {} is not in the world's generated folder, skipped",
                            e.getKey(), a.template());
                }
            }
            Built b = build(base, new PoolRecord(rec.weights(), rec.remove(), ready), ops);
            for (String w : b.warnings()) {
                LOGGER.warn("structworkshop: pool {}: {}", e.getKey(), w);
            }
            if (b.raw().isEmpty()) {
                LOGGER.warn("structworkshop: pool {} would be empty, changes not applied", e.getKey());
                continue;
            }
            try {
                access.rebuildPool(pool, b.raw());
            } catch (RuntimeException ex) {
                LOGGER.warn("structworkshop: cannot rebuild pool {}: {}", e.getKey(), ex.toString());
                continue;
            }
            BASELINE.put(e.getKey(), base);
            APPLIED.put(e.getKey(), e.getValue());
            applied++;
        }
        if (applied > 0) {
            LOGGER.info("structworkshop: {} template pools rebuilt", applied);
        }
    }

    public static boolean anyApplied() {
        return !APPLIED.isEmpty();
    }

    /** 改动表里这个池的记录和开服时套上的不一样：要重启才生效。 */
    public static boolean restartPending(ResourceLocation poolId) {
        PoolRecord now = SwServices.overrides().snapshot().pools().get(poolId);
        PoolRecord was = APPLIED.get(poolId);
        if (now == null || now.isEmpty()) {
            return was != null;
        }
        return !now.equals(was);
    }

    /** 详情页（NativeKind.POOL）用：原来的元素表、表里的记录、是否在等重启。 */
    public static @Nullable JsonObject detail(MinecraftServer server, ResourceLocation poolId) {
        StructureTemplatePool pool = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(poolId);
        if (pool == null) {
            return null;
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        JsonArray def = new JsonArray();
        for (BaseEntry e : baseline(poolId, pool, ops)) {
            JsonObject o = new JsonObject();
            JsonArray ts = new JsonArray();
            for (ResourceLocation t : e.templates()) {
                ts.add(t.toString());
            }
            o.add("templates", ts);
            o.addProperty("weight", e.weight());
            o.add("element_type", e.element().get("element_type"));
            def.add(o);
        }
        JsonObject out = new JsonObject();
        out.add("default", def);
        out.addProperty("restartPending", restartPending(poolId));
        return out;
    }

    // ---- 校验 ----

    /** 提交前查一遍：设权重、拿掉的模板要在池里，拿掉之后至少剩一项。没问题返回 null。 */
    public static @Nullable Component check(MinecraftServer server, ResourceLocation poolId, PoolRecord rec) {
        StructureTemplatePool pool = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(poolId);
        if (pool == null) {
            return ContentResult.tr("pool_not_found", poolId.toString());
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        List<BaseEntry> base = baseline(poolId, pool, ops);
        for (ResourceLocation t : rec.weights().keySet()) {
            if (base.stream().noneMatch(e -> e.templates().contains(t))) {
                return ContentResult.tr("not_in_pool", t.toString(), poolId.toString());
            }
        }
        for (ResourceLocation t : rec.remove()) {
            if (base.stream().noneMatch(e -> e.templates().contains(t))) {
                return ContentResult.tr("not_in_pool", t.toString(), poolId.toString());
            }
        }
        for (PoolAdd a : rec.add()) {
            if (base.stream().noneMatch(e -> e.single(a.like()))) {
                return ContentResult.tr("like_not_single", a.like().toString(), poolId.toString());
            }
        }
        if (build(base, rec, ops).raw().isEmpty()) {
            return ContentResult.tr("pool_empty", poolId.toString());
        }
        return null;
    }

    private static PoolRecord current(ResourceLocation poolId) {
        PoolRecord r = SwServices.overrides().snapshot().pools().get(poolId);
        return r == null ? PoolRecord.EMPTY : r;
    }

    /** 把整份记录写回改动表（POOL 记录上的扁平路径，remove / add 整列替换，空了写 null）。 */
    static ContentResult submit(MinecraftServer server, ResourceLocation poolId, PoolRecord before, PoolRecord after,
                                Component okLine) {
        OverridesApi api = SwServices.overrides();
        if (api == OverridesApi.NOOP) {
            return ContentResult.fail(NativeActionStatus.UNAVAILABLE, "unavailable");
        }
        Component bad = check(server, poolId, after);
        if (bad != null) {
            return ContentResult.of(NativeActionStatus.INVALID, bad);
        }
        JsonObject changes = new JsonObject();
        for (ResourceLocation t : before.weights().keySet()) {
            if (!after.weights().containsKey(t)) {
                changes.add("weights." + t, JsonNull.INSTANCE);
            }
        }
        for (Map.Entry<ResourceLocation, Integer> w : after.weights().entrySet()) {
            if (!w.getValue().equals(before.weights().get(w.getKey()))) {
                changes.addProperty("weights." + w.getKey(), w.getValue());
            }
        }
        if (!after.remove().equals(before.remove())) {
            if (after.remove().isEmpty()) {
                changes.add("remove", JsonNull.INSTANCE);
            } else {
                JsonArray a = new JsonArray();
                after.remove().forEach(t -> a.add(t.toString()));
                changes.add("remove", a);
            }
        }
        if (!after.add().equals(before.add())) {
            if (after.add().isEmpty()) {
                changes.add("add", JsonNull.INSTANCE);
            } else {
                JsonArray a = new JsonArray();
                for (PoolAdd p : after.add()) {
                    JsonObject o = new JsonObject();
                    o.addProperty("template", p.template().toString());
                    o.addProperty("like", p.like().toString());
                    o.addProperty("weight", p.weight());
                    a.add(o);
                }
                changes.add("add", a);
            }
        }
        if (changes.size() == 0) {
            return ContentResult.ok("", List.of(okLine));
        }
        EditResult er = api.submitInternal(NativeKind.POOL, poolId, changes);
        ContentResult fail = ContentActions.fromEdit(er);
        if (fail != null) {
            return fail;
        }
        return ContentResult.ok("", List.of(okLine, ContentResult.tr("restart_needed")));
    }

    // ---- 权重、拿掉、放回（命令和改动表共用） ----

    public static ContentResult setWeight(MinecraftServer server, ResourceLocation poolId, ResourceLocation template,
                                          @Nullable Integer weight) {
        PoolRecord before = current(poolId);
        if (weight != null && (weight < MIN_WEIGHT || weight > MAX_WEIGHT)) {
            return ContentResult.fail(NativeActionStatus.INVALID, "weight_range", String.valueOf(MIN_WEIGHT),
                    String.valueOf(MAX_WEIGHT));
        }
        PoolRecord after;
        if (before.add().stream().anyMatch(a -> a.template().equals(template))) {
            List<PoolAdd> add = new ArrayList<>();
            for (PoolAdd a : before.add()) {
                add.add(a.template().equals(template) ? new PoolAdd(a.template(), a.like(),
                        weight == null ? MIN_WEIGHT : weight) : a);
            }
            after = new PoolRecord(before.weights(), before.remove(), add);
        } else {
            Map<ResourceLocation, Integer> w = new LinkedHashMap<>(before.weights());
            if (weight == null) {
                w.remove(template);
            } else {
                w.put(template, weight);
            }
            after = new PoolRecord(w, before.remove(), before.add());
        }
        return submit(server, poolId, before, after, weight == null
                ? ContentResult.tr("pool_weight_reset", template.toString(), poolId.toString())
                : ContentResult.tr("pool_weight_set", template.toString(), poolId.toString(), weight));
    }

    public static ContentResult remove(MinecraftServer server, ResourceLocation poolId, ResourceLocation template) {
        PoolRecord before = current(poolId);
        if (before.add().stream().anyMatch(a -> a.template().equals(template))) {
            List<PoolAdd> add = new ArrayList<>(before.add());
            add.removeIf(a -> a.template().equals(template));
            return submit(server, poolId, before, new PoolRecord(before.weights(), before.remove(), add),
                    ContentResult.tr("pool_removed", template.toString(), poolId.toString()));
        }
        if (before.remove().contains(template)) {
            return ContentResult.ok("", List.of(ContentResult.tr("pool_removed", template.toString(),
                    poolId.toString())));
        }
        List<ResourceLocation> rm = new ArrayList<>(before.remove());
        rm.add(template);
        return submit(server, poolId, before, new PoolRecord(before.weights(), rm, before.add()),
                ContentResult.tr("pool_removed", template.toString(), poolId.toString()));
    }

    public static ContentResult restore(MinecraftServer server, ResourceLocation poolId, ResourceLocation template) {
        PoolRecord before = current(poolId);
        if (!before.remove().contains(template)) {
            return ContentResult.fail(NativeActionStatus.NOT_FOUND, "not_removed", template.toString(),
                    poolId.toString());
        }
        List<ResourceLocation> rm = new ArrayList<>(before.remove());
        rm.remove(template);
        return submit(server, poolId, before, new PoolRecord(before.weights(), rm, before.add()),
                ContentResult.tr("pool_restored", template.toString(), poolId.toString()));
    }

    // ---- 照它新加一种、加进池里 ----

    /** ADOPT_TEMPLATE 带 pool：照 like 这个小块做一个新的库条目，拼图方块原样，之后改完再加进池里。 */
    public static CompletableFuture<ContentResult> copyForPool(Library lib, MinecraftServer server,
                                                               ResourceLocation poolId, ResourceLocation like,
                                                               @Nullable String wantedId, String by) {
        Component bad = check(server, poolId, new PoolRecord(Map.of(), List.of(),
                List.of(new PoolAdd(addedTemplateId("x"), like, 1))));
        if (bad != null) {
            return TemplateSubstitution.done(ContentResult.of(NativeActionStatus.INVALID, bad));
        }
        return AdoptService.readAsync(server, like).thenComposeAsync(read -> {
            if (read.failure() != null) {
                return TemplateSubstitution.done(read.failure());
            }
            CompoundTag tag = read.tag();
            return AdoptService.create(lib, null, tag,
                    id -> new StructureEntry.Origin(StructureEntry.Origin.KIND_TEMPLATE, addedTemplateId(id).toString(),
                            TemplateReader.size(tag)),
                    AdoptService.lastSegment(like) + "_new", wantedId, by)
                    .thenApply(r -> r.ok() ? r.withLine(ContentResult.tr("pool_copied", like.toString(), r.entryId(),
                            poolId.toString())) : r);
        }, lib.main());
    }

    /**
     * APPLY_TEMPLATE 带 pool：把库条目写成新模板 structworkshop:pool/&lt;条目ID&gt; 加进池里，处理器和投影照 like。
     * 尺寸可以和 like 不同；尺寸相同时拼图方块逐个比位置，不同时只比每个拼图方块的设置（不看位置）。
     */
    public static CompletableFuture<ContentResult> addToPool(Library lib, MinecraftServer server,
                                                             ResourceLocation poolId, ResourceLocation like,
                                                             String entryId, int weight) {
        if (!Ids.valid(entryId)) {
            return TemplateSubstitution.done(ContentResult.fail(NativeActionStatus.INVALID, "bad_entry_id", entryId));
        }
        ResourceLocation tpl = addedTemplateId(entryId);
        int w = weight > 0 ? clamp(weight) : likeWeight(server, poolId, like);
        PoolRecord before = current(poolId);
        List<PoolAdd> add = new ArrayList<>(before.add());
        add.removeIf(a -> a.template().equals(tpl));
        add.add(new PoolAdd(tpl, like, w));
        PoolRecord after = new PoolRecord(before.weights(), before.remove(), add);
        Component bad = check(server, poolId, after);
        if (bad != null) {
            return TemplateSubstitution.done(ContentResult.of(NativeActionStatus.INVALID, bad));
        }
        return TemplateSubstitution.install(lib, server, tpl, entryId, cand -> {
            TemplateReader.Raw raw = TemplateReader.read(server, like);
            if (raw == null) {
                return TemplateSubstitution.Checked.reject(ContentResult.fail(NativeActionStatus.NOT_FOUND,
                        "template_not_found", like.toString()));
            }
            CompoundTag orig = TemplateReader.upgrade(raw.tag());
            TemplateSubstitution.Diff d = TemplateSubstitution.compare(orig, cand);
            List<TemplateSubstitution.JigsawProblem> problems = d.sizeMismatch()
                    ? jigsawSettingsDiffer(orig, cand) : d.jigsaws();
            if (!problems.isEmpty()) {
                return TemplateSubstitution.Checked.reject(new ContentResult(NativeActionStatus.MISMATCH, entryId,
                        TemplateSubstitution.describeJigsaws(problems), 0, 1));
            }
            List<Component> notes = new ArrayList<>();
            if (d.restoredLoot() > 0 && !d.sizeMismatch()) {
                notes.add(ContentResult.tr("loot_restored", d.restoredLoot()));
            }
            return new TemplateSubstitution.Checked(null, d.sizeMismatch() ? TemplateSubstitution.compare(cand, cand)
                    .fixed() : d.fixed(), notes);
        }).thenApply(r -> {
            if (!r.ok()) {
                return r;
            }
            ContentResult s = submit(server, poolId, current(poolId), after,
                    ContentResult.tr("pool_added", tpl.toString(), poolId.toString(), w));
            if (!s.ok()) {
                return s;
            }
            List<Component> lines = new ArrayList<>(s.lines());
            lines.addAll(r.lines().subList(Math.min(1, r.lines().size()), r.lines().size()));
            return ContentResult.ok(entryId, lines);
        });
    }

    /** 没给权重时照 like 那一项的。 */
    static int likeWeight(MinecraftServer server, ResourceLocation poolId, ResourceLocation like) {
        StructureTemplatePool pool = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(poolId);
        if (pool == null) {
            return MIN_WEIGHT;
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        for (BaseEntry e : baseline(poolId, pool, ops)) {
            if (e.single(like)) {
                return clamp(e.weight());
            }
        }
        return MIN_WEIGHT;
    }

    /** 尺寸不同时：两边拼图方块按设置（朝向、name、target、pool、joint）配对，不看位置。 */
    static List<TemplateSubstitution.JigsawProblem> jigsawSettingsDiffer(CompoundTag orig, CompoundTag cand) {
        Map<String, List<TemplateReader.Jigsaw>> a = new HashMap<>();
        for (TemplateReader.Jigsaw j : TemplateReader.summarize(orig).jigsaws()) {
            a.computeIfAbsent(key(j), k -> new ArrayList<>()).add(j);
        }
        List<TemplateSubstitution.JigsawProblem> out = new ArrayList<>();
        for (TemplateReader.Jigsaw j : TemplateReader.summarize(cand).jigsaws()) {
            List<TemplateReader.Jigsaw> l = a.get(key(j));
            if (l == null || l.isEmpty()) {
                out.add(new TemplateSubstitution.JigsawProblem(TemplateSubstitution.JigsawIssue.EXTRA, null, j));
            } else {
                l.remove(0);
            }
        }
        for (List<TemplateReader.Jigsaw> l : a.values()) {
            for (TemplateReader.Jigsaw j : l) {
                out.add(new TemplateSubstitution.JigsawProblem(TemplateSubstitution.JigsawIssue.MISSING, j, null));
            }
        }
        return out;
    }

    private static String key(TemplateReader.Jigsaw j) {
        return j.orientation() + "|" + j.name() + "|" + j.target() + "|" + j.pool() + "|" + j.joint();
    }

    /** 撤销一个新加的小块：从各个池的 add 里去掉，再撤掉它在存档里的模板文件。 */
    public static CompletableFuture<ContentResult> revertAdded(Library lib, MinecraftServer server,
                                                               ResourceLocation tpl) {
        List<Component> lines = new ArrayList<>();
        for (Map.Entry<ResourceLocation, PoolRecord> e : SwServices.overrides().snapshot().pools().entrySet()) {
            PoolRecord before = e.getValue();
            if (before.add().stream().noneMatch(a -> a.template().equals(tpl))) {
                continue;
            }
            List<PoolAdd> add = new ArrayList<>(before.add());
            add.removeIf(a -> a.template().equals(tpl));
            ContentResult r = submit(server, e.getKey(), before, new PoolRecord(before.weights(), before.remove(), add),
                    ContentResult.tr("pool_removed", tpl.toString(), e.getKey().toString()));
            if (!r.ok()) {
                return TemplateSubstitution.done(r);
            }
            lines.addAll(r.lines());
        }
        return TemplateSubstitution.revert(lib, server, tpl).thenApply(r -> {
            if (r.status() == NativeActionStatus.NOT_FOUND && !lines.isEmpty()) {
                return ContentResult.ok("", lines);
            }
            if (!r.ok()) {
                return r;
            }
            List<Component> all = new ArrayList<>(r.lines());
            all.addAll(lines);
            return ContentResult.ok(r.entryId(), all);
        });
    }

    /** 测试用：开服时实际套上的记录。 */
    public static Optional<PoolRecord> appliedForTest(ResourceLocation poolId) {
        return Optional.ofNullable(APPLIED.get(poolId));
    }
}
