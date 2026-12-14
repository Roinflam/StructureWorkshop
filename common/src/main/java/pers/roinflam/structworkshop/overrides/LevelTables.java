package pers.roinflam.structworkshop.overrides;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.StructureRecord;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;

// 只在主线程上整张换新，旧表不动，生成线程读到的要么旧要么新。
// 「可能出现的集」只加不减：运行中群系放宽了就补上新交上的集（跳过环形摆放），部分排除的集换成不进注册表的 Holder。
public final class LevelTables {
    private static final Logger LOGGER = LoggerFactory.getLogger("structworkshop");
    private final VanillaAccess va;
    private final VanillaAccess.Check check;
    private final Registry<StructureSet> setReg;

    private static final class LevelState {
        final ResourceLocation dim;
        final ChunkGeneratorStructureState state;
        final BiomeSource biomes;
        final List<Holder<StructureSet>> base;
        final Map<Holder<StructureSet>, ResourceLocation> ids = new IdentityHashMap<>();
        Map<ResourceLocation, Set<ResourceLocation>> excluded = Map.of();
        boolean touched;

        LevelState(ResourceLocation dim, ChunkGeneratorStructureState state, BiomeSource biomes,
                   List<Holder<StructureSet>> base) {
            this.dim = dim;
            this.state = state;
            this.biomes = biomes;
            this.base = new ArrayList<>(base);
        }
    }

    private final Map<ChunkGeneratorStructureState, LevelState> levels = new LinkedHashMap<>();
    private final Map<ChunkGeneratorStructureState, ServerLevel> serverLevels = new HashMap<>();
    private @Nullable MinecraftServer server;
    private final Set<ResourceLocation> takenOver = new LinkedHashSet<>();

    public LevelTables(VanillaAccess va, VanillaAccess.Check check, Registry<StructureSet> setReg) {
        this.va = va;
        this.check = check;
        this.setReg = setReg;
    }

    public boolean usable() {
        return check.dimensionExclude();
    }

    // 摆放参数由别的模组接管的集（Create: Structures Arise、带 injectSpigot 的混合端）：世界列表里放的是没有键的新集对象，摆放对象也换了，
    // 注册表里那个集的摆放和权重改了也到不了生成。
    public boolean takenOver(ResourceLocation setId) {
        return takenOver.contains(setId);
    }

    public Set<ResourceLocation> takenOverSets() {
        return Set.copyOf(takenOver);
    }

    public void setServer(@Nullable MinecraftServer s) {
        server = s;
    }

    public boolean onLevelLoad(ServerLevel level, OverridesSnapshot snap) {
        if (level.getChunkSource().getGenerator() instanceof FlatLevelSource) {
            return false;
        }
        ChunkGeneratorStructureState st = level.getChunkSource().getGeneratorState();
        serverLevels.put(st, level);
        LevelState ls = track(level.dimension().location(), st,
                level.getChunkSource().getGenerator().getBiomeSource());
        if (ls == null) {
            return false;
        }
        if (!usable()) {
            return false;
        }
        Map<ResourceLocation, Set<ResourceLocation>> ex = excludedFor(ls.dim, snap);
        if (ex.isEmpty() && !ls.touched) {
            return false;
        }
        rebuild(ls, snap, false);
        afterChange(st);
        return true;
    }

    public void onLevelUnload(ServerLevel level) {
        ChunkGeneratorStructureState st = level.getChunkSource().getGeneratorState();
        levels.remove(st);
        serverLevels.remove(st);
    }

    public boolean trackForTest(ResourceLocation dim, ChunkGeneratorStructureState st, BiomeSource biomes) {
        return track(dim, st, biomes) != null;
    }

    private @Nullable LevelState track(ResourceLocation dim, ChunkGeneratorStructureState st, BiomeSource biomes) {
        LevelState ls = levels.get(st);
        if (ls == null) {
            if (!check.possibleSets() && !check.placements()) {
                return null;
            }
            st.ensureStructuresGenerated();
            ls = new LevelState(dim, st, biomes, va.possibleSets(st));
            identify(ls);
            levels.put(st, ls);
        }
        return ls;
    }

    // 别的模组换进来的没键 Holder 先认键：摆放对象和注册表里某个集是同一个就是那个集；摆放换了按成员结构认，认出来的记成接管。
    // 集对象换了但摆放、成员都没动的换回注册表的 Holder，改权重才到得了生成。
    private void identify(LevelState ls) {
        List<String> taken = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        Map<StructurePlacement, Holder.Reference<StructureSet>> byPlacement = null;
        for (int i = 0; i < ls.base.size(); i++) {
            Holder<StructureSet> h = ls.base.get(i);
            if (h.unwrapKey().isPresent()) {
                continue;
            }
            if (byPlacement == null) {
                byPlacement = new IdentityHashMap<>();
                for (Holder.Reference<StructureSet> r : setReg.holders().toList()) {
                    byPlacement.putIfAbsent(r.value().placement(), r);
                }
            }
            StructureSet v = h.value();
            Holder.Reference<StructureSet> same = byPlacement.get(v.placement());
            if (same != null) {
                if (sameMembers(v, same.value()) && ls.base.stream().noneMatch(x -> x == same)) {
                    ls.base.set(i, same);
                } else {
                    ls.ids.put(h, same.key().location());
                }
                continue;
            }
            Holder.Reference<StructureSet> ref = byMembers(v);
            if (ref == null) {
                unknown.add(v.structures().size() + " structure(s), " + v.placement().getClass().getSimpleName());
                continue;
            }
            ResourceLocation id = ref.key().location();
            ls.ids.put(h, id);
            takenOver.add(id);
            taken.add(id.toString());
        }
        if (!taken.isEmpty()) {
            LOGGER.warn("structworkshop: another mod replaced these structure sets in {} with its own copies, their "
                    + "placement and weights cannot be edited here: {}", ls.dim, String.join(", ", taken));
        }
        if (!unknown.isEmpty()) {
            LOGGER.warn("structworkshop: {} structure set(s) in {} have no registry name and match no registered set, "
                    + "left as they are: {}", unknown.size(), ls.dim, String.join("; ", unknown));
        }
    }

    private @Nullable Holder.Reference<StructureSet> byMembers(StructureSet v) {
        if (v.structures().isEmpty()) {
            return null;
        }
        for (Holder.Reference<StructureSet> r : setReg.holders().toList()) {
            if (sameStructures(v, r.value())) {
                return r;
            }
        }
        return null;
    }

    private static boolean sameStructures(StructureSet a, StructureSet b) {
        Set<Structure> sa = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Structure> sb = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        a.structures().forEach(e -> sa.add(e.structure().value()));
        b.structures().forEach(e -> sb.add(e.structure().value()));
        return sa.equals(sb);
    }

    private static boolean sameMembers(StructureSet a, StructureSet b) {
        List<StructureSet.StructureSelectionEntry> la = a.structures();
        List<StructureSet.StructureSelectionEntry> lb = b.structures();
        if (la.size() != lb.size()) {
            return false;
        }
        for (int i = 0; i < la.size(); i++) {
            if (la.get(i).structure().value() != lb.get(i).structure().value()
                    || la.get(i).weight() != lb.get(i).weight()) {
                return false;
            }
        }
        return true;
    }

    private static @Nullable ResourceLocation idOf(LevelState ls, Holder<StructureSet> h) {
        Optional<ResourceKey<StructureSet>> k = h.unwrapKey();
        return k.isPresent() ? k.get().location() : ls.ids.get(h);
    }

    public void refreshAll(OverridesSnapshot snap, boolean widen) {
        if (!usable()) {
            clearAllChecks();
            return;
        }
        attachLoaded();
        for (LevelState ls : levels.values()) {
            rebuild(ls, snap, widen);
            afterChange(ls.state);
        }
    }

    public void refreshExclusions(OverridesSnapshot snap) {
        if (!usable()) {
            return;
        }
        attachLoaded();
        for (LevelState ls : levels.values()) {
            if (!excludedFor(ls.dim, snap).equals(ls.excluded)) {
                rebuild(ls, snap, false);
                afterChange(ls.state);
            }
        }
    }

    private void attachLoaded() {
        if (server == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getChunkSource().getGenerator() instanceof FlatLevelSource) {
                continue;
            }
            ChunkGeneratorStructureState st = level.getChunkSource().getGeneratorState();
            serverLevels.put(st, level);
            track(level.dimension().location(), st, level.getChunkSource().getGenerator().getBiomeSource());
        }
        levels.keySet().removeIf(st -> server != null && !serverLevels.containsKey(st));
    }

    public boolean inAnyBase(ResourceLocation setId) {
        for (LevelState ls : levels.values()) {
            for (Holder<StructureSet> h : ls.base) {
                if (setId.equals(idOf(ls, h))) {
                    return true;
                }
            }
        }
        return false;
    }

    public void rebuildForTest(ChunkGeneratorStructureState st, OverridesSnapshot snap, boolean widen) {
        LevelState ls = levels.get(st);
        if (ls != null) {
            rebuild(ls, snap, widen);
        }
    }

    private void rebuild(LevelState ls, OverridesSnapshot snap, boolean widen) {
        Set<Holder<Biome>> possible = ls.biomes.possibleBiomes();
        if (widen) {
            Set<ResourceLocation> have = new HashSet<>();
            for (Holder<StructureSet> h : ls.base) {
                ResourceLocation id = idOf(ls, h);
                if (id != null) {
                    have.add(id);
                }
            }
            for (Holder.Reference<StructureSet> h : setReg.holders().toList()) {
                ResourceLocation id = h.key().location();
                if (have.contains(id) || h.value().placement() instanceof ConcentricRingsStructurePlacement) {
                    continue;
                }
                if (hasBiomes(h.value(), possible)) {
                    ls.base.add(h);
                }
            }
        }
        Map<ResourceLocation, Set<ResourceLocation>> ex = excludedFor(ls.dim, snap);
        Set<ResourceLocation> excludedStructures = new HashSet<>(ex.keySet());
        List<Holder<StructureSet>> list = new ArrayList<>(ls.base.size());
        for (Holder<StructureSet> h : ls.base) {
            StructureSet set = h.value();
            if (excludedStructures.isEmpty()) {
                list.add(h);
                continue;
            }
            List<StructureSet.StructureSelectionEntry> kept = new ArrayList<>();
            for (StructureSet.StructureSelectionEntry e : set.structures()) {
                ResourceLocation sid = structureId(e.structure(), snap);
                if (sid == null || !excludedStructures.contains(sid)) {
                    kept.add(e);
                }
            }
            if (kept.isEmpty()) {
                continue;
            }
            list.add(kept.size() == set.structures().size() ? h : Holder.direct(new StructureSet(kept, set.placement())));
        }
        if (check.possibleSets()) {
            va.replacePossibleSets(ls.state, list);
        }
        if (check.placements()) {
            Map<Structure, List<StructurePlacement>> placements = new HashMap<>();
            for (Holder<StructureSet> h : list) {
                StructureSet set = h.value();
                for (StructureSet.StructureSelectionEntry e : set.structures()) {
                    Structure s = e.structure().value();
                    if (s.biomes().stream().anyMatch(possible::contains)) {
                        List<StructurePlacement> l = placements.computeIfAbsent(s, k -> new ArrayList<>());
                        if (!l.contains(set.placement())) {
                            l.add(set.placement());
                        }
                    }
                }
            }
            va.replacePlacements(ls.state, placements);
        }
        ls.excluded = ex;
        ls.touched = true;
    }

    // 承载结构顶替的是谁，排除就照原结构的 ID 算
    private static @Nullable ResourceLocation structureId(Holder<Structure> h, OverridesSnapshot snap) {
        Optional<ResourceKey<Structure>> k = h.unwrapKey();
        if (k.isEmpty()) {
            return null;
        }
        SubRule rule = snap.substitutes().get(k.get().location());
        return rule != null ? rule.original() : k.get().location();
    }

    private static boolean hasBiomes(StructureSet set, Set<Holder<Biome>> possible) {
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            if (e.structure().value().biomes().stream().anyMatch(possible::contains)) {
                return true;
            }
        }
        return false;
    }

    private static Map<ResourceLocation, Set<ResourceLocation>> excludedFor(ResourceLocation dim,
                                                                           OverridesSnapshot snap) {
        Map<ResourceLocation, Set<ResourceLocation>> out = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, StructureRecord> e : snap.structures().entrySet()) {
            if (e.getValue().dimensionsExclude().contains(dim)) {
                out.put(e.getKey(), Set.of(dim));
            }
        }
        return out;
    }

    private void afterChange(ChunkGeneratorStructureState st) {
        ServerLevel level = serverLevels.get(st);
        if (level == null) {
            return;
        }
        if (check.featureChecks()) {
            va.clearFeatureChecks(level);
        }
        SwServices.worldgen().refreshLevel(level);
    }

    private void clearAllChecks() {
        if (!check.featureChecks() || server == null) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            va.clearFeatureChecks(level);
        }
    }

    public List<ResourceLocation> trackedLevels() {
        List<ResourceLocation> out = new ArrayList<>();
        levels.values().forEach(ls -> out.add(ls.dim));
        return out;
    }

    public void clear() {
        levels.clear();
        serverLevels.clear();
        takenOver.clear();
    }
}
