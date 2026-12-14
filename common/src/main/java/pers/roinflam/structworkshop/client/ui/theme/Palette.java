package pers.roinflam.structworkshop.client.ui.theme;

import java.util.List;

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

    public int rarity(int tier) {
        return rarity.get(tier);
    }
}
