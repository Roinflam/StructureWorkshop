package pers.roinflam.structworkshop.client.ui.theme.masks;

import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

/**
 * 经典菜单自画的单色小图：一格一个字符，'#' 画、别的空着；画时同一行连着的格合成一段出 quad。
 * 原版字体里没有 ↺ 和骰子点，原型是用 CSS 画的，这里照原型逐像素描下来，不新增贴图文件。
 */
public final class ClassicMasks {
    /** 恢复默认：7×7 逆时针箭头。 */
    public static final String[] RESET = {
            "..###..",
            ".#...#.",
            "#.....#",
            "#.....#",
            "##...#.",
            "###.#..",
            "......."
    };
    /** 骰子：7×7 白块四角留空，四个黑点由 {@link #DICE_PIPS} 另画。 */
    public static final String[] DICE = {
            ".#####.",
            "#######",
            "#######",
            "#######",
            "#######",
            "#######",
            ".#####."
    };
    public static final String[] DICE_PIPS = {
            ".......",
            ".#...#.",
            ".......",
            ".......",
            ".......",
            ".#...#.",
            "......."
    };
    /** 复选框排除态的叉，7×7。 */
    public static final String[] CROSS = {
            "#.....#",
            ".#...#.",
            "..#.#..",
            "...#...",
            "..#.#..",
            ".#...#.",
            "#.....#"
    };
    /** 下拉、展开的分组：5×3 向下三角。 */
    public static final String[] DOWN = {
            "#####",
            ".###.",
            "..#.."
    };
    /** 收起的分组：3×5 向右三角。 */
    public static final String[] RIGHT = {
            "#..",
            "##.",
            "###",
            "##.",
            "#.."
    };

    private ClassicMasks() {
    }

    /** 以 (x, y) 为左上角、一格 1 界面像素画 mask 里的 '#'。 */
    public static void draw(UiBatch b, String[] mask, float x, float y, int argb) {
        for (int row = 0; row < mask.length; row++) {
            String line = mask[row];
            int col = 0;
            while (col < line.length()) {
                if (line.charAt(col) != '#') {
                    col++;
                    continue;
                }
                int start = col;
                while (col < line.length() && line.charAt(col) == '#') {
                    col++;
                }
                b.quad(x + start, y + row, x + col, y + row + 1, argb);
            }
        }
    }

    public static int width(String[] mask) {
        return mask.length == 0 ? 0 : mask[0].length();
    }

    public static int height(String[] mask) {
        return mask.length;
    }
}
