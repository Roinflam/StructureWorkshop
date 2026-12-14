package pers.roinflam.structworkshop.client.ui.theme.masks;

import pers.roinflam.structworkshop.client.ui.kit.UiBatch;

// 原版字体里没有 ↺ 和骰子点，逐像素描下来，不新增贴图文件
public final class ClassicMasks {
    public static final String[] RESET = {
            "..###..",
            ".#...#.",
            "#.....#",
            "#.....#",
            "##...#.",
            "###.#..",
            "......."
    };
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
    public static final String[] CROSS = {
            "#.....#",
            ".#...#.",
            "..#.#..",
            "...#...",
            "..#.#..",
            ".#...#.",
            "#.....#"
    };
    public static final String[] DOWN = {
            "#####",
            ".###.",
            "..#.."
    };
    public static final String[] RIGHT = {
            "#..",
            "##.",
            "###",
            "##.",
            "#.."
    };

    private ClassicMasks() {
    }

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
