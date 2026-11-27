package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 主题要不要画工坊的装饰（木纹、品牌线、图纸网格、角括号、分组小方块、等轴小方块）。
 * 原版风三套都是 {@link #NONE}：这些装饰在它们那里要么不画，要么换成别的部件（图纸底换 PREVIEW_FRAME 等，设计 5.6）。
 */
public enum Decor {
    /** 照工坊的样子画。 */
    FULL,
    /** 一律不画，{@code UiDecor} 的装饰方法直接返回。 */
    NONE
}
