package pers.roinflam.structworkshop.terrainfit;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * 管哪些结构的不可变快照（DESIGN 19.4 第 3～10 条按结构判好；总开关、维度、单设在生成时看）。
 * 只在主线程建，生成线程读 volatile 引用。
 */
public final class FitRules {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final TagKey<Structure> SKIP_TAG =
            TagKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "terrain_fit_skip"));
    public static final TagKey<Structure> STABLE_BOX_TAG =
            TagKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "terrain_fit_stable_box"));

    private static final Set<GenerationStep.Decoration> UNDERGROUND = Set.of(
            GenerationStep.Decoration.UNDERGROUND_STRUCTURES, GenerationStep.Decoration.UNDERGROUND_DECORATION,
            GenerationStep.Decoration.STRONGHOLDS, GenerationStep.Decoration.UNDERGROUND_ORES);

    public record Verdict(@Nullable ResourceLocation id, FitReason reason, boolean stableBox) {
        static final Verdict UNKNOWN = new Verdict(null, FitReason.NO_ID, false);
    }

    public record Settings(boolean enabled, List<String> dimensionBlacklist, List<String> include,
                           List<String> exclude, FitParams params, boolean logStats) {
        public static Settings defaults() {
            return new Settings(true, TerrainFitConfig.DEFAULT_DIMENSION_BLACKLIST, List.of(), List.of(),
                    FitParams.DEFAULT, false);
        }

        public static Settings fromConfig() {
            FitParams p = new FitParams(
                    TerrainFitConfig.read(TerrainFitConfig.SKIRT_WIDTH, FitParams.DEFAULT.skirtWidth()),
                    TerrainFitConfig.read(TerrainFitConfig.MAX_DEPTH, FitParams.DEFAULT.maxDepth()),
                    TerrainFitConfig.read(TerrainFitConfig.WATER_MAX_DEPTH, FitParams.DEFAULT.waterMax()),
                    TerrainFitConfig.read(TerrainFitConfig.CUT_ENABLED, TerrainFitConfig.CUT_DEFAULT),
                    TerrainFitConfig.read(TerrainFitConfig.CUT_WIDTH, FitParams.DEFAULT.cutWidth()),
                    TerrainFitConfig.read(TerrainFitConfig.CUT_MAX_DEPTH, FitParams.DEFAULT.cutDepth()));
            return new Settings(TerrainFitConfig.read(TerrainFitConfig.ENABLED, true),
                    TerrainFitConfig.readList(TerrainFitConfig.DIMENSION_BLACKLIST,
                            TerrainFitConfig.DEFAULT_DIMENSION_BLACKLIST),
                    TerrainFitConfig.readList(TerrainFitConfig.INCLUDE, List.of()),
                    TerrainFitConfig.readList(TerrainFitConfig.EXCLUDE, List.of()),
                    p, TerrainFitConfig.read(TerrainFitConfig.LOG_STATS, false));
        }
    }

    @Nullable
    private static volatile FitRules current;

    private final boolean enabled;
    private final Set<ResourceKey<Level>> dimensionOff;
    private final FitParams params;
    private final boolean logStats;
    private final Map<Structure, Verdict> verdicts;

    private FitRules(Settings s, Set<ResourceKey<Level>> dimensionOff, Map<Structure, Verdict> verdicts) {
        this.enabled = s.enabled();
        this.dimensionOff = dimensionOff;
        this.params = s.params();
        this.logStats = s.logStats();
        this.verdicts = verdicts;
    }

    /** 整个埋进地里的形态，不补土。1.21 起多了 ENCAPSULATE（试炼密室），找平时和 BURY 同算。 */
    public static boolean buried(TerrainAdjustment a) {
        return a == TerrainAdjustment.BURY || a == TerrainAdjustment.ENCAPSULATE;
    }

    @Nullable
    public static FitRules current() {
        return current;
    }

    public static void rebuild(MinecraftServer server) {
        List<String> warnings = new ArrayList<>();
        current = build(server.registryAccess(), Settings.fromConfig(), warnings::add);
        if (!warnings.isEmpty()) {
            LOGGER.warn("Terrain fitting config: ignored {}", String.join("; ", warnings));
        }
    }

    public static void clear() {
        current = null;
    }

    public static FitRules build(RegistryAccess access, Settings s, Consumer<String> warn) {
        Set<ResourceKey<Level>> dims = new HashSet<>();
        for (String d : s.dimensionBlacklist()) {
            ResourceLocation id = ResourceLocation.tryParse(d.trim());
            if (id == null) {
                warn.accept("dimensionBlacklist entry \"" + d + "\"");
            } else {
                dims.add(ResourceKey.create(Registries.DIMENSION, id));
            }
        }
        Registry<Structure> reg = access.registryOrThrow(Registries.STRUCTURE);
        Matcher exclude = Matcher.parse(reg, s.exclude(), "exclude", warn);
        Matcher include = Matcher.parse(reg, s.include(), "include", warn);
        Map<Structure, Verdict> map = new IdentityHashMap<>();
        reg.holders().forEach(h -> {
            ResourceLocation id = h.key().location();
            map.put(h.value(), new Verdict(id, judge(h, id, include, exclude), h.is(STABLE_BOX_TAG)));
        });
        return new FitRules(s, Set.copyOf(dims), map);
    }

    private static FitReason judge(Holder<Structure> h, ResourceLocation id, Matcher include, Matcher exclude) {
        if (id.getNamespace().equals(SwIds.MODID)) {
            return FitReason.OWN;
        }
        if (exclude.matches(h, id)) {
            return FitReason.EXCLUDED;
        }
        if (include.matches(h, id)) {
            return FitReason.INCLUDED;
        }
        if (h.is(SKIP_TAG)) {
            return FitReason.SKIP_TAG;
        }
        Structure s = h.value();
        if (buried(s.terrainAdaptation())) {
            return FitReason.BURY;
        }
        // 排除法：甜蜜魔法的地表房子在 raw_generation、铁魔法的城堡在 fluid_springs，只收地表那一步会漏
        if (UNDERGROUND.contains(s.step())) {
            return FitReason.UNDERGROUND_STEP;
        }
        return FitReason.DEFAULT_ON;
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean dimensionOff(ResourceKey<Level> dim) {
        return dimensionOff.contains(dim);
    }

    public FitParams params() {
        return params;
    }

    public boolean logStats() {
        return logStats;
    }

    /** 第 3、5～10 条的结论，不看总开关、维度和单设。 */
    public Verdict verdict(Structure s) {
        Verdict v = verdicts.get(s);
        return v == null ? Verdict.UNKNOWN : v;
    }

    /** 加上单设之后的结论（生成时用）。 */
    public FitReason resolve(Verdict v) {
        if (v.id() == null || v.reason() == FitReason.OWN) {
            return v.reason();
        }
        return switch (FitHooks.overrides.apply(v.id())) {
            case ON -> FitReason.FORCED_ON;
            case OFF -> FitReason.FORCED_OFF;
            default -> v.reason();
        };
    }

    record Matcher(Set<ResourceLocation> ids, Set<String> namespaces, List<TagKey<Structure>> tags) {
        static Matcher parse(Registry<Structure> reg, List<String> raw, String key, Consumer<String> warn) {
            Set<ResourceLocation> ids = new HashSet<>();
            Set<String> ns = new HashSet<>();
            List<TagKey<Structure>> tags = new ArrayList<>();
            for (String r : raw) {
                String e = r.trim();
                if (e.startsWith("#")) {
                    ResourceLocation id = ResourceLocation.tryParse(e.substring(1));
                    TagKey<Structure> tag = id == null ? null : TagKey.create(Registries.STRUCTURE, id);
                    if (tag == null || reg.getTag(tag).isEmpty()) {
                        warn.accept(key + " entry \"" + r + "\" (unknown tag)");
                    } else {
                        tags.add(tag);
                    }
                } else if (e.endsWith(":*")) {
                    String n = e.substring(0, e.length() - 2);
                    if (!validNamespace(n) || n.isEmpty()) {
                        warn.accept(key + " entry \"" + r + "\"");
                    } else {
                        ns.add(n);
                    }
                } else {
                    ResourceLocation id = e.contains(":") ? ResourceLocation.tryParse(e) : null;
                    if (id == null) {
                        warn.accept(key + " entry \"" + r + "\"");
                    } else {
                        ids.add(id);
                    }
                }
            }
            return new Matcher(Set.copyOf(ids), Set.copyOf(ns), List.copyOf(tags));
        }

        boolean matches(Holder<Structure> h, ResourceLocation id) {
            if (ids.contains(id) || namespaces.contains(id.getNamespace())) {
                return true;
            }
            for (TagKey<Structure> t : tags) {
                if (h.is(t)) {
                    return true;
                }
            }
            return false;
        }
    }

    // 原版 1.20.1 的 ResourceLocation.isValidNamespace 是私有的，照它的字符集写一份
    private static boolean validNamespace(String n) {
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (!(c == '_' || c == '-' || c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '.')) {
                return false;
            }
        }
        return true;
    }
}
