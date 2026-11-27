package pers.roinflam.structworkshop.client.ui.theme;

import java.util.List;

/**
 * 一套主题的配色（ARGB）。工坊的部件直接按这些色画；贴图主题的部件靠贴图，这里的值只给少数直接画色块的地方
 * （密度示意、估算卡、预览底），没有对应层级的项填最接近的纸 / 泥土 / 框色。
 *
 * @param rarity        稀有度六档的主色（很常见 … 传说），不可变列表：取值相同的两份配色 equals 为真，取到的也改不动
 * @param previewGrid   预览图纸的细网格
 * @param previewGridMajor 预览图纸的粗网格
 * @param previewBorder 预览图纸的外框
 * @param disabledAlpha 禁用控件整体乘的不透明度：工坊靠变淡表示禁用，贴图主题有专门的禁用贴图和字色，给 1
 */
public record Palette(
        int screenBg, int window, int surface1, int surface2, int surface3, int well, int scrim, int modalScrim,
        int border, int borderStrong, int divider,
        int accent, int accentHover, int accentPressed, int accentSoft, int accentBorder, int focus,
        int success, int warning, int danger, int dangerSoft, int info,
        List<Integer> rarity,
        int issueWarn, int issueMissing,
        int previewBg, int previewGrid, int previewGridMajor, int previewBorder,
        float disabledAlpha) {

    public Palette {
        rarity = List.copyOf(rarity);
    }

    /** 第 tier 档（0 起）的稀有度主色。 */
    public int rarity(int tier) {
        return rarity.get(tier);
    }
}
