package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.resources.ResourceLocation;

public record NineSlice(ResourceLocation tex, int texW, int texH,
                        int u, int v, int w, int h,
                        int left, int top, int right, int bottom,
                        Fill edge, Fill center, int tint) {
    public enum Fill {
        STRETCH,
        TILE,
        // 相邻两块交替翻转，书页这类纹理不翻会露出一道道接缝
        TILE_MIRROR
    }

    public SpriteRef whole() {
        return new SpriteRef(tex, texW, texH, u, v, w, h);
    }
}
