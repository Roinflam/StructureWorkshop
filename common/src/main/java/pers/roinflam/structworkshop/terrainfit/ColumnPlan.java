package pers.roinflam.structworkshop.terrainfit;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** 一列的目标高度：只用几何量和噪声，不碰世界，所以相邻区块各自算的结果能接上。 */
public final class ColumnPlan {
    private ColumnPlan() {
    }

    @Nullable
    public static ColumnTarget plan(int x, int z, List<Fit> fits, List<BoundingBox> caps, FitParams p, long seed,
                                    int minBuildHeight) {
        int cap = Integer.MAX_VALUE;
        for (BoundingBox b : caps) {
            if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) {
                cap = Math.min(cap, b.minY() - 1);
            }
        }
        int t = Integer.MIN_VALUE, floor = Integer.MIN_VALUE, hi = Integer.MAX_VALUE;
        boolean fill = false, skirt = false;
        for (Fit f : fits) {
            BoundingBox b = f.box();
            int ddx = x < b.minX() ? b.minX() - x : x > b.maxX() ? x - b.maxX() : 0;
            int ddz = z < b.minZ() ? b.minZ() - z : z > b.maxZ() ? z - b.maxZ() : 0;
            if (ddx == 0 && ddz == 0) {
                // 自存结构的占地归它自己的地基管
                if (f.skirtOnly()) {
                    continue;
                }
                int top = b.minY() - 1;
                boolean under = true;
                // 一侧地面低得接不上（大件、或贴着同一结构里低一截的农田）：底下也按坡垫，靠那一侧的边照原样悬着，不留土墙
                if (f.landing() != null) {
                    int c = (int) Math.floor(f.landing().cone(x, z, FitParams.LAND_RATE));
                    if (c < top) {
                        top = c;
                        under = false;
                    }
                }
                if (top >= t) {
                    t = top;
                    fill = under && !f.tiny() && f.hover() >= FitParams.FILL_HOVER;
                    floor = t - (f.tiny() ? FitParams.TINY_DEPTH : FitParams.HARD);
                    skirt = false;
                    hi = t;
                }
                continue;
            }
            if (f.tiny() || f.width() <= 0) {
                continue;
            }
            // 不可信 piece 只有它盖到的区块知道，矩形外的列本来也轮不到这里算
            BoundingBox r = f.rect();
            if (r != null && (x < r.minX() || x > r.maxX() || z < r.minZ() || z > r.maxZ())) {
                continue;
            }
            double d = Math.sqrt(ddx * ddx + ddz * ddz);
            if (d > f.width() || f.landing() != null && f.landing().soft(x, z)) {
                continue;
            }
            double s = f.groundTop() - drop(x, z, d - 1, seed);
            if (f.landing() != null) {
                s = Math.min(s, f.landing().cone(x, z, FitParams.LAND_RATE));
            }
            int tt = (int) Math.round(s);
            if (tt > t) {
                t = tt;
                fill = f.hover() >= FitParams.FILL_HOVER;
                skirt = true;
                // 坡宽了以后外圈的目标可能比地面层低二三十格，下限跟着这一列的目标走
                floor = tt - p.maxDepth();
                hi = f.groundTop();
            }
        }
        if (t == Integer.MIN_VALUE) {
            return null;
        }
        t = Math.min(t, cap);
        if (t <= minBuildHeight + 1) {
            return null;
        }
        return new ColumnTarget(t, fill, skirt, floor, 1, Math.min(hi, cap), cap);
    }

    /**
     * 削高最低能削到哪：从 piece 的地面层起，每往外 2 格升 1 格（不取整）。几个 piece 都够得着时取最高的，
     * 只削大家都嫌高的地方。在任何 piece 的占地里（keep）不削。fill 是这一列补的目标，不削到它以下。
     * 这只是下限，真正削到哪还要看四周削不动的地面（CutField）。
     */
    @Nullable
    public static CutTarget cut(int x, int z, List<Fit> fits, List<BoundingBox> keep, @Nullable ColumnTarget fill) {
        for (BoundingBox b : keep) {
            if (x >= b.minX() && x <= b.maxX() && z >= b.minZ() && z <= b.maxZ()) {
                return null;
            }
        }
        double t = Double.NEGATIVE_INFINITY;
        int base = 0;
        for (Fit f : fits) {
            BoundingBox b = f.box();
            int ddx = x < b.minX() ? b.minX() - x : x > b.maxX() ? x - b.maxX() : 0;
            int ddz = z < b.minZ() ? b.minZ() - z : z > b.maxZ() ? z - b.maxZ() : 0;
            if (ddx == 0 && ddz == 0) {
                return null;
            }
            if (f.tiny() || f.cutWidth() <= 0) {
                continue;
            }
            // 不可信 piece 只有它盖到的区块知道，矩形外的列当它不存在，CutField 会让坡在矩形边上收回原地面
            BoundingBox r = f.rect();
            if (r != null && (x < r.minX() || x > r.maxX() || z < r.minZ() || z > r.maxZ())) {
                continue;
            }
            double d = Math.sqrt(ddx * ddx + ddz * ddz);
            if (d > f.cutWidth()) {
                continue;
            }
            double tt = f.groundTop() + FitParams.CUT_SLOPE * (d - 1);
            if (tt > t) {
                t = tt;
                base = f.groundTop();
            }
        }
        if (t == Double.NEGATIVE_INFINITY) {
            return null;
        }
        if (fill != null) {
            t = Math.max(t, fill.top());
        }
        return new CutTarget(t, base);
    }

    /** 离占地 e 格（到占地的距离减一）的列比地面层低多少。 */
    static double drop(int x, int z, double e, long seed) {
        return FitParams.RATE * e
                + FitParams.JIT * FitNoise.noise(seed, x, z, FitParams.JIT_CELL, FitParams.JIT_SALT) * Math.min(1, e / 2);
    }
}
