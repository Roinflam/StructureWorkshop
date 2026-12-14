package pers.roinflam.structworkshop.worldgen;

import net.minecraft.world.level.dimension.DimensionType;

// 记号：m = 最低高度，L = 逻辑高度，sl = 生成器海平面。无顶棚：地下 [m+16, sl−32]，洞穴 [m+16, sl−16]；有顶棚：地下 [m+8, m+L−40]，洞穴 [sl, m+L−28]。
// 算出空区间（末地这种海平面贴着最低高度的维度）时用兜底区间 [m+16, m+64]，并记下 fallback
public record DimInfo(int minY, int height, int logicalHeight, boolean hasCeiling, int seaLevel,
                      int undergroundMin, int undergroundMax, int caveMin, int caveMax,
                      boolean undergroundFallback, boolean caveFallback) {

    public static DimInfo of(DimensionType type, int seaLevel) {
        return of(type.minY(), type.height(), type.logicalHeight(), type.hasCeiling(), seaLevel);
    }

    public static DimInfo of(int m, int height, int logical, boolean ceiling, int sl) {
        int ugMin, ugMax, caveMin, caveMax;
        if (ceiling) {
            ugMin = m + 8;
            ugMax = m + logical - 40;
            caveMin = sl;
            caveMax = m + logical - 28;
        } else {
            ugMin = m + 16;
            ugMax = sl - 32;
            caveMin = m + 16;
            caveMax = sl - 16;
        }
        boolean ugFallback = ugMin > ugMax;
        boolean caveFallback = caveMin > caveMax;
        if (ugFallback) {
            ugMin = m + 16;
            ugMax = m + 64;
        }
        if (caveFallback) {
            caveMin = m + 16;
            caveMax = m + 64;
        }
        return new DimInfo(m, height, logical, ceiling, sl, ugMin, ugMax, caveMin, caveMax, ugFallback, caveFallback);
    }

    public int maxY() {
        return minY + height - 1;
    }
}
