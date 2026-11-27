package pers.roinflam.structworkshop.worldgen;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.BiomeCheck;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.SampleMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WaterRule;

/**
 * 单个结构在一个位置上的完整判定（设计 5.5 decide 第 1~6 步、3.3 高度模式）。
 * 自然生成、试放、估算、定位、排查都走这一份，地形从 {@link TerrainSampler} 取。
 * <p>
 * collect 为假时（自然生成）遇到第一条失败就返回，不拼文字；为真时（试放 / 只检查）每一项都跑一遍并记成 CheckLine。
 */
public final class Evaluator {
    /** 只检查时最多带回的行数，和 PlaceOutcome 的上限一致。 */
    private static final int MAX_LINES = 48;

    private Evaluator() {
    }

    public static final class Result {
        @Nullable
        public final Decision decision;
        @Nullable
        public final RejectReason reject;
        public final List<CheckLine> lines;
        /** 判定时算出的基准 Y（没算到为 Integer.MIN_VALUE）。 */
        public final int baseY;

        Result(@Nullable Decision decision, @Nullable RejectReason reject, List<CheckLine> lines, int baseY) {
            this.decision = decision;
            this.reject = reject;
            this.lines = lines;
            this.baseY = baseY;
        }

        public boolean passed() {
            return decision != null;
        }
    }

    /**
     * @param center 试放时给的水平中心（不做区块内随机偏移、不夹进 ±8 区块）；自然生成传 null
     * @param rot    指定朝向；null 按规则随机
     * @param mir    指定镜像；null 按规则随机
     */
    public static Result evaluate(GenEntry e, long seed, DimInfo di, TerrainSampler ts, int cx, int cz,
                                  @Nullable BlockPos center, @Nullable Rotation rot, @Nullable Mirror mir,
                                  boolean collect) {
        if (e.places.length <= 1) {
            return new Run(e, e.src, seed, di, ts, cx, cz, collect).go(center, rot, mir);
        }
        // 「放在」多选（设计 3.3a）：按顺序一种一种试，第一种通过的就用；朝向、区块内偏移各种放法共用
        int[] order = placeOrder(e, seed, cx, cz, center != null);
        Result first = null;
        List<CheckLine> failed = collect ? new ArrayList<>() : List.of();
        for (int k : order) {
            Result r = new Run(e, e.places[k], seed, di, ts, cx, cz, collect).go(center, rot, mir);
            if (r.passed()) {
                if (!collect) {
                    return r;
                }
                List<CheckLine> lines = new ArrayList<>(failed);
                lines.add(placeHeader(e, k, true));
                lines.addAll(r.lines);
                return new Result(r.decision, null, trim(lines), r.baseY);
            }
            if (first == null) {
                first = r;
            }
            if (collect) {
                failed.add(placeHeader(e, k, false));
                for (CheckLine l : r.lines) {
                    if (!l.ok()) {
                        failed.add(l);
                    }
                }
            }
        }
        return new Result(null, first.reject, collect ? trim(failed) : List.of(), first.baseY);
    }

    /**
     * 多选时各放法的尝试顺序：自然生成按 (种子, 区块, salt) 打乱，同一个世界、同一处结果不变；
     * 试放（给了中心）按列表顺序试，和客户端虚影的估算一致。
     */
    public static int[] placeOrder(GenEntry e, long seed, int cx, int cz, boolean trial) {
        int n = e.places.length;
        int[] order = new int[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        if (trial || n <= 1) {
            return order;
        }
        long h = Mix.mix(seed, cx, cz, e.salt, Mix.C_HMODE);
        for (int i = n - 1; i > 0; i--) {
            int j = Mix.below(Mix.mix(h, i, Mix.C_HMODE), i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        return order;
    }

    private static CheckLine placeHeader(GenEntry e, int k, boolean ok) {
        String mode = e.places[k].position().heightMode().getSerializedName();
        // 标题行一律 ok = true：它只说明下面几行按哪种放法判定，原因看后面真正没过的那行
        return new CheckLine(RejectReason.NO_FLOOR, true, Component.translatable(
                ok ? "structworkshop.wg.detail.place_ok" : "structworkshop.wg.detail.place_fail",
                String.valueOf(k + 1), Component.translatable("structworkshop.enum.height_mode." + mode)));
    }

    /** 多选时拼起来的检查行超过上限：先丢没通过那几种的细节，保留最后（通过的那种）的完整检查。 */
    private static List<CheckLine> trim(List<CheckLine> lines) {
        if (lines.size() <= MAX_LINES) {
            return List.copyOf(lines);
        }
        return List.copyOf(lines.subList(lines.size() - MAX_LINES, lines.size()));
    }

    /**
     * 自然生成时结构最小角：以 ctr 为中心，再夹进起点区块（左下角 x0）±8 区块能引用到的范围——
     * 整个 start 盒（piece 盒外扩 12）必须落在 [x0 − 128, x0 + 143] 里（设计 5.9）。
     * 比 248 宽的夹不进去，直接以 ctr 为中心，超出的部分由接力起点管（{@link RelayResolver}）。
     */
    public static int clampMin(int ctr, int w, int x0) {
        if (w > SwIds.SINGLE_START_MAX) {
            return ctr - w / 2;
        }
        return Mth.clamp(ctr - w / 2, x0 + SwIds.START_MIN_OFFSET, x0 + SwIds.START_MAX_EDGE + 1 - w);
    }

    /** 朝向：从允许的几个里按 (种子, 区块, salt) 均匀取。 */
    public static Rotation rotationFor(GenEntry e, long seed, int cx, int cz) {
        return e.rotations[Mix.below(Mix.mix(seed, cx, cz, e.salt, Mix.C_ROT), e.rotations.length)];
    }

    public static Mirror mirrorFor(GenEntry e, long seed, int cx, int cz) {
        return e.mirrors[Mix.below(Mix.mix(seed, cx, cz, e.salt, Mix.C_MIR), e.mirrors.length)];
    }

    /**
     * 取样点（3.3）：最长边 ≤ 32 时四角 + 中心；≤ 96 再加四边中点；更大时 3×3 网格 + 四个四分点。
     * 第 0 个永远是中心（sample = center 用它）。
     */
    static int sampleCount(int w, int d) {
        int m = Math.max(w, d);
        return m <= 32 ? 5 : m <= 96 ? 9 : 13;
    }

    static void samplePoints(int minX, int minZ, int w, int d, int[] px, int[] pz) {
        int maxX = minX + w - 1;
        int maxZ = minZ + d - 1;
        int midX = minX + w / 2;
        int midZ = minZ + d / 2;
        int n = sampleCount(w, d);
        px[0] = midX;
        pz[0] = midZ;
        px[1] = minX;
        pz[1] = minZ;
        px[2] = maxX;
        pz[2] = minZ;
        px[3] = minX;
        pz[3] = maxZ;
        px[4] = maxX;
        pz[4] = maxZ;
        if (n >= 9) {
            px[5] = midX;
            pz[5] = minZ;
            px[6] = midX;
            pz[6] = maxZ;
            px[7] = minX;
            pz[7] = midZ;
            px[8] = maxX;
            pz[8] = midZ;
        }
        if (n >= 13) {
            int qx1 = minX + w / 4;
            int qx3 = minX + (3 * w) / 4;
            int qz1 = minZ + d / 4;
            int qz3 = minZ + (3 * d) / 4;
            px[9] = qx1;
            pz[9] = qz1;
            px[10] = qx3;
            pz[10] = qz1;
            px[11] = qx1;
            pz[11] = qz3;
            px[12] = qx3;
            pz[12] = qz3;
        }
    }

    static int compose(int[] v, int n, SampleMode mode) {
        switch (mode) {
            case LOWEST: {
                int m = v[0];
                for (int i = 1; i < n; i++) {
                    m = Math.min(m, v[i]);
                }
                return m;
            }
            case HIGHEST: {
                int m = v[0];
                for (int i = 1; i < n; i++) {
                    m = Math.max(m, v[i]);
                }
                return m;
            }
            case CENTER:
                return v[0];
            default: {
                long s = 0;
                for (int i = 0; i < n; i++) {
                    s += v[i];
                }
                return (int) Math.round((double) s / n);
            }
        }
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private static String biomeName(Holder<Biome> h) {
        return h.unwrapKey().map(k -> k.location().toString()).orElse("?");
    }

    /** 一次判定的临时状态。 */
    private static final class Run {
        final GenEntry e;
        /** 这次按哪种放法判定（只有一种时就是 e.src）。 */
        final StructureEntry src;
        final long seed;
        final DimInfo di;
        final TerrainSampler ts;
        final int cx;
        final int cz;
        final boolean collect;
        final List<CheckLine> lines;
        RejectReason first;

        Run(GenEntry e, StructureEntry src, long seed, DimInfo di, TerrainSampler ts, int cx, int cz,
            boolean collect) {
            this.e = e;
            this.src = src;
            this.seed = seed;
            this.di = di;
            this.ts = ts;
            this.cx = cx;
            this.cz = cz;
            this.collect = collect;
            this.lines = collect ? new ArrayList<>() : List.of();
        }

        /** 记一项结果；返回 true 表示可以继续（通过了，或者在收集模式下）。 */
        boolean check(RejectReason reason, boolean ok, String key, Object... args) {
            if (!ok && first == null) {
                first = reason;
            }
            if (collect && lines.size() < MAX_LINES) {
                lines.add(new CheckLine(reason, ok, Component.translatable(key, args)));
            }
            return ok || collect;
        }

        void note(RejectReason reason, String key, Object... args) {
            if (collect && lines.size() < MAX_LINES) {
                lines.add(new CheckLine(reason, true, Component.translatable(key, args)));
            }
        }

        Result fail(int baseY) {
            return new Result(null, first, collect ? List.copyOf(lines) : List.of(), baseY);
        }

        int randIn(int lo, int hi) {
            if (hi < lo) {
                int t = lo;
                lo = hi;
                hi = t;
            }
            return lo + Mix.below(Mix.mix(seed, cx, cz, e.salt, Mix.C_Y), hi - lo + 1);
        }

        Result go(@Nullable BlockPos center, @Nullable Rotation rotIn, @Nullable Mirror mirIn) {
            Rotation rot = rotIn != null ? rotIn : rotationFor(e, seed, cx, cz);
            Mirror mir = mirIn != null ? mirIn : mirrorFor(e, seed, cx, cz);
            int sx = e.size.getX();
            int sy = e.size.getY();
            int sz = e.size.getZ();
            boolean swap = rot == Rotation.CLOCKWISE_90 || rot == Rotation.COUNTERCLOCKWISE_90;
            int w = swap ? sz : sx;
            int d = swap ? sx : sz;
            int minX;
            int minZ;
            if (center == null) {
                int x0 = cx << 4;
                int z0 = cz << 4;
                int ctrX = x0 + Mix.below(Mix.mix(seed, cx, cz, e.salt, Mix.C_OFFX), 16);
                int ctrZ = z0 + Mix.below(Mix.mix(seed, cx, cz, e.salt, Mix.C_OFFZ), 16);
                minX = clampMin(ctrX, w, x0);
                minZ = clampMin(ctrZ, d, z0);
            } else {
                minX = center.getX() - w / 2;
                minZ = center.getZ() - d / 2;
            }
            int maxX = minX + w - 1;
            int maxZ = minZ + d - 1;
            int midX = minX + w / 2;
            int midZ = minZ + d / 2;

            int n = sampleCount(w, d);
            int[] px = new int[13];
            int[] pz = new int[13];
            samplePoints(minX, minZ, w, d, px, pz);

            StructureEntry.PositionRules p = src.position();
            HeightMode mode = p.heightMode();
            boolean forcedCave = mode == HeightMode.SURFACE && di.hasCeiling();
            if (forcedCave) {
                mode = HeightMode.CAVE_FLOOR;
                note(RejectReason.NO_FLOOR, "structworkshop.wg.detail.ceiling_cave");
            }
            int sink = src.effectiveSink();
            int base;
            int biomeY;
            int lowestFloor = Integer.MAX_VALUE;
            int voidY = ts.minBuildY() + 1;

            switch (mode) {
                case SURFACE, SURFACE_OFFSET -> {
                    int[] floor = new int[n];
                    int[] surf = new int[n];
                    boolean hasVoid = false;
                    for (int i = 0; i < n; i++) {
                        floor[i] = ts.floorY(px[i], pz[i]);
                        hasVoid |= floor[i] <= voidY;
                    }
                    int ground = compose(floor, n, p.sample());
                    if (!check(RejectReason.NO_FLOOR, !hasVoid, hasVoid ? "structworkshop.wg.detail.void"
                            : "structworkshop.wg.detail.ground", String.valueOf(ground))) {
                        return fail(ground);
                    }
                    if (hasVoid) {
                        return fail(ground);
                    }
                    if (mode == HeightMode.SURFACE) {
                        int minDepth = Integer.MAX_VALUE;
                        int maxDepth = 0;
                        for (int i = 0; i < n; i++) {
                            surf[i] = ts.surfY(px[i], pz[i]);
                            int depth = Math.max(0, surf[i] - floor[i]);
                            minDepth = Math.min(minDepth, depth);
                            maxDepth = Math.max(maxDepth, depth);
                        }
                        if (!waterCheck(p, minDepth, maxDepth)) {
                            return fail(ground);
                        }
                    }
                    if (!slopeCheck(floor, n, p.maxSlope())) {
                        return fail(ground);
                    }
                    base = mode == HeightMode.SURFACE ? ground : ground + randIn(p.minY(), p.maxY());
                    biomeY = ground;
                    for (int i = 0; i < n; i++) {
                        lowestFloor = Math.min(lowestFloor, floor[i]);
                    }
                }
                case WATER_SURFACE -> {
                    int[] floor = new int[n];
                    int[] surf = new int[n];
                    int minDepth = Integer.MAX_VALUE;
                    boolean hasVoid = false;
                    for (int i = 0; i < n; i++) {
                        floor[i] = ts.floorY(px[i], pz[i]);
                        surf[i] = ts.surfY(px[i], pz[i]);
                        hasVoid |= surf[i] <= voidY;
                        minDepth = Math.min(minDepth, Math.max(0, surf[i] - floor[i]));
                    }
                    int water = compose(surf, n, p.sample());
                    if (!check(RejectReason.NO_FLOOR, !hasVoid, hasVoid ? "structworkshop.wg.detail.void"
                            : "structworkshop.wg.detail.ground", String.valueOf(water)) || hasVoid) {
                        return fail(water);
                    }
                    boolean deep = minDepth >= p.minWaterDepth();
                    if (!check(RejectReason.WATER, deep, "structworkshop.wg.detail.water_surface",
                            String.valueOf(minDepth), String.valueOf(p.minWaterDepth()))) {
                        return fail(water);
                    }
                    if (!slopeCheck(surf, n, p.maxSlope())) {
                        return fail(water);
                    }
                    base = water;
                    biomeY = water;
                }
                case UNDERGROUND -> {
                    int lo;
                    int hi;
                    if (p.autoRange()) {
                        lo = di.undergroundMin();
                        hi = di.undergroundMax();
                        if (di.undergroundFallback()) {
                            note(RejectReason.NOT_SOLID, "structworkshop.wg.detail.void_dimension");
                        }
                    } else {
                        int off = p.relativeToSeaLevel() ? di.seaLevel() : 0;
                        lo = p.minY() + off;
                        hi = p.maxY() + off;
                    }
                    base = randIn(lo, hi);
                    int originY = base - sink + p.yOffset();
                    int top = originY + sy - 1;
                    for (int i = 0; i < n; i++) {
                        lowestFloor = Math.min(lowestFloor, ts.floorY(px[i], pz[i]));
                    }
                    boolean covered = top <= lowestFloor - p.minCover();
                    if (!check(RejectReason.COVER, covered, "structworkshop.wg.detail.cover", String.valueOf(top),
                            String.valueOf(lowestFloor), String.valueOf(p.minCover()))) {
                        return fail(base);
                    }
                    int solid = 0;
                    int fluid = 0;
                    int total = 0;
                    for (int i = 0; i < n; i++) {
                        for (int y = originY; y <= top; y += 4) {
                            BlockState s = ts.block(px[i], y, pz[i]);
                            total++;
                            if (!s.getFluidState().isEmpty()) {
                                fluid++;
                            } else if (!s.isAir()) {
                                solid++;
                            }
                        }
                    }
                    double solidRatio = total == 0 ? 0 : (double) solid / total;
                    double fluidRatio = total == 0 ? 0 : (double) fluid / total;
                    boolean ok = solidRatio >= p.solidRatio() && fluidRatio <= 0.1;
                    if (!check(RejectReason.NOT_SOLID, ok, "structworkshop.wg.detail.solid", pct(solidRatio),
                            pct(fluidRatio), pct(p.solidRatio()))) {
                        return fail(base);
                    }
                    biomeY = originY + sy / 2;
                }
                case CAVE_FLOOR -> {
                    int lo;
                    int hi;
                    if (forcedCave || p.autoRange()) {
                        lo = di.caveMin();
                        hi = di.caveMax();
                        if (di.caveFallback()) {
                            note(RejectReason.NO_FLOOR, "structworkshop.wg.detail.void_dimension");
                        }
                    } else {
                        lo = Math.min(p.minY(), p.maxY());
                        hi = Math.max(p.minY(), p.maxY());
                    }
                    int start = randIn(lo, hi);
                    int found = Integer.MIN_VALUE;
                    for (int y = start; y > lo; y--) {
                        if (ts.block(midX, y, midZ).isAir() && ts.sturdyUp(midX, y - 1, midZ)) {
                            found = y;
                            break;
                        }
                    }
                    boolean has = found != Integer.MIN_VALUE;
                    if (!check(RejectReason.NO_FLOOR, has, has ? "structworkshop.wg.detail.cave_floor"
                                    : "structworkshop.wg.detail.cave_none", String.valueOf(has ? found : start),
                            String.valueOf(has ? start : lo)) || !has) {
                        return fail(Integer.MIN_VALUE);
                    }
                    base = found;
                    int slope = p.maxSlope();
                    if (slope >= 0) {
                        boolean corners = true;
                        for (int i = 1; i <= 4 && corners; i++) {
                            corners = caveFloorNear(px[i], pz[i], base, slope);
                        }
                        if (!check(RejectReason.SLOPE, corners, "structworkshop.wg.detail.cave_corner",
                                String.valueOf(slope))) {
                            return fail(base);
                        }
                    }
                    if (p.needHeadroom()) {
                        int hn = Math.max(1, Math.min(sy, 8));
                        int air = 0;
                        for (int y = base; y < base + hn; y++) {
                            if (ts.block(midX, y, midZ).isAir()) {
                                air++;
                            }
                        }
                        double ratio = (double) air / hn;
                        if (!check(RejectReason.HEADROOM, ratio >= 0.7, "structworkshop.wg.detail.headroom", pct(ratio),
                                pct(0.7))) {
                            return fail(base);
                        }
                    }
                    biomeY = base - sink + p.yOffset() + sy / 2;
                }
                default -> {
                    int off = p.relativeToSeaLevel() ? di.seaLevel() : 0;
                    base = randIn(p.minY() + off, p.maxY() + off);
                    biomeY = base - sink + p.yOffset() + sy / 2;
                }
            }

            int originY = base - sink + p.yOffset();
            int topY = originY + sy - 1;
            int worldLo = ts.minBuildY() + 1;
            int worldHi = ts.maxBuildY() - 1;
            boolean inside = originY >= worldLo && topY <= worldHi;
            if (!check(RejectReason.OUT_OF_WORLD, inside, "structworkshop.wg.detail.out_of_world",
                    String.valueOf(originY), String.valueOf(topY), String.valueOf(worldLo),
                    String.valueOf(worldHi))) {
                return fail(base);
            }

            if (!e.biomes.any()) {
                Holder<Biome> b = ts.biome(midX, biomeY, midZ);
                boolean ok = e.biomes.test(b);
                Holder<Biome> bad = ok ? null : b;
                if (ok && e.src.where().biomeCheck() == BiomeCheck.CORNERS) {
                    for (int i = 1; i <= 4 && ok; i++) {
                        Holder<Biome> c = ts.biome(px[i], biomeY, pz[i]);
                        if (!e.biomes.test(c)) {
                            ok = false;
                            bad = c;
                        }
                    }
                }
                if (!check(RejectReason.BIOME, ok, "structworkshop.wg.detail.biome", biomeName(ok ? b : bad))) {
                    return fail(base);
                }
            } else if (collect) {
                note(RejectReason.BIOME, "structworkshop.wg.detail.biome",
                        biomeName(ts.biome(midX, biomeY, midZ)));
            }

            note(RejectReason.OUT_OF_WORLD, "structworkshop.wg.detail.height", String.valueOf(base),
                    String.valueOf(originY));

            if (first != null) {
                return fail(base);
            }
            BlockPos origin = new BlockPos(minX, originY, minZ);
            BoundingBox box = new BoundingBox(minX, originY, minZ, maxX, topY, maxZ);
            long placementSeed = Mix.mix(seed, cx, cz, e.salt, Mix.C_PLACE);
            Decision dec = new Decision(e, origin, rot, mir, box, base, src.groundDelta(), placementSeed,
                    new BlockPos(midX, base, midZ), src);
            return new Result(dec, null, collect ? List.copyOf(lines) : List.of(), base);
        }

        private boolean caveFloorNear(int x, int z, int base, int slope) {
            for (int y = base + slope; y >= base - slope; y--) {
                if (y - 1 < ts.minBuildY()) {
                    break;
                }
                if (ts.block(x, y, z).isAir() && ts.sturdyUp(x, y - 1, z)) {
                    return true;
                }
            }
            return false;
        }

        private boolean waterCheck(StructureEntry.PositionRules p, int minDepth, int maxDepth) {
            WaterRule rule = p.water();
            if (rule == WaterRule.LAND_ONLY) {
                return check(RejectReason.WATER, maxDepth == 0, "structworkshop.wg.detail.land",
                        String.valueOf(maxDepth));
            }
            if (rule == WaterRule.UNDERWATER) {
                boolean ok = minDepth >= p.minWaterDepth() && (p.maxWaterDepth() <= 0 || maxDepth <= p.maxWaterDepth());
                return check(RejectReason.WATER, ok, "structworkshop.wg.detail.underwater", String.valueOf(minDepth),
                        String.valueOf(maxDepth), String.valueOf(p.minWaterDepth()),
                        p.maxWaterDepth() <= 0 ? "∞" : String.valueOf(p.maxWaterDepth()));
            }
            note(RejectReason.WATER, "structworkshop.wg.detail.water_any");
            return true;
        }

        private boolean slopeCheck(int[] v, int n, int maxSlope) {
            int lo = Integer.MAX_VALUE;
            int hi = Integer.MIN_VALUE;
            for (int i = 0; i < n; i++) {
                lo = Math.min(lo, v[i]);
                hi = Math.max(hi, v[i]);
            }
            int diff = hi - lo;
            if (maxSlope < 0) {
                note(RejectReason.SLOPE, "structworkshop.wg.detail.slope_any", String.valueOf(diff));
                return true;
            }
            return check(RejectReason.SLOPE, diff <= maxSlope, "structworkshop.check.slope_detail",
                    String.valueOf(diff), String.valueOf(maxSlope));
        }
    }
}
