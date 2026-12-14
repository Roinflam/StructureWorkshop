package pers.roinflam.structworkshop.client.ui.theme;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

import java.util.Random;

import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.K.LO;
import static pers.roinflam.structworkshop.client.ui.theme.MoonlitColors.c;

// 白 / 黑带透明度，压在什么底色上都成立，天色变了不用重烘
final class MoonlitGrain {
    static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("structworkshop", "skin/moonlit_grain");
    private static final int TW = 136, TH = 140;
    // 受光那段每行的点距是 2～5，120 是它们的公倍数，平铺接缝处不断
    private static final SpriteRef GRAIN = new SpriteRef(TEX, TW, TH, 0, 0, 128, 128);
    private static final SpriteRef BAND = new SpriteRef(TEX, TW, TH, 0, 128, 120, 10);
    private static final SpriteRef DOTS_H = new SpriteRef(TEX, TW, TH, 0, 138, 128, 1);
    private static final SpriteRef DOTS_V = new SpriteRef(TEX, TW, TH, 130, 0, 1, 128);

    private static DynamicTexture texture;

    private MoonlitGrain() {
    }

    private static void ensure() {
        if (texture != null) {
            return;
        }
        NativeImage img = new NativeImage(TW, TH, true);
        Random rnd = new Random(0x5EEDL);
        int hi = argb(28, 0xFFFFFF);
        int lo = argb(80, 0x000000);
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                float r = rnd.nextFloat();
                img.setPixelRGBA(x, y, r < 1f / 44f ? hi : r < 1f / 22f ? lo : 0);
            }
        }
        int fiber = argb(18, 0xFFFFFF);
        for (int i = 0; i < 128 * 128 / 900; i++) {
            int fx = rnd.nextInt(120);
            int fy = rnd.nextInt(128);
            int n = 3 + rnd.nextInt(5);
            for (int k = 0; k < n; k++) {
                img.setPixelRGBA(fx + k, fy, fiber);
            }
        }
        for (int j = 0; j < 10; j++) {
            int step = 2 + j / 3;
            int a = Math.round(255f * (0.09f - 0.008f * j));
            for (int x = j % 2; x < 120; x += step) {
                img.setPixelRGBA(x, 128 + j, argb(a, 0xFFFFFF));
            }
        }
        for (int x = 0; x < 128; x += 2) {
            img.setPixelRGBA(x, 138, 0xFFFFFFFF);
        }
        for (int y = 0; y < 128; y += 2) {
            img.setPixelRGBA(130, y, 0xFFFFFFFF);
        }
        texture = new DynamicTexture(img);
        Minecraft.getInstance().getTextureManager().register(TEX, texture);
    }

    /** NativeImage 存 ABGR；这里只用灰度，R、B 一样，不必对调。 */
    private static int argb(int a, int rgb) {
        return (a << 24) | rgb;
    }

    static void paint(UiBatch b, float x, float y, float w, float h, int seed, int fill) {
        if (w <= 4f || h <= 4f) {
            return;
        }
        ensure();
        float ox = x - (seed * 37 % 128), oy = y - (seed * 53 % 128);
        b.tile(GRAIN, x, y, w, h, NineSlice.Fill.TILE, NineSlice.Fill.TILE, ox, oy, 128, 128, 0xFFFFFFFF);
        if (h > 30f) {
            b.tile(BAND, x, y + 13f, w, 10f, NineSlice.Fill.TILE, NineSlice.Fill.TILE, x, y + 13f, 120, 10, 0xFFFFFFFF);
        }
        int edge = UiTheme.lerp(fill, c(LO), 0.35f);
        MoonlitKit.rect(b, x, y + h - 1f, w, 1f, edge);
        MoonlitKit.rect(b, x + w - 1f, y, 1f, h, edge);
        b.tile(DOTS_H, x, y + h - 2f, w - 1f, 1f, NineSlice.Fill.TILE, NineSlice.Fill.TILE, x, y + h - 2f, 128, 1, edge);
        b.tile(DOTS_V, x + w - 2f, y, 1f, h - 2f, NineSlice.Fill.TILE, NineSlice.Fill.TILE, x + w - 2f, y, 1, 128, edge);
    }
}
