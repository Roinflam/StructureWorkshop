package pers.roinflam.structworkshop.gametest.uikit;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.theme.BookPage;
import pers.roinflam.structworkshop.client.ui.theme.BookPage.Kind;
import pers.roinflam.structworkshop.client.ui.theme.BookPage.Piece;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks;
import pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks.Mask;

/**
 * 图册的取值和拼图算术：纸上的字不带阴影、书下按钮的字带；火漆印五个色和原型 seal0～seal4 逐格相同；
 * 像素表合并成段后能原样拼回；书页纸面交替翻转（不露 92 像素一道的竖缝）、各块不出书页、左页是右页的镜像。
 */
public final class BookSkinTests {
    private static final String EMPTY = "empty";

    private BookSkinTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    @GameTest(template = EMPTY)
    public static void bookTextAndValues(GameTestHelper helper) {
        BookSkin s = BookSkin.INSTANCE;
        for (Tone t : Tone.values()) {
            for (Surface on : new Surface[]{Surface.BASE, Surface.CHROME, Surface.POPUP, Surface.TOAST}) {
                check(!s.text(t, on).shadow(), "纸上的字不带阴影：" + t + " / " + on);
            }
        }
        check(s.text(Tone.PRIMARY, Surface.BUTTON).shadow() && s.text(Tone.PRIMARY, Surface.BUTTON).color() == 0xFFFFFFFF,
                "书下按钮白字带阴影");
        check(!s.text(Tone.DISABLED, Surface.BUTTON).shadow() && s.text(Tone.DISABLED, Surface.BUTTON).color() == 0xFFA0A0A0,
                "禁用按钮灰字不带阴影");
        check(s.text(Tone.LINK_PRESSED, Surface.BUTTON).color() == 0xFFFFFFA0, "按下黄字");
        check(s.text(Tone.DANGER, Surface.BUTTON).color() == 0xFFFF5555, "危险按钮红字");
        check(s.text(Tone.LINK, Surface.BASE).color() == 0xFF0000AA && s.text(Tone.LINK_HOVER, Surface.BASE).color() == 0xFF000000,
                "可点文字蓝、悬停黑");
        check(s.text(Tone.SECONDARY, Surface.BASE).color() == 0xFF94745A && s.text(Tone.HINT, Surface.BASE).color() == 0xFFB09A7C
                && s.text(Tone.DISABLED, Surface.BASE).color() == 0xFFCCB998, "褪色墨、提示灰、铅笔灰");
        for (int sc = 1; sc <= 4; sc++) {
            for (TextRole r : TextRole.values()) {
                check(s.textScale(r, sc) == sc, "字级都等于界面倍数");
            }
        }
        check(s.metrics().buttonH() == 20 && s.metrics().buttonMinW() == 98 && s.metrics().listRowH() == 26
                && s.metrics().scrollStep() == 10 && s.metrics().paramLabelW() == 66 && s.metrics().radius() == 0,
                "尺寸");
        check(!s.motion().animate() && s.motion().caretBlinkMs() == 300, "没有动效，光标 300 毫秒");
        check(s.linkButton(pers.roinflam.structworkshop.client.ui.theme.Variant.SECONDARY, 10)
                && !s.linkButton(pers.roinflam.structworkshop.client.ui.theme.Variant.SECONDARY, 20), "矮按钮是可点文字");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void bookSealsAndMasks(GameTestHelper helper) {
        // 原型 sprites/seal0..4 里五种格子的颜色：轮廓、亮面、主色、印纹、暗面
        int[][] proto = {
                {0x4e4e4c, 0xc9c9c6, 0x9d9d97, 0x565653, 0x767671},
                {0x2f3e0b, 0xa6b77f, 0x5e7c16, 0x34440c, 0x465d10},
                {0x0b4e4e, 0x7fc9c9, 0x169c9c, 0x0c5656, 0x107575},
                {0x1e2255, 0x9498d0, 0x3c44aa, 0x21255e, 0x2d3380},
                {0x44195c, 0xbe8ed8, 0x8932b8, 0x4b1c65, 0x67268a}};
        int[] main = {0xFF9D9D97, 0xFF5E7C16, 0xFF169C9C, 0xFF3C44AA, 0xFF8932B8};
        for (int i = 0; i < proto.length; i++) {
            int[] c = BookMasks.sealColors(main[i], false);
            for (int k = 0; k < 5; k++) {
                check((c[k] & 0xFFFFFF) == proto[i][k], "火漆印 " + i + " 第 " + k + " 色：期望 "
                        + Integer.toHexString(proto[i][k]) + "，实际 " + Integer.toHexString(c[k]));
            }
        }
        for (Mask m : new Mask[]{BookMasks.TICK, BookMasks.CROSS, BookMasks.SEAL, BookMasks.FLAG_WARN,
                BookMasks.FLAG_MISSING}) {
            char[][] g = new char[m.h()][m.w()];
            for (char[] row : g) {
                java.util.Arrays.fill(row, '.');
            }
            for (Mask.Run r : m.runs()) {
                for (int x = r.x(); x < r.x() + r.len(); x++) {
                    g[r.y()][x] = (char) ('a' + r.index());
                }
            }
            for (int y = 0; y < m.h(); y++) {
                check(new String(g[y]).equals(m.rows()[y]), "像素表合并成段后拼回第 " + y + " 行");
                check(m.rows()[y].length() == m.w(), "每行一样长");
            }
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void bookPageSeams(GameTestHelper helper) {
        // 960×540 摊开时的右页
        float x = 480, y = 8, w = 430, h = 498;
        List<Piece> right = BookPage.pieces(Kind.SPREAD_RIGHT, x, y, w, h);
        for (Piece p : right) {
            check(p.x() >= x && p.right() <= x + w + 0.001f && p.y() >= y && p.bottom() <= y + h + 0.001f,
                    "右页的块不出页：" + p);
            check(p.uw() > 0 && p.vh() > 0 && p.u() >= 0 && p.v() >= 0 && p.u() + p.uw() <= 256 && p.v() + p.vh() <= 256,
                    "取的贴图块在图里：" + p);
        }
        // 纸面：取 (44, 40) 那块的，同一行里相邻两块翻转相反，块宽 92
        List<Piece> paper = new ArrayList<>();
        for (Piece p : right) {
            if (p.v() >= 40 && p.v() < 76 && p.u() >= 44 && p.u() < 136 && p.y() == y + BookPage.TOP) {
                paper.add(p);
            }
        }
        paper.sort((a, b) -> Float.compare(a.x(), b.x()));
        check(paper.size() >= 4, "纸面一行至少四块：" + paper.size());
        for (int i = 1; i < paper.size(); i++) {
            Piece a = paper.get(i - 1);
            Piece b = paper.get(i);
            check(Math.abs(a.right() - b.x()) < 0.001f, "纸面块首尾相接");
            check(a.flipU() != b.flipU(), "相邻的纸面块交替翻转（不露竖缝）");
        }
        check(paper.get(0).x() < x + BookPage.LEFT_GUTTER + 0.001f, "纸面多铺一圈垫到左边条下面");
        // 左页 = 右页那套整页镜像
        List<Piece> left = BookPage.pieces(Kind.SPREAD_LEFT, 50, y, w, h);
        check(left.size() == right.size(), "两页块数相同");
        for (int i = 0; i < left.size(); i++) {
            Piece a = right.get(i);
            Piece b = left.get(i);
            check(Math.abs((b.x() - 50) - (x + w - a.right())) < 0.001f && b.flipU() != a.flipU()
                    && b.u() == a.u() && b.v() == a.v(), "左页第 " + i + " 块是右页的镜像");
        }
        // 小册子：最矮 90，四个角都在
        List<Piece> booklet = BookPage.pieces(Kind.SINGLE, 370, 212, 220, 90);
        check(booklet.stream().anyMatch(p -> p.u() == 20 && p.v() == 1 && p.x() == 370 && p.y() == 212), "左上角");
        check(booklet.stream().anyMatch(p -> p.u() == 136 && p.v() == 147 && p.x() == 560 && p.y() == 268), "右下角");
        helper.succeed();
    }
}
