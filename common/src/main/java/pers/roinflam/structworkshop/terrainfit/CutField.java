package pers.roinflam.structworkshop.terrainfit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 削高按一片区域算（DESIGN 19.5「削高」）：本区块加四周 cutWidth 格。
 * 每列先有一个能削到的下限（离结构每 2 格升 1 格），再从削不动的列往里推：一列不能比旁边削不动的列低，
 * 也不能比旁边削的列低半格以上。这样坡的外沿和原地面齐平，孤立的一列削不下去，削出的面相邻两列最多差 1 格。
 */
public final class CutField {
    @FunctionalInterface
    public interface Area {
        /** 读不到（不在生成区域里）返回 null。返回的对象可以复用，用完一列再取下一列。 */
        @Nullable
        ColumnAccess at(int x, int z);
    }

    public record Result(int columns, int blocks) {
        public static final Result EMPTY = new Result(0, 0);
    }

    private static final byte FREE = 0, FIXED = 1, CUT = 2;
    private static final double DIAG = FitParams.CUT_SLOPE * Math.sqrt(2);

    private CutField() {
    }

    /** keep 里属于 soft 的是随地形起伏的拼图块（村道）：不削，但地面照样算数。 */
    public static Result run(Area area, int x0, int z0, List<Fit> fits, List<BoundingBox> keep,
                             List<BoundingBox> soft, FitParams p, long seed, int minY) {
        return run(area, x0, z0, fits, keep, soft, p, seed, minY, true);
    }

    /** write 为 false 时只算不写，返回本区块要削的列数（测试和排查用）。 */
    public static Result run(Area area, int x0, int z0, List<Fit> fits, List<BoundingBox> keep,
                             List<BoundingBox> soft, FitParams p, long seed, int minY, boolean write) {
        int[] heights = plan(area, x0, z0, fits, keep, soft, p, seed, minY);
        if (heights == null) {
            return Result.EMPTY;
        }
        int cols = 0, blocks = 0;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int top = heights[lx * 16 + lz];
                if (top == ColumnCutter.NONE) {
                    continue;
                }
                cols++;
                if (write) {
                    ColumnAccess col = area.at(x0 + lx, z0 + lz);
                    if (col != null) {
                        ColumnCutter.Scan s = ColumnCutter.scan(col, scanTop(fits, p), top);
                        blocks += ColumnCutter.apply(col, s, top);
                    }
                }
            }
        }
        return new Result(cols, blocks);
    }

    /** 本区块 16×16 列各削到多高（下标 lx·16 + lz，不削的是 NONE）；整个区块都不用削时返回 null。 */
    @Nullable
    public static int[] plan(Area area, int x0, int z0, List<Fit> fits, List<BoundingBox> keep,
                             List<BoundingBox> soft, FitParams p, long seed, int minY) {
        if (!p.cut() || fits.isEmpty()) {
            return null;
        }
        int loBase = Integer.MAX_VALUE;
        for (Fit f : fits) {
            if (!f.tiny() && f.cutWidth() > 0) {
                loBase = Math.min(loBase, f.groundTop());
            }
        }
        if (loBase == Integer.MAX_VALUE) {
            return null;
        }
        int depth = p.cutDepth(), h = p.cutHalo();
        int yTop = scanTop(fits, p), yLow = loBase - 2;
        Set<BoundingBox> softSet = Collections.newSetFromMap(new IdentityHashMap<>());
        softSet.addAll(soft);
        List<BoundingBox> solid = new ArrayList<>();
        for (BoundingBox b : keep) {
            if (!softSet.contains(b)) {
                solid.add(b);
            }
        }

        // 先看本区块有没有一列值得削，大多数区块到这里就结束
        boolean any = false;
        for (int lx = 0; lx < 16 && !any; lx++) {
            for (int lz = 0; lz < 16 && !any; lz++) {
                int x = x0 + lx, z = z0 + lz;
                CutTarget t = target(x, z, fits, keep, solid, p, seed, minY);
                if (t == null) {
                    continue;
                }
                ColumnAccess col = area.at(x, z);
                if (col == null) {
                    continue;
                }
                ColumnCutter.Scan s = ColumnCutter.scan(col, yTop, yLow);
                any = ColumnCutter.cuttable(col, s, t.floorY(), depth);
            }
        }
        if (!any) {
            return null;
        }

        int n = 16 + 2 * h, ox = x0 - h, oz = z0 - h;
        byte[] kind = new byte[n * n];
        double[] v = new double[n * n], cap = new double[n * n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                int c = i * n + j, x = ox + i, z = oz + j;
                ColumnAccess col = area.at(x, z);
                if (col == null) {
                    kind[c] = FREE;
                    continue;
                }
                ColumnCutter.Scan s = ColumnCutter.scan(col, yTop, yLow);
                int g = s.found() ? s.ground() : yLow;
                // 结构自己露在地面上的那几列不算地面，坡直接贴着结构的墙起；埋在地下或悬在半空的盒子底下照样是地面
                if (!s.fluid() && onSurface(x, z, g, solid)) {
                    kind[c] = FREE;
                    continue;
                }
                kind[c] = FIXED;
                v[c] = g;
                cap[c] = g;
                if (s.fluid() || !s.found()) {
                    continue;
                }
                CutTarget t = target(x, z, fits, keep, solid, p, seed, minY);
                if (t != null && ColumnCutter.eligible(col, s, t.floorY(), depth)) {
                    kind[c] = CUT;
                    v[c] = Math.min(t.top(), g);
                }
            }
        }

        // 只会往上抬，抬到原地面为止，几遍就收敛
        boolean changed = true;
        for (int pass = 0; changed && pass < 4 * n; pass++) {
            changed = false;
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) {
                    changed |= relax(kind, v, cap, n, i, j);
                }
            }
            for (int i = n - 1; i >= 0; i--) {
                for (int j = n - 1; j >= 0; j--) {
                    changed |= relax(kind, v, cap, n, i, j);
                }
            }
        }

        int[] out = new int[256];
        boolean cutAny = false;
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int c = (lx + h) * n + (lz + h);
                out[lx * 16 + lz] = ColumnCutter.NONE;
                if (kind[c] != CUT) {
                    continue;
                }
                int top = (int) Math.ceil(v[c] - 1e-7);
                if (top < cap[c]) {
                    out[lx * 16 + lz] = top;
                    cutAny = true;
                }
            }
        }
        return cutAny ? out : null;
    }

    // 比这再高的地面从窗口里任何一列看都削不动，当作这么高就够了；比最低的地面层低的也一样，不再往下找
    private static int scanTop(List<Fit> fits, FitParams p) {
        int hi = Integer.MIN_VALUE;
        for (Fit f : fits) {
            if (!f.tiny() && f.cutWidth() > 0) {
                hi = Math.max(hi, f.groundTop());
            }
        }
        return hi + p.cutDepth() + 2 * p.cutHalo() + 2;
    }

    @Nullable
    private static CutTarget target(int x, int z, List<Fit> fits, List<BoundingBox> keep, List<BoundingBox> solid,
                                    FitParams p, long seed, int minY) {
        ColumnTarget fill = ColumnPlan.plan(x, z, fits, solid, p, seed, minY);
        return ColumnPlan.cut(x, z, fits, keep, fill);
    }

    private static boolean onSurface(int x, int z, int g, List<BoundingBox> solid) {
        for (BoundingBox b : solid) {
            if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()
                    && g >= b.minY() - 2 && g <= b.maxY() + 1) {
                return true;
            }
        }
        return false;
    }

    private static boolean relax(byte[] kind, double[] v, double[] cap, int n, int i, int j) {
        int c = i * n + j;
        if (kind[c] != CUT || v[c] >= cap[c]) {
            return false;
        }
        double best = v[c];
        for (int di = -1; di <= 1; di++) {
            int a = i + di;
            if (a < 0 || a >= n) {
                continue;
            }
            for (int dj = -1; dj <= 1; dj++) {
                int b = j + dj;
                if ((di == 0 && dj == 0) || b < 0 || b >= n) {
                    continue;
                }
                int o = a * n + b;
                if (kind[o] == FREE) {
                    continue;
                }
                double w = di != 0 && dj != 0 ? DIAG : FitParams.CUT_SLOPE;
                best = Math.max(best, v[o] - w);
            }
        }
        best = Math.min(best, cap[c]);
        if (best > v[c] + 1e-9) {
            v[c] = best;
            return true;
        }
        return false;
    }
}
