package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.NineSlice.Fill;
import pers.roinflam.structworkshop.client.ui.theme.Tiling.Span;

import java.util.ArrayList;
import java.util.List;

/**
 * 书页的拼法（规格 4.1）：原版 gui/book.png 切成的九宫格。四个角高矮不一（左上 24×51，上边只有 39 高），
 * 通用的 {@link NineSlice} 假设同一条边上的角一样高，套不上，所以这里自己拼。
 *
 * <p>先铺纸面（双向交替翻转平铺，起点固定在 (左边, 上边)，比四边多铺一圈垫在边条下面，缩放不凑整时不露缝），
 * 再画四条边（沿长边交替翻转平铺；左边的缝线一个周期两针，不翻），盖上上下两条皮面，最后画四个角。
 * 摊开时两页都用靠中缝那套（左边改切 18 宽、去掉皮面）：右页原样，左页整页左右镜像。
 *
 * <p>{@link #pieces} 是纯算术（GameTest 测接缝），{@link #draw} 才碰 UiBatch。
 */
public final class BookPage {
    public static final ResourceLocation BOOK = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/book.png");
    public static final int TEX = 256;
    /** 单页四边：左 24、右 30、上 39（左上角那块高 51）、下 34；靠中缝那套左边 18。 */
    public static final int LEFT = 24, LEFT_GUTTER = 18, RIGHT = 30, TOP = 39, TOP_LEFT_H = 51, BOTTOM = 34;
    /** 小于这个高，上下两个角会叠在一起。 */
    public static final int MIN_H = 90;
    /** 纸面多铺的一圈：左 6、上 7、右 12、下 9 以内贴图都是不透明的纸。 */
    static final int UNDER_L = 6, UNDER_T = 7, UNDER_R = 12, UNDER_B = 9;

    private BookPage() {
    }

    public enum Kind {
        /** 单页（带皮面和缝线），结构库单页和所有小册子。 */
        SINGLE,
        /** 摊开时的右页：靠中缝那一侧没有皮面。 */
        SPREAD_RIGHT,
        /** 摊开时的左页：右页那套整页左右镜像。 */
        SPREAD_LEFT
    }

    /** 一块：目标矩形，取 book.png 上 (u, v) 起 uw × vh，flipU / flipV 表示这块翻转着贴。 */
    public record Piece(float x, float y, float w, float h, int u, int v, int uw, int vh, boolean flipU,
                        boolean flipV) {
        public float right() {
            return x + w;
        }

        public float bottom() {
            return y + h;
        }
    }

    private record Src(int u, int v, int w, int h) {
    }

    private static final Src TL = new Src(20, 1, 24, 51), T = new Src(44, 1, 92, 39), TR = new Src(136, 1, 30, 39);
    private static final Src L = new Src(20, 52, 24, 24), C = new Src(44, 40, 92, 36), R = new Src(136, 40, 30, 36);
    private static final Src BL = new Src(20, 147, 24, 34), B = new Src(44, 147, 92, 34), BR = new Src(136, 147, 30, 34);
    private static final Src TT = new Src(44, 1, 64, 10), BB = new Src(84, 172, 48, 9);
    private static final Src TLG = new Src(26, 1, 18, 51), LG = new Src(26, 52, 18, 24), BLG = new Src(26, 147, 18, 34);
    /** 下边皮面条在下边条里的位置：贴图里 172 − 147 = 25。 */
    private static final int BB_OFFSET = 25;

    /** 纸条、提示条的底：纸面那块从 (x, y) 起双向交替翻转平铺。 */
    public static List<Piece> paper(float x, float y, float w, float h) {
        List<Piece> out = new ArrayList<>();
        tile(out, C, x, y, w, h, Fill.TILE_MIRROR, Fill.TILE_MIRROR, x, y);
        return out;
    }

    public static List<Piece> pieces(Kind kind, float x, float y, float w, float h) {
        List<Piece> out = new ArrayList<>();
        boolean gutter = kind != Kind.SINGLE;
        int left = gutter ? LEFT_GUTTER : LEFT;
        if (w < left + RIGHT + 1 || h < MIN_H) {
            // 太小拼不出书页：只铺纸
            out.addAll(paper(x, y, w, h));
            return mirror(kind, x, w, out);
        }
        float cx = x + left;
        float cy = y + TOP;
        float cr = x + w - RIGHT;
        float cb = y + h - BOTTOM;
        float ux = cx - UNDER_L;
        float uy = cy - UNDER_T;
        tile(out, C, ux, uy, cr + UNDER_R - ux, cb + UNDER_B - uy, Fill.TILE_MIRROR, Fill.TILE_MIRROR, cx, cy);
        Src l = gutter ? LG : L;
        Src tl = gutter ? TLG : TL;
        Src bl = gutter ? BLG : BL;
        tile(out, T, cx, y, cr - cx, TOP, Fill.TILE_MIRROR, Fill.STRETCH, cx, y);
        tile(out, B, cx, cb, cr - cx, BOTTOM, Fill.TILE_MIRROR, Fill.STRETCH, cx, cb);
        tile(out, l, x, y + TOP_LEFT_H, left, cb - (y + TOP_LEFT_H), Fill.STRETCH, Fill.TILE, x, y + TOP_LEFT_H);
        tile(out, R, cr, cy, RIGHT, cb - cy, Fill.STRETCH, Fill.TILE_MIRROR, cr, cy);
        tile(out, TT, cx, y, cr - cx, TT.h(), Fill.TILE_MIRROR, Fill.STRETCH, cx, y);
        tile(out, BB, cx, cb + BB_OFFSET, cr - cx, BB.h(), Fill.TILE_MIRROR, Fill.STRETCH, cx, cb + BB_OFFSET);
        out.add(whole(tl, x, y));
        out.add(whole(TR, cr, y));
        out.add(whole(bl, x, cb));
        out.add(whole(BR, cr, cb));
        return mirror(kind, x, w, out);
    }

    private static Piece whole(Src s, float x, float y) {
        return new Piece(x, y, s.w(), s.h(), s.u(), s.v(), s.w(), s.h(), false, false);
    }

    private static List<Piece> mirror(Kind kind, float x, float w, List<Piece> in) {
        if (kind != Kind.SPREAD_LEFT) {
            return in;
        }
        List<Piece> out = new ArrayList<>(in.size());
        for (Piece p : in) {
            float nx = x + w - (p.x() - x) - p.w();
            out.add(new Piece(nx, p.y(), p.w(), p.h(), p.u(), p.v(), p.uw(), p.vh(), !p.flipU(), p.flipV()));
        }
        return out;
    }

    private static void tile(List<Piece> out, Src s, float x, float y, float w, float h, Fill fx, Fill fy,
                             float ox, float oy) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        List<Span> xs = fx == Fill.STRETCH ? List.of(new Span(x, w, 0f, s.w())) : Tiling.spans(x, w, s.w(), ox, fx);
        List<Span> ys = fy == Fill.STRETCH ? List.of(new Span(y, h, 0f, s.h())) : Tiling.spans(y, h, s.h(), oy, fy);
        for (Span sy : ys) {
            float v0 = Math.min(sy.t0(), sy.t1());
            float v1 = Math.max(sy.t0(), sy.t1());
            for (Span sx : xs) {
                float u0 = Math.min(sx.t0(), sx.t1());
                float u1 = Math.max(sx.t0(), sx.t1());
                out.add(new Piece(sx.pos(), sy.pos(), sx.len(), sy.len(),
                        s.u() + Math.round(u0), s.v() + Math.round(v0),
                        Math.round(u1 - u0), Math.round(v1 - v0), sx.flipped(), sy.flipped()));
            }
        }
    }

    public static void draw(UiBatch b, Kind kind, float x, float y, float w, float h) {
        draw(b, pieces(kind, x, y, w, h));
    }

    public static void drawPaper(UiBatch b, float x, float y, float w, float h) {
        draw(b, paper(x, y, w, h));
    }

    private static void draw(UiBatch b, List<Piece> ps) {
        for (Piece p : ps) {
            if (p.uw() <= 0 || p.vh() <= 0) {
                continue;
            }
            b.sprite(new SpriteRef(BOOK, TEX, TEX, p.u(), p.v(), p.uw(), p.vh()), p.x(), p.y(), p.w(), p.h(),
                    0xFFFFFFFF, p.flipU(), p.flipV());
        }
    }
}
