package pers.roinflam.structworkshop.gametest.uikit;

import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.BookDialog;
import pers.roinflam.structworkshop.client.ui.theme.BookLayout;
import pers.roinflam.structworkshop.client.ui.theme.BookLayout.Regions;
import pers.roinflam.structworkshop.client.ui.theme.DialogStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

/**
 * 图册版式和原型的区域尺寸表逐块相等（ui2/5 notes §6：960×540、427×240 两张表和两张小册子表），
 * 外加几条不变式：书下按钮排居中、各块不出书页、顶栏几个槽互不重叠。
 */
public final class BookLayoutTests {
    private static final String EMPTY = "empty";
    private static final float[] FOUR = {0f, 0f, 0f, 0f};

    private BookLayoutTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static void rect(Rect r, float x, float y, float w, float h, String what) {
        check(r.x() == x && r.y() == y && r.w() == w && r.h() == h,
                what + "：期望 " + x + ", " + y + ", " + w + "×" + h + "，实际 " + r);
    }

    @GameTest(template = EMPTY)
    public static void bookRegions960(GameTestHelper helper) {
        BookLayout.Book bk = BookLayout.book(960, 540);
        check(bk.spread() && !bk.small() && bk.pw() == 430 && bk.cw() == 400 && bk.gap() == 6, "基础量 " + bk);
        rect(bk.book(), 50, 8, 860, 498, "书");
        rect(bk.left(), 68, 20, 400, 473, "左页能写字的范围");
        rect(bk.right(), 492, 20, 400, 473, "右页能写字的范围");
        Regions r = BookLayout.regions(960, 540, false, false, false, FOUR);
        rect(r.titleRow(), 68, 20, 400, 16, "标题行");
        rect(r.searchRow(), 68, 38, 400, 12, "搜索行");
        rect(r.categories(), 68, 54, 112, 439, "分类栏");
        rect(r.catRule(), 184, 54, 1, 439, "分类栏和列表之间的竖线");
        rect(r.list(), 189, 54, 279, 439, "列表");
        rect(r.listScroll(), 189, 54, 273, 427, "列表的滚动区");
        rect(r.listScrollbar(), 465, 54, 3, 427, "列表的滚动条");
        rect(r.listStats(), 189, 483, 279, 10, "统计行");
        rect(r.header(), 492, 20, 400, 20, "详情头");
        rect(r.rule(), 492, 43, 400, 3, "双线");
        rect(r.previewCol(), 492, 50, 144, 426, "图版那一栏");
        rect(r.plate(), 492, 50, 144, 380, "图版");
        rect(r.tools(), 492, 432, 144, 20, "工具条");
        rect(r.content(), 642, 50, 250, 426, "页内容");
        rect(r.contentScroll(), 642, 50, 244, 426, "页内容的滚动区");
        rect(r.applyBar(), 642, 463, 250, 13, "应用条");
        rect(r.footer(), 502, 480, 380, 13, "页脚");
        check(r.tabX() == 910 && r.tabSelX() == 896 && r.tabY() == 24, "页签 " + r.tabX() + " / " + r.tabSelX()
                + " / " + r.tabY());
        rect(span(r.buttons()), 278, 512, 404, 20, "书下按钮排");
        check(r.content().h() - BookLayout.APPLY_H - BookLayout.APPLY_GAP == 411, "有应用条时滚动区高 411");
        LibraryLayout l = BookLayout.INSTANCE.compute(new LayoutStrategy.Input(960, 540, false, false, false, false,
                new LayoutStrategy.TopBar(60, 40, 60, 40, 16, 50)));
        rect(l.win(), 50, 8, 860, 498, "版式 · 书");
        rect(l.list(), 186, 51, 282, 430, "版式 · 列表（滚动区连滚动条位，左上多给列表控件的行内缩 3）");
        rect(l.listStats(), 189, 483, 279, 10, "版式 · 统计行");
        rect(l.preview(), 492, 50, 144, 380, "版式 · 图版");
        rect(l.previewTools(), 492, 432, 144, 20, "版式 · 工具条");
        rect(l.params(), 642, 50, 250, 411, "版式 · 页内容（应用条上面）");
        rect(l.applyBar(), 642, 463, 250, 13, "版式 · 应用条");
        rect(l.tabs(), 896, 24, 27, 482, "版式 · 页签那一列");
        rect(l.slot(Slot.PAGE_FOOTER), 502, 480, 380, 13, "版式 · 页脚");
        rect(l.slot(Slot.NEW), 278, 512, 98, 20, "版式 · 新建");
        rect(l.slot(Slot.CLOSE), 584, 512, 98, 20, "版式 · 关闭");
        check(l.sideBySide() && !l.singleColumn() && l.flatPanels(), "摊开、图版和正文并排");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void bookRegions427(GameTestHelper helper) {
        BookLayout.Book bk = BookLayout.book(427, 240);
        check(!bk.spread() && bk.small() && bk.pw() == 381 && bk.cw() == 347 && bk.gap() == 4, "基础量 " + bk);
        rect(bk.book(), 23, 4, 381, 208, "书");
        rect(bk.left(), 39, 16, 347, 183, "能写字的范围");
        Regions l = BookLayout.regions(427, 240, false, false, false, FOUR);
        check(l.listPage() && !l.detailPage(), "单页先是目录");
        rect(l.titleRow(), 39, 16, 347, 16, "目录 · 标题行");
        rect(l.searchRow(), 39, 34, 347, 12, "目录 · 搜索行");
        check(l.categories().isEmpty(), "单页没有分类栏");
        rect(l.list(), 39, 50, 347, 149, "目录 · 列表");
        rect(l.listScroll(), 39, 50, 341, 137, "目录 · 列表的滚动区");
        rect(l.listScrollbar(), 383, 50, 3, 137, "目录 · 列表的滚动条");
        rect(l.listStats(), 39, 189, 347, 10, "目录 · 统计行");
        rect(span(l.buttons()), 11, 216, 404, 20, "书下按钮排");
        Regions d = BookLayout.regions(427, 240, true, false, false, FOUR);
        check(!d.listPage() && d.detailPage() && !d.wide(), "翻到结构页");
        rect(d.back(), 39, 16, 347, 10, "返回行");
        rect(d.plate(), 39, 28, 34, 34, "图版");
        rect(d.header(), 79, 28, 307, 34, "详情头");
        rect(d.rule(), 39, 65, 347, 3, "双线");
        rect(d.content(), 39, 72, 347, 110, "页内容");
        rect(d.contentScroll(), 39, 72, 341, 110, "页内容的滚动区");
        rect(d.applyBar(), 39, 169, 347, 13, "应用条");
        rect(d.footer(), 49, 186, 327, 13, "页脚");
        check(d.tabX() == 404 && d.tabSelX() == 390 && d.tabY() == 20, "页签");
        Regions o = BookLayout.regions(427, 240, true, true, false, FOUR);
        rect(o.plate(), 39, 28, 54, 54, "概览页的图版");
        helper.succeed();
    }

    private static Rect span(List<Rect> rs) {
        Rect a = rs.get(0);
        Rect z = rs.get(rs.size() - 1);
        return new Rect(a.x(), a.y(), z.right() - a.x(), a.h());
    }

    /** 小册子：给正文高 = 表里的书高 − 49（正文上面的标题、双线，下面留的 4 和边距），位置和按钮排就该等于表。 */
    private static DialogStrategy.Box booklet(float uiW, float uiH, float designW, float tableH, int buttons) {
        float body = tableH - BookDialog.CHROME;
        return BookDialog.INSTANCE.compute(new DialogStrategy.Input(uiW, uiH, designW, new float[buttons],
                w -> body, 2));
    }

    private static void booklet(float uiW, float uiH, float designW, float tableH, float x, float y, float w,
                                float h, float btnY, String what) {
        DialogStrategy.Box b = booklet(uiW, uiH, designW, tableH, 2);
        rect(b.panel(), x, y, w, h, what + " 书");
        check(b.buttons().get(0).y() == btnY, what + " 按钮排 y：期望 " + btnY + "，实际 " + b.buttons().get(0).y());
        check(b.close().isEmpty() && b.footer().isEmpty() && b.titleCentered(), what + " 没有关闭钮和底栏、标题居中");
    }

    @GameTest(template = EMPTY)
    public static void bookletSizes(GameTestHelper helper) {
        Object[][] t960 = {
                {"确认", 220f, 90f, 370f, 212f, 308f},
                {"确认（回收站）", 232f, 90f, 364f, 212f, 308f},
                {"单行输入", 360f, 90f, 300f, 212f, 308f},
                {"界面主题", 240f, 153f, 360f, 180f, 339f},
                {"选战利品表", 420f, 251f, 270f, 131f, 388f},
                {"选结构集", 420f, 293f, 270f, 110f, 409f},
                {"选方块", 460f, 301f, 250f, 106f, 413f},
                {"选文件", 460f, 107f, 250f, 203f, 316f},
                {"回收站", 480f, 155f, 240f, 179f, 340f},
                {"选维度", 420f, 143f, 270f, 185f, 334f},
                {"选群系", 560f, 371f, 200f, 71f, 448f},
                {"导入", 372f, 267f, 294f, 123f, 396f},
                {"保存", 384f, 199f, 288f, 157f, 362f}};
        for (Object[] r : t960) {
            float dw = (Float) r[1];
            float h = (Float) r[2];
            booklet(960, 540, dw, h, (Float) r[3], (Float) r[4], dw, h, (Float) r[5], "960 " + r[0]);
        }
        // 427×240：宽 min(界面宽 − 46, 设计宽)，书顶固定 4，按钮排隔 4
        Object[][] t427 = {
                {"确认", 220f, 90f, 103f, 220f, 90f, 98f},
                {"确认（回收站）", 232f, 90f, 97f, 232f, 90f, 98f},
                {"单行输入", 360f, 90f, 33f, 360f, 90f, 98f},
                {"界面主题", 240f, 153f, 93f, 240f, 153f, 161f},
                {"选战利品表", 420f, 208f, 23f, 381f, 208f, 216f},
                {"选方块", 460f, 208f, 23f, 381f, 208f, 216f},
                {"选群系", 560f, 208f, 23f, 381f, 208f, 216f},
                {"选文件", 460f, 117f, 23f, 381f, 117f, 125f},
                {"回收站", 480f, 155f, 23f, 381f, 155f, 163f},
                {"选维度", 420f, 143f, 23f, 381f, 143f, 151f},
                {"导入", 372f, 208f, 27f, 372f, 208f, 216f},
                {"保存", 384f, 199f, 23f, 381f, 199f, 207f}};
        for (Object[] r : t427) {
            booklet(427, 240, (Float) r[1], (Float) r[2], (Float) r[3], 4f, (Float) r[4], (Float) r[5],
                    (Float) r[6], "427 " + r[0]);
        }
        // 正文再多也不超过书的最高（界面高 − 32），正文太少也不矮于 90
        DialogStrategy.Box tall = booklet(427, 240, 420, 900, 2);
        check(tall.panel().h() == 208 && tall.body().h() == 208 - BookDialog.CHROME, "正文太多：书高 208、中间滚动");
        DialogStrategy.Box tiny = booklet(960, 540, 220, 10, 2);
        check(tiny.panel().h() == BookDialog.MIN_H, "正文太少：最矮 90");
        // 427 单行输入叠在别的册子上时按钮排后面垫的暗化条
        DialogStrategy.Box prompt = booklet(427, 240, 360, 90, 2);
        rect(BookDialog.buttonBacking(prompt.buttons()), 111, 96, 204, 24, "按钮排后面的暗化条");
        // 标题、双线、正文的竖向位置
        DialogStrategy.Box conf = booklet(960, 540, 220, 90, 2);
        rect(conf.title(), 386, 224, 186, 10, "确认的标题");
        rect(conf.body(), 386, 244, 186, 90 - BookDialog.CHROME, "确认的正文");
        helper.succeed();
    }

    /** 宽窗口、窄窗口和中间几档：各块不出书页，顶栏的槽互不重叠，按钮排居中（左右空余差不超过 1、多的在右）。 */
    @GameTest(template = EMPTY)
    public static void bookInvariants(GameTestHelper helper) {
        float[][] sizes = {{427, 240}, {480, 270}, {599, 360}, {600, 360}, {640, 360}, {854, 480}, {960, 540},
                {1280, 720}, {1920, 1080}};
        for (float[] s : sizes) {
            for (boolean detail : new boolean[]{false, true}) {
                LibraryLayout l = BookLayout.INSTANCE.compute(new LayoutStrategy.Input(s[0], s[1], detail, false,
                        false, false, new LayoutStrategy.TopBar(60, 40, 60, 40, 16, 50,
                        Map.of(Slot.FILTER, 30f, Slot.SORT, 60f))));
                String at = (int) s[0] + "×" + (int) s[1] + (detail ? " 结构页" : " 目录");
                Rect bk = l.win();
                check(bk.x() >= 0 && bk.right() <= s[0] && bk.y() >= 0, at + " 书在界面里");
                check(l.singleColumn() == (s[0] < 600), at + " 单页断点");
                float left = l.slot(Slot.NEW).x();
                float right = s[0] - l.slot(Slot.CLOSE).right();
                check(right - left >= 0 && right - left <= 1, at + " 按钮排居中：左 " + left + " 右 " + right);
                check(l.slot(Slot.NEW).y() == bk.bottom() + (s[1] < 300 ? 4 : 6), at + " 按钮排离书");
                if (l.listVisible()) {
                    Rect tb = l.topBar();
                    Slot[] row = {Slot.SEARCH, Slot.CATEGORY_DROPDOWN, Slot.FILTER, Slot.SORT};
                    for (int i = 0; i < row.length; i++) {
                        if (!l.has(row[i])) {
                            continue;
                        }
                        Rect a = l.slot(row[i]);
                        check(a.x() >= tb.x() && a.right() <= tb.right(), at + " " + row[i] + " 在搜索行里");
                        for (int j = i + 1; j < row.length; j++) {
                            if (l.has(row[j])) {
                                Rect b = l.slot(row[j]);
                                check(a.right() <= b.x() || b.right() <= a.x(), at + " " + row[i] + " 和 " + row[j]
                                        + " 重叠");
                            }
                        }
                    }
                    check(l.slot(Slot.SEARCH).w() >= 60, at + " 搜索横线至少 60");
                    check(!l.has(Slot.SORT_DIR), at + " 升降序在排序纸条里，搜索行不放钮");
                }
                if (l.detailVisible()) {
                    Rect d = l.detail();
                    for (Rect r : new Rect[]{l.header(), l.preview(), l.params(), l.applyBar(),
                            l.slot(Slot.PAGE_FOOTER)}) {
                        check(r.x() >= d.x() && r.right() <= d.right() && r.y() >= d.y() && r.bottom() <= d.bottom(),
                                at + " " + r + " 在页里");
                    }
                    check(l.params().w() >= 200 || !l.sideBySide(), at + " 页内容宽");
                    check(l.params().h() >= 50, at + " 页内容高 " + l.params().h());
                }
            }
        }
        helper.succeed();
    }
}
