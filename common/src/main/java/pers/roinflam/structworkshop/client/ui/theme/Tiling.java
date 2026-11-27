package pers.roinflam.structworkshop.client.ui.theme;

import java.util.ArrayList;
import java.util.List;
import pers.roinflam.structworkshop.client.ui.theme.NineSlice.Fill;

/**
 * 一条轴上的平铺切块，纯算术（UiBatch 的 tile / nineSlice 用它，GameTest 直接测）。
 *
 * <p>从 origin 起每 tile 像素一块：目标段 [start, start + len) 落在哪几块，每块取贴图里的哪一截。
 * 第一块可能从块中间开始（start 不在块边界上），最后一块按剩余长度截掉；TILE_MIRROR 时从 origin 数第奇数块
 * （0 起算）翻转，截掉的部分照样按翻转后的方向取。STRETCH 整段一块、贴图整块拉伸。
 */
public final class Tiling {
    private static final float EPS = 1e-4f;

    private Tiling() {
    }

    /**
     * 一段：目标里从 pos 起 len 长，对应贴图块内从 t0 到 t1（贴图像素，相对块起点）。t0 &gt; t1 表示这一段是翻转的。
     */
    public record Span(float pos, float len, float t0, float t1) {
        public boolean flipped() {
            return t0 > t1;
        }
    }

    /** 一条轴最多切这么多块；超过说明尺寸算错了（比如无穷大），整段不画，免得一直加块把内存吃光。 */
    static final int MAX_SPANS = 1 << 14;

    public static List<Span> spans(float start, float len, int tile, float origin, Fill mode) {
        if (len <= EPS || tile <= 0 || !Float.isFinite(start) || !Float.isFinite(len) || !Float.isFinite(origin)) {
            return List.of();
        }
        if (mode == Fill.STRETCH) {
            return List.of(new Span(start, len, 0f, tile));
        }
        if (len / tile > MAX_SPANS - 2) {
            return List.of();
        }
        List<Span> out = new ArrayList<>();
        double rel = (double) start - origin;
        long idx = (long) Math.floor(rel / tile);
        float phase = (float) (rel - (double) idx * tile);
        if (phase >= tile - EPS) {
            // 浮点误差把正好落在块边界上的起点算成了上一块的末尾
            phase = 0f;
            idx++;
        } else if (phase < EPS) {
            phase = 0f;
        }
        float end = start + len;
        float pos = start;
        while (pos < end - EPS) {
            float seg = Math.min(tile - phase, end - pos);
            boolean flip = mode == Fill.TILE_MIRROR && (idx & 1L) != 0L;
            float a = phase;
            float b = phase + seg;
            out.add(flip ? new Span(pos, seg, tile - a, tile - b) : new Span(pos, seg, a, b));
            pos += seg;
            phase = 0f;
            idx++;
        }
        return out;
    }
}
