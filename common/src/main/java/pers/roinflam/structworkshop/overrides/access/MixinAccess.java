package pers.roinflam.structworkshop.overrides.access;

import com.google.common.collect.MapMaker;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheck;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.overrides.access.mixin.ConcentricRingsPlacementAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.RandomSpreadPlacementAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.ServerLevelAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.StructureCheckAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.StructurePlacementAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.StructureSetAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.StructureStateAccessor;
import pers.roinflam.structworkshop.overrides.access.mixin.TemplatePoolAccessor;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;

// mixin 配置是 required = false：哪个 accessor 没应用上（配置没加载、目标类被别的转换器先加载了），
// 目标对象就不是那个接口，强转抛 ClassCastException；接口加上了方法却没生成，调用抛 AbstractMethodError。
// 两种都包成 AccessException，开服自检先探一遍降档，不让它们炸到生成线程上。
final class MixinAccess implements VanillaAccess {
    private static final Logger LOGGER = LogUtils.getLogger();

    // StructureTemplatePool.SIZE_UNSET，getMaxSize 见到它才重算
    private static final int POOL_SIZE_UNSET = Integer.MIN_VALUE;

    // 查别的模组的子类有没有覆写，按名字找声明。运行时的名字随映射走：Forge 1.20.1 正式环境是 SRG，
    // Fabric 是 intermediary，开发环境和 NeoForge 1.21.1 是 Mojang 名；三套都列上，哪个平台上都只会对上自己那套
    private final String[] spacingNames = {"m_205003_", "method_41632", "spacing"};
    private final String[] separationNames = {"m_205004_", "method_41633", "separation"};
    private final String[] potentialNames = {"m_227008_", "method_40169", "getPotentialStructureChunk"};
    private final Map<Class<?>, Boolean> ownSpacing = new ConcurrentHashMap<>();

    // 结构集是原地改字段的，Holder 里一直是开服时那个对象。第一次改之前把它原来的两项记下，
    // 调用方传回基线的原对象（恢复默认）时照这份写回。弱键 + 按身份比：record 的 equals 会跟着字段变
    private final ConcurrentMap<StructureSet, Original> originals = new MapMaker().weakKeys().makeMap();

    private record Original(List<StructureSet.StructureSelectionEntry> structures, StructurePlacement placement) {
    }

    private MixinAccess() {
    }

    static MixinAccess instance() {
        return Lazy.INSTANCE;
    }

    private static final class Lazy {
        static final MixinAccess INSTANCE = new MixinAccess();
    }

    @Override
    public Check selfCheck() {
        List<String> missing = new ArrayList<>();
        boolean placementOk = applied(StructurePlacement.class, StructurePlacementAccessor.class, missing)
                & applied(RandomSpreadStructurePlacement.class, RandomSpreadPlacementAccessor.class, missing)
                & applied(ConcentricRingsStructurePlacement.class, ConcentricRingsPlacementAccessor.class, missing);
        placementOk = placementOk && trial("placement fields", missing, this::trialPlacement);
        boolean biomesOk = PlatformWorldgen.get().structureSettingsWritable(missing);
        boolean swapOk = applied(StructureSet.class, StructureSetAccessor.class, missing)
                && trial("structure set swap", missing, this::trialSwap);
        boolean stateOk = applied(ChunkGeneratorStructureState.class, StructureStateAccessor.class, missing);
        boolean checksOk = applied(ServerLevel.class, ServerLevelAccessor.class, missing)
                & applied(StructureCheck.class, StructureCheckAccessor.class, missing);
        boolean poolsOk = applied(StructureTemplatePool.class, TemplatePoolAccessor.class, missing);

        Level level;
        byte reason = Check.REASON_NONE;
        if (!placementOk) {
            reason = Check.REASON_PLACEMENT;
        } else if (!biomesOk) {
            reason = Check.REASON_BIOMES;
        } else if (!swapOk) {
            reason = Check.REASON_SET_SWAP;
        }
        if (reason != Check.REASON_NONE) {
            level = Level.UNAVAILABLE;
        } else if (!stateOk || !checksOk) {
            level = Level.PARTIAL;
        } else {
            level = Level.FULL;
        }
        // possibleStructureSets 和 placementsForStructure 在同一个 accessor 里，要么都有要么都没有
        Check check = new Check(level, reason, stateOk, stateOk, checksOk, poolsOk, missing);

        switch (level) {
            case FULL -> LOGGER.info("structworkshop: native structure access self-check: FULL (all available)");
            case PARTIAL -> LOGGER.warn("structworkshop: native structure access self-check: PARTIAL, /locate stays "
                    + "stale until restart after runtime biome edits; dimension exclusion {}; missing: {}",
                    check.dimensionExclude() ? "available" : "unavailable", missing);
            case UNAVAILABLE -> LOGGER.error("structworkshop: native structure access self-check: UNAVAILABLE "
                    + "(reason {}), native structure overrides are disabled; missing: {}", reason, missing);
        }
        if (!poolsOk && level != Level.UNAVAILABLE) {
            LOGGER.warn("structworkshop: template pool fields not found, pool edits will be skipped");
        }
        return check;
    }

    // 接口挂上了、而且每个 accessor 方法都真的生成进了目标类，才算应用上
    private static boolean applied(Class<?> target, Class<?> accessor, List<String> missing) {
        String item = target.getSimpleName() + " (" + accessor.getSimpleName() + ")";
        try {
            if (!accessor.isAssignableFrom(target)) {
                missing.add(item + ": mixin not applied");
                return false;
            }
            for (Method m : accessor.getDeclaredMethods()) {
                target.getDeclaredMethod(m.getName(), m.getParameterTypes());
            }
            return true;
        } catch (Throwable t) {
            missing.add(item + ": " + t);
            return false;
        }
    }

    private interface Trial {
        boolean run();
    }

    private static boolean trial(String name, List<String> missing, Trial t) {
        try {
            if (t.run()) {
                return true;
            }
            missing.add(name + ": read back mismatch");
        } catch (Throwable e) {
            missing.add(name + ": " + e);
        }
        return false;
    }

    // 读回同时对公开访问器核一遍：accessor 指错了字段这里就能看出来
    private boolean trialPlacement() {
        RandomSpreadStructurePlacement r = new RandomSpreadStructurePlacement(10, 4, RandomSpreadType.LINEAR, 1234);
        writeSpacing(r, 23);
        writeSeparation(r, 7);
        setSpreadType(r, RandomSpreadType.TRIANGULAR);
        setSalt(r, 4321);
        setFrequency(r, 0.25F);
        boolean ok = r.spacing() == 23 && readSpacing(r) == 23
                && r.separation() == 7 && readSeparation(r) == 7
                && r.spreadType() == RandomSpreadType.TRIANGULAR
                && readSalt(r) == 4321 && readFrequency(r) == 0.25F
                && inPlaceSpacing(r);
        ConcentricRingsStructurePlacement c = new ConcentricRingsStructurePlacement(32, 3, 128, HolderSet.direct());
        setRings(c, 40, 5, 64);
        return ok && c.distance() == 40 && c.spread() == 5 && c.count() == 64;
    }

    // 临时 new 一个结构集，换掉两项再读回，不碰注册表。字段按身份核；structures() 只核内容，
    // 包了这个方法的模组（Structurify）返回的是拷贝，按身份比会误判成不可用
    private boolean trialSwap() {
        RandomSpreadStructurePlacement p0 = new RandomSpreadStructurePlacement(10, 4, RandomSpreadType.LINEAR, 1);
        RandomSpreadStructurePlacement p1 = new RandomSpreadStructurePlacement(12, 5, RandomSpreadType.LINEAR, 2);
        List<StructureSet.StructureSelectionEntry> l1 = new ArrayList<>();
        StructureSet set = new StructureSet(new ArrayList<>(), p0);
        writeSet(set, l1, p1);
        return rawStructures(set) == l1 && set.structures().equals(l1) && set.placement() == p1;
    }

    @Override
    public boolean inPlaceSpacing(StructurePlacement p) {
        if (!(p instanceof RandomSpreadStructurePlacement r)) {
            return false;
        }
        if (ownSpacing.computeIfAbsent(r.getClass(), this::overridesSpacing)) {
            return false;
        }
        try {
            RandomSpreadPlacementAccessor a = (RandomSpreadPlacementAccessor) (Object) r;
            return r.spacing() == a.structworkshop$getSpacing() && r.separation() == a.structworkshop$getSeparation();
        } catch (Throwable t) {
            return false;
        }
    }

    // 从实际类往上查到基类为止，任何一层自己声明了这三个方法就算「自己另存间距」；查的时候出错也按另存算
    private boolean overridesSpacing(Class<?> cls) {
        for (Class<?> k = cls; k != null && k != RandomSpreadStructurePlacement.class; k = k.getSuperclass()) {
            try {
                if (declares(k, spacingNames) || declares(k, separationNames)
                        || declares(k, potentialNames, long.class, int.class, int.class)) {
                    return true;
                }
            } catch (Throwable t) {
                return true;
            }
        }
        return false;
    }

    private static boolean declares(Class<?> k, String[] names, Class<?>... params) {
        for (String n : names) {
            try {
                k.getDeclaredMethod(n, params);
                return true;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return false;
    }

    private static RandomSpreadPlacementAccessor spread(RandomSpreadStructurePlacement p, String item) {
        try {
            return (RandomSpreadPlacementAccessor) (Object) p;
        } catch (ClassCastException e) {
            throw new AccessException(item, e);
        }
    }

    private static StructurePlacementAccessor base(StructurePlacement p, String item) {
        try {
            return (StructurePlacementAccessor) (Object) p;
        } catch (ClassCastException e) {
            throw new AccessException(item, e);
        }
    }

    @Override
    public int readSpacing(RandomSpreadStructurePlacement p) {
        try {
            return spread(p, "spacing").structworkshop$getSpacing();
        } catch (LinkageError e) {
            throw new AccessException("spacing", e);
        }
    }

    @Override
    public int readSeparation(RandomSpreadStructurePlacement p) {
        try {
            return spread(p, "separation").structworkshop$getSeparation();
        } catch (LinkageError e) {
            throw new AccessException("separation", e);
        }
    }

    @Override
    public void writeSpacing(RandomSpreadStructurePlacement p, int value) {
        try {
            spread(p, "spacing").structworkshop$setSpacing(value);
        } catch (LinkageError e) {
            throw new AccessException("spacing", e);
        }
    }

    @Override
    public void writeSeparation(RandomSpreadStructurePlacement p, int value) {
        try {
            spread(p, "separation").structworkshop$setSeparation(value);
        } catch (LinkageError e) {
            throw new AccessException("separation", e);
        }
    }

    @Override
    public void setSpreadType(RandomSpreadStructurePlacement p, RandomSpreadType t) {
        try {
            spread(p, "spreadType").structworkshop$setSpreadType(t);
        } catch (LinkageError e) {
            throw new AccessException("spreadType", e);
        }
    }

    @Override
    public void setSalt(StructurePlacement p, int value) {
        try {
            base(p, "salt").structworkshop$setSalt(value);
        } catch (LinkageError e) {
            throw new AccessException("salt", e);
        }
    }

    @Override
    public void setFrequency(StructurePlacement p, float f) {
        try {
            base(p, "frequency").structworkshop$setFrequency(f);
        } catch (LinkageError e) {
            throw new AccessException("frequency", e);
        }
    }

    @Override
    public float readFrequency(StructurePlacement p) {
        try {
            return base(p, "frequency").structworkshop$getFrequency();
        } catch (LinkageError e) {
            throw new AccessException("frequency", e);
        }
    }

    @Override
    public int readSalt(StructurePlacement p) {
        try {
            return base(p, "salt").structworkshop$getSalt();
        } catch (LinkageError e) {
            throw new AccessException("salt", e);
        }
    }

    @Override
    public void setRings(ConcentricRingsStructurePlacement p, int distance, int spread, int count) {
        try {
            ConcentricRingsPlacementAccessor a = (ConcentricRingsPlacementAccessor) (Object) p;
            a.structworkshop$setDistance(distance);
            a.structworkshop$setSpread(spread);
            a.structworkshop$setCount(count);
        } catch (ClassCastException | LinkageError e) {
            throw new AccessException("rings", e);
        }
    }

    @Override
    public void setBiomes(Structure s, HolderSet<Biome> biomes) {
        PlatformWorldgen wg = PlatformWorldgen.get();
        Structure.StructureSettings cur = wg.structureSettings(s);
        wg.setStructureSettings(s,
                new Structure.StructureSettings(biomes, cur.spawnOverrides(), cur.step(), cur.terrainAdaptation()));
        StructurifyCompat.pinBiomes(s, biomes);
    }

    @Override
    public void restoreSettings(Structure s, Structure.StructureSettings original) {
        PlatformWorldgen.get().setStructureSettings(s, original);
        StructurifyCompat.unpinBiomes(s);
    }

    // 不换对象、不动注册表：把 next 的两项抄进 Holder 现在绑着的那个对象，拿着它的地方（注册表、别的集的排除区、
    // 别的模组）都立刻看到新权重。next 本身不挂到任何地方，previousOwn 用不着。
    @Override
    public void swapSet(Registry<StructureSet> reg, Holder.Reference<StructureSet> holder, StructureSet next,
                        StructureSet previousOwn) {
        StructureSet live = holder.value();
        if (next == live) {
            Original o = originals.get(live);
            if (o != null) {
                writeSet(live, o.structures(), o.placement());
            }
            return;
        }
        originals.computeIfAbsent(live, k -> new Original(rawStructures(k), k.placement()));
        writeSet(live, next.structures(), next.placement());
    }

    private static void writeSet(StructureSet set, List<StructureSet.StructureSelectionEntry> structures,
                                 StructurePlacement placement) {
        try {
            StructureSetAccessor a = (StructureSetAccessor) (Object) set;
            if (set.placement() != placement) {
                a.structworkshop$setPlacement(placement);
            }
            if (a.structworkshop$getStructures() != structures) {
                a.structworkshop$setStructures(structures);
            }
        } catch (ClassCastException | LinkageError e) {
            throw new AccessException("structureSet", e);
        }
    }

    // 记原值、核写入都用字段本身：structures() 拿到的可能是别的模组改过权重的拷贝，存下来再写回会叠两遍
    private static List<StructureSet.StructureSelectionEntry> rawStructures(StructureSet set) {
        try {
            return ((StructureSetAccessor) (Object) set).structworkshop$getStructures();
        } catch (ClassCastException | LinkageError e) {
            throw new AccessException("structureSet", e);
        }
    }

    @Override
    public List<Holder<StructureSet>> possibleSets(ChunkGeneratorStructureState st) {
        return List.copyOf(st.possibleStructureSets());
    }

    private static StructureStateAccessor state(ChunkGeneratorStructureState st, String item) {
        try {
            return (StructureStateAccessor) (Object) st;
        } catch (ClassCastException e) {
            throw new AccessException(item, e);
        }
    }

    @Override
    public void replacePossibleSets(ChunkGeneratorStructureState st, List<Holder<StructureSet>> all) {
        try {
            state(st, "possibleStructureSets").structworkshop$setPossibleStructureSets(List.copyOf(all));
        } catch (LinkageError e) {
            throw new AccessException("possibleStructureSets", e);
        }
    }

    @Override
    public Map<Structure, List<StructurePlacement>> placements(ChunkGeneratorStructureState st) {
        Map<Structure, List<StructurePlacement>> live;
        try {
            live = state(st, "placementsForStructure").structworkshop$getPlacementsForStructure();
        } catch (LinkageError e) {
            throw new AccessException("placementsForStructure", e);
        }
        if (live == null) {
            throw new AccessException("placementsForStructure", "field is null");
        }
        Map<Structure, List<StructurePlacement>> copy = new HashMap<>();
        live.forEach((k, v) -> copy.put(k, new ArrayList<>(v)));
        return copy;
    }

    // 原版在 generatePositions 里会往列表里 add，所以存进去的列表一律是可改的新 ArrayList
    @Override
    public void replacePlacements(ChunkGeneratorStructureState st, Map<Structure, List<StructurePlacement>> all) {
        Map<Structure, List<StructurePlacement>> fresh = new Object2ObjectOpenHashMap<>(all.size());
        all.forEach((k, v) -> fresh.put(k, new ArrayList<>(v)));
        try {
            state(st, "placementsForStructure").structworkshop$setPlacementsForStructure(fresh);
        } catch (LinkageError e) {
            throw new AccessException("placementsForStructure", e);
        }
    }

    @Override
    public void clearFeatureChecks(ServerLevel level) {
        try {
            StructureCheck check = ((ServerLevelAccessor) (Object) level).structworkshop$getStructureCheck();
            ((StructureCheckAccessor) (Object) check).structworkshop$getFeatureChecks().clear();
        } catch (ClassCastException | LinkageError | NullPointerException e) {
            throw new AccessException("featureChecks", e);
        }
    }

    @Override
    public void rebuildPool(StructureTemplatePool pool, List<Pair<StructurePoolElement, Integer>> raw) {
        ObjectArrayList<StructurePoolElement> expanded = new ObjectArrayList<>();
        for (Pair<StructurePoolElement, Integer> pair : raw) {
            for (int i = 0; i < pair.getSecond(); i++) {
                expanded.add(pair.getFirst());
            }
        }
        try {
            TemplatePoolAccessor a = (TemplatePoolAccessor) (Object) pool;
            a.structworkshop$setRawTemplates(List.copyOf(raw));
            a.structworkshop$setTemplates(expanded);
            a.structworkshop$setMaxSize(POOL_SIZE_UNSET);
        } catch (ClassCastException | LinkageError e) {
            throw new AccessException("pool", e);
        }
    }
}
