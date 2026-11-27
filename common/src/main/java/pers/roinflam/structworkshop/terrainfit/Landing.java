package pers.roinflam.structworkshop.terrainfit;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 裙边外面紧挨着的一圈地面（噪声地形）。补的目标不超过「从这圈地面每往里一格最多升 rate 格」，
 * 坡就一定落回地面，不在外沿留直壁（DESIGN 19.5）。只取决于种子和坐标，哪个区块来算都一样。
 */
public final class Landing {
    private final int[] xs, zs, gs;
    private final int n, measured;
    private final List<BoundingBox> reach;

    // 噪声地形按 4 格一格插值，隔 8 格取一处、两处之间夹两个噪声格。两头差 2 格以内按低的一端推，单调的那段最多估低 2 格。
    // 同种子两片区域实测：外圈逐格 3439 列，这样取 815 列；补出来的 1816 列里 2 列差 1 格，没有更大的差
    static final int STRIDE = 8, FLAT = 2;
    private final Long2IntOpenHashMap at;
    private volatile Deficit def1, def2;

    private record Deficit(Fit f, double rate, int value) {
    }

    // 样本按地面高度从低到高排，cone 扫到地面本身已经不比当前最小值低就可以停（坡只会往上加）
    private Landing(int[] xs, int[] zs, int[] gs, int n, int measured, List<BoundingBox> reach) {
        this.measured = measured;
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        Arrays.sort(order, (a, b) -> Integer.compare(gs[a], gs[b]));
        this.xs = new int[n];
        this.zs = new int[n];
        this.gs = new int[n];
        this.at = new Long2IntOpenHashMap(n);
        for (int i = 0; i < n; i++) {
            int j = order[i];
            this.xs[i] = xs[j];
            this.zs[i] = zs[j];
            this.gs[i] = gs[j];
            at.put(key(xs[j], zs[j]), gs[j]);
        }
        this.n = n;
        this.reach = reach;
    }

    private static long key(int x, int z) {
        return (long) x << 32 | (z & 0xFFFFFFFFL);
    }

    public static Landing sample(Fit f, IntBinaryOperator ground) {
        return sample(f, List.of(), ground);
    }

    public static Landing sample(Fit f, List<BoundingBox> soft, IntBinaryOperator ground) {
        return sample(f, soft, ground, STRIDE, FLAT);
    }

    /**
     * 补的范围是占地加裙边（不可信 piece 的裙边到区块矩形边为止），外圈是范围外面紧挨着的那一圈格子。
     * 每一列地面都要算一整列噪声，所以外圈先连成路径，沿路径每 stride 格取一格；相邻两处高差不超过 flat 的，
     * 中间的格子记成两端较低的那个（宁低不高：估低了坡只是早一点埋进地里，估高了坡会在外沿悬出一截），
     * 高差大的那段二分补取到逐格。stride 1 就是逐格全取。ground 返回地面最高一格的 y。
     */
    public static Landing sample(Fit f, List<BoundingBox> soft, IntBinaryOperator ground, int stride, int flat) {
        BoundingBox b = f.box();
        int w = f.width();
        int x0 = b.minX() - w - 1, x1 = b.maxX() + w + 1, z0 = b.minZ() - w - 1, z1 = b.maxZ() + w + 1;
        // 离占地超过 width 的格子在不在软块上都不算范围里，够不着范围的软块先筛掉（村子的路能有几十段）
        List<BoundingBox> reach = new ArrayList<>();
        for (BoundingBox r : soft) {
            if (r.maxX() >= x0 && r.minX() <= x1 && r.maxZ() >= z0 && r.minZ() <= z1) {
                reach.add(r);
            }
        }
        int cap = 2 * (x1 - x0 + z1 - z0 + 4);
        int[] xs = new int[cap], zs = new int[cap];
        int n = 0;
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (inside(f, reach, x, z)) {
                    continue;
                }
                boolean edge = inside(f, reach, x + 1, z) || inside(f, reach, x - 1, z)
                        || inside(f, reach, x, z + 1) || inside(f, reach, x, z - 1);
                if (!edge) {
                    continue;
                }
                if (n == cap) {
                    cap *= 2;
                    xs = Arrays.copyOf(xs, cap);
                    zs = Arrays.copyOf(zs, cap);
                }
                xs[n] = x;
                zs[n] = z;
                n++;
            }
        }
        int[] gs = new int[n];
        int[] path = chain(xs, zs, n);
        int measured = 0;
        int s = 0;
        while (s < path.length) {
            int e = s;
            while (path[e + 1] >= 0) {
                e++;
            }
            int[] idx = new int[e - s + 1];
            for (int i = s; i <= e; i++) {
                idx[i - s] = path[i];
            }
            measured += walk(idx, xs, zs, gs, ground, Math.max(1, stride), flat);
            s = e + 2;
        }
        return new Landing(xs, zs, gs, n, measured, reach);
    }

    // 外圈格子按路径排好，一段一段用 -1 隔开。路径上相邻两格挨着（先找上下左右，没有再找斜角）。
    // 顺序只取决于格子集合本身，哪个区块来算都一样
    private static int[] chain(int[] xs, int[] zs, int n) {
        Long2IntOpenHashMap idx = new Long2IntOpenHashMap(n);
        idx.defaultReturnValue(-1);
        for (int i = 0; i < n; i++) {
            idx.put(key(xs[i], zs[i]), i);
        }
        boolean[] used = new boolean[n];
        int[] out = new int[2 * n];
        int p = 0;
        for (int i = 0; i < n; i++) {
            if (used[i]) {
                continue;
            }
            int cur = i;
            while (cur >= 0) {
                used[cur] = true;
                out[p++] = cur;
                int next = -1;
                for (int[] d : STEPS) {
                    int j = idx.get(key(xs[cur] + d[0], zs[cur] + d[1]));
                    if (j >= 0 && !used[j]) {
                        next = j;
                        break;
                    }
                }
                cur = next;
            }
            out[p++] = -1;
        }
        return Arrays.copyOf(out, p);
    }

    private static final int[][] STEPS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    private static int walk(int[] idx, int[] xs, int[] zs, int[] gs, IntBinaryOperator ground, int stride, int flat) {
        int m = idx.length;
        int got = 0;
        int prev = 0;
        gs[idx[0]] = ground.applyAsInt(xs[idx[0]], zs[idx[0]]);
        got++;
        for (int a = 0; a < m - 1; a = prev) {
            int c = Math.min(a + stride, m - 1);
            gs[idx[c]] = ground.applyAsInt(xs[idx[c]], zs[idx[c]]);
            got++;
            got += refine(idx, xs, zs, gs, ground, a, c, flat);
            prev = c;
        }
        return got;
    }

    private static int refine(int[] idx, int[] xs, int[] zs, int[] gs, IntBinaryOperator ground, int a, int c,
                              int flat) {
        if (c - a <= 1) {
            return 0;
        }
        int ga = gs[idx[a]], gc = gs[idx[c]];
        if (Math.abs(ga - gc) <= flat) {
            int lo = Math.min(ga, gc);
            for (int i = a + 1; i < c; i++) {
                gs[idx[i]] = lo;
            }
            return 0;
        }
        int mid = (a + c) >>> 1;
        gs[idx[mid]] = ground.applyAsInt(xs[idx[mid]], zs[idx[mid]]);
        return 1 + refine(idx, xs, zs, gs, ground, a, mid, flat) + refine(idx, xs, zs, gs, ground, mid, c, flat);
    }

    public int samples() {
        return n;
    }

    /** 真正去取了地面高度的格数（其余是按两端推的）。 */
    public int measured() {
        return measured;
    }

    /** (x, z) 最高能补到多高，坡才能以每格不超过 rate 的落差接回外面一圈地面。 */
    public double cone(int x, int z, double rate) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n; i++) {
            if (rate >= 0 && gs[i] - FitParams.LAND_MARGIN >= best) {
                break;
            }
            double dx = x - xs[i], dz = z - zs[i];
            double v = gs[i] - FitParams.LAND_MARGIN + rate * Math.sqrt(dx * dx + dz * dz);
            if (v < best) {
                best = v;
            }
        }
        return best;
    }

    /**
     * 挨着占地的一圈格子，按 rate 的坡最多能到多高；地面层比它高出多少就是差几格（≤ 0 表示四面都接得上）。
     * 只看补的范围以内的格子：不可信 piece 贴着区块边的那一侧，挨着的格子在范围外，就直接比那里的地面。
     */
    public int deficit(Fit f, double rate) {
        Deficit d = def1;
        if (d == null || d.rate() != rate || !d.f().equals(f)) {
            d = def2;
        }
        if (d != null && d.rate() == rate && d.f().equals(f)) {
            return d.value();
        }
        int v = computeDeficit(f, rate);
        Deficit nd = new Deficit(f, rate, v);
        if (def1 == null || def1.rate() == rate) {
            def1 = nd;
        } else {
            def2 = nd;
        }
        return v;
    }

    private int computeDeficit(Fit f, double rate) {
        BoundingBox b = f.box();
        double worst = Double.NEGATIVE_INFINITY;
        for (int x = b.minX() - 1; x <= b.maxX() + 1; x++) {
            worst = Math.max(worst, f.groundTop() - near(f, x, b.minZ() - 1, rate));
            worst = Math.max(worst, f.groundTop() - near(f, x, b.maxZ() + 1, rate));
        }
        for (int z = b.minZ(); z <= b.maxZ(); z++) {
            worst = Math.max(worst, f.groundTop() - near(f, b.minX() - 1, z, rate));
            worst = Math.max(worst, f.groundTop() - near(f, b.maxX() + 1, z, rate));
        }
        return (int) Math.ceil(worst);
    }

    private double near(Fit f, int x, int z, double rate) {
        if (!inside(f, reach, x, z)) {
            long k = key(x, z);
            if (at.containsKey(k)) {
                return at.get(k);
            }
        }
        return cone(x, z, rate);
    }

    /** 同一结构里随地形起伏的部件（农田、村道）压着的列：裙边不往上铺，坡在它边上落回它的高度。 */
    public boolean soft(int x, int z) {
        // 只问补的范围里的列（ColumnPlan 先判了离占地不超过 width），范围外的软块已经筛掉
        return in(reach, x, z);
    }

    private static boolean in(List<BoundingBox> boxes, int x, int z) {
        for (BoundingBox r : boxes) {
            if (x >= r.minX() && x <= r.maxX() && z >= r.minZ() && z <= r.maxZ()) {
                return true;
            }
        }
        return false;
    }

    /** 在占地里，或在裙边里（离占地不超过 width，不在随地形部件上，不可信的还要在区块矩形里）。 */
    static boolean inside(Fit f, List<BoundingBox> soft, int x, int z) {
        BoundingBox b = f.box();
        int ddx = x < b.minX() ? b.minX() - x : x > b.maxX() ? x - b.maxX() : 0;
        int ddz = z < b.minZ() ? b.minZ() - z : z > b.maxZ() ? z - b.maxZ() : 0;
        if (ddx == 0 && ddz == 0) {
            return true;
        }
        if (in(soft, x, z)) {
            return false;
        }
        BoundingBox r = f.rect();
        if (r != null && (x < r.minX() || x > r.maxX() || z < r.minZ() || z > r.maxZ())) {
            return false;
        }
        return ddx * ddx + ddz * ddz <= f.width() * f.width();
    }
}
