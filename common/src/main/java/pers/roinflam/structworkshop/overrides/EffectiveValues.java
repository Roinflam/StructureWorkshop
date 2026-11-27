package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.BiomeMode;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Global;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.SetRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.StructureRecord;

/**
 * 基线 + 改动快照 → 每个对象该是什么值（17.5、18.2）。只算不写。
 * 目标里 null 的字段表示「这一项结构工坊不管」：没有改动记录的字段从来不碰。
 */
public final class EffectiveValues {
    public static final int MAX_SPACING = 4096;

    private EffectiveValues() {
    }

    public static int scaledSpacing(int s, float k) {
        return clamp(Math.round(s * k), 1, MAX_SPACING);
    }

    public static int scaledSeparation(int p, float k, int scaledSpacing) {
        return clamp(Math.round(p * k), 0, scaledSpacing - 1);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** 一个结构集的有效值。members 为 null 表示列表和基线一样（不换结构集对象）。 */
    public record SetTarget(ResourceLocation id, PlacementKind kind,
                            @Nullable Integer spacing, @Nullable Integer separation,
                            @Nullable RandomSpreadType spread, @Nullable Integer salt, @Nullable Float frequency,
                            @Nullable Integer ringDistance, @Nullable Integer ringSpread, @Nullable Integer ringCount,
                            @Nullable JsonObject placementJson, @Nullable List<Member> members) {
        public boolean managedSpacing() {
            return spacing != null;
        }

        public boolean managedRings() {
            return ringDistance != null;
        }
    }

    /** 列表里的一项；carrier 不为 null 时这一项换成承载结构。 */
    public record Member(ResourceLocation structure, @Nullable ResourceLocation carrier, int weight) {
    }

    /** 一个结构的有效群系。biomes 为 null 表示回到基线的设置对象。 */
    public record StructureTarget(ResourceLocation id, @Nullable List<ResourceLocation> biomes, boolean viaGroup) {
    }

    public static float scaleFor(BaselineData.SetBase b, @Nullable SetRecord r, Global g) {
        return r != null && r.scale() != null ? r.scale() : g.scale();
    }

    public static SetTarget set(BaselineData.SetBase b, @Nullable SetRecord r, OverridesSnapshot snap,
                                Map<ResourceLocation, ResourceLocation> carrierOf) {
        Global g = snap.global();
        float k = scaleFor(b, r, g);
        Integer spacing = null, separation = null;
        RandomSpreadType spread = null;
        Integer salt = r == null ? null : r.salt();
        Float frequency = r == null ? null : r.frequency();
        Integer ringD = null, ringS = null, ringC = null;
        JsonObject json = null;

        boolean random = b.kind() == PlacementKind.RANDOM_SPREAD || b.kind() == PlacementKind.RANDOM_SPREAD_OWN;
        boolean otherSpacing = b.kind() == PlacementKind.OTHER && OverridesStore.hasTopLevelInt(b, "spacing");
        boolean spacingTouched = r != null && (r.spacing() != null || r.separation() != null);
        if ((random || otherSpacing) && (spacingTouched || k != 1f)) {
            int s = r != null && r.spacing() != null ? r.spacing() : b.spacing();
            int p = r != null && r.separation() != null ? r.separation() : b.separation();
            int s2 = scaledSpacing(s, k);
            spacing = s2;
            separation = scaledSeparation(p, k, s2);
        }
        if (random && r != null && r.spread() != null) {
            spread = r.spread();
        }
        if (b.kind() == PlacementKind.RINGS) {
            OverridesSnapshot.Rings rr = r == null ? null : r.rings();
            boolean scaleRings = g.rings() && k != 1f;
            if (rr != null || scaleRings) {
                int d = rr != null && rr.distance() != null ? rr.distance() : b.ringDistance();
                ringD = scaleRings ? clamp(Math.round(d * k), 0, 1023) : d;
                ringS = rr != null && rr.spread() != null ? rr.spread() : b.ringSpread();
                ringC = rr != null && rr.count() != null ? rr.count() : b.ringCount();
            }
        }
        if (b.kind() == PlacementKind.RANDOM_SPREAD_OWN || b.kind() == PlacementKind.OTHER) {
            boolean hasJson = r != null && r.placement() != null;
            boolean ownSpread = b.kind() == PlacementKind.RANDOM_SPREAD_OWN && spread != null;
            if (hasJson || spacing != null || ownSpread) {
                json = (hasJson ? r.placement() : b.placementJson()).deepCopy();
                if (spacing != null && b.kind() == PlacementKind.OTHER) {
                    // 别的模组的网格摆放（structure_gel 的 grid_placement）没有 separation，随机偏移是 offset，
                    // 只乘 spacing 的话格子变大、偏移不变，分布会变得过于规整
                    json.addProperty("spacing", spacing);
                    if (OverridesStore.hasTopLevelInt(json, "offset")) {
                        int off = json.get("offset").getAsInt();
                        json.addProperty("offset", clamp(Math.round(off * k), 0, spacing));
                    }
                    if (OverridesStore.hasTopLevelInt(json, "separation")) {
                        json.addProperty("separation", separation);
                    }
                } else if (spacing != null) {
                    json.addProperty("spacing", spacing);
                    json.addProperty("separation", separation);
                }
                if (ownSpread) {
                    json.addProperty("spread_type", spread.getSerializedName());
                }
            }
            spread = null;
            // 这两种的间距在 JSON 里，开服时解出新对象；原地写基类字段对它们没用
            spacing = null;
            separation = null;
        }

        // 集里全关了：概率当 0，别的集的排除区不再躲着它；被整座顶替的算开着
        boolean allOff = !b.members().isEmpty();
        for (BaselineData.Member m : b.members()) {
            StructureRecord sr = snap.structures().get(m.structure());
            boolean off = sr != null && Boolean.FALSE.equals(sr.enabled());
            if (!off || carrierOf.containsKey(m.structure())) {
                allOff = false;
                break;
            }
        }
        if (allOff) {
            frequency = 0f;
        } else if (b.kind() == PlacementKind.OTHER && !otherSpacing && g.approximate() && k > 1f) {
            float f = frequency != null ? frequency : b.frequency();
            frequency = OverridePaths.roundFrequency(f / (k * k));
        }

        List<Member> members = null;
        boolean changed = false;
        List<Member> list = new ArrayList<>(b.members().size());
        for (BaselineData.Member m : b.members()) {
            Integer w = r == null ? null : r.weights().get(m.structure());
            ResourceLocation carrier = carrierOf.get(m.structure());
            int weight = Math.max(1, w != null ? w : m.weight());
            if (weight != m.weight() || carrier != null) {
                changed = true;
            }
            list.add(new Member(m.structure(), carrier, weight));
        }
        if (changed) {
            members = List.copyOf(list);
        }
        return new SetTarget(b.id(), b.kind(), spacing, separation, spread, salt, frequency, ringD, ringS, ringC,
                json, members);
    }

    /**
     * 结构的有效群系，展开成 ID 列表（直接列表，不受 /reload 重绑标签影响）。
     * 没有群系改动、没关、没被顶替时返回 null：用基线的设置对象原样。
     */
    public static StructureTarget structure(BaselineData.StructureBase b, @Nullable StructureRecord r,
                                            boolean replaced, Registry<Biome> biomes, Consumer<String> warn) {
        boolean off = r != null && Boolean.FALSE.equals(r.enabled());
        if (off || replaced) {
            return new StructureTarget(b.id(), List.of(), false);
        }
        if (r == null || r.biomes() == null || r.biomes().isDefault()) {
            return new StructureTarget(b.id(), null, false);
        }
        return new StructureTarget(b.id(), groupOf(b, r, biomes, warn), true);
    }

    /** 「改动后的群系」G 展开成的 ID 列表；没有群系改动就是基线群系现在的内容。 */
    public static List<ResourceLocation> groupOf(BaselineData.StructureBase b, @Nullable StructureRecord r,
                                                 Registry<Biome> biomes, Consumer<String> warn) {
        Set<ResourceLocation> out = new LinkedHashSet<>();
        boolean replace = r != null && r.biomes() != null && r.biomes().mode() == BiomeMode.REPLACE;
        if (!replace) {
            for (Holder<Biome> h : b.settings().biomes()) {
                h.unwrapKey().ifPresent(k -> out.add(k.location()));
            }
        }
        if (r != null && r.biomes() != null) {
            out.addAll(expand(r.biomes().add(), biomes, warn, b.id()));
            if (!replace) {
                out.removeAll(expand(r.biomes().remove(), biomes, warn, b.id()));
            }
        }
        return List.copyOf(out);
    }

    public static List<ResourceLocation> expand(List<String> items, Registry<Biome> biomes, Consumer<String> warn,
                                                ResourceLocation forLog) {
        Set<ResourceLocation> out = new LinkedHashSet<>();
        for (String s : items) {
            if (s.startsWith("#")) {
                ResourceLocation tag = ResourceLocation.tryParse(s.substring(1));
                Optional<HolderSet.Named<Biome>> set = tag == null ? Optional.empty()
                        : biomes.getTag(TagKey.create(Registries.BIOME, tag));
                if (set.isEmpty()) {
                    warn.accept(forLog + ": unknown biome tag " + s + " dropped");
                    continue;
                }
                for (Holder<Biome> h : set.get()) {
                    h.unwrapKey().ifPresent(k -> out.add(k.location()));
                }
            } else {
                ResourceLocation id = ResourceLocation.tryParse(s);
                if (id == null || biomes.getHolder(ResourceKey.create(Registries.BIOME, id)).isEmpty()) {
                    warn.accept(forLog + ": unknown biome " + s + " dropped");
                    continue;
                }
                out.add(id);
            }
        }
        return List.copyOf(out);
    }

    public static HolderSet<Biome> direct(List<ResourceLocation> ids, Registry<Biome> biomes) {
        List<Holder<Biome>> hs = new ArrayList<>(ids.size());
        for (ResourceLocation id : ids) {
            biomes.getHolder(ResourceKey.create(Registries.BIOME, id)).ifPresent(hs::add);
        }
        return HolderSet.direct(hs);
    }

    /** 被整座顶替的原结构 → 它的承载结构。 */
    public static Map<ResourceLocation, ResourceLocation> carriers(OverridesSnapshot snap) {
        Map<ResourceLocation, ResourceLocation> m = new LinkedHashMap<>();
        snap.substitutes().forEach((carrier, rule) -> m.put(rule.original(), carrier));
        return m;
    }
}
