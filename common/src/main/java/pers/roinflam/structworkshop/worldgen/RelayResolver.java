package pers.roinflam.structworkshop.worldgen;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.worldgen.CandidateResolver.Cand;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

/**
 * 分块接力（设计 5.9）：比 248 宽的结构超出了一个起点能引用到的 ±8 区块，切成 15×15 区块一块，每块在自己的中心区块上
 * 放一个起点。起点本身（中心那块）还是原来的候选，其余的接力块排在起点偏移 15 区块整数倍的区块上。
 * <p>
 * 块宽 15 区块（240 格）：中心 ±7 区块是块的范围，外扩 12 格的融合范围还落在 ±8 区块的引用范围里。
 * 每个区块只属于一块，所以 piece 的盒子互不重叠，每个区块只放一次。整个结构的位置由起点区块上的判定决定，
 * 那是纯计算，接力块重算一遍得到同样的结果，不需要等起点区块生成。
 */
public final class RelayResolver {
    public static final int STEP = 15;
    private static final int HALF = STEP / 2;

    private RelayResolver() {
    }

    /** 区块上的一块：decision 是整个结构的判定，box 是这一块管的范围，pos 给起点定位用。 */
    public record Slice(Decision decision, BoundingBox box, BlockPos pos) {
    }

    /** 以区块 (ax, az) 为中心的块和结构盒的交集；不相交返回 null。 */
    @Nullable
    public static BoundingBox tile(BoundingBox box, int ax, int az) {
        int minX = Math.max(box.minX(), (ax - HALF) << 4);
        int maxX = Math.min(box.maxX(), ((ax + HALF) << 4) + 15);
        int minZ = Math.max(box.minZ(), (az - HALF) << 4);
        int maxZ = Math.min(box.maxZ(), ((az + HALF) << 4) + 15);
        if (minX > maxX || minZ > maxZ) {
            return null;
        }
        return new BoundingBox(minX, box.minY(), minZ, maxX, box.maxY(), maxZ);
    }

    /** 区块 (ax, az) 上这个判定的一块；普通结构就是整个结构。不相交返回 null。 */
    @Nullable
    static Slice slice(Decision d, int ax, int az) {
        if (!d.entry().big) {
            return new Slice(d, d.box(), d.locatePos());
        }
        BoundingBox b = tile(d.box(), ax, az);
        if (b == null) {
            return null;
        }
        return new Slice(d, b, new BlockPos((b.minX() + b.maxX()) / 2, d.locatePos().getY(),
                (b.minZ() + b.maxZ()) / 2));
    }

    static WorkshopStage hostStage(List<Slice> slices) {
        for (Slice s : slices) {
            if (s.decision().entry().stage == WorkshopStage.LATE) {
                return WorkshopStage.LATE;
            }
        }
        return WorkshopStage.NORMAL;
    }

    /** 起点相对本区块的偏移能不能落一块（起点自己那块走正常流程，不算）。 */
    public static boolean aligned(int dx, int dz, int reach) {
        return (dx != 0 || dz != 0) && Math.abs(dx) <= reach && Math.abs(dz) <= reach
                && Math.floorMod(dx, STEP) == 0 && Math.floorMod(dz, STEP) == 0;
    }

    private static int reach(GenEntry e) {
        return (e.half >> 4) + 2 + HALF;
    }

    /** 便宜的判断：这个区块上可能有接力块。isPlacementChunk 用，别的结构集的 exclusion 也可能问到这里。 */
    static boolean any(LevelInfo li, GenSnapshot snap, int cx, int cz) {
        return !near(li, snap, cx, cz, !CandidateResolver.reentered()).isEmpty();
    }

    /** 接力块落在这个区块上的大结构的候选（cx / cz 是它们的起点区块），没做地形判定。 */
    static List<Cand> near(LevelInfo li, GenSnapshot snap, int cx, int cz, boolean solve) {
        GenSnapshot.DimIndex dim = snap.dim(li.dim());
        if (dim == null) {
            return List.of();
        }
        long seed = li.seed();
        List<Cand> out = null;
        for (GenEntry e : dim.grid()) {
            if (!e.big) {
                continue;
            }
            int r = reach(e);
            int cellMinX = Math.floorDiv(cx - r, e.spacing);
            int cellMaxX = Math.floorDiv(cx + r, e.spacing);
            int cellMinZ = Math.floorDiv(cz - r, e.spacing);
            int cellMaxZ = Math.floorDiv(cz + r, e.spacing);
            for (int gx = cellMinX; gx <= cellMaxX; gx++) {
                for (int gz = cellMinZ; gz <= cellMaxZ; gz++) {
                    long p = CandidateResolver.cellChunk(e, seed, gx, gz);
                    int ox = CandidateResolver.unpackX(p);
                    int oz = CandidateResolver.unpackZ(p);
                    if (!aligned(cx - ox, cz - oz, r)) {
                        continue;
                    }
                    if (!CandidateResolver.chanceOk(e, seed, gx, gz) || !CandidateResolver.spawnOk(e, li, ox, oz)) {
                        continue;
                    }
                    if (out == null) {
                        out = new ArrayList<>(1);
                    }
                    out.add(new Cand(e, -1, ox, oz));
                }
            }
        }
        int fixedReach = -1;
        for (GenEntry e : dim.fixedOrRings()) {
            if (e.big) {
                fixedReach = Math.max(fixedReach, reach(e));
            }
        }
        if (fixedReach >= 0 && li.fixed() != null) {
            for (FixedResolver.Solution s : li.fixed().solutionsNear(li, snap, dim, cx, cz, fixedReach, solve)) {
                if (s.entry().big && aligned(cx - s.cx(), cz - s.cz(), reach(s.entry()))) {
                    if (out == null) {
                        out = new ArrayList<>(1);
                    }
                    out.add(new Cand(s.entry(), s.point(), s.cx(), s.cz()));
                }
            }
        }
        return out == null ? List.of() : out;
    }
}
