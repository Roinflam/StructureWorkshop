package pers.roinflam.structworkshop.client.ui.theme.masks;

import java.util.ArrayList;
import java.util.List;

// 字符是调色板下标（'a' = 0，'b' = 1 …），颜色由画的人按主题给，所以同一张表能出六色火漆印。
// 纯数据，GameTest 直接测。
public final class BookMasks {
    private BookMasks() {
    }

    public record Mask(String[] rows) {
        public int w() {
            return rows.length == 0 ? 0 : rows[0].length();
        }

        public int h() {
            return rows.length;
        }

        public record Run(int x, int y, int len, int index) {
        }

        public List<Run> runs() {
            List<Run> out = new ArrayList<>();
            for (int y = 0; y < rows.length; y++) {
                String r = rows[y];
                int x = 0;
                while (x < r.length()) {
                    char c = r.charAt(x);
                    int end = x + 1;
                    while (end < r.length() && r.charAt(end) == c) {
                        end++;
                    }
                    if (c != '.') {
                        out.add(new Run(x, y, end - x, c - 'a'));
                    }
                    x = end;
                }
            }
            return out;
        }
    }

    public static final Mask TICK = new Mask(new String[]{
            "...........",
            "..........a",
            ".........aa",
            "........aa.",
            ".......aa..",
            "..a...aa...",
            "..aa.aa....",
            "...aaa.....",
            "....a......",
            "..........."});

    public static final Mask PEN = new Mask(new String[]{
            ".....aa",
            "....aaa",
            "...aaa.",
            "..aaa..",
            ".aaa...",
            "aaa....",
            "aa....."});

    public static final Mask LENS = new Mask(new String[]{
            ".aaa...",
            "a...a..",
            "a...a..",
            "a...a..",
            ".aaa...",
            "....aa.",
            ".....aa"});

    public static final Mask CROSS = new Mask(new String[]{
            "...........",
            "...........",
            "...........",
            "..a...a....",
            "...a.a.....",
            "....a......",
            "...a.a.....",
            "..a...a....",
            "...........",
            "..........."});

    public static final Mask SEAL = new Mask(new String[]{
            "..aaaaa..",
            ".abbbcca.",
            "abbcdccea",
            "abcdddcea",
            "accdcdcea",
            "accdddcea",
            "accccceea",
            ".aceeeaa.",
            "..aaaaa.."});

    public static final Mask FLAG_WARN = new Mask(new String[]{
            "....a....",
            "...aba...",
            "...aba...",
            "..abcba..",
            "..abcba..",
            ".abbcbba.",
            ".abbbbba.",
            "abbbcbbba",
            "aaaaaaaaa"});

    public static final Mask FLAG_MISSING = new Mask(new String[]{
            "..aaaaa..",
            ".abbbbba.",
            "abbbcbbba",
            "abbbcbbba",
            "abbbcbbba",
            "abbbbbbba",
            "abbbcbbba",
            ".abbbbba.",
            "..aaaaa.."});

    public static final int[] FLAG_WARN_COLORS = {0xFF6A2C19, 0xFFF9801D, 0xFF000000};
    public static final int[] FLAG_MISSING_COLORS = {0xFF5B1512, 0xFFB02E26, 0xFFFFFAEE};
    public static final int[] SEAL_OFF_COLORS = {0xFFCCB998, 0xFFFFFAEE, 0xFFF9EED0, 0xFFCCB998, 0xFFE0D2AE};

    // 各通道四舍六入五取偶，和出图的脚本一致；传说档整组固定，暗面换成橙边 #F9801D。
    public static int[] sealColors(int main, boolean legendary) {
        if (legendary) {
            return new int[]{0xFF9C4A0C, 0xFFFFEFB1, main, 0xFFB8660E, 0xFFF9801D};
        }
        return new int[]{scale(main, 0.5f), mix(main, 0xFFFFFFFF, 0.45f), main, scale(main, 0.55f),
                scale(main, 0.75f)};
    }

    public static int scale(int argb, float k) {
        int r = (int) Math.rint(((argb >> 16) & 0xFF) * (double) k);
        int g = (int) Math.rint(((argb >> 8) & 0xFF) * (double) k);
        int b = (int) Math.rint((argb & 0xFF) * (double) k);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    public static int mix(int a, int b, float t) {
        int r = (int) Math.rint(((a >> 16) & 0xFF) * (1.0 - t) + ((b >> 16) & 0xFF) * (double) t);
        int g = (int) Math.rint(((a >> 8) & 0xFF) * (1.0 - t) + ((b >> 8) & 0xFF) * (double) t);
        int bl = (int) Math.rint((a & 0xFF) * (1.0 - t) + (b & 0xFF) * (double) t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
