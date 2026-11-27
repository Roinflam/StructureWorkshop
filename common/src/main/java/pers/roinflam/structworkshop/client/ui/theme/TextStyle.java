package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 一种字的画法：颜色（ARGB）和要不要阴影。阴影照原版 Font 自己算（每通道 ×0.25、偏移 1 个字体像素），
 * 所以只要一个开关。
 */
public record TextStyle(int color, boolean shadow) {
    public static TextStyle plain(int c) {
        return new TextStyle(c, false);
    }

    public static TextStyle shadowed(int c) {
        return new TextStyle(c, true);
    }
}
