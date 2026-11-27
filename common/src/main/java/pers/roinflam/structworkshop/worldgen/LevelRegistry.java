package pers.roinflam.structworkshop.worldgen;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import pers.roinflam.structworkshop.core.SwServer;

/**
 * 维度反查（设计 5.3「维度识别」、5.4）。{@code GenerationContext} 和 {@code ChunkGeneratorStructureState} 里都没有维度，
 * 而每个 ChunkMap 各有一份 RandomState / ChunkGeneratorStructureState，所以用两张身份表反查。
 * <p>
 * 两张表 copy-on-write、volatile：主线程在 LevelEvent.Load / Unload 时整体换，worker 线程只读。
 * 查不到时回退遍历服务器的所有世界比对再补登记；还查不到（别的模组拿自己造的状态来问）就当没有候选。
 */
public final class LevelRegistry {
    private static volatile Map<ChunkGeneratorStructureState, LevelInfo> byState = new IdentityHashMap<>();
    private static volatile Map<RandomState, LevelInfo> byRandom = new IdentityHashMap<>();

    private LevelRegistry() {
    }

    /** 生成侧要的一个维度的全部上下文。level 在测试里可以是借来的别的世界（只用来读出生点）。 */
    public record LevelInfo(ResourceKey<Level> dim, @Nullable ServerLevel level, ChunkGenerator generator,
                            ChunkGeneratorStructureState state, RandomState rs, LevelHeightAccessor heights,
                            List<Holder<StructureSet>> possibleSets, Set<ResourceKey<StructureSet>> possibleKeys,
                            @Nullable FixedResolver fixed) {

        public static LevelInfo of(ResourceKey<Level> dim, @Nullable ServerLevel level, ChunkGenerator generator,
                                   ChunkGeneratorStructureState state, RandomState rs, LevelHeightAccessor heights,
                                   @Nullable FixedResolver fixed) {
            List<Holder<StructureSet>> sets = state.possibleStructureSets();
            RegistryAccess access = level != null ? level.registryAccess() : serverAccess();
            return new LevelInfo(dim, level, generator, state, rs, heights, sets, keysOf(sets, access), fixed);
        }

        public static LevelInfo of(ServerLevel level, @Nullable FixedResolver fixed) {
            return of(level.dimension(), level, level.getChunkSource().getGenerator(),
                    level.getChunkSource().getGeneratorState(), level.getChunkSource().randomState(), level, fixed);
        }

        public long seed() {
            return state.getLevelSeed();
        }

        /** 同一个维度换一个固定点求解器（定位 / 估算草稿时用只在内存里的那份）。 */
        public LevelInfo withFixed(@Nullable FixedResolver f) {
            return new LevelInfo(dim, level, generator, state, rs, heights, possibleSets, possibleKeys, f);
        }

        /**
         * 出生点：主世界在判定时现读（两个 int，worker 线程读没问题；不调 getSharedSpawnPos，它可能要加载区块），
         * 别的维度一律按 (0, 0)。
         */
        public int spawnX() {
            return level != null && dim == Level.OVERWORLD ? level.getLevelData().getSpawnPos().getX() : 0;
        }

        public int spawnZ() {
            return level != null && dim == Level.OVERWORLD ? level.getLevelData().getSpawnPos().getZ() : 0;
        }

        public Holder<Biome> biome(int x, int y, int z) {
            return generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
                    QuartPos.fromBlock(z), rs.sampler());
        }
    }

    @Nullable
    private static RegistryAccess serverAccess() {
        MinecraftServer server = SwServer.get();
        return server != null ? server.registryAccess() : null;
    }

    /**
     * 列表里各集的键。没有键的 Holder（按维度排除结构时放进去的新集对象、带 injectSpigot 的混合端换过的集），
     * 按摆放对象是不是注册表里某个集现在用的那一个把键认回来；摆放对象也换了的就认不出，当这个集不在。
     */
    public static Set<ResourceKey<StructureSet>> keysOf(List<Holder<StructureSet>> sets,
                                                        @Nullable RegistryAccess access) {
        Set<ResourceKey<StructureSet>> keys = new ObjectOpenHashSet<>();
        Map<StructurePlacement, List<ResourceKey<StructureSet>>> byPlacement = null;
        for (Holder<StructureSet> h : sets) {
            var key = h.unwrapKey();
            if (key.isPresent()) {
                keys.add(key.get());
                continue;
            }
            if (access == null) {
                continue;
            }
            if (byPlacement == null) {
                byPlacement = new IdentityHashMap<>();
                for (Map.Entry<ResourceKey<StructureSet>, StructureSet> e
                        : access.registryOrThrow(Registries.STRUCTURE_SET).entrySet()) {
                    byPlacement.computeIfAbsent(e.getValue().placement(), p -> new ArrayList<>(1)).add(e.getKey());
                }
            }
            List<ResourceKey<StructureSet>> found = byPlacement.get(h.value().placement());
            if (found != null) {
                keys.addAll(found);
            }
        }
        return Set.copyOf(keys);
    }

    /** 这个集是不是本模组自己的那个（按键，或者按摆放类型：没有键的 Holder 也认得出）。 */
    public static boolean isOwnSet(Holder<StructureSet> h) {
        return h.is(GenSnapshotBuilder.OWN_SET) || h.value().placement() instanceof WorkshopPlacement;
    }

    public static synchronized void register(LevelInfo info) {
        Map<ChunkGeneratorStructureState, LevelInfo> s = new IdentityHashMap<>(byState);
        Map<RandomState, LevelInfo> r = new IdentityHashMap<>(byRandom);
        s.put(info.state(), info);
        r.put(info.rs(), info);
        byState = s;
        byRandom = r;
    }

    public static synchronized void unregister(ChunkGeneratorStructureState state, RandomState rs) {
        Map<ChunkGeneratorStructureState, LevelInfo> s = new IdentityHashMap<>(byState);
        Map<RandomState, LevelInfo> r = new IdentityHashMap<>(byRandom);
        s.remove(state);
        r.remove(rs);
        byState = s;
        byRandom = r;
    }

    public static Iterable<LevelInfo> registered() {
        return byState.values();
    }

    public static synchronized void clear() {
        byState = new IdentityHashMap<>();
        byRandom = new IdentityHashMap<>();
        missing = Set.of();
    }

    /** 扫一次的间隔：插件卸载世界（Bukkit unloadWorld）不发 LevelEvent.Unload，留下的条目靠它清。 */
    static final int SWEEP_TICKS = 600;
    private static volatile boolean sweepInstalled;
    private static int sweepTimer;
    /** 上一次扫的时候已经不在服务器世界表里的；连着两次都不在才清，正在建的世界不会被误清。 */
    private static Set<ChunkGeneratorStructureState> missing = Set.of();

    /** 开服时调一次；装上以后换存档也一直计着。 */
    static synchronized void installSweep() {
        sweepInstalled = true;
    }

    public static void onServerTickEnd(MinecraftServer server) {
        if (sweepInstalled && ++sweepTimer >= SWEEP_TICKS) {
            sweepTimer = 0;
            sweep(server);
        }
    }

    /** 清掉已经不在服务器世界表里的条目，返回清了几个。测试里借来的状态（level 为空）不管。 */
    public static synchronized int sweep(MinecraftServer server) {
        Set<ChunkGeneratorStructureState> live = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (ServerLevel level : server.getAllLevels()) {
            live.add(level.getChunkSource().getGeneratorState());
        }
        Set<ChunkGeneratorStructureState> gone = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        List<LevelInfo> drop = new ArrayList<>();
        for (LevelInfo info : byState.values()) {
            if (info.level() == null || live.contains(info.state())) {
                continue;
            }
            if (missing.contains(info.state())) {
                drop.add(info);
            } else {
                gone.add(info.state());
            }
        }
        missing = gone;
        if (drop.isEmpty()) {
            return 0;
        }
        Map<ChunkGeneratorStructureState, LevelInfo> s = new IdentityHashMap<>(byState);
        Map<RandomState, LevelInfo> r = new IdentityHashMap<>(byRandom);
        for (LevelInfo info : drop) {
            s.remove(info.state());
            r.remove(info.rs());
        }
        byState = s;
        byRandom = r;
        return drop.size();
    }

    @Nullable
    public static LevelInfo forState(ChunkGeneratorStructureState state) {
        LevelInfo info = byState.get(state);
        if (info != null) {
            return info;
        }
        MinecraftServer server = SwServer.get();
        if (server == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getChunkSource().getGeneratorState() == state) {
                return late(level);
            }
        }
        return null;
    }

    @Nullable
    public static LevelInfo forRandomState(RandomState rs) {
        LevelInfo info = byRandom.get(rs);
        if (info != null) {
            return info;
        }
        MinecraftServer server = SwServer.get();
        if (server == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getChunkSource().randomState() == rs) {
                return late(level);
            }
        }
        return null;
    }

    /** 主线程用：拿一个已经加载的世界的上下文，没登记过就当场登记。 */
    public static LevelInfo forLevel(ServerLevel level) {
        LevelInfo info = byState.get(level.getChunkSource().getGeneratorState());
        return info != null ? info : late(level);
    }

    private static LevelInfo late(ServerLevel level) {
        LevelInfo info = LevelInfo.of(level, WorldgenServiceImpl.INSTANCE.fixedResolver());
        register(info);
        return info;
    }
}
