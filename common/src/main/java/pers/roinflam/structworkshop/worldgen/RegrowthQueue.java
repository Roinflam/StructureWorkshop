package pers.roinflam.structworkshop.worldgen;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 事后清树的时机（设计 5.6「邻区块长进来的树」）。
 * <p>
 * 原版里一个区块要升到 LIGHT，8 个邻居必须已经到 INITIALIZE_LIGHT（{@code ChunkMap.getDependencyStatus}：
 * LIGHT 的范围是 1，{@code getStatusAroundFullChunk(0 + 1)} = INITIALIZE_LIGHT，排在 FEATURES 之后），
 * 而 FEATURES 的 {@code WorldGenRegion} 写入半径是 1、之后的步骤不再写方块。所以区块转成 LevelChunk 的那一刻
 * （Forge {@code ChunkEvent.Load}，isNewChunk = 不是从完整区块读档来的，一个区块一生只有一次），
 * 已经没有任何邻区块的特征会再写进它。
 * <p>
 * 那一刻还在 {@code protoChunkToFullChunk} 里、邻区块可能还不是完整区块，直接 setBlock 做邻居形状更新会把它们
 * 强行拉起来，所以只记下来：等它和 8 个邻居都是完整区块了（和原版把区块发给玩家的条件一样）再在服务端 tick 末尾清理。
 * 待清理的区块记在存档里（{@code data/structworkshop_regrowth.dat}），中途卸载、关服后下次加载接着清。
 * 只认 late 档的结构：normal 档本来就说明了「之后树和矿会长进来」。
 */
public final class RegrowthQueue {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA_NAME = SwIds.MODID + "_regrowth";
    /** 每 tick 每个维度最多花这么久，超了下个 tick 接着做。 */
    private static final long BUDGET_NANOS = 3_000_000L;

    /** 已加载、等着清理的区块（每个维度一份）；存档里那份是全部没清的。 */
    private static final Map<ResourceKey<Level>, LongSet> LOADED = new HashMap<>();

    private static final AtomicLong CHUNKS = new AtomicLong();
    private static final AtomicLong NANOS = new AtomicLong();
    private static final AtomicLong CLEARED = new AtomicLong();
    private static final AtomicLong RESTORED = new AtomicLong();

    private RegrowthQueue() {
    }

    /** 本次开服以来：处理了几个区块、总耗时、清掉几格、恢复几格。 */
    public record Totals(long chunks, long nanos, long cleared, long restored) {
    }

    public static Totals totals() {
        return new Totals(CHUNKS.get(), NANOS.get(), CLEARED.get(), RESTORED.get());
    }

    /** 这个区块是不是还在等清理。 */
    public static boolean pending(ServerLevel level, ChunkPos pos) {
        return data(level).pending.contains(pos.toLong());
    }

    // ------------------------------------------------------------------ 事件

    public static void onChunkLoad(ServerLevel level, ChunkAccess chunk, boolean newChunk) {
        if (!(chunk instanceof LevelChunk)) {
            return;
        }
        long key = chunk.getPos().toLong();
        if (newChunk) {
            if (!hasLateReference(chunk)) {
                return;
            }
            Data d = data(level);
            d.pending.add(key);
            d.setDirty();
            loaded(level).add(key);
            return;
        }
        if (data(level).pending.contains(key)) {
            loaded(level).add(key);
        }
    }

    public static void onChunkUnload(ServerLevel level, ChunkAccess chunk) {
        LongSet set = LOADED.get(level.dimension());
        if (set != null) {
            set.remove(chunk.getPos().toLong());
        }
    }

    public static void onLevelUnload(ServerLevel level) {
        LOADED.remove(level.dimension());
    }

    public static void onServerStopped() {
        LOADED.clear();
        CHUNKS.set(0);
        NANOS.set(0);
        CLEARED.set(0);
        RESTORED.set(0);
    }

    /** 服务端 tick 末尾：清理已经满足条件的区块。 */
    public static void tick(MinecraftServer server) {
        if (LOADED.isEmpty()) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            LongSet set = LOADED.get(level.dimension());
            if (set == null || set.isEmpty()) {
                continue;
            }
            long start = System.nanoTime();
            ServerChunkCache cache = level.getChunkSource();
            Data d = null;
            LongIterator it = set.iterator();
            while (it.hasNext()) {
                long key = it.nextLong();
                int cx = ChunkPos.getX(key);
                int cz = ChunkPos.getZ(key);
                LevelChunk chunk = cache.getChunkNow(cx, cz);
                if (chunk == null) {
                    it.remove();
                    continue;
                }
                if (!neighboursFull(cache, cx, cz)) {
                    continue;
                }
                it.remove();
                if (d == null) {
                    d = data(level);
                }
                d.pending.remove(key);
                d.setDirty();
                long t0 = System.nanoTime();
                try {
                    RegrowthCleaner.Stats s = clean(level, chunk);
                    CLEARED.addAndGet(s.cleared());
                    RESTORED.addAndGet(s.restored());
                } catch (RuntimeException e) {
                    // 清理出错只跳过这个区块，不影响游戏
                    LOGGER.error("structworkshop: cleaning tree growth in chunk {} failed", chunk.getPos(), e);
                }
                CHUNKS.incrementAndGet();
                NANOS.addAndGet(System.nanoTime() - t0);
                if (System.nanoTime() - start > BUDGET_NANOS) {
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------

    private static boolean neighboursFull(ServerChunkCache cache, int cx, int cz) {
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if ((dx != 0 || dz != 0) && cache.getChunkNow(cx + dx, cz + dz) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean hasLateReference(ChunkAccess chunk) {
        for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
            if (isLate(e.getKey()) && !e.getValue().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLate(Structure s) {
        return s instanceof WorkshopStructure ws && ws.stage() == WorkshopStage.LATE;
    }

    /** 引用到这个区块的 late 结构，每个与本区块相交的 piece 各清理一次。 */
    static RegrowthCleaner.Stats clean(ServerLevel level, LevelChunk chunk) {
        ChunkPos cp = chunk.getPos();
        BoundingBox area = new BoundingBox(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                cp.getMaxBlockX(), level.getMaxBuildHeight() - 1, cp.getMaxBlockZ());
        MinecraftServer server = level.getServer();
        RegrowthCleaner.Stats[] total = {RegrowthCleaner.Stats.NONE};
        for (Map.Entry<Structure, LongSet> e : chunk.getAllReferences().entrySet()) {
            if (!isLate(e.getKey()) || e.getValue().isEmpty()) {
                continue;
            }
            level.structureManager().fillStartsForStructure(e.getKey(), e.getValue(), start -> {
                for (StructurePiece p : start.getPieces()) {
                    if (!(p instanceof WorkshopPiece wp) || !wp.data().valid()) {
                        continue;
                    }
                    PieceData pd = wp.data();
                    // 分块接力的结构每块只管自己那片，看 piece 的盒子，不看整个结构的
                    BoundingBox b = p.getBoundingBox();
                    if (b.maxX() < area.minX() || b.minX() > area.maxX() || b.maxZ() < area.minZ()
                            || b.minZ() > area.maxZ()) {
                        continue;
                    }
                    if (SwServices.library().isRevoked(server, pd.hash(), pd.sid())) {
                        continue;
                    }
                    SwTemplate t = SwServices.library().resolveTemplate(pd.hash(), pd.sid(), server);
                    if (t == null) {
                        continue;
                    }
                    total[0] = total[0].plus(RegrowthCleaner.clean(t, pd, level, area, RegrowthCleaner.FLAGS));
                }
            });
        }
        return total[0];
    }

    private static LongSet loaded(ServerLevel level) {
        return LOADED.computeIfAbsent(level.dimension(), k -> new LongOpenHashSet());
    }

    private static Data data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, (tag, registries) -> Data.load(tag), null), DATA_NAME);
    }

    /** 存档里记着的、还没清理的区块。 */
    static final class Data extends SavedData {
        final LongOpenHashSet pending = new LongOpenHashSet();

        static Data load(CompoundTag tag) {
            Data d = new Data();
            for (long l : tag.getLongArray("Pending")) {
                d.pending.add(l);
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.put("Pending", new LongArrayTag(pending.toLongArray()));
            return tag;
        }
    }
}
