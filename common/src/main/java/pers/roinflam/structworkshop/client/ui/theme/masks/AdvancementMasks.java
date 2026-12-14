package pers.roinflam.structworkshop.client.ui.theme.masks;

import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

// 白色、灰色的带右下 1 像素硬阴影（字色每通道 × 0.25，和原版文字阴影一样），深灰的不带。
// 缺失方块不在这里，用原版缺失贴图。
public final class AdvancementMasks {
    private AdvancementMasks() {
    }

    public record Mask(int w, int h, String[] rows, char[] keys, int[] colors) {
        public int color(char c) {
            for (int i = 0; i < keys.length; i++) {
                if (keys[i] == c) {
                    return colors[i];
                }
            }
            return 0;
        }

        public void paint(UiBatch b, float x, float y, float cell) {
            for (int r = 0; r < h; r++) {
                String row = rows[r];
                int c = 0;
                while (c < w) {
                    char ch = row.charAt(c);
                    int end = c + 1;
                    while (end < w && row.charAt(end) == ch) {
                        end++;
                    }
                    if (ch != '.') {
                        b.quad(x + c * cell, y + r * cell, x + end * cell, y + (r + 1) * cell, color(ch));
                    }
                    c = end;
                }
            }
        }

        public void paint(UiBatch b, float x, float y) {
            paint(b, x, y, 1f);
        }
    }

    private static final int WHITE = 0xFFFFFFFF, WHITE_SH = 0xFF3F3F3F, DARK = 0xFF404040, YELLOW = 0xFFFFFF55,
            YELLOW_SH = 0xFF3F3F15, RED = 0xFFFF5555, RED_SH = 0xFF3F1515;

    private static Mask fixed(String[] rows, char[] keys, int[] colors) {
        return new Mask(rows[0].length(), rows.length, rows, keys, colors);
    }

    static Mask glyph(String[] shape, int rgb, boolean shadow) {
        int w = shape[0].length() + (shadow ? 1 : 0);
        int h = shape.length + (shadow ? 1 : 0);
        char[][] g = new char[h][w];
        for (char[] row : g) {
            java.util.Arrays.fill(row, '.');
        }
        if (shadow) {
            for (int y = 0; y < shape.length; y++) {
                for (int x = 0; x < shape[y].length(); x++) {
                    if (shape[y].charAt(x) == 'X') {
                        g[y + 1][x + 1] = 'S';
                    }
                }
            }
        }
        for (int y = 0; y < shape.length; y++) {
            for (int x = 0; x < shape[y].length(); x++) {
                if (shape[y].charAt(x) == 'X') {
                    g[y][x] = 'X';
                }
            }
        }
        String[] rows = new String[h];
        for (int y = 0; y < h; y++) {
            rows[y] = new String(g[y]);
        }
        int c = 0xFF000000 | rgb;
        int sh = 0xFF000000 | (((rgb >> 16 & 0xFF) / 4) << 16) | (((rgb >> 8 & 0xFF) / 4) << 8) | ((rgb & 0xFF) / 4);
        return new Mask(w, h, rows, new char[]{'X', 'S'}, new int[]{c, sh});
    }

    private static final char[] WD = {'W', 'D'};
    private static final int[] WD_C = {WHITE, WHITE_SH};

    public static final Mask DOWN = fixed(new String[]{
            "WWWWWW.",
            ".WWWWDD",
            "..WWDD.",
            "...DD..",
            "......."}, WD, WD_C);
    public static final Mask UP = fixed(new String[]{
            "...W...",
            "..WWD..",
            ".WWWWD.",
            "WWWWWWD",
            ".DDDDDD"}, WD, WD_C);
    public static final Mask RIGHT = fixed(new String[]{
            "W....",
            "WW...",
            "WWW..",
            "WWWD.",
            "WWD..",
            "WD...",
            "D...."}, WD, WD_C);
    public static final Mask BACK = fixed(new String[]{
            "...W....",
            "..WW....",
            ".WWWWWWW",
            "WWWWWWWW",
            ".WWWWWWD",
            "..WWDDDD",
            "...WD...",
            "....D..."}, WD, WD_C);
    public static final Mask CLOSE = fixed(new String[]{
            "LL....LL",
            "LLL..LLL",
            ".LLLLLL.",
            "..LLLL..",
            "..LLLL..",
            ".LLLLLL.",
            "LLL..LLL",
            "LL....LL"}, new char[]{'L'}, new int[]{DARK});
    public static final Mask PLUS = fixed(new String[]{
            "...LL...",
            "...LL...",
            "...LL...",
            "LLLLLLLL",
            "LLLLLLLL",
            "...LL...",
            "...LL...",
            "...LL..."}, new char[]{'L'}, new int[]{DARK});
    public static final Mask MORE = fixed(new String[]{
            "LL.LL.LL",
            "LL.LL.LL"}, new char[]{'L'}, new int[]{DARK});
    public static final Mask MISSING = fixed(new String[]{
            "MMMMKKKK", "MMMMKKKK", "MMMMKKKK", "MMMMKKKK", "KKKKMMMM", "KKKKMMMM", "KKKKMMMM", "KKKKMMMM"},
            new char[]{'M', 'K'}, new int[]{0xFFF800F8, 0xFF000000});
    public static final Mask BANG = fixed(new String[]{
            "yyo", "yyo", "yyo", "yyo", "yyo", "...", "yyo", "yyo"},
            new char[]{'y', 'o'}, new int[]{YELLOW, YELLOW_SH});
    public static final Mask CROSS = fixed(new String[]{
            "RR..RR",
            ".RRRRr",
            "..RRr.",
            ".RRRR.",
            "RRr.RR",
            "Rr...r"}, new char[]{'R', 'r'}, new int[]{RED, RED_SH});
    public static final Mask TICK = fixed(new String[]{
            "........WW",
            ".......WWD",
            "......WWD.",
            "WW...WWD..",
            "DWW.WWD...",
            ".DWWWD....",
            "..DWD.....",
            "...D......"}, WD, WD_C);
    public static final Mask TICK_S = fixed(new String[]{
            ".....WW",
            "....WWD",
            "WW.WWD.",
            "DWWWD..",
            ".DWD...",
            "..D...."}, WD, WD_C);

    public static final Mask QUESTION = glyph(new String[]{
            ".XXX.", "X...X", "....X", "...X.", "..X..", ".....", "..X.."}, 0xAAAAAA, true);
    private static final String[] XS = {"X...X", ".X.X.", "..X..", ".X.X.", "X...X"};
    public static final Mask REMOVE = glyph(XS, 0xAAAAAA, true);
    public static final Mask REMOVE_HI = glyph(XS, 0xFFFFA0, true);
    public static final Mask PLUS_W = glyph(new String[]{"..X..", "..X..", "XXXXX", "..X..", "..X.."}, 0xFFFFFF, true);
    public static final Mask RESET = glyph(new String[]{
            "XX.XXX..", "XXX...X.", "XXXX...X", ".......X", "X......X", ".X....X.", "..XXXX.."}, 0x404040, false);
    public static final Mask DICE = glyph(new String[]{
            "XXXXXXXX", "X......X", "X.X..X.X", "X......X", "X......X", "X.X..X.X", "X......X", "XXXXXXXX"},
            0x404040, false);
    public static final Mask ARROW = glyph(new String[]{"....X..", ".....X.", "XXXXXXX", ".....X.", "....X.."},
            0xAAAAAA, true);
}
