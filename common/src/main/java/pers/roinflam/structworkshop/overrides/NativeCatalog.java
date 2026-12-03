package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeGlobal;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NsLabel;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.SetRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.StructureRecord;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.overrides.content.PoolEditor;
import pers.roinflam.structworkshop.overrides.content.TemplateIndex;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 「游戏内结构」的清单和详情（17.7）。基线里有的才列；overrides.json 里有、游戏里已经没有的列成孤儿。
 * 详情里的 default / override / effective 都是扁平的「路径 → 值」，和 C2SNativeEdit 的 changesJson 同一种写法。
 */
public final class NativeCatalog {
    // 18.6：也会放大结构间距的模组，加名字只改这里
    public static final List<String> SAME_KIND_MODS = List.of("sparsestructures");
    public static final int MAX_EXPANDED_BIOMES = 512;

    private final OverridesModule.Runtime rt;
    private final RegistryAccess access;
    private final Registry<StructureSet> setReg;
    private final Registry<Structure> structReg;
    private final VanillaAccess va = VanillaAccess.get();

    public NativeCatalog(OverridesModule.Runtime rt) {
        this.rt = rt;
        this.access = rt.server.registryAccess();
        this.setReg = access.registryOrThrow(Registries.STRUCTURE_SET);
        this.structReg = access.registryOrThrow(Registries.STRUCTURE);
    }

    private OverridesSnapshot data() {
        return rt.store.data();
    }

    public List<NativeSetSummary> setSummaries() {
        OverridesSnapshot d = data();
        List<NativeSetSummary> out = new ArrayList<>();
        for (BaselineData.SetBase b : rt.baseline().sets().values()) {
            out.add(setSummary(b, d));
        }
        return out;
    }

    public List<NativeStructureSummary> structureSummaries() {
        OverridesSnapshot d = data();
        List<NativeStructureSummary> out = new ArrayList<>();
        for (BaselineData.StructureBase b : rt.baseline().structures().values()) {
            out.add(structureSummary(b, d));
        }
        return out;
    }

    public NativeSetSummary setSummary(BaselineData.SetBase b, OverridesSnapshot d) {
        SetRecord r = d.sets().get(b.id());
        int[] base = baseSpacing(b, r);
        int[] target = effSpacing(b, r, d.global(), base);
        int[] eff = spacingInUse(b, target);
        StructurePlacement p = currentPlacement(b);
        float freq = p != null && rt.check.available() ? safeFrequency(p, b.frequency()) : b.frequency();
        int flags = 0;
        if (r != null) {
            flags |= NativeSetSummary.FLAG_MODIFIED;
        }
        if (!rt.store.pendingRestart(NativeKind.SET, b.id()).isEmpty() || !java.util.Arrays.equals(eff, target)) {
            flags |= NativeSetSummary.FLAG_RESTART_PENDING;
        }
        if (external(b, p, freq)) {
            flags |= NativeSetSummary.FLAG_EXTERNAL;
        }
        if (takenOver(b.id())) {
            flags |= NativeSetSummary.FLAG_TAKEN_OVER;
        }
        return new NativeSetSummary(b.id(), b.kind(), b.placementType(), base[0], base[1], eff[0], eff[1], freq,
                b.members().size(), flags);
    }

    public NativeStructureSummary structureSummary(BaselineData.StructureBase b, OverridesSnapshot d) {
        StructureRecord r = d.structures().get(b.id());
        List<ResourceLocation> sets = b.sets().size() > NativeStructureSummary.MAX_SETS
                ? b.sets().subList(0, NativeStructureSummary.MAX_SETS) : b.sets();
        int weight = 0, total = 0;
        if (!sets.isEmpty()) {
            BaselineData.SetBase sb = rt.baseline().sets().get(sets.get(0));
            if (sb != null) {
                SetRecord sr = d.sets().get(sb.id());
                for (BaselineData.Member m : sb.members()) {
                    int w = sr != null && sr.weights().containsKey(m.structure()) ? sr.weights().get(m.structure())
                            : m.weight();
                    total += w;
                    if (m.structure().equals(b.id())) {
                        weight = w;
                    }
                }
            }
        }
        boolean enabled = r == null || r.enabled() == null || r.enabled();
        String replacedBy = r != null && r.replacedBy() != null ? r.replacedBy() : "";
        FitChoice fit = r != null ? r.terrainFit() : FitChoice.DEFAULT;
        boolean fitOn = false;
        Optional<Holder.Reference<Structure>> h = structReg.getHolder(ResourceKey.create(Registries.STRUCTURE, b.id()));
        if (h.isPresent()) {
            try {
                fitOn = SwServices.terrainFit().defaultFor(h.get()).on();
            } catch (RuntimeException ignored) {
                // 地形贴合那边还没准备好时按关算
            }
        }
        int flags = 0;
        if (r != null) {
            flags |= NativeStructureSummary.FLAG_MODIFIED;
            if (!replacedBy.isEmpty() && !substituted(d, b.id())) {
                flags |= NativeStructureSummary.FLAG_SUBSTITUTE_MISSING;
            }
            if (!r.dimensionsExclude().isEmpty()) {
                flags |= NativeStructureSummary.FLAG_DIM_EXCLUDED;
            }
        }
        if (!rt.store.pendingRestart(NativeKind.STRUCTURE, b.id()).isEmpty()) {
            flags |= NativeStructureSummary.FLAG_RESTART_PENDING;
        }
        if (!d.pools().isEmpty() || PoolEditor.anyApplied()) {
            flags |= poolFlags(b.id(), d);
        }
        String rb = replacedBy.length() > NativeStructureSummary.MAX_REPLACED_BY
                ? replacedBy.substring(0, NativeStructureSummary.MAX_REPLACED_BY) : replacedBy;
        return new NativeStructureSummary(b.id(), b.type(), b.klass(), sets, weight, total, enabled, rb,
                templatesReplaced(d, b.id()), fit, fitOn, flags);
    }

    // 池的记录不挂在结构上，要按拼图走到哪些池反查。第一次用到时后台扫一遍，扫完再推一次摘要
    private int poolFlags(ResourceLocation structure, OverridesSnapshot d) {
        if (!TemplateIndex.poolsScanned()) {
            OverridesModule.Runtime at = rt;
            TemplateIndex.scanPools(rt.server, () -> {
                if (OverridesModule.runtime() == at) {
                    NativeNet.pushChanges(at);
                }
            });
        }
        int flags = 0;
        for (ResourceLocation pool : TemplateIndex.poolsOf(structure)) {
            OverridesSnapshot.PoolRecord r = d.pools().get(pool);
            if (r != null && !r.isEmpty()) {
                flags |= NativeStructureSummary.FLAG_POOLS_MODIFIED;
            }
            if (PoolEditor.restartPending(pool)) {
                flags |= NativeStructureSummary.FLAG_RESTART_PENDING;
            }
        }
        return flags;
    }

    private static boolean substituted(OverridesSnapshot d, ResourceLocation structure) {
        for (SubRule rule : d.substitutes().values()) {
            if (rule.original().equals(structure)) {
                return true;
            }
        }
        return false;
    }

    // 模板记录里没有它属于哪个结构，要靠内容那条线扫池子；扫出来之前按 0 发
    private static int templatesReplaced(OverridesSnapshot d, ResourceLocation structure) {
        return 0;
    }

    /** 基准间距 / 间隔（改过的取改动，没改取默认）；不是按网格分布的都是 0。 */
    private static int[] baseSpacing(BaselineData.SetBase b, @Nullable SetRecord r) {
        if (!hasSpacing(b)) {
            return new int[]{0, 0};
        }
        int s = r != null && r.spacing() != null ? r.spacing() : b.spacing();
        int p = r != null && r.separation() != null ? r.separation() : b.separation();
        return new int[]{s, p};
    }

    private static int[] effSpacing(BaselineData.SetBase b, @Nullable SetRecord r, OverridesSnapshot.Global g,
                                    int[] base) {
        if (!hasSpacing(b)) {
            return new int[]{0, 0};
        }
        float k = EffectiveValues.scaleFor(b, r, g);
        if (k == 1f) {
            return base.clone();
        }
        int s = EffectiveValues.scaledSpacing(base[0], k);
        return new int[]{s, EffectiveValues.scaledSeparation(base[1], k, s)};
    }

    // 自带摆放类型和其它摆放的间距在 JSON 里，只在开服时解进对象，所以在用的是开服那一刻的值
    private int[] spacingInUse(BaselineData.SetBase b, int[] target) {
        if (b.kind() != PlacementKind.RANDOM_SPREAD_OWN && b.kind() != PlacementKind.OTHER || !hasSpacing(b)) {
            return target;
        }
        Applier a = rt.available() ? rt.applier() : null;
        int[] v = a != null ? a.spacingAtStart(b.id()) : null;
        return v != null ? v : target;
    }

    /** 网格摆放（JSON 里有 offset）按现在的改动重启后会用的 offset；不是这种摆放返回 null。 */
    private @Nullable Integer offsetTarget(BaselineData.SetBase b) {
        if (b.kind() != PlacementKind.OTHER || !OverridesStore.hasTopLevelInt(b, "offset")) {
            return null;
        }
        OverridesSnapshot d = data();
        JsonObject json = EffectiveValues.set(b, d.sets().get(b.id()), d, EffectiveValues.carriers(d)).placementJson();
        if (json == null || !OverridesStore.hasTopLevelInt(json, "offset")) {
            json = b.placementJson();
        }
        return json.get("offset").getAsInt();
    }

    private @Nullable Integer offsetInUse(BaselineData.SetBase b) {
        Integer target = offsetTarget(b);
        if (target == null) {
            return null;
        }
        Applier a = rt.available() ? rt.applier() : null;
        Integer v = a != null ? a.offsetAtStart(b.id()) : null;
        return v != null ? v : target;
    }

    private boolean takenOver(ResourceLocation id) {
        LevelTables t = rt.tables();
        return t != null && t.takenOver(id);
    }

    private static boolean hasSpacing(BaselineData.SetBase b) {
        return b.kind() == PlacementKind.RANDOM_SPREAD || b.kind() == PlacementKind.RANDOM_SPREAD_OWN
                || (b.kind() == PlacementKind.OTHER && OverridesStore.hasTopLevelInt(b, "spacing"));
    }

    private @Nullable StructurePlacement currentPlacement(BaselineData.SetBase b) {
        return setReg.getHolder(ResourceKey.create(Registries.STRUCTURE_SET, b.id()))
                .map(h -> h.value().placement()).orElse(null);
    }

    private float safeFrequency(StructurePlacement p, float def) {
        try {
            return va.readFrequency(p);
        } catch (RuntimeException e) {
            return def;
        }
    }

    // 对象上的值和结构工坊该写进去的（没改过就是开服时记的默认）不同：别的模组或命令在运行中改了它
    private boolean external(BaselineData.SetBase b, @Nullable StructurePlacement p, float freq) {
        if (p == null || !rt.check.available()) {
            return false;
        }
        Applier a = rt.available() ? rt.applier() : null;
        EffectiveValues.SetTarget t = a != null ? a.target(b.id()) : null;
        float wantFreq = t != null && t.frequency() != null ? t.frequency() : b.frequency();
        if (Math.abs(freq - wantFreq) > 0.0005f) {
            return true;
        }
        if (b.kind() == PlacementKind.RANDOM_SPREAD && p instanceof RandomSpreadStructurePlacement rs
                && (a == null || !a.stepping())) {
            int wantS = t != null && t.spacing() != null ? t.spacing() : b.spacing();
            int wantP = t != null && t.separation() != null ? t.separation() : b.separation();
            try {
                return va.readSpacing(rs) != wantS || va.readSeparation(rs) != wantP;
            } catch (RuntimeException e) {
                return false;
            }
        }
        return false;
    }

    public List<OrphanInfo> orphans() {
        OverridesSnapshot d = data();
        List<OrphanInfo> out = new ArrayList<>();
        d.sets().keySet().stream().filter(id -> !rt.baseline().sets().containsKey(id))
                .forEach(id -> out.add(new OrphanInfo(NativeKind.SET, id)));
        d.structures().keySet().stream().filter(id -> !rt.baseline().structures().containsKey(id))
                .forEach(id -> out.add(new OrphanInfo(NativeKind.STRUCTURE, id)));
        Registry<?> pools = access.registryOrThrow(Registries.TEMPLATE_POOL);
        d.pools().keySet().stream().filter(id -> !pools.containsKey(id))
                .forEach(id -> out.add(new OrphanInfo(NativeKind.POOL, id)));
        return out;
    }

    public boolean isOrphan(NativeKind kind, ResourceLocation id) {
        return switch (kind) {
            case SET -> data().sets().containsKey(id) && !rt.baseline().sets().containsKey(id);
            case STRUCTURE -> data().structures().containsKey(id) && !rt.baseline().structures().containsKey(id);
            case POOL -> data().pools().containsKey(id)
                    && !access.registryOrThrow(Registries.TEMPLATE_POOL).containsKey(id);
            case GLOBAL -> false;
        };
    }

    /** 命名空间 → 显示名。minecraft 发的是「Minecraft」，客户端换成自己语言的「原版」。 */
    public List<NsLabel> namespaces() {
        Set<String> ns = new java.util.TreeSet<>();
        rt.baseline().sets().keySet().forEach(id -> ns.add(id.getNamespace()));
        rt.baseline().structures().keySet().forEach(id -> ns.add(id.getNamespace()));
        List<NsLabel> out = new ArrayList<>();
        for (String n : ns) {
            out.add(new NsLabel(n, modName(n)));
        }
        return out;
    }

    public static String modName(String ns) {
        String name = Platform.get().modDisplayName(ns).orElse(ns);
        return name.length() > 64 ? name.substring(0, 64) : name;
    }

    public NativeGlobal global() {
        OverridesSnapshot.Global g = data().global();
        boolean ringsPending = rt.store.pendingRestart(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID).contains("spacing.rings");
        if (!ringsPending) {
            for (BaselineData.SetBase b : rt.baseline().sets().values()) {
                if (b.kind() == PlacementKind.RINGS && !rt.store.pendingRestart(NativeKind.SET, b.id()).isEmpty()) {
                    ringsPending = true;
                    break;
                }
            }
        }
        List<String> mods = new ArrayList<>();
        for (String id : SAME_KIND_MODS) {
            if (Platform.get().isModLoaded(id)) {
                mods.add(modName(id));
            }
        }
        return new NativeGlobal(g.scale(), g.own(), g.rings(), g.approximate(), ringsPending, mods);
    }

    public int editedCount() {
        OverridesSnapshot d = data();
        return d.sets().size() + d.structures().size() + d.pools().size();
    }

    public int disabledCount() {
        int n = 0;
        for (Map.Entry<ResourceLocation, StructureRecord> e : data().structures().entrySet()) {
            if (Boolean.FALSE.equals(e.getValue().enabled()) && rt.baseline().structures().containsKey(e.getKey())) {
                n++;
            }
        }
        return n;
    }

    public @Nullable JsonObject detail(NativeKind kind, ResourceLocation id) {
        return switch (kind) {
            case SET -> setDetail(id);
            case STRUCTURE -> structureDetail(id);
            case GLOBAL -> globalDetail();
            case POOL -> poolDetail(id);
        };
    }

    private @Nullable JsonObject setDetail(ResourceLocation id) {
        BaselineData.SetBase b = rt.baseline().sets().get(id);
        if (b == null) {
            return orphanDetail(NativeKind.SET, id);
        }
        JsonObject o = new JsonObject();
        o.addProperty("placement", b.kind().name().toLowerCase(java.util.Locale.ROOT));
        o.addProperty("placementType", b.placementType().toString());
        JsonObject def = new JsonObject();
        if (hasSpacing(b)) {
            def.addProperty("spacing", b.spacing());
            def.addProperty("separation", b.separation());
        }
        if (b.kind() == PlacementKind.RANDOM_SPREAD || b.kind() == PlacementKind.RANDOM_SPREAD_OWN) {
            def.addProperty("spread", b.spread().getSerializedName());
        }
        def.addProperty("salt", b.salt());
        def.addProperty("frequency", b.frequency());
        if (b.kind() == PlacementKind.RINGS) {
            def.addProperty("rings.distance", b.ringDistance());
            def.addProperty("rings.spread", b.ringSpread());
            def.addProperty("rings.count", b.ringCount());
        }
        if (b.kind() == PlacementKind.OTHER || b.kind() == PlacementKind.RANDOM_SPREAD_OWN) {
            def.add("placement", b.placementJson());
        }
        for (BaselineData.Member m : b.members()) {
            def.addProperty(OverridePaths.WEIGHTS + "." + m.structure(), m.weight());
        }
        o.add("default", def);
        o.add("override", rt.store.recordJson(NativeKind.SET, id));
        JsonObject eff = setEffective(b);
        o.add("effective", eff);
        o.add("afterRestart", afterRestart(b, eff));
        o.add("placementJson", b.placementJson());
        JsonElement method = b.placementJson().get("frequency_reduction_method");
        o.addProperty("frequencyMethod", method != null && method.isJsonPrimitive() ? method.getAsString() : "default");
        if (b.exclusionSet() != null) {
            JsonObject ex = new JsonObject();
            ex.addProperty("set", b.exclusionSet().toString());
            ex.addProperty("chunks", b.exclusionChunks());
            o.add("exclusion", ex);
        }
        SetRecord r = data().sets().get(id);
        JsonArray members = new JsonArray();
        for (BaselineData.Member m : b.members()) {
            JsonObject mo = new JsonObject();
            mo.addProperty("id", m.structure().toString());
            mo.addProperty("weight", m.weight());
            mo.addProperty("current", r != null && r.weights().containsKey(m.structure())
                    ? r.weights().get(m.structure()) : m.weight());
            StructureRecord sr = data().structures().get(m.structure());
            mo.addProperty("enabled", sr == null || sr.enabled() == null || sr.enabled());
            members.add(mo);
        }
        o.add("members", members);
        if (takenOver(id)) {
            o.addProperty("takenOver", true);
        }
        boolean applies = scaleApplies(b, r, data().global());
        o.addProperty("scale", applies ? EffectiveValues.scaleFor(b, r, data().global()) : 1f);
        o.addProperty("scaleApplies", applies);
        common(o, NativeKind.SET, id);
        return o;
    }

    // 环形看 spacing.rings，不支持间距的其它摆放看 spacing.approximate，单设了倍率的都算
    private static boolean scaleApplies(BaselineData.SetBase b, @Nullable SetRecord r, OverridesSnapshot.Global g) {
        if (r != null && r.scale() != null) {
            return true;
        }
        if (hasSpacing(b)) {
            return true;
        }
        return b.kind() == PlacementKind.RINGS ? g.rings() : g.approximate();
    }

    private JsonObject setEffective(BaselineData.SetBase b) {
        JsonObject e = new JsonObject();
        StructurePlacement p = currentPlacement(b);
        if (p == null || !rt.check.available()) {
            return e;
        }
        try {
            if (p instanceof RandomSpreadStructurePlacement rs && b.kind() == PlacementKind.RANDOM_SPREAD) {
                e.addProperty("spacing", va.readSpacing(rs));
                e.addProperty("separation", va.readSeparation(rs));
                e.addProperty("spread", rs.spreadType().getSerializedName());
            } else if (hasSpacing(b)) {
                SetRecord r = data().sets().get(b.id());
                int[] eff = spacingInUse(b, effSpacing(b, r, data().global(), baseSpacing(b, r)));
                e.addProperty("spacing", eff[0]);
                e.addProperty("separation", eff[1]);
                Integer off = offsetInUse(b);
                if (off != null) {
                    e.addProperty("offset", off);
                }
            }
            if (p instanceof ConcentricRingsStructurePlacement cr) {
                e.addProperty("rings.distance", cr.distance());
                e.addProperty("rings.spread", cr.spread());
                e.addProperty("rings.count", cr.count());
            }
            e.addProperty("salt", va.readSalt(p));
            e.addProperty("frequency", va.readFrequency(p));
        } catch (RuntimeException ex) {
            e.addProperty("error", ex.getClass().getSimpleName());
        }
        StructureSet set = setReg.get(b.id());
        if (set != null) {
            for (StructureSet.StructureSelectionEntry en : set.structures()) {
                en.structure().unwrapKey().ifPresent(k ->
                        e.addProperty(OverridePaths.WEIGHTS + "." + k.location(), en.weight()));
            }
        }
        return e;
    }

    /** 要重启才生效、和「当前」不一样的那几项重启后的值；都一样时是空的。 */
    private JsonObject afterRestart(BaselineData.SetBase b, JsonObject eff) {
        JsonObject o = new JsonObject();
        OverridesSnapshot d = data();
        SetRecord r = d.sets().get(b.id());
        if ((b.kind() == PlacementKind.RANDOM_SPREAD_OWN || b.kind() == PlacementKind.OTHER) && hasSpacing(b)
                && eff.has("spacing")) {
            int[] t = effSpacing(b, r, d.global(), baseSpacing(b, r));
            Integer off = offsetTarget(b);
            boolean offChanged = off != null && eff.has("offset") && off != eff.get("offset").getAsInt();
            if (t[0] != eff.get("spacing").getAsInt() || t[1] != eff.get("separation").getAsInt() || offChanged) {
                o.addProperty("spacing", t[0]);
                o.addProperty("separation", t[1]);
                if (off != null) {
                    o.addProperty("offset", off);
                }
            }
        }
        if (b.kind() == PlacementKind.RINGS && eff.has("rings.distance")) {
            EffectiveValues.SetTarget t = EffectiveValues.set(b, r, d, EffectiveValues.carriers(d));
            int[] want = t.managedRings() ? new int[]{t.ringDistance(), t.ringSpread(), t.ringCount()}
                    : new int[]{b.ringDistance(), b.ringSpread(), b.ringCount()};
            if (want[0] != eff.get("rings.distance").getAsInt() || want[1] != eff.get("rings.spread").getAsInt()
                    || want[2] != eff.get("rings.count").getAsInt()) {
                o.addProperty("rings.distance", want[0]);
                o.addProperty("rings.spread", want[1]);
                o.addProperty("rings.count", want[2]);
            }
        }
        return o;
    }

    private @Nullable JsonObject structureDetail(ResourceLocation id) {
        BaselineData.StructureBase b = rt.baseline().structures().get(id);
        if (b == null) {
            return orphanDetail(NativeKind.STRUCTURE, id);
        }
        JsonObject o = new JsonObject();
        o.addProperty("type", b.type().toString());
        o.addProperty("klass", b.klass().name().toLowerCase(java.util.Locale.ROOT));
        JsonArray sets = new JsonArray();
        b.sets().forEach(s -> sets.add(s.toString()));
        o.add("sets", sets);
        o.addProperty("step", b.settings().step().getName());
        o.addProperty("adaptation", b.settings().terrainAdaptation().getSerializedName());
        JsonObject def = new JsonObject();
        def.addProperty("enabled", true);
        def.addProperty("biomes.mode", "adjust");
        def.add("biomes.add", new JsonArray());
        def.add("biomes.remove", new JsonArray());
        def.add("dimensions.exclude", new JsonArray());
        def.addProperty("terrainFit", "default");
        def.addProperty("replacedBy", "");
        o.add("default", def);
        o.add("override", rt.store.recordJson(NativeKind.STRUCTURE, id));
        Structure s = structReg.get(id);
        JsonObject eff = new JsonObject();
        if (s != null) {
            eff.addProperty("enabled", s.biomes().size() > 0);
        }
        o.add("effective", eff);
        o.add("biomesDefault", biomesText(b.settings().biomes()));
        JsonArray expanded = new JsonArray();
        if (s != null) {
            int n = 0;
            for (Holder<Biome> h : s.biomes()) {
                if (n++ >= MAX_EXPANDED_BIOMES) {
                    break;
                }
                h.unwrapKey().ifPresent(k -> expanded.add(k.location().toString()));
            }
        }
        o.add("biomesExpanded", expanded);
        o.addProperty("biomesTotal", s != null ? s.biomes().size() : 0);
        JsonArray dims = new JsonArray();
        JsonArray levels = new JsonArray();
        for (ServerLevel level : rt.server.getAllLevels()) {
            levels.add(level.dimension().location().toString());
            if (s != null) {
                Set<Holder<Biome>> possible = level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes();
                for (Holder<Biome> h : s.biomes()) {
                    if (possible.contains(h)) {
                        dims.add(level.dimension().location().toString());
                        break;
                    }
                }
            }
        }
        o.add("dimensions", dims);
        o.add("levels", levels);
        o.addProperty("dimExcludeAvailable", rt.check.dimensionExclude());
        o.addProperty("dimExcludeReason", rt.check.dimensionExclude() ? 0 : Math.max(1, rt.check.reasonCode()));
        Optional<Holder.Reference<Structure>> h = structReg.getHolder(ResourceKey.create(Registries.STRUCTURE, id));
        boolean fitOn = false;
        if (h.isPresent()) {
            try {
                fitOn = SwServices.terrainFit().defaultFor(h.get()).on();
            } catch (RuntimeException ignored) {
                // 同摘要
            }
        }
        o.addProperty("fitDefaultOn", fitOn);
        common(o, NativeKind.STRUCTURE, id);
        return o;
    }

    // 直接列出群系的写空串，客户端看 biomesExpanded
    private static JsonElement biomesText(HolderSet<Biome> set) {
        Optional<TagKey<Biome>> tag = set.unwrapKey();
        return new com.google.gson.JsonPrimitive(tag.map(t -> "#" + t.location()).orElse(""));
    }

    private JsonObject globalDetail() {
        JsonObject o = new JsonObject();
        JsonObject def = new JsonObject();
        OverridesSnapshot.Global g = OverridesSnapshot.Global.DEFAULT;
        def.addProperty("spacing.scale", g.scale());
        def.addProperty("spacing.own", g.own());
        def.addProperty("spacing.rings", g.rings());
        def.addProperty("spacing.approximate", g.approximate());
        o.add("default", def);
        o.add("override", rt.store.recordJson(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID));
        OverridesSnapshot.Global cur = data().global();
        JsonObject eff = new JsonObject();
        eff.addProperty("spacing.scale", cur.scale());
        eff.addProperty("spacing.own", cur.own());
        eff.addProperty("spacing.rings", cur.rings());
        eff.addProperty("spacing.approximate", cur.approximate());
        o.add("effective", eff);
        int perSet = 0, notAffected = 0;
        for (Map.Entry<ResourceLocation, SetRecord> e : data().sets().entrySet()) {
            if (e.getValue().scale() != null) {
                perSet++;
                if (e.getValue().scale() == 1f) {
                    notAffected++;
                }
            }
        }
        JsonArray scaled = new JsonArray();
        JsonArray excluded = new JsonArray();
        for (BaselineData.SetBase b : rt.baseline().sets().values()) {
            SetRecord r = data().sets().get(b.id());
            if (r != null && r.scale() != null) {
                scaled.add(b.id().toString());
            }
            if (!scaleApplies(b, r, cur) || (r != null && r.scale() != null && r.scale() == 1f)) {
                excluded.add(b.id().toString());
            }
        }
        o.add("scaledSets", scaled);
        o.add("excludedSets", excluded);
        o.addProperty("perSetScale", perSet);
        o.addProperty("perSetNotAffected", notAffected);
        JsonArray mods = new JsonArray();
        global().sameKindMods().forEach(mods::add);
        o.add("sameKindMods", mods);
        o.addProperty("edited", editedCount());
        o.addProperty("disabled", disabledCount());
        common(o, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID);
        return o;
    }

    private @Nullable JsonObject poolDetail(ResourceLocation id) {
        StructureTemplatePool pool = access.registryOrThrow(Registries.TEMPLATE_POOL).get(id);
        if (pool == null) {
            return orphanDetail(NativeKind.POOL, id);
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
        JsonObject o = new JsonObject();
        List<PoolEditor.BaseEntry> base = PoolEditor.baseline(id, pool, ops);
        // 客户端「↺」之后按 default 显示，没有它就只能退回清单里已经叠过记录的权重
        o.add("default", poolWeights(PoolEditor.weightsOf(base)));
        o.add("override", rt.store.recordJson(NativeKind.POOL, id));
        // 池只在开服时重建，effective 是注册表里这会儿真在用的
        Map<ResourceLocation, Integer> live = PoolEditor.weightsOf(PoolEditor.entries(pool, ops));
        OverridesSnapshot.PoolRecord rec = data().pools().getOrDefault(id, OverridesSnapshot.PoolRecord.EMPTY);
        o.add("effective", poolWeights(live));
        o.add("afterRestart", poolWeights(poolAfterRestart(live, PoolEditor.targetWeights(base, rec))));
        common(o, NativeKind.POOL, id);
        return o;
    }

    /** 模板 → 权重写成扁平的 weights.<模板ID>，和池记录的路径一样。 */
    public static JsonObject poolWeights(Map<ResourceLocation, Integer> weights) {
        JsonObject o = new JsonObject();
        weights.forEach((t, w) -> o.addProperty(OverridePaths.WEIGHTS + "." + t, w));
        return o;
    }

    /** 重启后权重和现在在用的不一样的模板；现在的读不出来（池编不出 JSON）时不报，免得整池都显示成变了。 */
    public static Map<ResourceLocation, Integer> poolAfterRestart(Map<ResourceLocation, Integer> live,
                                                                  Map<ResourceLocation, Integer> target) {
        Map<ResourceLocation, Integer> out = new java.util.LinkedHashMap<>();
        if (live.isEmpty()) {
            return out;
        }
        target.forEach((t, w) -> {
            if (!w.equals(live.get(t))) {
                out.put(t, w);
            }
        });
        return out;
    }

    private @Nullable JsonObject orphanDetail(NativeKind kind, ResourceLocation id) {
        if (!isOrphan(kind, id)) {
            return null;
        }
        JsonObject o = new JsonObject();
        o.addProperty("orphan", true);
        o.add("default", new JsonObject());
        o.add("override", rt.store.recordJson(kind, id));
        o.add("effective", new JsonObject());
        common(o, kind, id);
        return o;
    }

    private void common(JsonObject o, NativeKind kind, ResourceLocation id) {
        JsonArray restart = new JsonArray();
        new java.util.TreeSet<>(rt.store.pendingRestart(kind, id)).forEach(restart::add);
        o.add("restartPending", restart);
        JsonArray warnings = new JsonArray();
        Set<String> w = new LinkedHashSet<>();
        if (rt.applier() != null) {
            w.addAll(rt.applier().warnings(id));
        }
        w.forEach(warnings::add);
        o.add("warnings", warnings);
    }

    /** 给命令和测试用：这个世界上一份详情的 placementJson 就是当前对象编码出来的。 */
    public JsonObject currentPlacementJson(ResourceLocation setId) {
        StructureSet set = setReg.get(setId);
        if (set == null) {
            return new JsonObject();
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
        return Baseline.encode(set.placement(), ops, setId);
    }

    /** 摘要按 ID 排好，比较「变了哪几条」用。 */
    public Map<ResourceLocation, NativeSetSummary> setSummaryMap() {
        Map<ResourceLocation, NativeSetSummary> m = new TreeMap<>();
        setSummaries().forEach(s -> m.put(s.id(), s));
        return m;
    }

    public Map<ResourceLocation, NativeStructureSummary> structureSummaryMap() {
        Map<ResourceLocation, NativeStructureSummary> m = new TreeMap<>();
        structureSummaries().forEach(s -> m.put(s.id(), s));
        return m;
    }

    public MinecraftServer server() {
        return rt.server;
    }

    static Map<ResourceLocation, ResourceLocation> carriersOf(OverridesSnapshot snap) {
        Map<ResourceLocation, ResourceLocation> m = new HashMap<>();
        snap.substitutes().forEach((carrier, rule) -> m.put(rule.original(), carrier));
        return m;
    }
}
