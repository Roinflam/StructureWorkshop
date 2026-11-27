package pers.roinflam.structworkshop.terrainfit;

import javax.annotation.Nullable;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 一个要补的 piece 在本区块里用到的几何量。rect 只有不可信的 piece 才有：
 * 它的盒子 XZ 盖到的区块矩形（方块坐标），裙边在矩形里收口。cutWidth 为 0 时这个 piece 周围不削。
 * hover ≥ FILL_HOVER 时占地底下也补；landing 是裙边外面一圈地面，没有时裙边不收（只有测试这么用）。
 */
public record Fit(BoundingBox box, int groundTop, int hover, int width, int cutWidth, boolean tiny,
                  boolean skirtOnly, @Nullable BoundingBox rect, @Nullable Landing landing) {
    public static Fit of(BoundingBox box, int groundTop, int hover, FitParams p, boolean skirtOnly, boolean trusted) {
        int span = Math.min(box.getXSpan(), box.getZSpan());
        BoundingBox rect = trusted ? null : chunkRect(box);
        return new Fit(box, groundTop, hover, Math.min(p.skirtWidth(), span), p.cut() ? Math.min(p.cutWidth(), span) : 0,
                span < FitParams.TINY_SPAN, skirtOnly, rect, null);
    }

    public Fit with(int hover, @Nullable Landing landing) {
        return new Fit(box, groundTop, hover, width, cutWidth, tiny, skirtOnly, rect, landing);
    }

    public static BoundingBox chunkRect(BoundingBox box) {
        return new BoundingBox(box.minX() & ~15, box.minY(), box.minZ() & ~15,
                (box.maxX() & ~15) + 15, box.maxY(), (box.maxZ() & ~15) + 15);
    }
}
