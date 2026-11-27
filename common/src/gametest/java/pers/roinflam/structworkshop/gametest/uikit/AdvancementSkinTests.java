package pers.roinflam.structworkshop.gametest.uikit;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementLayout;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Bar;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Box;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Cell;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Copy;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Frame26;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Tab;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 进度主题的纯逻辑：结构库版式等于原型笔记 §5 的区域尺寸表；换色派生的图集和原型 make_sprites.py 出的小图逐像素相同；
 * 原版图缺了、尺寸不对或颜色对不上时不崩、退回代码画法。
 *
 * <p>对照图在仓库的 common/src/gametest/fixtures/skin-advancement（原型切出来的小图，不进 jar；跑测试前拷进运行目录的 tools/fixtures）。测试只有这些小图，没有原版整图：
 * 先按切块表把小图倒贴回四张 256 × 256 的空图，再正着拼一遍图集，和小图逐块比。
 */
public final class AdvancementSkinTests {
    private static final String EMPTY = "empty";

    private AdvancementSkinTests() {
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Exception e) {
            throw new GameTestAssertException(e.toString());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static void rect(Rect r, float x, float y, float w, float h, String what) {
        check(r.x() == x && r.y() == y && r.w() == w && r.h() == h,
                what + "：期望 " + x + ", " + y + ", " + w + ", " + h + "，实际 " + r);
    }

    private static final LayoutStrategy.TopBar BAR = new LayoutStrategy.TopBar(60f, 60f, 90f, 56f, 20f, 64f);

    private static LibraryLayout layout(float w, float h, boolean detail, boolean pro) {
        return AdvancementLayout.INSTANCE.compute(new LayoutStrategy.Input(w, h, detail, false, false, pro, BAR));
    }

    @GameTest(template = EMPTY)
    public static void layoutMatchesNotesTable(GameTestHelper helper) {
        run(helper, () -> {
            // 427×240：单栏
            LibraryLayout list = layout(427, 240, false, false);
            rect(list.win(), 31, 3, 393, 234, "427 窗口外框");
            rect(list.topBar(), 39, 9, 377, 20, "427 工具条");
            rect(list.inner(), 39, 33, 377, 186, "427 凹槽");
            rect(AdvancementLayout.footerRow(list.win()), 39, 219, 377, 18, "427 底部状态字");
            rect(list.list(), 46, 40, 363, 172, "427 列表");
            check(list.singleColumn() && list.listVisible() && !list.detailVisible(), "427 单栏、在列表");
            LibraryLayout simple = layout(427, 240, true, false);
            rect(simple.detail(), 46, 40, 363, 172, "427 详情");
            rect(simple.preview(), 46, 40, 363, 61, "427 概览预览");
            rect(simple.applyBar(), 46, 184, 363, 28, "427 应用条");
            Rect page = new Rect(simple.params().x(), simple.params().y(), simple.params().w(),
                    simple.applyBar().bottom() - simple.params().y());
            rect(page, 46, 40, 363, 172, "427 页（预览压在概览页顶上，别的页从详情顶起）");
            check(simple.list().isEmpty() && simple.header().y() == simple.topBar().y(), "427 详情头并进工具条");
            check(simple.has(Slot.BACK) && simple.has(Slot.CLOSE) && !simple.has(Slot.TITLE), "427 详情的工具条槽");
            LibraryLayout pro = layout(427, 240, true, true);
            check(pro.preview().isEmpty(), "427 专业页不放预览");
            rect(pro.params(), 46, 40, 363, 140, "427 专业页滚动区（含滚动条 8）");
            rect(pro.applyBar(), 46, 184, 363, 28, "427 专业页应用条");

            // 960×540：预览和页并排
            LibraryLayout l = layout(960, 540, false, true);
            rect(l.win(), 127, 6, 774, 528, "960 窗口外框");
            rect(l.topBar(), 135, 12, 758, 20, "960 工具条");
            rect(l.inner(), 135, 36, 758, 478, "960 凹槽");
            rect(AdvancementLayout.footerRow(l.win()), 135, 514, 758, 20, "960 底部状态字");
            rect(l.list(), 142, 43, 288, 464, "960 列表");
            rect(l.detail(), 438, 43, 448, 464, "960 详情");
            rect(l.header(), 438, 43, 448, 26, "960 详情标题条");
            rect(l.preview(), 438, 73, 180, 180, "960 预览");
            rect(l.params(), 626, 73, 260, 402, "960 专业页滚动区（含滚动条 8）");
            rect(l.applyBar(), 626, 479, 260, 28, "960 应用条");
            check(l.sideBySide() && !l.singleColumn(), "960 并排");
            Rect cats = AdvancementLayout.categoryColumn(l);
            check(cats.x() == 10f && cats.y() == 10f && cats.w() == 118f,
                    "960 左标签从 10, 10 起、带名字 118 宽：" + cats);
            check(AdvancementLayout.tabH(540) == 28f && AdvancementLayout.tabH(240) == 20f, "标签高");
            check(cats.right() == l.win().x() + 1f, "左标签压住窗口框 1");
            // 结构库把分类列表放在 categories 四边各缩 4、底下再让 18 的地方，反算回来正好是那一列
            Rect cr = l.categories();
            rect(new Rect(cr.x() + 4f, cr.y() + 4f, cr.w() - 8f, cr.h() - 26f), cats.x(), cats.y(), cats.w(),
                    cats.h(), "960 分类列表落点");
            check(l.tabs().x() == 900f && l.tabs().y() == 36f && l.tabs().w() == 50f && l.tabs().h() > 6 * 28f,
                    "960 右标签从 900, 36 起、带名字 50 宽：" + l.tabs());
            check(simple.tabs().x() == 7f && simple.tabs().y() == 7f && simple.tabs().w() == 25f
                    && simple.tabs().h() >= 6 * 20f && simple.categories().isEmpty(),
                    "427 详情左边换成详情页标签：" + simple.tabs());
            check(list.tabs().isEmpty() && AdvancementLayout.categoryColumn(list).w() == 25f
                    && !list.has(Slot.CATEGORY_DROPDOWN), "427 列表左边是只放图标的分类标签");

            // 1280×720：窗口到上限 1060×660 居中，预览 340 见方，预览下放「概况」
            LibraryLayout big = layout(1280, 720, false, false);
            rect(big.preview(), 497, 97, 340, 340, "1280 预览");
            Rect bp = new Rect(big.params().x(), big.params().y(), big.params().w(),
                    big.applyBar().bottom() - big.params().y());
            rect(bp, 845, 97, 344, 566, "1280 页");
            check(!big.summary().isEmpty() && big.summary().x() == 497f, "1280 预览下放概况");

            // 860×480（< 940）：预览在上；< 880 分类标签只放图标，右标签仍带名字
            LibraryLayout mid = layout(860, 480, false, false);
            check(!mid.sideBySide() && mid.preview().w() == mid.detail().w(), "860 预览在上");
            check(AdvancementLayout.categoryColumn(mid).w() == 25f && !mid.has(Slot.CATEGORY_DROPDOWN)
                    && mid.tabs().w() == 50f, "860 分类只放图标、右标签带名字");

            // 各尺寸下工具条的槽都在工具条里、互不重叠
            for (int w = 427; w <= 1920; w += 50) {
                for (int h = 240; h <= 1080; h += 120) {
                    for (boolean det : new boolean[]{false, true}) {
                        LibraryLayout x = layout(w, h, det, false);
                        Rect tb = x.topBar();
                        Map<Slot, Rect> top = new EnumMap<>(x.slots());
                        top.remove(Slot.NEW_CATEGORY);
                        top.remove(Slot.CATEGORY_DROPDOWN);
                        for (Map.Entry<Slot, Rect> a : top.entrySet()) {
                            Rect r = a.getValue();
                            check(r.x() >= tb.x() - 0.01f && r.right() <= tb.right() + 0.01f && r.y() >= tb.y()
                                    && r.bottom() <= tb.bottom(), w + "×" + h + " " + a.getKey() + " 出了工具条：" + r);
                            for (Map.Entry<Slot, Rect> b : top.entrySet()) {
                                Rect s = b.getValue();
                                if (a.getKey().ordinal() < b.getKey().ordinal() && r.w() > 0 && s.w() > 0) {
                                    check(r.right() <= s.x() + 0.01f || s.right() <= r.x() + 0.01f,
                                            w + "×" + h + " " + a.getKey() + " 和 " + b.getKey() + " 重叠");
                                }
                            }
                        }
                        check(x.has(Slot.CLOSE), w + "×" + h + " 有关闭");
                        check(x.win().x() >= 0 && x.win().right() <= w && x.win().bottom() <= h,
                                w + "×" + h + " 窗口在界面里");
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------------ 贴图

    private static Map<String, Cell> named() {
        Map<String, Cell> m = new LinkedHashMap<>();
        for (Bar b : Bar.values()) {
            String n = switch (b) {
                case BTN -> "btn";
                case BTN_HI -> "btn_hi";
                case FOCUS -> "bar_focus";
                case OFF -> "bar_off";
                default -> "bar_" + b.name().toLowerCase(Locale.ROOT);
            };
            m.put(n, b.cell());
        }
        for (Frame26 f : Frame26.values()) {
            m.put("f26_" + f.name().toLowerCase(Locale.ROOT), f.cell());
        }
        for (Box b : Box.values()) {
            m.put(b == Box.OFF ? "fr_off" : "fr_" + b.name().toLowerCase(Locale.ROOT), b.cell());
        }
        for (Tab t : Tab.values()) {
            String n = t.name().toLowerCase(Locale.ROOT);
            m.put("tab" + n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1), t.cell());
        }
        m.put("toast", AdvancementSprites.TOAST);
        m.put("win", AdvancementSprites.WIN);
        m.put("well", AdvancementSprites.WELL);
        return m;
    }

    private static File fixtures() {
        for (String p : new String[]{"../tools/fixtures/skin-advancement", "tools/fixtures/skin-advancement"}) {
            File f = new File(p);
            if (f.isDirectory()) {
                return f;
            }
        }
        throw new GameTestAssertException("找不到对照图目录 tools/fixtures/skin-advancement（工作目录 "
                + new File(".").getAbsolutePath() + "）");
    }

    private static int[] read(File dir, String name, Cell c) throws Exception {
        BufferedImage im = ImageIO.read(new File(dir, name + ".png"));
        check(im != null, "读不了对照图 " + name);
        check(im.getWidth() == c.w() && im.getHeight() == c.h(), name + " 尺寸 " + im.getWidth() + "×"
                + im.getHeight() + "，图集里是 " + c.w() + "×" + c.h());
        return im.getRGB(0, 0, c.w(), c.h(), null, 0, c.w());
    }

    @GameTest(template = EMPTY)
    public static void derivedSpritesMatchPrototype(GameTestHelper helper) {
        run(helper, () -> {
            File dir = fixtures();
            Map<String, Cell> cells = named();
            int[] expected = new int[AdvancementSprites.ATLAS_W * AdvancementSprites.ATLAS_H];
            for (Map.Entry<String, Cell> e : cells.entrySet()) {
                Cell c = e.getValue();
                AdvancementSprites.paste(expected, AdvancementSprites.ATLAS_W, read(dir, e.getKey(), c), c.x(), c.y(),
                        c.w(), c.h());
            }
            // 按切块表倒贴回四张原图
            int n = AdvancementSprites.SOURCE_SIZE;
            Map<AdvancementSprites.Source, int[]> src = new EnumMap<>(AdvancementSprites.Source.class);
            for (AdvancementSprites.Source s : AdvancementSprites.Source.values()) {
                src.put(s, new int[n * n]);
            }
            for (Copy c : AdvancementSprites.COPIES) {
                int[] piece = AdvancementSprites.crop(expected, AdvancementSprites.ATLAS_W, c.dx(), c.dy(), c.w(), c.h());
                AdvancementSprites.paste(src.get(c.src()), n, piece, c.sx(), c.sy(), c.w(), c.h());
            }
            AdvancementSprites.Atlas atlas = AdvancementSprites.build(src.get(AdvancementSprites.Source.WIDGETS),
                    src.get(AdvancementSprites.Source.TABS), src.get(AdvancementSprites.Source.WINDOW),
                    src.get(AdvancementSprites.Source.TOASTS));
            check(atlas != null && atlas.toast() && !atlas.hoverMissed() && !atlas.pressMissed(), "拼图集成功、换色都命中");
            for (Map.Entry<String, Cell> e : cells.entrySet()) {
                int[] want = AdvancementSprites.crop(expected, e.getValue());
                int[] got = AdvancementSprites.crop(atlas.pixels(), e.getValue());
                for (int i = 0; i < want.length; i++) {
                    boolean same = want[i] == got[i] || (want[i] >>> 24) == 0 && (got[i] >>> 24) == 0;
                    check(same, e.getKey() + " 第 " + (i % e.getValue().w()) + ", " + (i / e.getValue().w())
                            + " 像素：期望 " + Integer.toHexString(want[i]) + "，实际 " + Integer.toHexString(got[i]));
                }
            }
            // 换色本身：只换完全相等的 RGB，alpha 照留，全透明的不动，对调按原图查表
            int[] px = {0xFF0489C1, 0x80012E40, 0x000489C1, 0xFF0489C2};
            int[] out = AdvancementSprites.recolor(px, 0x0489C1, 0x012E40, 0x012E40, 0x0489C1);
            check(out[0] == 0xFF012E40 && out[1] == 0x800489C1 && out[2] == 0x000489C1 && out[3] == 0xFF0489C2
                    && px[0] == 0xFF0489C1, "换色规则");
        });
    }

    @GameTest(template = EMPTY)
    public static void dialogAndValuesFollowNotes(GameTestHelper helper) {
        run(helper, () -> {
            check(pers.roinflam.structworkshop.client.ui.theme.Skins.of(
                    pers.roinflam.structworkshop.client.ui.theme.UiThemeId.ADVANCEMENT)
                    == pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin.INSTANCE, "进度主题已登记");
            pers.roinflam.structworkshop.client.ui.theme.DialogStrategy.Box bx =
                    pers.roinflam.structworkshop.client.ui.theme.AdvancementDialog.INSTANCE.compute(
                            new pers.roinflam.structworkshop.client.ui.theme.DialogStrategy.Input(960, 540, 300,
                                    new float[]{40f, 90f}, w -> 100.0, 2));
            Rect p = bx.panel();
            check(bx.header().y() == p.y() + 18f && bx.header().x() == p.x() + 8f, "凹槽从 (8, 18) 起：" + bx.header());
            check(bx.title().x() == p.x() + 8f && bx.title().y() + bx.title().h() / 2f == p.y() + 10f, "标题在 (8, 6)");
            Rect ok = bx.buttons().get(1);
            Rect cancel = bx.buttons().get(0);
            check(ok.y() == p.bottom() - 26f && ok.h() == 20f && ok.right() == p.right() - 8f, "按钮排在 h − 26、靠右：" + ok);
            check(cancel.w() == 72f && ok.w() == 90f && cancel.right() + 4f == ok.x(), "按钮最小 72、隔 4");
            check(bx.close().isEmpty() && bx.body().h() == 100f && bx.body().y() == bx.header().y() + 7f, "正文和关闭钮");
            check(bx.header().bottom() + 30f == p.bottom(), "凹槽底到框底 30");
            pers.roinflam.structworkshop.client.ui.theme.DialogStrategy.Box none =
                    pers.roinflam.structworkshop.client.ui.theme.AdvancementDialog.INSTANCE.compute(
                            new pers.roinflam.structworkshop.client.ui.theme.DialogStrategy.Input(427, 240, 300,
                                    new float[0], w -> 900.0, 2));
            check(!none.close().isEmpty() && none.panel().bottom() <= 240f - 4f, "没按钮时有关闭钮、矮界面不出屏");
            pers.roinflam.structworkshop.client.ui.theme.Metrics m =
                    pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin.INSTANCE.metrics();
            check(m.buttonH() == 20 && m.buttonSmallH() == 16 && m.iconButton() == 20 && m.listRowH() == 26
                    && m.scrollStep() == 20 && m.applyBarH() == 28 && m.radius() == 0 && m.toastMs() == 5000, "尺寸");
            check(!pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin.INSTANCE.motion().animate()
                    && pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin.INSTANCE.motion().caretBlinkMs() == 300,
                    "不动画、光标 300 毫秒");
        });
    }

    @GameTest(template = EMPTY)
    public static void badSourcesFallBackToCode(GameTestHelper helper) {
        run(helper, () -> {
            int n = AdvancementSprites.SOURCE_SIZE;
            int[] gray = new int[n * n];
            java.util.Arrays.fill(gray, 0xFF808080);
            check(AdvancementSprites.build(null, gray, gray, gray) == null, "缺 widgets.png 退回代码画法");
            check(AdvancementSprites.build(new int[512 * 512], gray, gray, gray) == null, "widgets.png 尺寸不对退回代码画法");
            check(AdvancementSprites.build(gray, gray, new int[10], gray) == null, "window.png 尺寸不对退回代码画法");
            AdvancementSprites.Atlas a = AdvancementSprites.build(gray, gray, gray, null);
            check(a != null && !a.toast(), "缺 toasts.png 只让提示条退回代码画法");
            check(a.hoverMissed() && a.pressMissed(), "颜色对不上时悬停、按下改用代码兜底");
        });
    }
}
