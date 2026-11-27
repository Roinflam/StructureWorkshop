package pers.roinflam.structworkshop.client.ui.screen.logic;

/**
 * 「按维度自动定区间」在界面上的预览（设计 3.3「按维度的区间」）：m = 最低高度、L = 逻辑高度、sl = 海平面。
 * 无顶棚：地下 [m + 16, sl − 32]、洞穴 [m + 16, sl − 16]；有顶棚：地下 [m + 8, m + L − 40]、洞穴 [sl, m + L − 28]；
 * 算出空区间时用 [m + 16, m + 64]。
 */
public final class HeightRanges {
    private HeightRanges() {
    }

    public static int[] auto(int minY, int logicalHeight, boolean hasCeiling, int seaLevel, boolean cave) {
        int lo;
        int hi;
        if (!hasCeiling) {
            lo = minY + 16;
            hi = cave ? seaLevel - 16 : seaLevel - 32;
        } else if (cave) {
            lo = seaLevel;
            hi = minY + logicalHeight - 28;
        } else {
            lo = minY + 8;
            hi = minY + logicalHeight - 40;
        }
        if (hi < lo) {
            lo = minY + 16;
            hi = minY + 64;
        }
        return new int[] {lo, hi};
    }
}
