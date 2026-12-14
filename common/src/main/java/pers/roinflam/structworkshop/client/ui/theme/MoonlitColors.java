package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.UiTheme;

// 换算后的值按夜的程度量化成 64 档缓存，同一帧里取多少次都只算一回
final class MoonlitColors {
    enum K {
        BG, PANEL, WELL, BTN, LINE, LINE2, ACCENT, BRIGHT, SEL, TEXT, TEXT2, TEXT3, DIVIDER, WARM, HI, LO,
        HOVER, PRESS, SEL_HOVER, SEL_PRESS, MODAL, SHADOW, DANGER, DANGER_TEXT, SUCCESS
    }

    private static final int[] DUSK = {
            0xFF1A1224, 0xFF241630, 0xFF160F20, 0xFF2E1C3A, 0xFF6B425C, 0xFFC68A72, 0xFFFF8E6B, 0xFFFFE2C2,
            0xFF4A2740, 0xFFEBDCE4, 0xFFB79DB0, 0xFF7C6480, 0xFF35223F, 0xFFFFD166, 0xFF4A3156, 0xFF1A0F24,
            0xFF3A2448, 0xFF1E1228, 0xFF5E3150, 0xFF3A1E33, 0xFF2A1A38, 0xFF0E0916, 0xFFFF5E6E, 0xFFFFA3A8,
            0xFF7BD88F};
    private static final int[] NIGHT = {
            0xFF0B1626, 0xFF0E2135, 0xFF081524, 0xFF10283F, 0xFF27506B, 0xFF4FA9B8, 0xFF4EC5B7, 0xFFB9F6EC,
            0xFF143C4F, 0xFFD3E6F2, 0xFF8DB0C6, 0xFF5B7C94, 0xFF17334A, 0xFFFF8752, 0xFF1D4560, 0xFF07111E,
            0xFF17354F, 0xFF0A1A2B, 0xFF1B4E66, 0xFF0F2E3E, 0xFF122A42, 0xFF050B14, 0xFFFF6B6B, 0xFFFFB0A8,
            0xFF7BD88F};
    private static final int STEPS = 64;
    private static final int[][] CACHE = new int[STEPS + 1][];

    private MoonlitColors() {
    }

    static int c(K k) {
        return row()[k.ordinal()];
    }

    static int mix(int dusk, int night) {
        return UiTheme.lerp(dusk, night, MoonlitSky.light());
    }

    private static int[] row() {
        int step = Math.round(MoonlitSky.light() * STEPS);
        int[] r = CACHE[step];
        if (r == null) {
            float t = step / (float) STEPS;
            r = new int[DUSK.length];
            for (int i = 0; i < r.length; i++) {
                r[i] = UiTheme.lerp(DUSK[i], NIGHT[i], t);
            }
            CACHE[step] = r;
        }
        return r;
    }

    static int a(K k, float alpha) {
        return UiTheme.withAlpha(c(k), alpha);
    }
}
