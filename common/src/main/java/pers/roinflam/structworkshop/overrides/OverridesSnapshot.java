package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import pers.roinflam.structworkshop.data.FitChoice;

/**
 * overrides.json 在内存里的样子，整体不可变，任何线程都能读。记录里的 null 表示这一项没改，按基线走。
 * substitutes 不落盘，是按 replacedBy 和 carriers 现算出来的，键是承载结构 ID（只含眼下生效的）。
 * carriers 落盘：原结构 → 分给它的承载结构 ID，分了就不变，关掉的顶替也占着号。
 */
public record OverridesSnapshot(long revision, Global global,
                                Map<ResourceLocation, SetRecord> sets,
                                Map<ResourceLocation, StructureRecord> structures,
                                Map<ResourceLocation, TemplateRecord> templates,
                                Map<ResourceLocation, PoolRecord> pools,
                                Map<ResourceLocation, SubRule> substitutes,
                                Map<ResourceLocation, ResourceLocation> carriers) {
    public static final OverridesSnapshot EMPTY = new OverridesSnapshot(0L, Global.DEFAULT, Map.of(), Map.of(),
            Map.of(), Map.of(), Map.of());

    public OverridesSnapshot {
        global = global == null ? Global.DEFAULT : global;
        sets = Map.copyOf(sets);
        structures = Map.copyOf(structures);
        templates = Map.copyOf(templates);
        pools = Map.copyOf(pools);
        substitutes = Map.copyOf(substitutes);
        carriers = Map.copyOf(carriers);
    }

    public OverridesSnapshot(long revision, Global global, Map<ResourceLocation, SetRecord> sets,
                             Map<ResourceLocation, StructureRecord> structures,
                             Map<ResourceLocation, TemplateRecord> templates, Map<ResourceLocation, PoolRecord> pools,
                             Map<ResourceLocation, SubRule> substitutes) {
        this(revision, global, sets, structures, templates, pools, substitutes, Map.of());
    }

    public FitChoice terrainFit(ResourceLocation structure) {
        StructureRecord r = structures.get(structure);
        return r == null ? FitChoice.DEFAULT : r.terrainFit();
    }

    public float setScale(ResourceLocation set) {
        SetRecord r = sets.get(set);
        return r != null && r.scale() != null ? r.scale() : global.scale();
    }

    public float ownScale(float entryScale) {
        return entryScale >= 0 ? entryScale : (global.own() ? global.scale() : 1f);
    }

    public @Nullable SubRule substitute(ResourceLocation carrier) {
        return substitutes.get(carrier);
    }

    public record Global(float scale, boolean own, boolean rings, boolean approximate) {
        public static final Global DEFAULT = new Global(1f, true, false, false);
    }

    public record SetRecord(@Nullable Integer spacing, @Nullable Integer separation, @Nullable RandomSpreadType spread,
                            @Nullable Integer salt, @Nullable Float frequency, @Nullable Float scale,
                            Map<ResourceLocation, Integer> weights, @Nullable Rings rings,
                            @Nullable JsonObject placement) {
        public static final SetRecord EMPTY = new SetRecord(null, null, null, null, null, null, Map.of(), null, null);

        public SetRecord {
            weights = Map.copyOf(weights);
            if (rings != null && rings.isEmpty()) {
                rings = null;
            }
            placement = placement == null ? null : placement.deepCopy();
        }

        public boolean isEmpty() {
            return spacing == null && separation == null && spread == null && salt == null && frequency == null
                    && scale == null && weights.isEmpty() && rings == null && placement == null;
        }
    }

    public record Rings(@Nullable Integer distance, @Nullable Integer spread, @Nullable Integer count) {
        public boolean isEmpty() {
            return distance == null && spread == null && count == null;
        }
    }

    public record StructureRecord(@Nullable Boolean enabled, @Nullable Biomes biomes,
                                  List<ResourceLocation> dimensionsExclude, FitChoice terrainFit,
                                  @Nullable String replacedBy) {
        public static final StructureRecord EMPTY = new StructureRecord(null, null, List.of(), FitChoice.DEFAULT, null);

        public StructureRecord {
            dimensionsExclude = List.copyOf(dimensionsExclude);
            terrainFit = terrainFit == null ? FitChoice.DEFAULT : terrainFit;
        }

        public boolean isEmpty() {
            return enabled == null && biomes == null && dimensionsExclude.isEmpty()
                    && terrainFit == FitChoice.DEFAULT && replacedBy == null;
        }
    }

    public record Biomes(BiomeMode mode, List<String> add, List<String> remove) {
        public Biomes {
            mode = mode == null ? BiomeMode.ADJUST : mode;
            add = List.copyOf(add);
            remove = List.copyOf(remove);
        }

        /** adjust 且两张表都空，等于没改。 */
        public boolean isDefault() {
            return mode == BiomeMode.ADJUST && add.isEmpty() && remove.isEmpty();
        }
    }

    public enum BiomeMode implements StringRepresentable {
        ADJUST, REPLACE;

        public static final Codec<BiomeMode> CODEC = StringRepresentable.fromEnum(BiomeMode::values);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record TemplateRecord(String entry, String hash) {
    }

    public record PoolRecord(Map<ResourceLocation, Integer> weights, List<ResourceLocation> remove,
                             List<PoolAdd> add) {
        public static final PoolRecord EMPTY = new PoolRecord(Map.of(), List.of(), List.of());

        public PoolRecord {
            weights = Map.copyOf(weights);
            remove = List.copyOf(remove);
            add = List.copyOf(add);
        }

        public boolean isEmpty() {
            return weights.isEmpty() && remove.isEmpty() && add.isEmpty();
        }
    }

    public record PoolAdd(ResourceLocation template, ResourceLocation like, int weight) {
    }
}
