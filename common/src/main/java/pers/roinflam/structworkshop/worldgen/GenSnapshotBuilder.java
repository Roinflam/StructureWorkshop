package pers.roinflam.structworkshop.worldgen;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;

/**
 * 把结构库快照编译成 {@link GenSnapshot}（设计 5.4）。只在服务端主线程上跑，毫秒级。
 * <ul>
 *   <li>维度列表开服时取 LEVEL_STEM（这时 ServerLevel 还没建），再补上已经存在的世界（动态维度）；</li>
 *   <li>维度条件在这里就分进各维度；总开关关掉或维度在黑名单里时该维度为空；</li>
 *   <li>群系条件展开成 Holder 集合，结构集解析成 Holder，不认识的记进 warnings；</li>
 *   <li>水平尺寸超过 248 的同样进快照，生成时分块接力（{@link RelayResolver}）。</li>
 * </ul>
 */
public final class GenSnapshotBuilder {
    /** 本模组自己的结构集，avoid / avoidAll 遍历时一律跳过。 */
    public static final ResourceKey<StructureSet> OWN_SET = ResourceKey.create(Registries.STRUCTURE_SET,
            SwIds.id("workshop"));

    private GenSnapshotBuilder() {
    }

    /** 服务端用：维度、配置都从服务器和 structworkshop-common.toml 取。 */
    public static GenSnapshot forServer(MinecraftServer server, Collection<StructureEntry> usable) {
        RegistryAccess access = server.registryAccess();
        Map<ResourceKey<Level>, DimInfo> dims = serverDims(server);
        Set<ResourceLocation> blacklist = new HashSet<>();
        for (String s : SwConfig.WORLDGEN_DIMENSION_BLACKLIST.get()) {
            ResourceLocation rl = ResourceLocation.tryParse(s);
            if (rl != null) {
                blacklist.add(rl);
            }
        }
        return build(access, usable, dims, SwConfig.WORLDGEN_ENABLED.get(), blacklist);
    }

    /** 开服时 ServerLevel 还没建，维度取 LEVEL_STEM；之后再补上已经加载的世界。 */
    public static Map<ResourceKey<Level>, DimInfo> serverDims(MinecraftServer server) {
        Map<ResourceKey<Level>, DimInfo> dims = new LinkedHashMap<>();
        Registry<LevelStem> stems = server.registryAccess().registryOrThrow(Registries.LEVEL_STEM);
        for (Map.Entry<ResourceKey<LevelStem>, LevelStem> e : stems.entrySet()) {
            ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, e.getKey().location());
            LevelStem stem = e.getValue();
            dims.put(key, DimInfo.of(stem.type().value(), stem.generator().getSeaLevel()));
        }
        for (ServerLevel level : server.getAllLevels()) {
            dims.computeIfAbsent(level.dimension(), k -> DimInfo.of(level.dimensionType(),
                    level.getChunkSource().getGenerator().getSeaLevel()));
        }
        // 插件运行中建的世界，找出生点那会儿还没进服务器的世界表，只在登记表里
        for (LevelRegistry.LevelInfo info : LevelRegistry.registered()) {
            ServerLevel level = info.level();
            if (level != null && level.dimension() == info.dim()) {
                dims.computeIfAbsent(info.dim(), k -> DimInfo.of(level.dimensionType(),
                        info.generator().getSeaLevel()));
            }
        }
        return dims;
    }

    public static GenSnapshot build(RegistryAccess access, Collection<StructureEntry> entries,
                                    Map<ResourceKey<Level>, DimInfo> dims, boolean enabled,
                                    Set<ResourceLocation> blacklist) {
        return build(access, entries, dims, enabled, blacklist, SwServices.overrides().snapshot(),
                WorldgenServiceImpl.ringsGlobal());
    }

    /** ringsGlobal 为 null 表示环形不乘（spacing.rings 关着，或开服时就没开）。 */
    public static GenSnapshot build(RegistryAccess access, Collection<StructureEntry> entries,
                                    Map<ResourceKey<Level>, DimInfo> dims, boolean enabled,
                                    Set<ResourceLocation> blacklist, OverridesSnapshot ov,
                                    @Nullable OverridesSnapshot.Global ringsGlobal) {
        List<String> warnings = new ArrayList<>();
        List<GenEntry> compiled = new ArrayList<>();
        for (StructureEntry e : entries) {
            if (!e.naturalAllowed()) {
                continue;
            }
            if (e.template().hash().isEmpty()) {
                continue;
            }
            compiled.add(compile(e, access, warnings, ov, ringsGlobal));
        }
        compiled.sort(Comparator.comparing(g -> g.id));
        Map<String, GenEntry> byId = new LinkedHashMap<>();
        for (GenEntry g : compiled) {
            byId.put(g.id, g);
        }
        Map<ResourceKey<Level>, GenSnapshot.DimIndex> out = new LinkedHashMap<>();
        for (Map.Entry<ResourceKey<Level>, DimInfo> d : dims.entrySet()) {
            boolean off = !enabled || blacklist.contains(d.getKey().location());
            out.put(d.getKey(), index(d.getKey(), d.getValue(), off ? List.of() : compiled));
        }
        return new GenSnapshot(GenSnapshot.nextVersion(), Map.copyOf(out), Map.copyOf(byId), List.copyOf(warnings),
                ov.global().scale(), ov.global().own());
    }

    /** 定位 / 估算用：把草稿（或停用的条目）换进指定维度，同 ID 的旧条目让位。 */
    public static GenSnapshot withDraft(GenSnapshot base, GenEntry draft, ResourceKey<Level> dim, DimInfo info) {
        GenSnapshot.DimIndex old = base.dim(dim);
        List<GenEntry> list = new ArrayList<>();
        if (old != null) {
            for (GenEntry g : old.grid()) {
                if (!g.id.equals(draft.id)) {
                    list.add(g);
                }
            }
            for (GenEntry g : old.fixedOrRings()) {
                if (!g.id.equals(draft.id)) {
                    list.add(g);
                }
            }
        }
        list.add(draft);
        list.sort(Comparator.comparing(g -> g.id));
        DimInfo di = old != null ? old.info() : info;
        GenSnapshot.DimIndex idx = indexUnfiltered(di, list, dim);
        return base.with(dim, idx, draft);
    }

    private static GenSnapshot.DimIndex index(ResourceKey<Level> dim, DimInfo info, List<GenEntry> entries) {
        List<GenEntry> in = new ArrayList<>();
        for (GenEntry g : entries) {
            if (allowedIn(g.src, dim)) {
                in.add(g);
            }
        }
        return indexUnfiltered(info, in, dim);
    }

    private static GenSnapshot.DimIndex indexUnfiltered(DimInfo info, List<GenEntry> entries, ResourceKey<Level> dim) {
        List<GenEntry> grid = new ArrayList<>();
        List<GenEntry> other = new ArrayList<>();
        for (GenEntry g : entries) {
            if (g.grid()) {
                grid.add(g);
            } else {
                other.add(g);
            }
        }
        return new GenSnapshot.DimIndex(info, grid.toArray(new GenEntry[0]), other.toArray(new GenEntry[0]));
    }

    /**
     * 这个条目在不在这个维度生成。固定坐标按各点自己写的维度走（点写在哪个维度就在哪个维度），
     * 其余按「只在这些维度 / 不在这些维度」。
     */
    public static boolean allowedIn(StructureEntry e, ResourceKey<Level> dim) {
        StructureEntry.Where w = e.where();
        ResourceLocation id = dim.location();
        if (w.excludeDimensions().contains(id)) {
            return false;
        }
        if (e.placement().mode() == PlacementMode.FIXED) {
            for (StructureEntry.FixedPoint p : e.placement().fixed()) {
                if (p.dim().equals(id)) {
                    return true;
                }
            }
            return false;
        }
        return w.dimensions().isEmpty() || w.dimensions().contains(id);
    }

    public static GenEntry compile(StructureEntry e, RegistryAccess access, List<String> warnings) {
        return compile(e, access, warnings, SwServices.overrides().snapshot(), WorldgenServiceImpl.ringsGlobal());
    }

    /** 环形用的倍率：条目单设的照用，跟随的取开服时记下的全局值（18.5，运行中改了不动）。 */
    public static float ringScale(StructureEntry e, @Nullable OverridesSnapshot.Global ringsGlobal) {
        if (ringsGlobal == null) {
            return 1f;
        }
        float own = e.placement().scale();
        return own >= 0 ? own : (ringsGlobal.own() ? ringsGlobal.scale() : 1f);
    }

    @SuppressWarnings("unchecked")
    public static GenEntry compile(StructureEntry e, RegistryAccess access, List<String> warnings,
                                   OverridesSnapshot ov, @Nullable OverridesSnapshot.Global ringsGlobal) {
        Registry<Biome> biomes = access.registryOrThrow(Registries.BIOME);
        GenEntry.BiomeFilter filter = biomeFilter(biomes, e.where().biomes(), e.where().excludeBiomes(),
                e.id(), warnings);
        Registry<StructureSet> sets = access.registryOrThrow(Registries.STRUCTURE_SET);
        List<Holder<StructureSet>> avoid = new ArrayList<>();
        List<Integer> chunks = new ArrayList<>();
        for (StructureEntry.Avoid a : e.placement().avoid()) {
            ResourceKey<StructureSet> key = ResourceKey.create(Registries.STRUCTURE_SET, a.set());
            if (key.equals(OWN_SET)) {
                continue;
            }
            var h = sets.getHolder(key);
            if (h.isEmpty()) {
                warnings.add(e.id() + ": unknown structure set " + a.set());
                continue;
            }
            avoid.add(h.get());
            chunks.add(Math.max(0, a.chunks()));
        }
        int[] ch = new int[chunks.size()];
        for (int i = 0; i < ch.length; i++) {
            ch[i] = chunks.get(i);
        }
        // 固定坐标没有间距；环形的网格间距用不上，只乘环距
        float k = e.placement().mode() == PlacementMode.GRID ? ov.ownScale(e.placement().scale()) : 1f;
        float ringK = e.placement().mode() == PlacementMode.RINGS ? ringScale(e, ringsGlobal) : 1f;
        return new GenEntry(e, avoid.toArray(new Holder[0]), ch, filter, k, ringK);
    }

    public static GenEntry.BiomeFilter biomeFilter(Registry<Biome> reg, List<String> include, List<String> exclude,
                                                   String id, List<String> warnings) {
        if (include.isEmpty() && exclude.isEmpty()) {
            return GenEntry.BiomeFilter.ANY;
        }
        ReferenceOpenHashSet<Holder<Biome>> in = null;
        if (!include.isEmpty()) {
            in = new ReferenceOpenHashSet<>();
            expand(reg, include, in, id, warnings);
        }
        ReferenceOpenHashSet<Holder<Biome>> ex = new ReferenceOpenHashSet<>();
        expand(reg, exclude, ex, id, warnings);
        return new GenEntry.BiomeFilter(in, ex);
    }

    private static void expand(Registry<Biome> reg, List<String> items, Set<Holder<Biome>> out, String id,
                               List<String> warnings) {
        for (String s : items) {
            boolean tag = s.startsWith("#");
            ResourceLocation rl = ResourceLocation.tryParse(tag ? s.substring(1) : s);
            if (rl == null) {
                warnings.add(id + ": bad biome " + s);
                continue;
            }
            if (tag) {
                var named = reg.getTag(TagKey.create(Registries.BIOME, rl));
                if (named.isEmpty()) {
                    warnings.add(id + ": unknown biome tag " + s);
                    continue;
                }
                HolderSet.Named<Biome> set = named.get();
                for (Holder<Biome> h : set) {
                    out.add(h);
                }
            } else {
                var h = reg.getHolder(ResourceKey.create(Registries.BIOME, rl));
                if (h.isEmpty()) {
                    warnings.add(id + ": unknown biome " + s);
                    continue;
                }
                out.add(h.get());
            }
        }
    }
}
