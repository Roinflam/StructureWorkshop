package pers.roinflam.structworkshop.worldgen;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.Nullable;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

/**
 * 固定坐标 / 环形分布（设计 5.5，P1）。
 * <p>
 * 每个点在中心区块 c0 周围 8 区块内按螺旋顺序找第一个「完整判定通过」的区块（出生点距离、avoid、地形判定；
 * 不和别的结构比重叠——固定点之间的重叠在候选阶段按排序裁决，网格结构一律让固定点）。
 * 第一次有区块问到这附近时才求；同一个点并发问到时只算一次。
 * <p>
 * <b>解出来就落盘</b>到 {@code <world>/structworkshop/fixed.json}（IO 线程写），开服时读回；之后不管参数怎么改都不再重算——
 * 不然改了参数、重启后按新快照重解可能落到另一个区块，旧解所在区块已经生成过，「全世界就 3 个」就变成 4 个。
 * 要按新参数重选只能手动 {@link #relocate}（「重新选址」）。没找到合格区块的点不落盘（这次开服内记着，参数改了再试）。
 */
public final class FixedResolver {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    /** 每个点往外找的半径（区块）。 */
    public static final int SEARCH = 8;

    /** 一个点解在了哪个区块。 */
    public record Solution(GenEntry entry, int point, int cx, int cz) {
    }

    /** 落盘的一条：区块坐标 + 解出时的 revision。 */
    public record Stored(int cx, int cz, int revision) {
    }

    @Nullable
    private final Path file;
    private final ConcurrentHashMap<String, Stored> stored = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CompletableFuture<Stored>> solving = new ConcurrentHashMap<>();
    /** 这次开服里没解出来的点：键 → 当时的 revision。 */
    private final ConcurrentHashMap<String, Integer> unsolved = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, long[]> rings = new ConcurrentHashMap<>();
    private final AtomicBoolean saveQueued = new AtomicBoolean();

    /** @param file 落盘位置；null 表示只在内存里（测试用） */
    public FixedResolver(@Nullable Path file) {
        this.file = file;
        if (file != null && Files.isRegularFile(file)) {
            try {
                JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                    JsonObject o = e.getValue().getAsJsonObject();
                    stored.put(e.getKey(), new Stored(o.get("x").getAsInt(), o.get("z").getAsInt(),
                            o.has("revision") ? o.get("revision").getAsInt() : 0));
                }
            } catch (Exception ex) {
                LOGGER.warn("structworkshop: could not read {}, fixed points will be solved again", file, ex);
            }
        }
    }

    /**
     * 只在内存里的副本：带着已经解出的点，之后新解出的不落盘。定位、估算拿草稿算时用，
     * 免得把还没应用的参数解出来的点写进这个世界的 fixed.json。
     */
    public FixedResolver overlay() {
        FixedResolver copy = new FixedResolver(null);
        copy.stored.putAll(stored);
        return copy;
    }

    @Nullable
    public Path file() {
        return file;
    }

    public static String key(LevelInfo li, String id, int point) {
        return li.dim().location() + "|" + id + "|" + point;
    }

    /** 已经落盘的解（只读视图）。 */
    public Map<String, Stored> stored() {
        return java.util.Collections.unmodifiableMap(stored);
    }

    /** 这个条目有没有按旧 revision 解出来的点（列表挂黄点「固定点是按旧参数选的址」）。 */
    public boolean staleFor(String id, int revision) {
        String mid = "|" + id + "|";
        for (Map.Entry<String, Stored> e : stored.entrySet()) {
            if (e.getKey().contains(mid) && e.getValue().revision() != revision) {
                return true;
            }
        }
        return false;
    }

    /** 「重新选址」：清掉这个条目在所有维度的记录，下次问到时按当前参数重算。 */
    public void relocate(String id) {
        String mid = "|" + id + "|";
        stored.keySet().removeIf(k -> k.contains(mid));
        unsolved.keySet().removeIf(k -> k.contains(mid));
        solving.keySet().removeIf(k -> k.contains(mid));
        scheduleSave();
    }

    // ------------------------------------------------------------------
    // 点
    // ------------------------------------------------------------------

    /** 这个条目在本维度的各个点的中心区块（打包的 x / z），下标就是点序号。 */
    public long[] points(LevelInfo li, GenEntry e) {
        if (e.mode == PlacementMode.FIXED) {
            List<StructureEntry.FixedPoint> fixed = e.src.placement().fixed();
            long[] out = new long[fixed.size()];
            for (int i = 0; i < out.length; i++) {
                StructureEntry.FixedPoint p = fixed.get(i);
                // 不在本维度的点给一个永远够不着的位置，保持下标稳定
                out[i] = p.dim().equals(li.dim().location())
                        ? CandidateResolver.pack(p.x() >> 4, p.z() >> 4) : Long.MIN_VALUE;
            }
            return out;
        }
        if (e.mode == PlacementMode.RINGS) {
            StructureEntry.Rings r = e.src.placement().rings();
            int dist = e.ringDistance;
            String k = li.seed() + "|" + e.salt + "|" + r.count() + "|" + dist + "|" + r.spread();
            return rings.computeIfAbsent(k, x -> ringPositions(li.seed() ^ e.salt, r.count(), dist, r.spread()));
        }
        return new long[0];
    }

    /**
     * 环形分布的各点：照原版 ChunkGeneratorStructureState.generateRingPositions 的排法
     * （半径 4·distance + distance·圈号·6 ± 抖动，第一圈 spread 个、之后每圈递增），随机源用 seed ^ salt；
     * 不做原版按群系挪位置那步，改由求解时的螺旋查找。
     */
    public static long[] ringPositions(long seed, StructureEntry.Rings rings) {
        return ringPositions(seed, rings.count(), rings.distance(), rings.spread());
    }

    public static long[] ringPositions(long seed, int ringCount, int ringDistance, int ringSpread) {
        int count = Math.max(0, ringCount);
        int distance = Math.max(1, ringDistance);
        long[] out = new long[count];
        RandomSource random = new LegacyRandomSource(seed);
        double angle = random.nextDouble() * Math.PI * 2.0D;
        int inRing = 0;
        int ring = 0;
        int perRing = Math.max(1, ringSpread);
        for (int j = 0; j < count; j++) {
            double radius = (double) (4 * distance + distance * ring * 6)
                    + (random.nextDouble() - 0.5D) * (double) distance * 2.5D;
            int x = (int) Math.round(Math.cos(angle) * radius);
            int z = (int) Math.round(Math.sin(angle) * radius);
            out[j] = CandidateResolver.pack(x, z);
            angle += (Math.PI * 2D) / (double) perRing;
            inRing++;
            if (inRing == perRing) {
                ring++;
                inRing = 0;
                perRing += 2 * perRing / (ring + 1);
                perRing = Math.max(1, Math.min(perRing, count - j));
                angle += random.nextDouble() * Math.PI * 2.0D;
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 求解
    // ------------------------------------------------------------------

    /**
     * 本维度所有固定 / 环形条目里，解落在 (cx, cz) 周围 maxR 区块里的那些。
     * solve 为假时只看已经解出来的（REENTRY 守卫里的便宜路径用）。
     */
    public List<Solution> solutionsNear(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, int cx, int cz,
                                        int maxR, boolean solve) {
        List<Solution> out = null;
        int reach = maxR + SEARCH;
        for (GenEntry e : dim.fixedOrRings()) {
            long[] pts = points(li, e);
            for (int i = 0; i < pts.length; i++) {
                if (pts[i] == Long.MIN_VALUE) {
                    continue;
                }
                int px = CandidateResolver.unpackX(pts[i]);
                int pz = CandidateResolver.unpackZ(pts[i]);
                if (Math.abs(px - cx) > reach || Math.abs(pz - cz) > reach) {
                    continue;
                }
                Stored s = solve ? solve(li, snap, dim, e, i, px, pz) : stored.get(key(li, e.id, i));
                if (s == null) {
                    continue;
                }
                if (Math.abs(s.cx() - cx) <= maxR && Math.abs(s.cz() - cz) <= maxR) {
                    if (out == null) {
                        out = new ArrayList<>(2);
                    }
                    out.add(new Solution(e, i, s.cx(), s.cz()));
                }
            }
        }
        return out == null ? List.of() : out;
    }

    /** 本维度这个条目全部点的解（定位、估算用；会触发求解）。没解出来的点跳过。 */
    public List<Solution> allSolutions(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, GenEntry e) {
        List<Solution> out = new ArrayList<>();
        long[] pts = points(li, e);
        for (int i = 0; i < pts.length; i++) {
            if (pts[i] == Long.MIN_VALUE) {
                continue;
            }
            Stored s = solve(li, snap, dim, e, i, CandidateResolver.unpackX(pts[i]), CandidateResolver.unpackZ(pts[i]));
            if (s != null) {
                out.add(new Solution(e, i, s.cx(), s.cz()));
            }
        }
        return out;
    }

    @Nullable
    Stored solve(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, GenEntry e, int point, int c0x, int c0z) {
        String k = key(li, e.id, point);
        Stored s = stored.get(k);
        if (s != null) {
            return s;
        }
        Integer failedAt = unsolved.get(k);
        if (failedAt != null && failedAt == e.src.revision()) {
            return null;
        }
        CompletableFuture<Stored> mine = new CompletableFuture<>();
        CompletableFuture<Stored> other = solving.putIfAbsent(k, mine);
        if (other != null) {
            return other.join();
        }
        Stored result = null;
        try {
            result = CandidateResolver.unguarded(() -> search(li, dim, e, c0x, c0z));
            if (result != null) {
                stored.put(k, result);
                scheduleSave();
            } else {
                unsolved.put(k, e.src.revision());
            }
        } catch (RuntimeException ex) {
            LOGGER.error("structworkshop: solving fixed point {} failed", k, ex);
        } finally {
            mine.complete(result);
            solving.remove(k, mine);
        }
        return result;
    }

    /** 螺旋找第一个合格区块：一圈一圈往外，每圈从左下角起逆时针走。最多 17×17 = 289 次判定。 */
    @Nullable
    private Stored search(LevelInfo li, GenSnapshot.DimIndex dim, GenEntry e, int c0x, int c0z) {
        for (int ring = 0; ring <= SEARCH; ring++) {
            if (ring == 0) {
                if (accept(li, dim, e, c0x, c0z)) {
                    return new Stored(c0x, c0z, e.src.revision());
                }
                continue;
            }
            int x = c0x - ring;
            int z = c0z - ring;
            int[][] dirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
            for (int[] d : dirs) {
                for (int step = 0; step < ring * 2; step++) {
                    if (accept(li, dim, e, x, z)) {
                        return new Stored(x, z, e.src.revision());
                    }
                    x += d[0];
                    z += d[1];
                }
            }
        }
        return null;
    }

    private boolean accept(LevelInfo li, GenSnapshot.DimIndex dim, GenEntry e, int cx, int cz) {
        if (!CandidateResolver.spawnOk(e, li, cx, cz)) {
            return false;
        }
        boolean avoid = CandidateResolver.guarded(() -> CandidateResolver.avoidOk(li, e, cx, cz));
        if (!avoid) {
            return false;
        }
        NoiseTerrainSampler ts = new NoiseTerrainSampler(li.generator(), li.rs(), li.heights());
        return Evaluator.evaluate(e, li.seed(), dim.info(), ts, cx, cz, null, null, null, false).passed();
    }

    // ------------------------------------------------------------------
    // 落盘
    // ------------------------------------------------------------------

    private void scheduleSave() {
        if (file == null) {
            return;
        }
        if (saveQueued.compareAndSet(false, true)) {
            WgExecutors.io().execute(() -> {
                saveQueued.set(false);
                saveNow();
            });
        }
    }

    /** 同步写一次（关服时、测试里用）。 */
    public synchronized void saveNow() {
        if (file == null) {
            return;
        }
        JsonObject root = new JsonObject();
        TreeMap<String, Stored> sorted = new TreeMap<>(stored);
        for (Map.Entry<String, Stored> e : sorted.entrySet()) {
            JsonObject o = new JsonObject();
            o.addProperty("x", e.getValue().cx());
            o.addProperty("z", e.getValue().cz());
            o.addProperty("revision", e.getValue().revision());
            root.add(e.getKey(), o);
        }
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            // Windows 上目标文件正被别处打开（读回、杀毒软件扫描）时替换会被拒，稍等重试几次
            for (int attempt = 0; ; attempt++) {
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    break;
                } catch (java.nio.file.AccessDeniedException denied) {
                    if (attempt >= 4) {
                        throw denied;
                    }
                    try {
                        Thread.sleep(25L * (attempt + 1));
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw denied;
                    }
                }
            }
        } catch (IOException ex) {
            LOGGER.error("structworkshop: could not write {}", file, ex);
        }
    }
}
