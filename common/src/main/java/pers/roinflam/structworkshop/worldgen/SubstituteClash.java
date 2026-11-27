package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.ScatteredFeaturePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces;
import net.minecraft.world.level.levelgen.structure.structures.IglooPieces;
import net.minecraft.world.level.levelgen.structure.structures.OceanRuinPieces;
import net.minecraft.world.level.levelgen.structure.structures.ShipwreckPieces;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

/**
 * 整座顶替会不会压到邻近结构（设计 17.6「顶替出来的建筑和邻近结构」）。
 * 邻居全按种子推算：每个结构集在附近的落点照原版 createStructures 的挑法跑一遍 Structure.generate，
 * 只用噪声和群系源，不读世界、不加载区块，所以结果和区块生成先后无关。
 */
public final class SubstituteClash {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 别的结构从起点区块最多铺出多远：原版拼图 max_distance_from_center 的上限。再远的会漏判。 */
    static final int REACH = 128;
    private static final int ANY_Y_MIN = -4096, ANY_Y_MAX = 4096;
    private static final ThreadLocal<int[]> PROBING = ThreadLocal.withInitial(() -> new int[1]);
    private static final Set<ResourceLocation> WARNED = ConcurrentHashMap.newKeySet();
    private static final AtomicLong CHECKED = new AtomicLong();
    private static final AtomicLong CLASHED = new AtomicLong();

    private SubstituteClash() {
    }

    /** with = 被压到的结构，at = 它的起点区块。 */
    public record Clash(ResourceLocation with, ChunkPos at) {
    }

    private record Hit(Holder<Structure> structure, StructureStart start) {
    }

    // 按对象本身比较，不走 equals（快照是 record，逐项比太慢）
    private record Same(@Nullable Object o) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Same s && s.o == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(o);
        }
    }

    private record Key(Same state, ResourceLocation carrier, long chunk, BoundingBox own, Same original, Same gen,
                       Same overrides, Same library) {
    }

    private static final int CACHE_MAX = 4096;
    private static final ConcurrentHashMap<Key, Optional<Clash>> CACHE = new ConcurrentHashMap<>();

    /** 正在推算邻居时为真：这时被问到的顶替承载结构直接给出顶替者本身，不再往下查，免得互相递归。 */
    static boolean probing() {
        return PROBING.get()[0] > 0;
    }

    public static long checked() {
        return CHECKED.get();
    }

    public static long clashed() {
        return CLASHED.get();
    }

    /**
     * own 是顶替者的盒子；original 是被顶替的原结构（拿不到时为 null，这时任何重叠都算）。
     * 原结构在这里本来就会压到的那几块不算：顶替得不比原来大，行为和原版一样。
     */
    @Nullable
    static Clash check(Holder<Structure> carrier, @Nullable Structure original, BoundingBox own,
                       Structure.GenerationContext ctx, LevelInfo li) {
        CHECKED.incrementAndGet();
        // 一次要把附近的结构推算一遍（几十毫秒，碰上大结构要更久），/locate 在主线程上问过的区块生成时还会再问，记下来。
        // 结论只看种子、坐标和眼下的规则与结构库，规则或结构库换了快照就是新键
        Key key = new Key(new Same(li.rs()), idOf(carrier), ctx.chunkPos().toLong(), own, new Same(original),
                new Same(GenSnapshot.current()), new Same(SwServices.overrides().snapshot()),
                new Same(WorldgenServiceImpl.INSTANCE.library()));
        Optional<Clash> known = CACHE.get(key);
        if (known == null) {
            Run run = new Run();
            known = Optional.ofNullable(compute(carrier, original, own, ctx, li, run));
            // 推算某个邻居时抛了异常，这次的结论不作数，下次再问重新算
            if (!run.failed) {
                if (CACHE.size() >= CACHE_MAX) {
                    CACHE.clear();
                }
                CACHE.put(key, known);
            }
        }
        if (known.isPresent()) {
            CLASHED.incrementAndGet();
        }
        return known.orElse(null);
    }

    static void clear() {
        CACHE.clear();
    }

    private static final class Run {
        boolean failed;
    }

    @Nullable
    private static Clash compute(Holder<Structure> carrier, @Nullable Structure original, BoundingBox own,
                                 Structure.GenerationContext ctx, LevelInfo li, Run run) {
        BoundingBox a = own.inflatedBy(1);
        ChunkPos c = ctx.chunkPos();
        int minCx = SectionPos.blockToSectionCoord(a.minX() - REACH);
        int maxCx = SectionPos.blockToSectionCoord(a.maxX() + REACH);
        int minCz = SectionPos.blockToSectionCoord(a.minZ() - REACH);
        int maxCz = SectionPos.blockToSectionCoord(a.maxZ() + REACH);
        int[] guard = PROBING.get();
        guard[0]++;
        try {
            List<BoundingBox> orig = null;
            Registry<StructureTemplatePool> pools = ctx.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
            for (Holder<StructureSet> h : li.possibleSets()) {
                StructureSet set = h.value();
                boolean mine = contains(set, carrier.value());
                List<ChunkPos> starts = starts(li, set.placement(), minCx, minCz, maxCx, maxCz);
                // 整套 generate 要跑噪声定高度（每次一两毫秒），先按这个集最远铺多远把水平上够不着的起点筛掉
                JigsawReach.Reach reach = starts.isEmpty() ? null : reach(set, ctx.structureTemplateManager(), pools);
                for (ChunkPos p : starts) {
                    if (mine && p.equals(c)) {
                        continue;
                    }
                    if (reach != null && !reach.touches(p.getMinBlockX(), p.getMinBlockZ(), a)) {
                        continue;
                    }
                    Hit hit = simulate(set, p, ctx, run);
                    if (hit == null) {
                        continue;
                    }
                    // 两座顶替互相压：起点排在前面的留下，后面的让开；两边各自算出同一个结论
                    boolean sub = hit.structure().value() instanceof WorkshopStructure ws && ws.substitute();
                    if (sub && !before(p, idOf(hit.structure()), c, idOf(carrier))) {
                        continue;
                    }
                    for (StructurePiece piece : hit.start().getPieces()) {
                        BoundingBox b = footprint(piece);
                        if (!a.intersects(b)) {
                            continue;
                        }
                        // 对方也是顶替时不豁免：它的盒子是顶替者的，原结构碰没碰到它只是碰巧，豁免了两边都不让
                        if (!sub) {
                            if (orig == null) {
                                orig = originalBoxes(original, ctx);
                            }
                            if (touchesAny(orig, b)) {
                                continue;
                            }
                        }
                        return new Clash(idOf(hit.structure()), p);
                    }
                }
            }
            return null;
        } finally {
            guard[0]--;
        }
    }

    /** 集里每种结构都能估出范围时取并集，有一种估不出就是 null。 */
    @Nullable
    static JigsawReach.Reach reach(StructureSet set, StructureTemplateManager mgr, Registry<StructureTemplatePool> pools) {
        JigsawReach.Reach out = null;
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            JigsawReach.Reach r = JigsawReach.of(e.structure().value(), mgr, pools);
            if (r == null) {
                return null;
            }
            out = out == null ? r : out.union(r);
        }
        return out;
    }

    /** 这个集在 [minCx, maxCx] × [minCz, maxCz] 里会落起点的区块（含 frequency 和 exclusion）。 */
    static List<ChunkPos> starts(LevelInfo li, StructurePlacement pl, int minCx, int minCz, int maxCx, int maxCz) {
        List<ChunkPos> out = new ArrayList<>();
        long seed = li.seed();
        if (pl instanceof RandomSpreadStructurePlacement rs) {
            int sp = rs.spacing();
            for (int gx = Math.floorDiv(minCx, sp); gx <= Math.floorDiv(maxCx, sp); gx++) {
                for (int gz = Math.floorDiv(minCz, sp); gz <= Math.floorDiv(maxCz, sp); gz++) {
                    ChunkPos p = rs.getPotentialStructureChunk(seed, gx * sp, gz * sp);
                    if (inside(p, minCx, minCz, maxCx, maxCz) && pl.isStructureChunk(li.state(), p.x, p.z)) {
                        out.add(p);
                    }
                }
            }
        } else if (pl instanceof ConcentricRingsStructurePlacement cr) {
            List<ChunkPos> ring = li.state().getRingPositionsFor(cr);
            if (ring != null) {
                for (ChunkPos p : ring) {
                    if (inside(p, minCx, minCz, maxCx, maxCz) && pl.isStructureChunk(li.state(), p.x, p.z)) {
                        out.add(p);
                    }
                }
            }
        } else {
            for (int x = minCx; x <= maxCx; x++) {
                for (int z = minCz; z <= maxCz; z++) {
                    if (pl.isStructureChunk(li.state(), x, z)) {
                        out.add(new ChunkPos(x, z));
                    }
                }
            }
        }
        return out;
    }

    private static boolean inside(ChunkPos p, int minCx, int minCz, int maxCx, int maxCz) {
        return p.x >= minCx && p.x <= maxCx && p.z >= minCz && p.z <= maxCz;
    }

    /** 照原版 ChunkGenerator.createStructures 对一个集的挑法：按权重抽，失败的拿掉接着抽。 */
    @Nullable
    private static Hit simulate(StructureSet set, ChunkPos p, Structure.GenerationContext ctx, Run run) {
        List<StructureSet.StructureSelectionEntry> list = set.structures();
        if (list.isEmpty()) {
            return null;
        }
        if (list.size() == 1) {
            return attempt(list.get(0).structure(), p, ctx, run);
        }
        List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(list);
        WorldgenRandom r = new WorldgenRandom(new LegacyRandomSource(0L));
        r.setLargeFeatureSeed(ctx.seed(), p.x, p.z);
        int total = 0;
        for (StructureSet.StructureSelectionEntry e : left) {
            total += e.weight();
        }
        while (!left.isEmpty() && total > 0) {
            int j = r.nextInt(total);
            int k = 0;
            for (StructureSet.StructureSelectionEntry e : left) {
                j -= e.weight();
                if (j < 0) {
                    break;
                }
                k++;
            }
            StructureSet.StructureSelectionEntry e = left.get(k);
            Hit hit = attempt(e.structure(), p, ctx, run);
            if (hit != null) {
                return hit;
            }
            left.remove(k);
            total -= e.weight();
        }
        return null;
    }

    @Nullable
    private static Hit attempt(Holder<Structure> h, ChunkPos p, Structure.GenerationContext ctx, Run run) {
        Structure s = h.value();
        try {
            StructureStart st = s.generate(ctx.registryAccess(), ctx.chunkGenerator(), ctx.biomeSource(),
                    ctx.randomState(), ctx.structureTemplateManager(), ctx.seed(), p, 0, ctx.heightAccessor(),
                    s.biomes()::contains);
            return st.isValid() ? new Hit(h, st) : null;
        } catch (RuntimeException ex) {
            // 真生成时它多半也会出错；这里当作没有，只记一次
            run.failed = true;
            if (WARNED.add(idOf(h))) {
                LOGGER.warn("structworkshop: could not predict structure {} while checking a replacement for overlaps",
                        idOf(h), ex);
            }
            return null;
        }
    }

    private static List<BoundingBox> originalBoxes(@Nullable Structure original, Structure.GenerationContext ctx) {
        if (original == null) {
            return List.of();
        }
        try {
            StructureStart st = original.generate(ctx.registryAccess(), ctx.chunkGenerator(), ctx.biomeSource(),
                    ctx.randomState(), ctx.structureTemplateManager(), ctx.seed(), ctx.chunkPos(), 0,
                    ctx.heightAccessor(), ctx.validBiome());
            if (!st.isValid()) {
                return List.of();
            }
            List<BoundingBox> out = new ArrayList<>();
            for (StructurePiece piece : st.getPieces()) {
                out.add(footprint(piece).inflatedBy(1));
            }
            return out;
        } catch (RuntimeException ex) {
            return List.of();
        }
    }

    /**
     * 放置时才按地面定高度的 piece，没放之前盒子 Y 是占位值（雪屋、沉船、海底废墟、埋藏的宝藏在 90，神庙、女巫小屋一类在 64），
     * 这些只按水平方向比。
     */
    static BoundingBox footprint(StructurePiece piece) {
        BoundingBox b = piece.getBoundingBox();
        if (piece instanceof ScatteredFeaturePiece || piece instanceof IglooPieces.IglooPiece
                || piece instanceof ShipwreckPieces.ShipwreckPiece || piece instanceof OceanRuinPieces.OceanRuinPiece
                || piece instanceof BuriedTreasurePieces.BuriedTreasurePiece) {
            return new BoundingBox(b.minX(), ANY_Y_MIN, b.minZ(), b.maxX(), ANY_Y_MAX, b.maxZ());
        }
        return b;
    }

    private static boolean touchesAny(List<BoundingBox> boxes, BoundingBox b) {
        for (BoundingBox o : boxes) {
            if (o.intersects(b)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(StructureSet set, Structure s) {
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            if (e.structure().value() == s) {
                return true;
            }
        }
        return false;
    }

    /** b（起点 pb）是否排在 a（起点 pa）前面。 */
    static boolean before(ChunkPos pb, ResourceLocation b, ChunkPos pa, ResourceLocation a) {
        if (pb.x != pa.x) {
            return pb.x < pa.x;
        }
        if (pb.z != pa.z) {
            return pb.z < pa.z;
        }
        return b.compareTo(a) < 0;
    }

    private static ResourceLocation idOf(Holder<Structure> h) {
        return h.unwrapKey().map(k -> k.location()).orElse(ResourceLocation.fromNamespaceAndPath("unknown", "unknown"));
    }
}
