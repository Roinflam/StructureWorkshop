package pers.roinflam.structworkshop.client.ui.screen.logic;

import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.Rarity;

/**
 * 列表徽标上的「实际有多常见」（设计 10.2）：按有效间距 spacing / √chance 落档，算了出现概率；
 * 分布方式不是网格时显示「固定」「环形 ×N」。和简易页只看 spacing / separation 的档位不必一致。
 */
public record RarityBadge(PlacementMode mode, int tier, int rings) {
    /** 各档有效间距的上限（含）：≤ 14 很常见、≤ 26 常见、≤ 40 普通、≤ 64 少见、≤ 104 稀有，再大传说。 */
    private static final double[] LIMITS = {14, 26, 40, 64, 104};

    public static int tier(int spacing, float chance) {
        double e = spacing / Math.sqrt(Math.max(chance, 0.0001));
        for (int i = 0; i < LIMITS.length; i++) {
            if (e <= LIMITS[i]) {
                return i;
            }
        }
        return 5;
    }

    public static RarityBadge of(EntrySummary s) {
        return new RarityBadge(s.mode(), tier(s.spacing(), s.chance()), s.ringsCount());
    }

    public static RarityBadge of(PlacementMode mode, int spacing, float chance, int rings) {
        return new RarityBadge(mode, tier(spacing, chance), rings);
    }

    /** 档位对应的稀有度（grid 时有意义）。 */
    public Rarity rarity() {
        return Rarity.values()[tier];
    }
}
