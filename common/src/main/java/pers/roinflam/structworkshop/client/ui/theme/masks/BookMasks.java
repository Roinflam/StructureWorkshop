package pers.roinflam.structworkshop.client.ui.theme.masks;

import java.util.ArrayList;
import java.util.List;

/**
 * 图册里几张多色小图的像素表（原型 ui2/5/sprites 里同名的 png 逐格抄下来）：一行一个字符串，'.' 透明，
 * 别的字符是调色板下标（'a' = 0，'b' = 1 …），颜色由画的人按主题给，所以同一张表能出六色火漆印。
 * 画的时候把同色相邻的格合并成横向的段（{@link Mask#runs()}），每段一个 quad。纯数据，GameTest 直接测。
 */
public final class BookMasks {
    private BookMasks() {
    }

    /** 一张像素表。 */
    public record Mask(String[] rows) {
        public int w() {
            return rows.length == 0 ? 0 : rows[0].length();
        }

        public int h() {
            return rows.length;
        }

        /** 横向的同色段：第 y 行从 x 起 len 格，颜色下标 index。 */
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

    /** 方框里的勾 11×10（框 9×9 在左下，勾尖甩出右上角）：a = 墨。 */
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

    /** 改名用的笔尖 7×7（名字后面那支）：a = 字色。 */
    public static final Mask PEN = new Mask(new String[]{
            ".....aa",
            "....aaa",
            "...aaa.",
            "..aaa..",
            ".aaa...",
            "aaa....",
            "aa....."});

    /** 选择小册子搜索横线前的放大镜 7×7：a = 褪色墨。 */
    public static final Mask LENS = new Mask(new String[]{
            ".aaa...",
            "a...a..",
            "a...a..",
            "a...a..",
            ".aaa...",
            "....aa.",
            ".....aa"});

    /** 方框里的排除叉 11×10：a = 红墨水。 */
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

    /**
     * 火漆印 9×9：a 轮廓、b 亮面、c 主色、d 印纹（暗一档）、e 暗面。六档按 {@link #sealColors} 从主色推；
     * 停用的另有一组（只剩纸上的压痕）。
     */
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

    /** 留意（三角警示）9×9：a 深边、b 橙、c 墨。 */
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

    /** 缺方块（红圆感叹号）9×9：a 深边、b 红、c 纸。 */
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
    /** 停用的火漆印：轮廓铅笔灰、亮面纸色、面 #F9EED0，印纹铅笔灰，暗面 #E0D2AE。 */
    public static final int[] SEAL_OFF_COLORS = {0xFFCCB998, 0xFFFFFAEE, 0xFFF9EED0, 0xFFCCB998, 0xFFE0D2AE};

    /**
     * 一档火漆印的五个色（轮廓、亮面、主色、印纹、暗面）：轮廓 ×0.5，亮面混 45% 白，印纹 ×0.55，暗面 ×0.75，
     * 各通道四舍六入五取偶（和原型出图的脚本一致，seal0～seal4 逐格相同）。传说档整组照原型 seal5 抄，
     * 暗面换成橙边 #F9801D。
     */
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
