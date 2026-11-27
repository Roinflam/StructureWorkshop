package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.resources.ResourceLocation;

/**
 * 九宫格贴图：取 tex 上 (u, v) 起 w × h 的一块，四边各留 left / top / right / bottom 像素当角和边，
 * 边和中间按 edge / center 的方式填满目标矩形。tint 是顶点色（0xFFFFFFFF = 原色）。
 */
public record NineSlice(ResourceLocation tex, int texW, int texH,
                        int u, int v, int w, int h,
                        int left, int top, int right, int bottom,
                        Fill edge, Fill center, int tint) {
    public enum Fill {
        /** 拉伸。 */
        STRETCH,
        /** 整块平铺，最后一块按剩余截掉。 */
        TILE,
        /** 平铺且相邻两块交替翻转（书页这类纹理不翻会露出一道道接缝）。 */
        TILE_MIRROR
    }

    /** 整块（不切边）。 */
    public SpriteRef whole() {
        return new SpriteRef(tex, texW, texH, u, v, w, h);
    }
}
