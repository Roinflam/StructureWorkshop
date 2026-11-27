package pers.roinflam.structworkshop.worldgen;

import java.util.List;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

/**
 * 「自然生成到了这个区块会怎么判」的完整复现：网格、概率、出生点、避让、自家重叠，再按排序逐个跑地形判定，
 * 第一个通过的才是真正放下的那个。定位的预测、分布估算、/sw debug 都用它，和生成线程走的是同一套代码，
 * 只是多记下了「被拒在哪一步」。
 */
final class Judge {
    private Judge() {
    }

    /** reject 为空表示这个条目会在这里生成，decision 就是它的放置结果。 */
    record Verdict(@Nullable RejectReason reject, @Nullable Decision decision) {
        boolean passed() {
            return decision != null;
        }
    }

    /**
     * @param fixedPoint 固定 / 环形分布的点序号；网格条目传 -1
     */
    static Verdict judge(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, GenEntry e, int fixedPoint,
                         int cx, int cz) {
        long seed = li.seed();
        if (fixedPoint < 0) {
            int cellX = Math.floorDiv(cx, e.spacing);
            int cellZ = Math.floorDiv(cz, e.spacing);
            if (CandidateResolver.cellChunk(e, seed, cellX, cellZ) != CandidateResolver.pack(cx, cz)) {
                return new Verdict(RejectReason.GRID, null);
            }
            if (!CandidateResolver.chanceOk(e, seed, cellX, cellZ)) {
                return new Verdict(RejectReason.CHANCE, null);
            }
        }
        if (!CandidateResolver.spawnOk(e, li, cx, cz)) {
            return new Verdict(RejectReason.SPAWN_DISTANCE, null);
        }
        CandidateResolver.Cand self = new CandidateResolver.Cand(e, fixedPoint, cx, cz);
        RejectReason r = CandidateResolver.guarded(() -> CandidateResolver.filter(li, snap, dim, self));
        if (r != null) {
            return new Verdict(r, null);
        }
        List<CandidateResolver.Cand> cands = CandidateResolver.candidates(li, snap, cx, cz);
        NoiseTerrainSampler ts = new NoiseTerrainSampler(li.generator(), li.rs(), li.heights());
        for (CandidateResolver.Cand c : cands) {
            boolean me = c.entry() == e && c.fixedPoint() == fixedPoint;
            Evaluator.Result res = Evaluator.evaluate(c.entry(), seed, dim.info(), ts, cx, cz, null, null, null,
                    false);
            if (me) {
                return res.passed() ? new Verdict(null, res.decision) : new Verdict(res.reject, null);
            }
            if (res.passed()) {
                // 同一个区块里排在前面的自家结构先放成了
                return new Verdict(RejectReason.OVERLAP, null);
            }
        }
        return new Verdict(RejectReason.OVERLAP, null);
    }
}
