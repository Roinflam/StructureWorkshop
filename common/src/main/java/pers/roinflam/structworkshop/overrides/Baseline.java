package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.worldgen.WorkshopPlacement;
import pers.roinflam.structworkshop.worldgen.WorkshopStructure;

/**
 * 开服那一刻的默认值。集和摆放走公开的 codec 编成 JSON 再取字段（概率、种子的访问器是 protected）；
 * 结构的设置不能走 codec（Forge 改过的 codec 编出来是修改器跑之前的），记 PlatformWorldgen.structureSettings 给的那个对象本身。
 */
public final class Baseline {
    private static final Logger LOGGER = LogUtils.getLogger();

    private Baseline() {
    }

    public static boolean ownSet(ResourceLocation id, StructureSet set) {
        return set.placement() instanceof WorkshopPlacement || id.equals(SwIds.id("workshop"));
    }

    public static boolean ownStructure(ResourceLocation id, Structure s) {
        return s instanceof WorkshopStructure && id.getNamespace().equals(SwIds.MODID);
    }

    public static BaselineData build(RegistryAccess access, @Nullable VanillaAccess va) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
        Registry<StructureSet> setReg = access.registryOrThrow(Registries.STRUCTURE_SET);
        Registry<Structure> structReg = access.registryOrThrow(Registries.STRUCTURE);

        Map<ResourceLocation, BaselineData.SetBase> sets = new LinkedHashMap<>();
        Map<ResourceLocation, List<ResourceLocation>> setsOf = new LinkedHashMap<>();
        for (Map.Entry<net.minecraft.resources.ResourceKey<StructureSet>, StructureSet> e : setReg.entrySet()) {
            ResourceLocation id = e.getKey().location();
            StructureSet set = e.getValue();
            if (ownSet(id, set)) {
                continue;
            }
            BaselineData.SetBase b = set(id, set, ops, va);
            sets.put(id, b);
            for (BaselineData.Member m : b.members()) {
                setsOf.computeIfAbsent(m.structure(), k -> new ArrayList<>()).add(id);
            }
        }

        Map<ResourceLocation, BaselineData.StructureBase> structures = new LinkedHashMap<>();
        for (Map.Entry<net.minecraft.resources.ResourceKey<Structure>, Structure> e : structReg.entrySet()) {
            ResourceLocation id = e.getKey().location();
            Structure s = e.getValue();
            if (ownStructure(id, s)) {
                continue;
            }
            ResourceLocation type = BuiltInRegistries.STRUCTURE_TYPE.getKey(s.type());
            ContentClass klass;
            try {
                klass = ContentClassifier.classify(s, access);
            } catch (RuntimeException ex) {
                klass = ContentClass.CODE;
            }
            structures.put(id, new BaselineData.StructureBase(id, type == null ? ResourceLocation.parse("unknown") : type,
                    PlatformWorldgen.get().structureSettings(s), klass, setsOf.getOrDefault(id, List.of())));
        }
        return new BaselineData(sets, structures);
    }

    static BaselineData.SetBase set(ResourceLocation id, StructureSet set, RegistryOps<JsonElement> ops,
                                    @Nullable VanillaAccess va) {
        StructurePlacement p = set.placement();
        JsonObject json = encode(p, ops, id);
        PlacementKind kind = kindOf(p, va);
        ResourceLocation type = BuiltInRegistries.STRUCTURE_PLACEMENT.getKey(p.type());
        int spacing = 0;
        int separation = 0;
        RandomSpreadType spread = RandomSpreadType.LINEAR;
        if (kind == PlacementKind.RANDOM_SPREAD || kind == PlacementKind.RANDOM_SPREAD_OWN) {
            spacing = intOf(json, "spacing", 0);
            separation = intOf(json, "separation", 0);
            if (kind == PlacementKind.RANDOM_SPREAD && va != null && p instanceof RandomSpreadStructurePlacement r) {
                // 原地可改的：读回走和写入同一条路
                try {
                    spacing = va.readSpacing(r);
                    separation = va.readSeparation(r);
                } catch (RuntimeException ignored) {
                    // 访问层不可用时整项功能停用，这里留 JSON 的值给界面看
                }
            }
            JsonElement st = json.get("spread_type");
            if (st != null && OverridePaths.isString(st) && st.getAsString().equals("triangular")) {
                spread = RandomSpreadType.TRIANGULAR;
            }
        } else if (kind == PlacementKind.OTHER) {
            spacing = intOf(json, "spacing", 0);
            separation = intOf(json, "separation", 0);
        }
        int salt = intOf(json, "salt", 0);
        float frequency = json.has("frequency") && OverridePaths.isNumber(json.get("frequency"))
                ? json.get("frequency").getAsFloat() : 1f;
        int ringDistance = 0, ringSpread = 0, ringCount = 0;
        if (kind == PlacementKind.RINGS) {
            ringDistance = intOf(json, "distance", 0);
            ringSpread = intOf(json, "spread", 0);
            ringCount = intOf(json, "count", 0);
        }
        ResourceLocation exclusionSet = null;
        int exclusionChunks = 0;
        JsonElement zone = json.get("exclusion_zone");
        if (zone != null && zone.isJsonObject()) {
            JsonElement other = zone.getAsJsonObject().get("other_set");
            if (other != null && OverridePaths.isString(other)) {
                exclusionSet = ResourceLocation.tryParse(other.getAsString());
            }
            exclusionChunks = intOf(zone.getAsJsonObject(), "chunk_count", 0);
        }
        List<BaselineData.Member> members = new ArrayList<>();
        for (StructureSet.StructureSelectionEntry m : set.structures()) {
            m.structure().unwrapKey().ifPresent(k -> members.add(new BaselineData.Member(k.location(), m.weight())));
        }
        return new BaselineData.SetBase(id, kind, type == null ? ResourceLocation.parse("unknown") : type, json, p, set,
                spacing, separation, spread, salt, frequency, ringDistance, ringSpread, ringCount, exclusionSet,
                exclusionChunks, members, set.structures());
    }

    public static PlacementKind kindOf(StructurePlacement p, @Nullable VanillaAccess va) {
        if (p instanceof ConcentricRingsStructurePlacement) {
            return PlacementKind.RINGS;
        }
        if (p instanceof RandomSpreadStructurePlacement) {
            boolean inPlace;
            try {
                inPlace = va != null && va.inPlaceSpacing(p);
            } catch (RuntimeException e) {
                inPlace = false;
            }
            return inPlace ? PlacementKind.RANDOM_SPREAD : PlacementKind.RANDOM_SPREAD_OWN;
        }
        return PlacementKind.OTHER;
    }

    public static JsonObject encode(StructurePlacement p, RegistryOps<JsonElement> ops, ResourceLocation forLog) {
        try {
            Optional<JsonElement> r = StructurePlacement.CODEC.encodeStart(ops, p)
                    .resultOrPartial(err -> LOGGER.warn("structworkshop: cannot encode placement of {}: {}", forLog, err));
            if (r.isPresent() && r.get().isJsonObject()) {
                return r.get().getAsJsonObject();
            }
        } catch (RuntimeException e) {
            LOGGER.warn("structworkshop: cannot encode placement of {}", forLog, e);
        }
        JsonObject o = new JsonObject();
        ResourceLocation type = BuiltInRegistries.STRUCTURE_PLACEMENT.getKey(p.type());
        if (type != null) {
            o.addProperty("type", type.toString());
        }
        return o;
    }

    static int intOf(JsonObject o, String k, int def) {
        JsonElement v = o.get(k);
        return v != null && OverridePaths.isNumber(v) ? v.getAsInt() : def;
    }
}
