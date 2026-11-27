package pers.roinflam.structworkshop.terrainfit;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.ReportedException;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.ScatteredFeaturePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.structures.IglooPieces;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.platform.BeardHint;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/**
 * 每个区块在结构、植被、积雪都放完之后跑一次：读本区块和四周引用到的结构，逐列往下补，再看高出来的地面要不要削低（DESIGN 19.5）。
 */
public final class TerrainFitFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "terrain_fit");
    public static final ResourceKey<PlacedFeature> PLACED = ResourceKey.create(Registries.PLACED_FEATURE, ID);

    public TerrainFitFeature() {
        super(NoneFeatureConfiguration.CODEC);
    }

    @FunctionalInterface
    public interface HoverFn {
        int hover(BoundingBox box, int groundTop);

        /** 裙边外面一圈地面；不知道地形时返回 null，裙边照固定坡度补、不收。soft 见 Landing.soft。 */
        @Nullable
        default Landing landing(Fit f, List<BoundingBox> soft) {
            return null;
        }

        /** 噪声地形在 (x, z) 的地面高度（最高一格 + 1，和 getHeight 同口径）；不知道时 Integer.MIN_VALUE。 */
        default int surface(int x, int z) {
            return Integer.MIN_VALUE;
        }
    }

    /** 按噪声地形算，结果进缓存。正式生成和 /sw terrain here 共用，两边结论一致。 */
    public static HoverFn noiseHover(ResourceKey<net.minecraft.world.level.Level> dim, ChunkGenerator gen,
                                     LevelHeightAccessor heights, RandomState rs) {
        SurfaceCache surface = SurfaceCache.of(gen, rs, heights);
        return new HoverFn() {
            @Override
            public int hover(BoundingBox box, int groundTop) {
                return HoverCache.get(dim, box, groundTop, () -> sampleHover(gen, heights, rs, box, groundTop));
            }

            @Override
            public Landing landing(Fit f, List<BoundingBox> soft) {
                return HoverCache.landing(dim, f, () -> {
                    try {
                        return Landing.sample(f, soft, (x, z) -> surface.height(x, z) - 1);
                    } catch (RuntimeException e) {
                        return null;
                    }
                });
            }

            @Override
            public int surface(int x, int z) {
                try {
                    return surface.height(x, z);
                } catch (RuntimeException e) {
                    return Integer.MIN_VALUE;
                }
            }
        };
    }

    /** /sw terrain here 用：每个 piece 为什么不补。 */
    @FunctionalInterface
    public interface Explain {
        void piece(StructureStart start, StructurePiece piece, @Nullable FitReason skipped);
    }

    /**
     * keep 是削高不碰的占地（本区块加四周 cutWidth 格里的 piece 盒子，只按 XZ 用）；
     * soft 是其中随地形起伏的拼图块（村道这类），它们底下的地面削高照样当地面看。
     */
    public record Collected(List<Fit> fits, List<BoundingBox> caps, List<BoundingBox> keep, List<BoundingBox> soft) {
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        FitRules rules = FitRules.current();
        // 远景模组自己的生成、/place feature 给的不是 WorldGenRegion，不补
        if (rules == null || !rules.enabled() || !(ctx.level() instanceof WorldGenRegion region)) {
            return false;
        }
        ServerLevel lv = region.getLevel();
        if (rules.dimensionOff(lv.dimension()) || region.dimensionType().hasCeiling()) {
            return false;
        }
        long t0 = System.nanoTime();
        ChunkPos cp = new ChunkPos(ctx.origin());
        String[] current = {null};
        boolean busy = false;
        try {
            busy = run(region, lv, ctx.chunkGenerator(), rules, cp, current);
        } catch (RuntimeException | LinkageError e) {
            // 地物里抛出去会直接崩服；别的模组的 piece 按别的版本编译时会抛 AbstractMethodError 这一类
            TerrainFitStats.error(e, current[0], lv.dimension(), cp);
        }
        TerrainFitStats.chunk(busy, System.nanoTime() - t0);
        return busy;
    }

    private static boolean run(WorldGenRegion region, ServerLevel lv, ChunkGenerator gen, FitRules rules, ChunkPos cp,
                               String[] current) {
        Collection<StructureStart> starts = startsAround(region, lv, cp);
        if (starts.isEmpty()) {
            return false;
        }
        FitParams p = rules.params();
        RandomState rs = lv.getChunkSource().randomState();
        ResourceKey<net.minecraft.world.level.Level> dim = lv.dimension();
        HoverFn hover = noiseHover(dim, gen, region, rs);
        Collected c = collect(starts, rules, cp, gen.getSeaLevel(), hover, null, current);
        if (c.fits().isEmpty()) {
            return false;
        }
        current[0] = null;
        long seed = region.getSeed();
        int minY = region.getMinBuildHeight();
        RegionColumn col = new RegionColumn(region);
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
        int cols = 0, blocks = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = x0 + lx, z = z0 + lz;
                ColumnTarget t = ColumnPlan.plan(x, z, c.fits(), c.caps(), p, seed, minY);
                if (t != null) {
                    int n = ColumnFiller.fill(col.at(x, z), t, p.waterMax());
                    if (n > 0) {
                        cols++;
                        blocks += n;
                    }
                }
            }
        }
        int cutCols = 0, cutBlocks = 0;
        if (p.cut()) {
            // 邻区块不在生成区域里时那几列当作读不到
            CutField.Area area = (x, z) -> region.hasChunk(SectionPos.blockToSectionCoord(x),
                    SectionPos.blockToSectionCoord(z)) ? col.at(x, z) : null;
            CutField.Result r = CutField.run(area, x0, z0, c.fits(), c.keep(), c.soft(), p, seed, minY);
            cutCols = r.columns();
            cutBlocks = r.blocks();
        }
        TerrainFitStats.filled(dim, cp, cols, blocks, cutCols, cutBlocks);
        return true;
    }

    private static Collection<StructureStart> startsAround(WorldGenRegion region, ServerLevel lv, ChunkPos cp) {
        StructureManager sm = lv.structureManager().forWorldGenRegion(region);
        Set<StructureStart> starts = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                // 取不到就跳过：别的模组自己建的生成区域半径可能不一样
                ChunkAccess c = chunkOrNull(region, cp.x + dx, cp.z + dz, ChunkStatus.STRUCTURE_REFERENCES);
                if (c == null) {
                    continue;
                }
                Map<Structure, LongSet> refs = c.getAllReferences();
                if (refs.isEmpty()) {
                    continue;
                }
                for (Map.Entry<Structure, LongSet> e : refs.entrySet()) {
                    LongIterator it = e.getValue().iterator();
                    while (it.hasNext()) {
                        long l = it.nextLong();
                        int sx = ChunkPos.getX(l), sz = ChunkPos.getZ(l);
                        if (Math.abs(sx - cp.x) > 8 || Math.abs(sz - cp.z) > 8) {
                            continue;
                        }
                        ChunkAccess sc = chunkOrNull(region, sx, sz, ChunkStatus.STRUCTURE_STARTS);
                        if (sc == null) {
                            continue;
                        }
                        StructureStart st = sm.getStartForStructure(SectionPos.bottomOf(sc), e.getKey(), sc);
                        if (st != null && st.isValid()) {
                            starts.add(st);
                        }
                    }
                }
            }
        }
        return starts;
    }

    // 生成区域取不到的区块不返回 null、直接抛异常（够不着的距离、状态不够都会抛），先问 hasChunk，再兜一层
    @Nullable
    private static ChunkAccess chunkOrNull(WorldGenRegion region, int x, int z, ChunkStatus status) {
        if (!region.hasChunk(x, z)) {
            return null;
        }
        try {
            return region.getChunk(x, z, status, false);
        } catch (ReportedException e) {
            return null;
        }
    }

    // 地面层的顶比噪声地形的顶高出几格；getBaseHeight 不含任何已放的方块，哪个区块来问都一样
    /**
     * 叠在同一结构另一块上面的部件（风车上半截、塔的上层）：脚下是那一块，不是地面。自己按半空的高度算裙边，
     * 目标比地面高几十格，整列放弃，还会盖掉下面那块的坡。下面那块盖住它一半以上占地、顶面挨着它的底才算。
     */
    static boolean stacked(StructureStart st, StructurePiece self) {
        BoundingBox box = self.getBoundingBox();
        long area = (long) box.getXSpan() * box.getZSpan();
        for (StructurePiece o : st.getPieces()) {
            if (o == self || o instanceof PoolElementStructurePiece pp
                    && pp.getElement().getProjection() != StructureTemplatePool.Projection.RIGID) {
                continue;
            }
            BoundingBox b = o.getBoundingBox();
            if (b.minY() >= box.minY() || b.maxY() < box.minY() - 1) {
                continue;
            }
            long ox = Math.min(b.maxX(), box.maxX()) - Math.max(b.minX(), box.minX()) + 1;
            long oz = Math.min(b.maxZ(), box.maxZ()) - Math.max(b.minZ(), box.minZ()) + 1;
            if (ox > 0 && oz > 0 && 2 * ox * oz >= area) {
                return true;
            }
        }
        return false;
    }

    private static List<BoundingBox> softBoxes(StructureStart st) {
        List<BoundingBox> out = new ArrayList<>();
        for (StructurePiece o : st.getPieces()) {
            if (o instanceof PoolElementStructurePiece pp
                    && pp.getElement().getProjection() != StructureTemplatePool.Projection.RIGID) {
                out.add(o.getBoundingBox());
            }
        }
        return out;
    }

    static int sampleHover(ChunkGenerator gen, LevelHeightAccessor region, RandomState rs, BoundingBox b, int groundTop) {
        Heightmap.Types hm = Heightmap.Types.OCEAN_FLOOR_WG;
        try {
            int best = gen.getBaseHeight((b.minX() + b.maxX()) >> 1, (b.minZ() + b.maxZ()) >> 1, hm, region, rs);
            int n = 1;
            if (b.getXSpan() > FitParams.HOVER_WIDE || b.getZSpan() > FitParams.HOVER_WIDE) {
                best = Math.max(best, gen.getBaseHeight(b.minX(), b.minZ(), hm, region, rs));
                best = Math.max(best, gen.getBaseHeight(b.maxX(), b.minZ(), hm, region, rs));
                best = Math.max(best, gen.getBaseHeight(b.minX(), b.maxZ(), hm, region, rs));
                best = Math.max(best, gen.getBaseHeight(b.maxX(), b.maxZ(), hm, region, rs));
                n = 5;
            }
            TerrainFitStats.sampled(n);
            return groundTop - (best - 1);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * 把起点里的 piece 收成本区块要用的 Fit 表和封顶表。current[0] 记着正在看的结构，出错时写进日志。
     */
    public static Collected collect(Collection<StructureStart> starts, FitRules rules, ChunkPos cp, int seaLevel,
                                    HoverFn hoverFn, @Nullable Explain explain, @Nullable String[] current) {
        FitParams p = rules.params();
        int w = p.reach(), h = p.cutHalo();
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ(), x1 = x0 + 15, z1 = z0 + 15;
        List<Fit> fits = new ArrayList<>();
        List<BoundingBox> caps = new ArrayList<>();
        List<BoundingBox> keep = new ArrayList<>();
        List<BoundingBox> soft = new ArrayList<>();
        Set<OwnKey> seenOwn = new HashSet<>();
        for (StructureStart st : starts) {
            Structure s = st.getStructure();
            FitRules.Verdict v = rules.verdict(s);
            if (current != null) {
                current[0] = v.id() == null ? s.getClass().getName() : v.id().toString();
            }
            FitReason decided = rules.resolve(v);
            boolean adaptive = s.terrainAdaptation() != TerrainAdjustment.NONE;
            Integer iglooShift = null;
            List<BoundingBox> stSoft = null;
            for (StructurePiece piece : st.getPieces()) {
                BoundingBox box = piece.getBoundingBox();
                BeardHint m;
                int gld = 0;
                boolean trusted = adaptive, skirtOnly = false;
                FitReason skip = decided.handled() ? null : decided;
                if (piece instanceof PoolElementStructurePiece pp) {
                    // 跟着地形走的投影盒 Y 不代表方块，也不进封顶表
                    if (pp.getElement().getProjection() != StructureTemplatePool.Projection.RIGID) {
                        if (box.maxX() >= x0 - h && box.minX() <= x1 + h && box.maxZ() >= z0 - h && box.minZ() <= z1 + h) {
                            keep.add(box);
                            soft.add(box);
                        }
                        explain(explain, st, piece, FitReason.NOT_RIGID);
                        continue;
                    }
                    gld = pp.getGroundLevelDelta();
                    trusted = true;
                } else if (piece instanceof WorkshopPiece wp) {
                    PieceData data = wp.data();
                    // 分块接力的每块都带整个结构的 PieceData，按整个结构算一次，块和块之间不出裙边
                    if (!data.valid() || !seenOwn.add(new OwnKey(data.sid(), data.origin()))) {
                        continue;
                    }
                    box = data.box();
                    gld = data.groundDelta();
                    trusted = true;
                    skirtOnly = true;
                    if (skip == null) {
                        skip = ownReason(data);
                    }
                } else if ((m = PlatformWorldgen.get().beardHint(piece)) != null) {
                    gld = m.getGroundLevelDelta();
                    TerrainAdjustment adj = m.getTerrainAdjustment();
                    if (FitRules.buried(adj) && skip == null) {
                        skip = FitReason.PIECE_BURY;
                    }
                    trusted = adj != TerrainAdjustment.NONE;
                } else if (piece instanceof ScatteredFeaturePiece) {
                    trusted = false;
                } else if (piece instanceof IglooPieces.IglooPiece) {
                    // 雪屋的盒子一直停在 y 90，放置时临时按地面挪上去、放完又挪回来，得自己照它的算法算一遍
                    if (iglooShift == null) {
                        iglooShift = iglooShift(st, hoverFn);
                    }
                    if (iglooShift != Integer.MIN_VALUE) {
                        // 放过的区块里盒子已经被 postProcess 挪到地面上了（templatePosition 会还原，盒子不会），扣掉挪过的
                        int moved = box.minY() - ((IglooPieces.IglooPiece) piece).templatePosition().getY();
                        box = box.moved(0, iglooShift - moved, 0);
                        trusted = true;
                    }
                }
                if (v.stableBox()) {
                    trusted = true;
                }
                if (box.maxX() < x0 - w || box.minX() > x1 + w || box.maxZ() < z0 - w || box.minZ() > z1 + w) {
                    continue;
                }
                boolean touches = box.maxX() >= x0 && box.minX() <= x1 && box.maxZ() >= z0 && box.minZ() <= z1;
                if (touches) {
                    caps.add(box);
                }
                if (box.maxX() >= x0 - h && box.minX() <= x1 + h && box.maxZ() >= z0 - h && box.minZ() <= z1 + h) {
                    keep.add(box);
                }
                if (skip != null) {
                    explain(explain, st, piece, skip);
                    continue;
                }
                if (!(piece instanceof WorkshopPiece) && stacked(st, piece)) {
                    explain(explain, st, piece, FitReason.STACKED);
                    continue;
                }
                int groundTop = box.minY() + gld - 1;
                if (groundTop < seaLevel - FitParams.WATER_BELOW_SEA) {
                    explain(explain, st, piece, FitReason.IN_WATER);
                    continue;
                }
                // 放置时才定高度的 piece，没放之前盒 Y 是占位值，只有和它相交的区块（那时已经放过）能用
                if (!trusted && !touches) {
                    explain(explain, st, piece, FitReason.UNTRUSTED_FAR);
                    continue;
                }
                // 不可信 piece 走到这里一定和本区块相交，盒子已是最终位置，悬空高度一样能按噪声算
                int hover = hoverFn.hover(box, groundTop);
                if (hover > p.maxDepth()) {
                    explain(explain, st, piece, FitReason.TOO_HIGH);
                    continue;
                }
                Fit f = Fit.of(box, groundTop, hover, p, skirtOnly, trusted);
                if (!f.tiny()) {
                    if (stSoft == null) {
                        stSoft = softBoxes(st);
                    }
                    boolean big = Math.min(box.getXSpan(), box.getZSpan()) >= FitParams.BIG_SPAN;
                    Landing land = hoverFn.landing(f, stSoft);
                    int under = hover;
                    // 别人的结构四面的坡都要接得上地面，不然要么底下垫实后接不上的那一侧露出一面土墙，要么往崖下铺一道土坡。
                    // 小件接不出平缓的坡就整个不补，大件允许陡一点，再不行只补四周、底下不垫。自存结构有自己的地基，照补
                    if (land != null && !skirtOnly && land.deficit(f, FitParams.NATURAL_RATE) > FitParams.DEFICIT_OK) {
                        if (!big) {
                            explain(explain, st, piece, FitReason.NO_SLOPE);
                            continue;
                        }
                        if (land.deficit(f, FitParams.LAND_RATE) > FitParams.DEFICIT_OK) {
                            under = 0;
                        }
                    }
                    f = f.with(under, land);
                }
                fits.add(f);
                explain(explain, st, piece, null);
            }
        }
        return new Collected(fits, caps, keep, soft);
    }

    // IglooPieces.IglooPiece.postProcess：按顶上那块模板 (3, 0, 0) 处的 WORLD_SURFACE_WG 高度挪 i - 91 格
    private static int iglooShift(StructureStart st, HoverFn hoverFn) {
        IglooPieces.IglooPiece top = null;
        for (StructurePiece pc : st.getPieces()) {
            if (pc instanceof IglooPieces.IglooPiece ip
                    && (top == null || ip.getBoundingBox().maxY() > top.getBoundingBox().maxY())) {
                top = ip;
            }
        }
        if (top == null) {
            return Integer.MIN_VALUE;
        }
        BlockPos at = top.templatePosition().offset(
                StructureTemplate.calculateRelativePosition(top.placeSettings(), new BlockPos(3, 0, 0)));
        int h = hoverFn.surface(at.getX(), at.getZ());
        return h == Integer.MIN_VALUE ? Integer.MIN_VALUE : h - IglooPieces.GENERATION_HEIGHT - 1;
    }

    private static void explain(@Nullable Explain explain, StructureStart st, StructurePiece piece,
                                @Nullable FitReason r) {
        if (explain != null) {
            explain.piece(st, piece, r);
        }
    }

    /** 自存结构落下的那种放法说了算（DESIGN 19.6）；补的话返回 null。 */
    @Nullable
    public static FitReason ownReason(PieceData data) {
        if (!FitHooks.ownFit.test(data)) {
            return FitReason.OWN_FIT_OFF;
        }
        if (data.blocks().air() == PlaceAir.KEEP_FLUIDS) {
            return FitReason.OWN_WATER;
        }
        TerrainAdjustment adapt = data.terrain().adapt();
        if (FitRules.buried(adapt)) {
            return FitReason.OWN_BURY;
        }
        if (adapt == TerrainAdjustment.NONE && data.terrain().foundation().mode() == FoundationMode.NONE) {
            return FitReason.OWN_NO_BLEND;
        }
        return null;
    }

    private record OwnKey(String sid, BlockPos origin) {
    }
}
