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
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ClientPlatform;

import java.io.InputStream;
import java.util.Optional;

/**
 * 资源重载时从原版进度界面贴图派生进度主题的图集（规格 4.4），注册成 structworkshop:skin/advancement。
 * 读不到、尺寸不对时 {@link #ready()} 为 false，进度主题整套用代码画；只记一行日志，不报错。
 */
public final class SkinTextures {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation ADVANCEMENT = new ResourceLocation("structworkshop", "skin/advancement");

    private static volatile boolean ready;
    private static volatile boolean toast;
    private static volatile boolean hoverMissed;
    private static volatile boolean pressMissed;
    private static DynamicTexture texture;

    private SkinTextures() {
    }

    /** 图集可用（三张主图都读到了、尺寸对）。 */
    public static boolean ready() {
        return ready;
    }

    /** 提示条那块可用。 */
    public static boolean toastReady() {
        return ready && toast;
    }

    /** 悬停换色没命中：悬停改画 1 像素白框。 */
    public static boolean hoverMissed() {
        return hoverMissed;
    }

    /** 按下换色没命中：按下改画蓝条。 */
    public static boolean pressMissed() {
        return pressMissed;
    }

    public static void registerReloadListener() {
        ClientPlatform.get().registerReloadListener(SwIds.id("skin_textures"),
                (ResourceManagerReloadListener) SkinTextures::reload);
    }

    private static void reload(ResourceManager rm) {
        AdvancementSprites.Atlas atlas = null;
        try {
            atlas = AdvancementSprites.build(read(rm, "advancements/widgets.png"), read(rm, "advancements/tabs.png"),
                    read(rm, "advancements/window.png"), read(rm, "toasts.png"));
        } catch (RuntimeException ex) {
            LOGGER.warn("进度主题的贴图派生失败，改用代码画法", ex);
        }
        if (atlas == null) {
            ready = false;
            LOGGER.info("原版进度界面贴图缺失或尺寸不是 256×256，进度主题改用代码画法");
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

    /** 读一张 textures/gui 下的图成 ARGB；没有或不是 256×256 返回 null。 */
    private static int[] read(ResourceManager rm, String path) {
        Optional<Resource> res = rm.getResource(new ResourceLocation("minecraft", "textures/gui/" + path));
        if (res.isEmpty()) {
            return null;
        }
        try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
            int n = AdvancementSprites.SOURCE_SIZE;
            if (img.getWidth() != n || img.getHeight() != n) {
                return null;
            }
            int[] out = new int[n * n];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    out[y * n + x] = swapRB(img.getPixelRGBA(x, y));
                }
            }
            return out;
        } catch (Exception ex) {
            return null;
        }
    }

    /** NativeImage 的像素是 ABGR，和 ARGB 互换只要对调 R、B。 */
    private static int swapRB(int c) {
        return (c & 0xFF00FF00) | ((c & 0xFF) << 16) | ((c >> 16) & 0xFF);
    }
}
