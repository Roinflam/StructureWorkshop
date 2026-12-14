package pers.roinflam.structworkshop.client.ui.theme;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Piece;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Source;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ClientPlatform;

import java.io.InputStream;
import java.util.Optional;

// 读不到或尺寸不对时 ready() 为 false，进度主题整套改用代码画，只记一行日志不报错
public final class SkinTextures {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation ADVANCEMENT = ResourceLocation.fromNamespaceAndPath("structworkshop", "skin/advancement");

    private static volatile boolean ready;
    private static volatile boolean toast;
    private static volatile boolean hoverMissed;
    private static volatile boolean pressMissed;
    private static DynamicTexture texture;

    private SkinTextures() {
    }

    public static boolean ready() {
        return ready;
    }

    public static boolean toastReady() {
        return ready && toast;
    }

    public static boolean hoverMissed() {
        return hoverMissed;
    }

    public static boolean pressMissed() {
        return pressMissed;
    }

    public static void registerReloadListener() {
        ClientPlatform.get().registerReloadListener(SwIds.id("skin_textures"),
                (ResourceManagerReloadListener) SkinTextures::reload);
    }

    private static void reload(ResourceManager rm) {
        MoonlitIcons.clear();
        AdvancementSprites.Atlas atlas = null;
        try {
            atlas = AdvancementSprites.build(sheet(rm, Source.WIDGETS), sheet(rm, Source.TABS),
                    sheet(rm, Source.WINDOW), sheet(rm, Source.TOASTS));
        } catch (RuntimeException ex) {
            LOGGER.warn("进度主题的贴图派生失败，改用代码画法", ex);
        }
        if (atlas == null) {
            ready = false;
            LOGGER.info("原版进度界面贴图缺失或尺寸不对，进度主题改用代码画法");
            return;
        }
        NativeImage img = new NativeImage(AdvancementSprites.ATLAS_W, AdvancementSprites.ATLAS_H, false);
        int[] px = atlas.pixels();
        for (int y = 0; y < AdvancementSprites.ATLAS_H; y++) {
            for (int x = 0; x < AdvancementSprites.ATLAS_W; x++) {
                img.setPixelRGBA(x, y, swapRB(px[y * AdvancementSprites.ATLAS_W + x]));
            }
        }
        if (texture == null) {
            texture = new DynamicTexture(img);
            Minecraft.getInstance().getTextureManager().register(ADVANCEMENT, texture);
        } else {
            texture.setPixels(img);
            texture.upload();
        }
        toast = atlas.toast();
        hoverMissed = atlas.hoverMissed();
        pressMissed = atlas.pressMissed();
        ready = true;
        if (hoverMissed || pressMissed) {
            LOGGER.info("资源包改了进度界面贴图的颜色，进度主题的悬停 / 按下改用代码兜底");
        }
    }

    private static int[] sheet(ResourceManager rm, Source sheet) {
        return AdvancementSprites.assemble(sheet, p -> read(rm, p));
    }

    private static int[] read(ResourceManager rm, Piece piece) {
        Optional<Resource> res = rm.getResource(ResourceLocation.withDefaultNamespace("textures/gui/" + piece.path()));
        if (res.isEmpty()) {
            return null;
        }
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int w = piece.w();
            int h = piece.h();
            if (img.getWidth() != w || img.getHeight() != h) {
                return null;
            }
            int[] out = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    out[y * w + x] = swapRB(img.getPixelRGBA(x, y));
                }
            }
            return out;
        } catch (Exception ex) {
            return null;
        }
    }

    // NativeImage 是 ABGR，和 ARGB 互换只要对调 R、B
    private static int swapRB(int c) {
        return (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF);
    }
}
