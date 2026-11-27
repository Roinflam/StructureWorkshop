package pers.roinflam.structworkshop.terrainfit;

import com.mojang.logging.LogUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/** 开服以来的计数，给 /sw terrain status、here 和 logStats 用。只在内存里。 */
public final class TerrainFitStats {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int RECENT_MAX = 4096;
    private static final long LOG_EVERY = TimeUnit.MINUTES.toNanos(5);
    private static final long ERROR_EVERY = TimeUnit.MINUTES.toNanos(1);

    private static final LongAdder EMPTY_CHUNKS = new LongAdder(), EMPTY_NANOS = new LongAdder();
    private static final LongAdder BUSY_CHUNKS = new LongAdder(), BUSY_NANOS = new LongAdder();
    private static final LongAdder COLUMNS = new LongAdder(), BLOCKS = new LongAdder();
    private static final LongAdder CUT_COLUMNS = new LongAdder(), CUT_BLOCKS = new LongAdder();
    private static final LongAdder ERRORS = new LongAdder(), SAMPLES = new LongAdder();

    record ChunkKey(ResourceKey<Level> dim, long chunk) {
    }

    /** 一个区块补了几列、削了几列。 */
    public record Recent(int filled, int cut) {
    }

    private static final Map<ChunkKey, Recent> RECENT = new LinkedHashMap<>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<ChunkKey, Recent> eldest) {
            return size() > RECENT_MAX;
        }
    };

    private static final ConcurrentHashMap<String, Long> LAST_ERROR_LOG = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, LongAdder> SUPPRESSED = new ConcurrentHashMap<>();

    private static volatile long lastStatsLog = System.nanoTime();

    public record Snapshot(long emptyChunks, long emptyNanos, long busyChunks, long busyNanos, long columns,
                           long blocks, long cutColumns, long cutBlocks, long errors, long samples) {
        public double emptyAvgMicros() {
            return emptyChunks == 0 ? 0 : emptyNanos / 1000.0 / emptyChunks;
        }

        public double busyAvgMillis() {
            return busyChunks == 0 ? 0 : busyNanos / 1_000_000.0 / busyChunks;
        }

        public String line() {
            return String.format("chunks without structures %d (avg %.1f us), with structures %d (avg %.2f ms), "
                            + "filled %d columns / %d blocks, cut %d columns / %d blocks, height samples %d, errors %d",
                    emptyChunks, emptyAvgMicros(), busyChunks, busyAvgMillis(), columns, blocks, cutColumns, cutBlocks,
                    samples, errors);
        }
    }

    private TerrainFitStats() {
    }

    static void chunk(boolean busy, long nanos) {
        if (busy) {
            BUSY_CHUNKS.increment();
            BUSY_NANOS.add(nanos);
        } else {
            EMPTY_CHUNKS.increment();
            EMPTY_NANOS.add(nanos);
        }
    }

    static void filled(ResourceKey<Level> dim, ChunkPos cp, int columns, int blocks, int cutColumns, int cutBlocks) {
        COLUMNS.add(columns);
        BLOCKS.add(blocks);
        CUT_COLUMNS.add(cutColumns);
        CUT_BLOCKS.add(cutBlocks);
        synchronized (RECENT) {
            RECENT.put(new ChunkKey(dim, cp.toLong()), new Recent(columns, cutColumns));
        }
    }

    static void sampled(int n) {
        SAMPLES.add(n);
    }

    /** 最近处理过的区块补了、削了多少列；记不得时为 null。 */
    @Nullable
    public static Recent recent(ResourceKey<Level> dim, ChunkPos cp) {
        synchronized (RECENT) {
            return RECENT.get(new ChunkKey(dim, cp.toLong()));
        }
    }

    public static Snapshot snapshot() {
        return new Snapshot(EMPTY_CHUNKS.sum(), EMPTY_NANOS.sum(), BUSY_CHUNKS.sum(), BUSY_NANOS.sum(),
                COLUMNS.sum(), BLOCKS.sum(), CUT_COLUMNS.sum(), CUT_BLOCKS.sum(), ERRORS.sum(), SAMPLES.sum());
    }

    static void error(Throwable e, @Nullable String structure, ResourceKey<Level> dim, ChunkPos cp) {
        ERRORS.increment();
        String key = e.getClass().getName() + "@" + (structure == null ? "-" : structure);
        long now = System.nanoTime();
        Long last = LAST_ERROR_LOG.get(key);
        if (last != null && now - last < ERROR_EVERY) {
            SUPPRESSED.computeIfAbsent(key, k -> new LongAdder()).increment();
            return;
        }
        LAST_ERROR_LOG.put(key, now);
        LongAdder s = SUPPRESSED.get(key);
        long skipped = s == null ? 0 : s.sumThenReset();
        LOGGER.error("Terrain fitting skipped chunk {} in {} (structure {}){}", cp, dim.location(),
                structure == null ? "unknown" : structure,
                skipped > 0 ? "; " + skipped + " similar errors were not logged in the last minute" : "", e);
    }

    static void tick(@Nullable FitRules rules) {
        if (rules == null || !rules.logStats()) {
            return;
        }
        long now = System.nanoTime();
        if (now - lastStatsLog >= LOG_EVERY) {
            lastStatsLog = now;
            LOGGER.info("Terrain fitting: {}", snapshot().line());
        }
    }

    static void reset() {
        EMPTY_CHUNKS.reset();
        EMPTY_NANOS.reset();
        BUSY_CHUNKS.reset();
        BUSY_NANOS.reset();
        COLUMNS.reset();
        BLOCKS.reset();
        CUT_COLUMNS.reset();
        CUT_BLOCKS.reset();
        ERRORS.reset();
        SAMPLES.reset();
        synchronized (RECENT) {
            RECENT.clear();
        }
        LAST_ERROR_LOG.clear();
        SUPPRESSED.clear();
        lastStatsLog = System.nanoTime();
    }
}
