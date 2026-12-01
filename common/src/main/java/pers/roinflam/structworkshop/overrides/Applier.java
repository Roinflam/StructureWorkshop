package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.overrides.EffectiveValues.Member;
import pers.roinflam.structworkshop.overrides.EffectiveValues.SetTarget;
import pers.roinflam.structworkshop.overrides.EffectiveValues.StructureTarget;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.StructureRecord;
import pers.roinflam.structworkshop.overrides.access.StructurifyCompat;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;

/**
 * 把有效值写进原版对象（17.5）。都在服务端主线程上跑。
 * 开服时世界还没建、没有读方，直接写；之后间距和间隔分三步写，每步隔 {@link #STEP_TICKS} tick。
 */
public final class Applier {
    private static final Logger LOGGER = LogUtils.getLogger();
    // 一次判定里读间距、读间隔之间停顿不会超过 1 秒，隔 20 tick 足够把跨两步的读排除掉
    public static final int STEP_TICKS = 20;
    private static final int FOREIGN_RESYNC_TICKS = 100;

    private final RegistryAccess access;
    private final VanillaAccess va;
    private final BaselineData base;
    private final Registry<StructureSet> setReg;
    private final Registry<Structure> structReg;
    private final Registry<Biome> biomeReg;
    private final RegistryOps<JsonElement> ops;
    private @Nullable LevelTables tables;
    private boolean reconcileEnabled = true;

    private boolean started;
    private boolean ringsScaled;
    private int foreignTicks;
    private final Map<ResourceLocation, SetTarget> applied = new HashMap<>();
    // 写过群系的结构（含承载结构）→ 写进去的 ID 列表
    private final Map<ResourceLocation, List<ResourceLocation>> appliedBiomes = new HashMap<>();
    private final Map<ResourceLocation, StructureSet> ownSets = new HashMap<>();
    // 自带摆放类型和其它摆放的间距只在开服时解进对象，运行中改了也还是这个值
    private final Map<ResourceLocation, int[]> spacingAtStart = new HashMap<>();
    private final Map<ResourceLocation, Integer> offsetAtStart = new HashMap<>();
    // 对账时读到的别的模组写的值：集ID|字段 → 值，恢复默认时写回它
    private final Map<String, Object> external = new HashMap<>();
    private final Map<ResourceLocation, Structure.StructureSettings> externalSettings = new HashMap<>();
    private final Map<ResourceLocation, List<String>> warnings = new LinkedHashMap<>();

    private final Map<RandomSpreadStructurePlacement, int[]> goals = new IdentityHashMap<>();
    private boolean restartSteps;
    private int phase;
    private int stepTicks;
    private int reconcileIn = -1;

    public Applier(RegistryAccess access, VanillaAccess va, BaselineData base) {
        this.access = access;
        this.va = va;
        this.base = base;
        this.setReg = access.registryOrThrow(Registries.STRUCTURE_SET);
        this.structReg = access.registryOrThrow(Registries.STRUCTURE);
        this.biomeReg = access.registryOrThrow(Registries.BIOME);
        this.ops = RegistryOps.create(JsonOps.INSTANCE, access);
    }

    public void setTables(@Nullable LevelTables t) {
        tables = t;
    }

    public void setReconcile(boolean v) {
        reconcileEnabled = v;
    }

    public boolean started() {
        return started;
    }

    public List<String> warnings(ResourceLocation id) {
        return warnings.getOrDefault(id, List.of());
    }

    public @Nullable SetTarget target(ResourceLocation setId) {
        return applied.get(setId);
    }

    /** 自带摆放类型 / 其它摆放的集开服时实际用上的间距、间隔；不是这两种或没记到返回 null。 */
    public @Nullable int[] spacingAtStart(ResourceLocation setId) {
        int[] v = spacingAtStart.get(setId);
        return v == null ? null : v.clone();
    }

    /** 网格摆放（JSON 里有 offset 的）开服时实际用上的 offset；没有返回 null。 */
    public @Nullable Integer offsetAtStart(ResourceLocation setId) {
        return offsetAtStart.get(setId);
    }

    /** 间距三步还没走完。 */
    public boolean stepping() {
        return !goals.isEmpty();
    }


    /** 开服时：建完基线之后、世界建出来之前，一次写完。 */
    public void applyAtStart(OverridesSnapshot snap) {
        applyAll(snap, true);
        started = true;
    }

    /** 运行中：改动表换了快照之后。 */
    public void applyRuntime(OverridesSnapshot snap) {
        if (!started) {
            return;
        }
        applyAll(snap, false);
    }

    private void applyAll(OverridesSnapshot snap, boolean atStart) {
        ringsScaled = snap.global().rings();
        Map<ResourceLocation, ResourceLocation> carrierOf = EffectiveValues.carriers(snap);
        boolean setsChanged = false;
        for (BaselineData.SetBase b : base.sets().values()) {
            SetTarget t = EffectiveValues.set(b, snap.sets().get(b.id()), snap, carrierOf);
            try {
                setsChanged |= applySet(b, t, atStart);
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: cannot apply changes to structure set {}", b.id(), e);
            }
        }
        boolean biomesChanged = false;
        for (BaselineData.StructureBase sb : base.structures().values()) {
            StructureRecord r = snap.structures().get(sb.id());
            StructureTarget t = EffectiveValues.structure(sb, r, carrierOf.containsKey(sb.id()), biomeReg,
                    w -> warn(sb.id(), w));
            try {
                biomesChanged |= applyStructure(sb, t);
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: cannot apply changes to structure {}", sb.id(), e);
            }
        }
        for (WorkshopStage stage : WorkshopStage.values()) {
            for (int i = 0; i < OverridesStore.SUBSTITUTES_PER_STAGE; i++) {
                ResourceLocation carrier = OverridesStore.carrierId(stage, i);
                SubRule rule = snap.substitutes().get(carrier);
                List<ResourceLocation> list = List.of();
                if (rule != null) {
                    BaselineData.StructureBase ob = base.structures().get(rule.original());
                    if (ob != null) {
                        list = EffectiveValues.groupOf(ob, snap.structures().get(rule.original()), biomeReg,
                                w -> warn(rule.original(), w));
                    }
                }
                biomesChanged |= applyCarrier(carrier, list);
            }
        }
        if (!atStart && tables != null && (setsChanged || biomesChanged)) {
            tables.refreshAll(snap, biomesChanged);
        }
        if (!atStart && tables != null && !setsChanged && !biomesChanged) {
            tables.refreshExclusions(snap);
        }
    }

    private void warn(ResourceLocation id, String w) {
        List<String> l = warnings.computeIfAbsent(id, k -> new ArrayList<>());
        if (!l.contains(w)) {
            l.add(w);
            LOGGER.warn("structworkshop: {}", w);
        }
    }

    /** 返回结构集对象换没换。 */
    private boolean applySet(BaselineData.SetBase b, SetTarget t, boolean atStart) {
        Optional<Holder.Reference<StructureSet>> oh = setReg.getHolder(ResourceKey.create(Registries.STRUCTURE_SET,
                b.id()));
        if (oh.isEmpty()) {
            return false;
        }
        Holder.Reference<StructureSet> holder = oh.get();
        SetTarget prev = applied.get(b.id());
        StructurePlacement current = holder.value().placement();
        StructurePlacement placement = current;

        if (atStart && t.placementJson() != null) {
            StructurePlacement decoded = decode(b, t.placementJson());
            if (decoded != null) {
                placement = decoded;
            }
        }
        if (atStart && (b.kind() == PlacementKind.RANDOM_SPREAD_OWN || b.kind() == PlacementKind.OTHER)) {
            JsonObject used = placement != current ? t.placementJson() : null;
            spacingAtStart.put(b.id(), new int[]{intOr(used, "spacing", b.spacing()),
                    intOr(used, "separation", b.separation())});
            if (OverridesStore.hasTopLevelInt(b, "offset")) {
                offsetAtStart.put(b.id(), intOr(used, "offset", b.placementJson().get("offset").getAsInt()));
            }
        }
        if (atStart && t.managedRings() && placement instanceof ConcentricRingsStructurePlacement rings) {
            va.setRings(rings, t.ringDistance(), t.ringSpread(), t.ringCount());
        }

        if (b.kind() == PlacementKind.RANDOM_SPREAD && placement instanceof RandomSpreadStructurePlacement rs) {
            Integer s = t.spacing(), p = t.separation();
            if (s == null && prev != null && prev.managedSpacing()) {
                s = (Integer) external.getOrDefault(b.id() + "|spacing", b.spacing());
                p = (Integer) external.getOrDefault(b.id() + "|separation", b.separation());
                if (p >= s) {
                    p = s - 1;
                }
            }
            if (s != null) {
                writeSpacing(rs, s, p, atStart);
            }
            RandomSpreadType spread = t.spread();
            if (spread == null && prev != null && prev.spread() != null) {
                spread = (RandomSpreadType) external.getOrDefault(b.id() + "|spread", b.spread());
            }
            if (spread != null && rs.spreadType() != spread) {
                va.setSpreadType(rs, spread);
            }
        }
        Integer salt = t.salt();
        if (salt == null && prev != null && prev.salt() != null) {
            salt = (Integer) external.getOrDefault(b.id() + "|salt", b.salt());
        }
        if (salt != null && va.readSalt(placement) != salt) {
            va.setSalt(placement, salt);
        }
        Float freq = t.frequency();
        if (freq == null && prev != null && prev.frequency() != null) {
            freq = (Float) external.getOrDefault(b.id() + "|frequency", b.frequency());
        }
        if (freq != null && va.readFrequency(placement) != freq) {
            va.setFrequency(placement, freq);
        }

        boolean swapped = false;
        boolean listChanged = prev == null ? t.members() != null : !Objects.equals(prev.members(), t.members());
        if (placement != current || listChanged) {
            StructureSet next;
            if (t.members() == null && placement == b.placement()) {
                next = b.original();
            } else {
                next = new StructureSet(entries(b, t.members()), placement);
            }
            if (next != holder.value() || next == b.original()) {
                StructureSet previousOwn = ownSets.get(b.id());
                va.swapSet(setReg, holder, next, previousOwn);
                if (next == b.original()) {
                    ownSets.remove(b.id());
                } else {
                    ownSets.put(b.id(), next);
                }
                swapped = true;
            }
        }
        StructurePlacement live = holder.value().placement();
        if (t.managedSpacing() || t.spread() != null || t.salt() != null || t.frequency() != null) {
            StructurifyCompat.detach(live);
        } else {
            StructurifyCompat.attach(live);
        }
        applied.put(b.id(), t);
        return swapped;
    }

    private static int intOr(@Nullable JsonObject o, String key, int def) {
        JsonElement e = o == null ? null : o.get(key);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsInt() : def;
    }

    // 按原列表的顺序重建；原列表里没有键的项（极少见）原样留着
    private List<StructureSet.StructureSelectionEntry> entries(BaselineData.SetBase b, @Nullable List<Member> members) {
        Map<ResourceLocation, Member> byId = new HashMap<>();
        if (members != null) {
            members.forEach(m -> byId.put(m.structure(), m));
        }
        List<StructureSet.StructureSelectionEntry> out = new ArrayList<>();
        for (StructureSet.StructureSelectionEntry e : b.entries()) {
            Optional<ResourceKey<Structure>> k = e.structure().unwrapKey();
            Member m = k.map(key -> byId.get(key.location())).orElse(null);
            if (m == null) {
                out.add(e);
                continue;
            }
            Holder<Structure> h = e.structure();
            if (m.carrier() != null) {
                Optional<Holder.Reference<Structure>> ch = structReg.getHolder(ResourceKey.create(Registries.STRUCTURE,
                        m.carrier()));
                if (ch.isPresent()) {
                    h = ch.get();
                }
            }
            StructureSet.StructureSelectionEntry entry = StructureSet.entry(h, Math.max(1, m.weight()));
            StructurifyCompat.detach(entry);
            out.add(entry);
        }
        return out;
    }

    private @Nullable StructurePlacement decode(BaselineData.SetBase b, JsonObject json) {
        Optional<StructurePlacement> r = StructurePlacement.CODEC.parse(ops, json)
                .resultOrPartial(err -> warn(b.id(), "placement of " + b.id() + " cannot be decoded, not applied: "
                        + err));
        if (r.isEmpty()) {
            return null;
        }
        if (r.get().type() != b.placement().type()) {
            warn(b.id(), "placement type of " + b.id() + " cannot be changed, not applied");
            return null;
        }
        return r.get();
    }

    private void writeSpacing(RandomSpreadStructurePlacement rs, int s, int p, boolean direct) {
        if (direct) {
            // 世界还没建，没有读方；先写间隔再写间距只是为了让中途的状态也合法
            if (p < va.readSpacing(rs)) {
                va.writeSeparation(rs, p);
                va.writeSpacing(rs, s);
            } else {
                va.writeSpacing(rs, s);
                va.writeSeparation(rs, p);
            }
            goals.remove(rs);
            return;
        }
        int[] g = goals.get(rs);
        if (g != null && g[0] == s && g[1] == p) {
            return;
        }
        if (g == null && va.readSpacing(rs) == s && va.readSeparation(rs) == p) {
            return;
        }
        goals.put(rs, new int[]{s, p});
        restartSteps = true;
    }

    private boolean applyStructure(BaselineData.StructureBase sb, StructureTarget t) {
        Structure s = structReg.get(sb.id());
        if (s == null) {
            return false;
        }
        List<ResourceLocation> prev = appliedBiomes.get(sb.id());
        if (t.biomes() == null) {
            if (prev != null) {
                va.restoreSettings(s, externalSettings.getOrDefault(sb.id(), sb.settings()));
                appliedBiomes.remove(sb.id());
                return true;
            }
            return false;
        }
        if (t.biomes().equals(prev)) {
            return false;
        }
        va.setBiomes(s, EffectiveValues.direct(t.biomes(), biomeReg));
        appliedBiomes.put(sb.id(), t.biomes());
        return true;
    }

    private boolean applyCarrier(ResourceLocation carrier, List<ResourceLocation> list) {
        Structure s = structReg.get(carrier);
        if (s == null) {
            return false;
        }
        List<ResourceLocation> prev = appliedBiomes.getOrDefault(carrier, List.of());
        if (list.equals(prev)) {
            return false;
        }
        va.setBiomes(s, EffectiveValues.direct(list, biomeReg));
        if (list.isEmpty()) {
            appliedBiomes.remove(carrier);
        } else {
            appliedBiomes.put(carrier, list);
        }
        return true;
    }


    /** 服务端每 tick 末尾。 */
    public void tick() {
        if (reconcileIn > 0 && --reconcileIn == 0) {
            reconcile();
        }
        if (++foreignTicks >= FOREIGN_RESYNC_TICKS) {
            foreignTicks = 0;
            StructurifyCompat.resync();
        }
        if (goals.isEmpty()) {
            return;
        }
        if (restartSteps) {
            // 中途来了新的目标：按最新的从第 1 步重走，每一步对所有集做完再进下一步
            for (Map.Entry<RandomSpreadStructurePlacement, int[]> e : goals.entrySet()) {
                int cur = va.readSeparation(e.getKey());
                va.writeSeparation(e.getKey(), Math.min(cur, e.getValue()[1]));
            }
            restartSteps = false;
            phase = 1;
            stepTicks = 0;
            return;
        }
        if (++stepTicks < STEP_TICKS) {
            return;
        }
        stepTicks = 0;
        if (phase == 1) {
            goals.forEach((rs, g) -> va.writeSpacing(rs, g[0]));
            phase = 2;
        } else {
            goals.forEach((rs, g) -> va.writeSeparation(rs, g[1]));
            goals.clear();
            phase = 0;
        }
    }


    /** 世界加载后延到下一个 tick 再对账：插件建世界时别的模组挂在出生区域上的改动会再跑一遍。 */
    public void scheduleReconcile() {
        reconcileIn = 1;
    }

    /** 把有改动记录的字段读回来比；被别的模组改掉的记成外部默认，再改回结构工坊的值。没改过的字段从来不碰。 */
    public void reconcile() {
        if (!reconcileEnabled || !started) {
            return;
        }
        for (Map.Entry<ResourceLocation, SetTarget> e : applied.entrySet()) {
            ResourceLocation id = e.getKey();
            SetTarget t = e.getValue();
            Optional<Holder.Reference<StructureSet>> oh = setReg.getHolder(ResourceKey.create(Registries.STRUCTURE_SET,
                    id));
            if (oh.isEmpty()) {
                continue;
            }
            StructurePlacement p = oh.get().value().placement();
            if (t.managedSpacing() && p instanceof RandomSpreadStructurePlacement rs && !goals.containsKey(rs)) {
                int s = va.readSpacing(rs), sep = va.readSeparation(rs);
                if (s != t.spacing() || sep != t.separation()) {
                    external.put(id + "|spacing", s);
                    external.put(id + "|separation", sep);
                    LOGGER.info("structworkshop: spacing of {} was changed to {}/{} by another mod, changed back to "
                            + "{}/{} per Structure Workshop settings", id, s, sep, t.spacing(), t.separation());
                    writeSpacing(rs, t.spacing(), t.separation(), false);
                }
            }
            if (t.spread() != null && p instanceof RandomSpreadStructurePlacement rs && rs.spreadType() != t.spread()) {
                external.put(id + "|spread", rs.spreadType());
                LOGGER.info("structworkshop: spread type of {} was changed to {} by another mod, changed back to {}",
                        id, rs.spreadType().getSerializedName(), t.spread().getSerializedName());
                va.setSpreadType(rs, t.spread());
            }
            if (t.salt() != null) {
                int salt = va.readSalt(p);
                if (salt != t.salt()) {
                    external.put(id + "|salt", salt);
                    LOGGER.info("structworkshop: salt of {} was changed to {} by another mod, changed back to {}",
                            id, salt, t.salt());
                    va.setSalt(p, t.salt());
                }
            }
            if (t.frequency() != null) {
                float f = va.readFrequency(p);
                if (f != t.frequency()) {
                    external.put(id + "|frequency", f);
                    LOGGER.info("structworkshop: frequency of {} was changed to {} by another mod, changed back to {} "
                            + "per Structure Workshop settings", id, f, t.frequency());
                    va.setFrequency(p, t.frequency());
                }
            }
        }
        for (Map.Entry<ResourceLocation, List<ResourceLocation>> e : appliedBiomes.entrySet()) {
            Structure s = structReg.get(e.getKey());
            if (s == null) {
                continue;
            }
            List<ResourceLocation> now = new ArrayList<>();
            PlatformWorldgen.get().structureSettings(s).biomes()
                    .forEach(h -> h.unwrapKey().ifPresent(k -> now.add(k.location())));
            if (!now.equals(e.getValue())) {
                if (base.structures().containsKey(e.getKey())) {
                    externalSettings.put(e.getKey(), PlatformWorldgen.get().structureSettings(s));
                }
                LOGGER.info("structworkshop: biomes of {} were changed by another mod, changed back per Structure "
                        + "Workshop settings", e.getKey());
                va.setBiomes(s, EffectiveValues.direct(e.getValue(), biomeReg));
            }
        }
    }


    /** 运行中改了哪些路径要等重启（17.3、18.4、18.5）。 */
    public boolean restart(NativeKind kind, ResourceLocation id, String path) {
        if (OverridePaths.restart(kind, path)) {
            return true;
        }
        switch (kind) {
            case SET -> {
                BaselineData.SetBase b = base.sets().get(id);
                if (b != null && b.kind() == PlacementKind.RANDOM_SPREAD_OWN) {
                    return path.equals("spacing") || path.equals("separation") || path.equals("scale")
                            || path.equals("spread");
                }
                if (b != null && b.kind() == PlacementKind.OTHER) {
                    return path.equals("spacing") || path.equals("separation") || path.equals("scale");
                }
                if (b != null && b.kind() == PlacementKind.RINGS) {
                    return path.equals("scale");
                }
            }
            case GLOBAL -> {
                if (path.equals("spacing.scale")) {
                    return base.sets().values().stream().anyMatch(b -> b.kind() == PlacementKind.RANDOM_SPREAD_OWN
                            || (b.kind() == PlacementKind.OTHER && OverridesStore.hasTopLevelInt(b, "spacing"))
                            || (ringsScaled && b.kind() == PlacementKind.RINGS));
                }
            }
            case STRUCTURE -> {
                if (path.equals("enabled") || path.startsWith("biomes.") || path.equals("replacedBy")) {
                    return inRingsSetOutsideTables(id);
                }
            }
            default -> {
            }
        }
        return false;
    }

    // 开服时没进任何世界列表的环形集，运行中补不进去（环形位置只在建世界时算一次）
    private boolean inRingsSetOutsideTables(ResourceLocation structure) {
        BaselineData.StructureBase sb = base.structures().get(structure);
        if (sb == null || tables == null) {
            return false;
        }
        for (ResourceLocation set : sb.sets()) {
            BaselineData.SetBase b = base.sets().get(set);
            if (b != null && b.kind() == PlacementKind.RINGS && !tables.inAnyBase(set)) {
                return true;
            }
        }
        return false;
    }

    /** 关服、换世界前：清自己的状态（对象本身随注册表一起扔掉）。 */
    public void clear() {
        goals.clear();
        applied.clear();
        appliedBiomes.clear();
        ownSets.clear();
        spacingAtStart.clear();
        offsetAtStart.clear();
        external.clear();
        externalSettings.clear();
        warnings.clear();
        StructurifyCompat.clear();
        started = false;
    }

    RegistryAccess access() {
        return access;
    }
}
