package pers.roinflam.structworkshop.worldgen;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

// avoid 会调别的结构集的 isStructureChunk，它们的 exclusion 可能反过来问我们，所以 avoid / overlap 在 REENTRY 守卫里跑；
// 守卫内再被问到时只回答便宜的那部分（网格命中 + 已经解出的固定点），不会递归
public final class CandidateResolver {
    private static final ThreadLocal<WorldgenRandom> RANDOM =
            ThreadLocal.withInitial(() -> new WorldgenRandom(new LegacyRandomSource(0L)));
    private static final ThreadLocal<int[]> REENTRY = ThreadLocal.withInitial(() -> new int[1]);
    private static final ThreadLocal<Cache> CACHE = ThreadLocal.withInitial(Cache::new);

    private CandidateResolver() {
    }

    // 缓存里的 LevelInfo 抓着 ServerLevel，搜索线程每个任务跑完调一次
    static void dropThreadCache() {
        CACHE.remove();
    }

    // fixedPoint ≥ 0 表示固定 / 环形分布第几个点解在这里，网格条目为 -1
    public record Cand(GenEntry entry, int fixedPoint, int cx, int cz) {
    }

    // 和原版 getPotentialStructureChunk 一致
    public static long cellChunk(GenEntry e, long seed, int cellX, int cellZ) {
        WorldgenRandom r = RANDOM.get();
        r.setLargeFeatureWithSalt(seed, cellX, cellZ, e.salt);
        int k = e.spacing - e.separation;
        int ox = e.spread.evaluate(r, k);
        int oz = e.spread.evaluate(r, k);
        return pack(cellX * e.spacing + ox, cellZ * e.spacing + oz);
    }

    public static boolean gridHit(GenEntry e, long seed, int cx, int cz) {
        return cellChunk(e, seed, Math.floorDiv(cx, e.spacing), Math.floorDiv(cz, e.spacing)) == pack(cx, cz);
    }

    // 概率按格子抽，和位置用的随机流分开：chance 改了，留下来的位置不变
    public static boolean chanceOk(GenEntry e, long seed, int cellX, int cellZ) {
        return e.chance >= 1f || Mix.unit(Mix.mix(seed, cellX, cellZ, e.salt, Mix.C_CHANCE)) < e.chance;
    }

    public static boolean chanceAt(GenEntry e, long seed, int cx, int cz) {
        return chanceOk(e, seed, Math.floorDiv(cx, e.spacing), Math.floorDiv(cz, e.spacing));
    }

    public static boolean spawnOk(GenEntry e, LevelInfo li, int cx, int cz) {
        if (e.minSpawnSq == 0 && e.maxSpawnSq == Long.MAX_VALUE) {
            return true;
        }
        long dx = (cx << 4) + 8 - li.spawnX();
        long dz = (cz << 4) + 8 - li.spawnZ();
        long d2 = dx * dx + dz * dz;
        return d2 >= e.minSpawnSq && d2 <= e.maxSpawnSq;
    }

    public static long pack(int x, int z) {
        return (long) x & 0xFFFFFFFFL | ((long) z & 0xFFFFFFFFL) << 32;
    }

    public static int unpackX(long p) {
        return (int) p;
    }

    public static int unpackZ(long p) {
        return (int) (p >>> 32);
    }

    // 已过 avoid / overlap，按排序键降序；带线程内缓存
    public static List<Cand> candidates(LevelInfo li, GenSnapshot snap, int cx, int cz) {
        GenSnapshot.DimIndex dim = snap.dim(li.dim());
        if (dim == null || dim.isEmpty()) {
            return List.of();
        }
        int[] guard = REENTRY.get();
        if (guard[0] > 0) {
            return cheap(li, snap, dim, cx, cz);
        }
        Cache cache = CACHE.get();
        List<Cand> hit = cache.get(li, snap.version(), cx, cz);
        if (hit != null) {
            return hit;
        }
        List<Cand> out = compute(li, snap, dim, cx, cz);
        cache.put(li, snap.version(), cx, cz, out);
        return out;
    }

    private static List<Cand> cheap(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, int cx, int cz) {
        List<Cand> raw = rawHits(li, snap, dim, cx, cz, false);
        return raw.isEmpty() ? List.of() : raw;
    }

    // 还没过 avoid / overlap
    private static List<Cand> rawHits(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, int cx, int cz,
                                      boolean solve) {
        long seed = li.seed();
        List<Cand> out = null;
        for (GenEntry e : dim.grid()) {
            int cellX = Math.floorDiv(cx, e.spacing);
            int cellZ = Math.floorDiv(cz, e.spacing);
            if (cellChunk(e, seed, cellX, cellZ) != pack(cx, cz)) {
                continue;
            }
            if (!chanceOk(e, seed, cellX, cellZ) || !spawnOk(e, li, cx, cz)) {
                continue;
            }
            if (out == null) {
                out = new ArrayList<>(2);
            }
            out.add(new Cand(e, -1, cx, cz));
        }
        if (dim.fixedOrRings().length > 0 && li.fixed() != null) {
            List<FixedResolver.Solution> sols = li.fixed().solutionsNear(li, snap, dim, cx, cz, 0, solve);
            for (FixedResolver.Solution s : sols) {
                if (s.cx() == cx && s.cz() == cz) {
                    if (out == null) {
                        out = new ArrayList<>(2);
                    }
                    out.add(new Cand(s.entry(), s.point(), cx, cz));
                }
            }
        }
        return out == null ? List.of() : out;
    }

    private static List<Cand> compute(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, int cx, int cz) {
        List<Cand> raw = rawHits(li, snap, dim, cx, cz, true);
        if (raw.isEmpty()) {
            return List.of();
        }
        List<Cand> kept = new ArrayList<>(raw.size());
        int[] guard = REENTRY.get();
        guard[0]++;
        try {
            for (Cand c : raw) {
                if (filter(li, snap, dim, c) == null) {
                    kept.add(c);
                }
            }
        } finally {
            guard[0]--;
        }
        if (kept.size() > 1) {
            long seed = li.seed();
            kept.sort((a, b) -> before(b.entry(), b.cx(), b.cz(), a.entry(), a.cx(), a.cz(), seed) ? 1
                    : before(a.entry(), a.cx(), a.cz(), b.entry(), b.cx(), b.cz(), seed) ? -1 : 0);
        }
        return List.copyOf(kept);
    }

    // 估算、排查也用它；调用方负责在 REENTRY 守卫里调（guarded）
    @Nullable
    static RejectReason filter(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, Cand c) {
        if (!avoidOk(li, c.entry(), c.cx(), c.cz())) {
            return RejectReason.AVOID;
        }
        if (!overlapOk(li, snap, dim, c)) {
            return RejectReason.OVERLAP;
        }
        return null;
    }

    static boolean reentered() {
        return REENTRY.get()[0] > 0;
    }

    // 估算、排查直接调 filter 时用
    static <T> T guarded(java.util.function.Supplier<T> body) {
        int[] guard = REENTRY.get();
        guard[0]++;
        try {
            return body.get();
        } finally {
            guard[0]--;
        }
    }

    /** 固定点求解时用：暂存并清空本线程的守卫，求完恢复，不受触发它的那次判定影响。 */
    static <T> T unguarded(java.util.function.Supplier<T> body) {
        int[] guard = REENTRY.get();
        int saved = guard[0];
        guard[0] = 0;
        try {
            return body.get();
        } finally {
            guard[0] = saved;
        }
    }

    static boolean avoidOk(LevelInfo li, GenEntry e, int cx, int cz) {
        for (int i = 0; i < e.avoid.length; i++) {
            Holder<StructureSet> h = e.avoid[i];
            ResourceKey<StructureSet> key = h.unwrapKey().orElse(null);
            // 不在本维度 possibleStructureSets 里的集在这里不会生成，直接跳过
            if (key == null || !li.possibleKeys().contains(key)) {
                continue;
            }
            if (li.state().hasStructureChunkInRange(h, cx, cz, e.avoidChunks[i])) {
                return false;
            }
        }
        if (e.avoidAll > 0) {
            for (Holder<StructureSet> h : li.possibleSets()) {
                // 列表里的 Holder 可能没有键（按维度排除过的集、换过集的混合端），只按键认会把自己挡死
                if (LevelRegistry.isOwnSet(h)) {
                    continue;
                }
                if (li.state().hasStructureChunkInRange(h, cx, cz, e.avoidAll)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean setPossible(LevelInfo li, Holder<StructureSet> set) {
        return set.unwrapKey().map(li.possibleKeys()::contains).orElse(false);
    }

    static int window(GenEntry a, GenEntry b) {
        return (int) Math.ceil((a.half + b.half + 24) / 16.0) + 1 + Math.max(a.avoidOwn, b.avoidOwn);
    }

    static boolean overlapOk(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, Cand c) {
        GenEntry a = c.entry();
        int cx = c.cx();
        int cz = c.cz();
        long seed = li.seed();
        if (a.grid()) {
            // 固定 / 环形的解永远排在网格前面
            if (dim.fixedOrRings().length > 0 && li.fixed() != null) {
                int maxR = 0;
                for (GenEntry f : dim.fixedOrRings()) {
                    maxR = Math.max(maxR, window(a, f));
                }
                for (FixedResolver.Solution s : li.fixed().solutionsNear(li, snap, dim, cx, cz, maxR, true)) {
                    int r = window(a, s.entry());
                    if (Math.abs(s.cx() - cx) <= r && Math.abs(s.cz() - cz) <= r) {
                        return false;
                    }
                }
            }
            for (GenEntry b : dim.grid()) {
                int r = window(a, b);
                int cellMinX = Math.floorDiv(cx - r, b.spacing);
                int cellMaxX = Math.floorDiv(cx + r, b.spacing);
                int cellMinZ = Math.floorDiv(cz - r, b.spacing);
                int cellMaxZ = Math.floorDiv(cz + r, b.spacing);
                for (int gx = cellMinX; gx <= cellMaxX; gx++) {
                    for (int gz = cellMinZ; gz <= cellMaxZ; gz++) {
                        long bp = cellChunk(b, seed, gx, gz);
                        int bx = unpackX(bp);
                        int bz = unpackZ(bp);
                        if (Math.abs(bx - cx) > r || Math.abs(bz - cz) > r) {
                            continue;
                        }
                        if (b == a && bx == cx && bz == cz) {
                            continue;
                        }
                        if (!before(b, bx, bz, a, cx, cz, seed)) {
                            continue;
                        }
                        if (!chanceOk(b, seed, gx, gz) || !spawnOk(b, li, bx, bz)) {
                            continue;
                        }
                        if (!biomePrefilter(li, dim.info(), b, bx, bz)) {
                            continue;
                        }
                        return false;
                    }
                }
            }
            return true;
        }
        int maxR = 0;
        for (GenEntry f : dim.fixedOrRings()) {
            maxR = Math.max(maxR, window(a, f));
        }
        if (li.fixed() == null) {
            return true;
        }
        for (FixedResolver.Solution s : li.fixed().solutionsNear(li, snap, dim, cx, cz, maxR, true)) {
            if (s.entry() == a && s.point() == c.fixedPoint()) {
                continue;
            }
            int r = window(a, s.entry());
            if (Math.abs(s.cx() - cx) > r || Math.abs(s.cz() - cz) > r) {
                continue;
            }
            if (before(s.entry(), s.cx(), s.cz(), a, cx, cz, seed)) {
                return false;
            }
        }
        return true;
    }

    // 在名义中心（命中区块 + 8，不做区块内随机偏移）查一次群系。
    // y 取：地表类 = 海平面，地下 / 洞穴 = 区间中点（autoRange 用维度区间），absolute = 区间中点
    static boolean biomePrefilter(LevelInfo li, DimInfo di, GenEntry b, int bx, int bz) {
        if (b.biomes.any()) {
            return true;
        }
        if (b.biomes.matchesNothing()) {
            return false;
        }
        // 「放在」多选：任一种放法的名义高度上群系对得上就算过预筛
        for (StructureEntry place : b.places) {
            if (b.biomes.test(li.biome((bx << 4) + 8, nominalY(place, di), (bz << 4) + 8))) {
                return true;
            }
        }
        return false;
    }

    static int nominalY(GenEntry b, DimInfo di) {
        return nominalY(b.src, di);
    }

    static int nominalY(StructureEntry place, DimInfo di) {
        StructureEntry.PositionRules p = place.position();
        HeightMode mode = p.heightMode();
        int rel = p.relativeToSeaLevel() ? di.seaLevel() : 0;
        return switch (mode) {
            case SURFACE -> di.hasCeiling() ? (di.caveMin() + di.caveMax()) / 2 : di.seaLevel();
            case WATER_SURFACE, SURFACE_OFFSET -> di.seaLevel();
            case UNDERGROUND -> p.autoRange() ? (di.undergroundMin() + di.undergroundMax()) / 2
                    : (p.minY() + p.maxY()) / 2 + rel;
            case CAVE_FLOOR -> p.autoRange() ? (di.caveMin() + di.caveMax()) / 2 : (p.minY() + p.maxY()) / 2;
            case ABSOLUTE -> (p.minY() + p.maxY()) / 2 + rel;
        };
    }

    public static double raceKey(GenEntry e, int cx, int cz, long seed) {
        double u = Mix.unit(Mix.mix(seed, cx, cz, e.salt, Mix.C_PRI));
        return Math.log(u) / e.weight;
    }

    public static boolean before(GenEntry b, int bx, int bz, GenEntry a, int ax, int az, long seed) {
        if (b.priority != a.priority) {
            return b.priority > a.priority;
        }
        double kb = raceKey(b, bx, bz, seed);
        double ka = raceKey(a, ax, az, seed);
        if (kb != ka) {
            return kb > ka;
        }
        int c = b.id.compareTo(a.id);
        if (c != 0) {
            return c < 0;
        }
        return pack(bx, bz) < pack(ax, az);
    }

    // 线程内缓存几格就够：同一区块的 isPlacementChunk 和两次 findGenerationPoint 紧挨着调

    private static final class Cache {
        private static final int SLOTS = 4;
        private final Object[] lis = new Object[SLOTS];
        private final long[] versions = new long[SLOTS];
        private final long[] chunks = new long[SLOTS];
        private final Object[] values = new Object[SLOTS];
        private int next;

        @SuppressWarnings("unchecked")
        @Nullable
        List<Cand> get(LevelInfo li, long version, int cx, int cz) {
            long c = pack(cx, cz);
            for (int i = 0; i < SLOTS; i++) {
                if (lis[i] == li && versions[i] == version && chunks[i] == c) {
                    return (List<Cand>) values[i];
                }
            }
            return null;
        }

        void put(LevelInfo li, long version, int cx, int cz, List<Cand> v) {
            int i = next;
            next = (next + 1) % SLOTS;
            lis[i] = li;
            versions[i] = version;
            chunks[i] = pack(cx, cz);
            values[i] = v;
        }
    }
}
