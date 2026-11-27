package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

/**
 * 当前主题的静态门面：控件取字色、尺寸、动效和画底都走这里，省得每处写 Skins.current()。
 * 每次调用都现查当前主题，换主题后下一帧自然跟上。
 */
public final class Ui {
    private Ui() {
    }

    public static UiSkin skin() {
        return Skins.current();
    }

    /** 内容底上某种语气的字色。 */
    public static int text(Tone tone) {
        return Skins.current().text(tone, Surface.BASE).color();
    }

    /** 某种底上某种语气的字色。 */
    public static int text(Tone tone, Surface on) {
        return Skins.current().text(tone, on).color();
    }

    /** 字色连同阴影开关。 */
    public static TextStyle style(Tone tone, Surface on) {
        return Skins.current().text(tone, on);
    }

    public static Palette palette() {
        return Skins.current().palette();
    }

    public static Metrics metrics() {
        return Skins.current().metrics();
    }

    public static Motion motion() {
        return Skins.current().motion();
    }

    public static void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        Skins.current().paint(b, part, v, st, x, y, w, h);
    }

    public static void paint(UiBatch b, Part part, PartState st, float x, float y, float w, float h) {
        Skins.current().paint(b, part, Variant.DEFAULT, st, x, y, w, h);
    }

    public static void paintFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        Skins.current().paintFocus(b, part, x, y, w, h);
    }
}
