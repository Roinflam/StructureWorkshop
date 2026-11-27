package pers.roinflam.structworkshop.gametest.uikit;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.ClassicLayout;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

import java.util.Arrays;

/**
 * 经典菜单的结构库版式：960×540、1280×720、640×360、427×240 下各区域等于原型 6 notes 第 8 节的尺寸表，
 * 一排等宽按钮的均分规则，各尺寸下区域不出屏、顶排和底栏的按钮互不重叠。
 */
public final class ClassicLayoutTests {
    private static final String EMPTY = "empty";
    private static final LayoutStrategy.TopBar BAR = new LayoutStrategy.TopBar(40f, 48f, 80f, 48f, 20f, 60f);

    private ClassicLayoutTests() {
    }

    private static LibraryLayout at(int w, int h, boolean detail, boolean pro) {
        return ClassicLayout.INSTANCE.compute(new LayoutStrategy.Input(w, h, detail, false, false, pro, BAR));
    }

    private static void eq(Rect r, int x, int y, int w, int h, String what) {
        if (r.x() != x || r.y() != y || r.w() != w || r.h() != h) {
            throw new GameTestAssertException(what + " 应为 (" + x + ", " + y + ", " + w + ", " + h + ")，实际 " + r);
        }
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    @GameTest(template = EMPTY)
    public static void wide960(GameTestHelper helper) {
        LibraryLayout l = at(960, 540, false, false);
        eq(l.topBar(), 0, 0, 960, 48, "顶栏");
        eq(l.body(), 8, 48, 944, 456, "主体");
        eq(l.slot(Slot.SEARCH), 252, 22, 200, 20, "搜索");
        eq(l.slot(Slot.FILTER), 456, 22, 60, 20, "筛选");
        eq(l.slot(Slot.SORT), 520, 22, 104, 20, "排序");
        eq(l.slot(Slot.MODE), 628, 22, 80, 20, "简易 / 专业");
        eq(l.categories(), 8, 78, 120, 426, "分类列表");
        eq(l.list(), 133, 75, 233, 429, "结构列表（行 136, 78 起、224 宽）");
        eq(l.listStats(), 136, 54, 224, 20, "列表栏头");
        eq(l.detail(), 376, 54, 576, 450, "详情");
        eq(l.header(), 376, 54, 226, 20, "详情头");
        eq(l.preview(), 376, 78, 226, 226, "3D 预览");
        eq(l.previewTools(), 376, 308, 226, 20, "预览工具条");
        eq(l.summary(), 376, 334, 226, 18, "预览下两行数字");
        eq(l.tabs(), 610, 54, 334, 20, "页签");
        eq(l.params(), 610, 78, 342, 426, "页内容");
        eq(l.applyBar(), 610, 478, 334, 20, "应用条");
        int fy = 540 - 28;
        eq(l.slot(Slot.NEW_CATEGORY), 8, fy, 120, 20, "新建分类");
        eq(l.slot(Slot.NEW), 136, fy, 110, 20, "新建");
        eq(l.slot(Slot.IMPORT), 250, fy, 110, 20, "导入");
        eq(l.slot(Slot.MORE), 376, fy, 150, 20, "更多");
        eq(l.slot(Slot.CLOSE), 802, fy, 150, 20, "关闭");
        check(l.sideBySide() && !l.singleColumn() && l.flatPanels(), "960 是三栏");
        check(ClassicLayout.formColumn(342) == 163 && ClassicLayout.formWidth(342) == 334
                && ClassicLayout.formOffset(342) == 0, "960 表单 334 宽、两列 163");
        // 专业模式让出 28 给应用条
        eq(at(960, 540, false, true).params(), 610, 78, 342, 398, "专业页内容");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void wide1280(GameTestHelper helper) {
        LibraryLayout l = at(1280, 720, false, false);
        eq(l.body(), 40, 48, 1200, 636, "主体");
        eq(l.categories(), 40, 78, 140, 606, "分类");
        eq(l.list(), 185, 75, 269, 609, "列表");
        eq(l.preview(), 464, 78, 280, 280, "预览");
        eq(l.params(), 752, 78, 488, 606, "页内容");
        eq(l.tabs(), 792, 54, 400, 20, "页签（表单 400 居中，off 40）");
        check(ClassicLayout.formOffset(488) == 40 && ClassicLayout.formWidth(488) == 400, "1280 表单 400、off 40");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void mid640(GameTestHelper helper) {
        LibraryLayout l = at(640, 360, false, false);
        check(l.bp() == pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint.MD && !l.sideBySide(),
                "640 是中等宽度");
        eq(l.categories(), 8, 78, 100, 246, "分类 100");
        eq(l.list(), 113, 75, 197, 249, "列表 196");
        eq(l.detail(), 320, 54, 312, 270, "详情");
        eq(l.preview(), 320, 78, 64, 64, "64 见方预览块");
        eq(l.header(), 392, 78, 232, 20, "预览块右边的详情头");
        eq(l.previewTools(), 320, 146, 304, 20, "工具条");
        eq(l.params(), 320, 170, 312, 154, "页内容从工具条下 4 起");
        check(ClassicLayout.formWidth(312) == 304 && ClassicLayout.formColumn(312) == 148, "640 表单 304、两列 148");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void narrow427(GameTestHelper helper) {
        LibraryLayout l = at(427, 240, false, false);
        check(l.singleColumn() && l.listVisible() && !l.detailVisible(), "427 单栏列表");
        eq(l.slot(Slot.SEARCH), 8, 22, 237, 20, "搜索");
        eq(l.slot(Slot.CATEGORY_DROPDOWN), 249, 22, 110, 20, "分类下拉");
        eq(l.slot(Slot.FILTER), 363, 22, 56, 20, "筛选");
        check(!l.has(Slot.SORT) && !l.has(Slot.MODE), "排序和模式进「更多」");
        eq(l.list(), 5, 51, 412, 153, "结构列表");
        eq(l.slot(Slot.NEW), 8, 212, 99, 20, "新建");
        eq(l.slot(Slot.IMPORT), 111, 212, 99, 20, "导入");
        eq(l.slot(Slot.MORE), 214, 212, 99, 20, "更多");
        eq(l.slot(Slot.CLOSE), 317, 212, 102, 20, "关闭");

        LibraryLayout d = at(427, 240, true, true);
        check(d.singleColumn() && !d.listVisible() && d.detailVisible(), "427 单栏详情");
        check(!d.has(Slot.SEARCH) && !d.has(Slot.FILTER), "详情里标题下那一排换成页签");
        eq(d.tabs(), 8, 22, 411, 20, "页签一排");
        eq(d.header(), 9, 54, 400, 20, "详情头");
        eq(d.params(), 8, 78, 411, 98, "专业页内容");
        eq(at(427, 240, true, false).params(), 8, 78, 411, 126, "简易页内容");
        eq(d.applyBar(), 9, 178, 400, 20, "应用条");
        eq(d.slot(Slot.BACK), 8, 212, 134, 20, "返回列表");
        eq(d.slot(Slot.MORE), 146, 212, 134, 20, "更多");
        eq(d.slot(Slot.CLOSE), 284, 212, 135, 20, "关闭");
        helper.succeed();
    }

    /** 一排均分：每个 ⌊(总宽 − 间隔) / n⌋，余数全给最后一个；和原型的 rowOf 一致。 */
    @GameTest(template = EMPTY)
    public static void rowSplit(GameTestHelper helper) {
        check(Arrays.equals(ClassicLayout.row(4, 411, 4), new int[] {99, 99, 99, 102}), "411 分四个");
        check(Arrays.equals(ClassicLayout.row(3, 411, 4), new int[] {134, 134, 135}), "411 分三个");
        check(Arrays.equals(ClassicLayout.row(8, 226, 2), new int[] {26, 26, 26, 26, 26, 26, 26, 30}), "工具条八个");
        check(Arrays.equals(ClassicLayout.row(6, 334, 4), new int[] {52, 52, 52, 52, 52, 54}), "专业六个页签");
        check(Arrays.equals(ClassicLayout.row(3, 334, 4), new int[] {108, 108, 110}), "简易三个页签");
        helper.succeed();
    }

    /** 各尺寸下区域都在屏内、坐标是整数，同一排的按钮互不重叠。 */
    @GameTest(template = EMPTY)
    public static void inBoundsEverywhere(GameTestHelper helper) {
        int[][] sizes = {{427, 240}, {480, 270}, {599, 300}, {600, 300}, {640, 360}, {859, 480}, {860, 480},
                {960, 540}, {1099, 600}, {1280, 720}, {1920, 1080}};
        for (int[] s : sizes) {
            for (boolean det : new boolean[] {false, true}) {
                LibraryLayout l = at(s[0], s[1], det, true);
                Rect[] all = {l.categories(), l.list(), l.detail(), l.header(), l.preview(), l.previewTools(),
                        l.summary(), l.tabs(), l.params(), l.applyBar(), l.listStats()};
                for (Rect r : all) {
                    inside(r, s[0], s[1]);
                }
                for (Slot a : Slot.values()) {
                    if (!l.has(a)) {
                        continue;
                    }
                    Rect ra = l.slot(a);
                    inside(ra, s[0], s[1]);
                    for (Slot b : Slot.values()) {
                        if (b.ordinal() <= a.ordinal() || !l.has(b) || a == Slot.TITLE || b == Slot.TITLE) {
                            continue;
                        }
                        Rect rb = l.slot(b);
                        boolean overlap = ra.x() < rb.right() && rb.x() < ra.right()
                                && ra.y() < rb.bottom() && rb.y() < ra.bottom();
                        check(!overlap, s[0] + "×" + s[1] + " " + a + " 和 " + b + " 重叠");
                    }
                }
            }
        }
        helper.succeed();
    }

    private static void inside(Rect r, int w, int h) {
        if (r.isEmpty()) {
            return;
        }
        check(r.x() >= 0 && r.y() >= 0 && r.right() <= w && r.bottom() <= h, r + " 出了 " + w + "×" + h);
        check(r.x() == Math.floor(r.x()) && r.y() == Math.floor(r.y()) && r.w() == Math.floor(r.w())
                && r.h() == Math.floor(r.h()), r + " 不是整数");
    }
}
