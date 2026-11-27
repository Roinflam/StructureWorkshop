package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.resources.ResourceLocation;

/**
 * 贴图上的一块：tex 整张图 texW × texH 像素，取 (u, v) 起 w × h 的一块。sprite / nineSlice 按 1 贴图像素 = 1 界面像素画；
 * 平铺可以另给一块铺多大（经典菜单的泥土是 16 像素的图铺成 32 界面像素一格），见 UiBatch.tile。
 */
public record SpriteRef(ResourceLocation tex, int texW, int texH, int u, int v, int w, int h) {
}
