package pers.roinflam.structworkshop.terrainfit;

import net.minecraft.util.Mth;

/**
 * 能调的参数和一组固定常量。常量是一起调出来的，单改一个多半变难看，所以不进配置。
 */
public record FitParams(int skirtWidth, int maxDepth, int waterMax, boolean cut, int cutWidth, int cutDepth) {
    public static final FitParams DEFAULT = new FitParams(16, 24, 10, true, 8, 6);

    // 只读 3×3 区块的引用，裙边再宽就会有 piece 收不到（DESIGN 19.5「接缝」）；削高的外扩同理
    public static final int MAX_SKIRT = 16;
    // 削高要读本区块四周 cutWidth 格的地面，那些列的目标又要收离它们 cutWidth 以内的 piece，两段加起来不超过 16
    public static final int MAX_CUT_WIDTH = 8;
    public static final int MAX_CUT_DEPTH = 16;
    // 削出来的坡每往外 1 格升半格
    public static final double CUT_SLOPE = 0.5;

    public static final int HARD = 64;
    public static final int POCKET = 6;
    // 裙边每往外 1 格平均降 RATE 格，再加一点抖动。相邻两列的目标差 < RATE + JIT·(1/2 + 3/JIT_CELL) < 2，
    // 取整后最多差 2 格，坡上不会出 3 格以上的直壁；改这几个数要保住这个不等式
    public static final double RATE = 1.5;
    public static final double JIT = 0.5;
    public static final int JIT_CELL = 8, JIT_SALT = 2;
    public static final int STEP = 2;
    // 裙边目标再压到「从外面一圈地面每往里一格升 LAND_RATE」以下，坡在外沿落回地面。取 STEP，和上面的坡取较低的，
    // 相邻差仍不超过 2。NATURAL_RATE 用来判别人的结构悬空时四面能不能接出平缓的坡
    public static final double LAND_RATE = 2.0;
    public static final double NATURAL_RATE = 1.5;
    // 占地两边都至少这么宽的算大件：坡接不平缓时允许按 LAND_RATE 陡着接
    public static final int BIG_SPAN = 16;
    // 挨着占地那一圈比地面层低这么多以内算接得上（外圈地面已经多留了 LAND_MARGIN）
    public static final int DEFICIT_OK = 1;
    // 外圈地面看的是噪声地形，和实际方块常差一两格
    public static final int LAND_MARGIN = 1;
    public static final int TINY_SPAN = 3, TINY_DEPTH = 2;
    public static final int FILL_HOVER = 3;
    public static final int WATER_BELOW_SEA = 3;
    public static final int HOVER_WIDE = 24;
    public static final int HOVER_CACHE_MAX = 8192;
    // 削高时新地面往下照搬原来几层表层（草皮 + 土、沙 + 砂岩）
    public static final int CUT_PROFILE = 4;
    // 地面上方还要看几格：草、花、甘蔗、仙人掌这些跟着清掉，树干、箱子在上面就不削
    public static final int CUT_CLEAR = 4;

    public FitParams {
        skirtWidth = Mth.clamp(skirtWidth, 0, MAX_SKIRT);
        maxDepth = Mth.clamp(maxDepth, 4, 48);
        waterMax = Mth.clamp(waterMax, 0, 32);
        cutWidth = Mth.clamp(cutWidth, 0, MAX_CUT_WIDTH);
        cutDepth = Mth.clamp(cutDepth, 1, MAX_CUT_DEPTH);
    }

    /** 削高读本区块外多宽一圈的地面。 */
    public int cutHalo() {
        return cut ? cutWidth : 0;
    }

    /** 离本区块多远的 piece 还要收：补和削两边取宽的。 */
    public int reach() {
        return Math.max(skirtWidth, cutHalo() + (cut ? cutWidth : 0));
    }
}
