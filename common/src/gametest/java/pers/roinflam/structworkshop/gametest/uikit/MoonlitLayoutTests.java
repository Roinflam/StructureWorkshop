package pers.roinflam.structworkshop.gametest.uikit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;
import pers.roinflam.structworkshop.client.ui.theme.MoonlitKit;
import pers.roinflam.structworkshop.client.ui.theme.MoonlitLayout;
import pers.roinflam.structworkshop.client.ui.theme.MoonlitSkin;
import pers.roinflam.structworkshop.client.ui.theme.MoonlitSky;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;

public final class MoonlitLayoutTests {
    private static final String EMPTY = "empty";
    private static final LayoutStrategy.TopBar BAR = new LayoutStrategy.TopBar(48, 52, 88, 52, 18, 50,
            Map.of(Slot.SOURCE, 160f));

    private MoonlitLayoutTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static boolean inside(Rect r, float x0, float y0, float x1, float y1) {
        return r.isEmpty() || r.x() >= x0 - 0.01f && r.y() >= y0 - 0.01f && r.right() <= x1 + 0.01f
                && r.bottom() <= y1 + 0.01f;
    }

    private static boolean overlap(Rect a, Rect b) {
        return !a.isEmpty() && !b.isEmpty() && a.x() < b.right() - 0.01f && b.x() < a.right() - 0.01f
                && a.y() < b.bottom() - 0.01f && b.y() < a.bottom() - 0.01f;
    }

    private static LibraryLayout layout(float w, float h, boolean detail) {
        return MoonlitLayout.INSTANCE.compute(new LayoutStrategy.Input(w, h, detail, false, false, true, BAR));
    }

    private static void invariants(float w, float h, boolean detail) {
        LibraryLayout l = layout(w, h, detail);
        String at = w + "×" + h + (detail ? "（详情）" : "") + "：";
        float sill = MoonlitSky.bannerHeight(h);
        check(l.win().y() == sill, at + "窗口顶贴着窗台下沿 " + l.win());
        check(inside(l.win(), 0, sill, w, h), at + "窗口出界 " + l.win());
        for (Rect r : List.of(l.categories(), l.list(), l.detail(), l.preview(), l.params(), l.applyBar())) {
            check(inside(r, 0, sill, w, h), at + "区域出界 " + r);
        }
        check(!overlap(l.categories(), l.list()) && !overlap(l.list(), l.detail())
                && !overlap(l.categories(), l.detail()), at + "三栏重叠");
        List<Map.Entry<Slot, Rect>> bar = new ArrayList<>();
        for (Map.Entry<Slot, Rect> e : l.slots().entrySet()) {
            Slot s = e.getKey();
            if (s == Slot.TITLE) {
                check(inside(e.getValue(), 0, 0, w, MoonlitSky.artHeight(h)), at + "标题不在窗景里 " + e.getValue());
                continue;
            }
            check(inside(e.getValue(), 0, sill, w, h), at + s + " 出界 " + e.getValue());
            if (e.getValue().y() < l.body().y()) {
                bar.add(e);
            }
        }
        for (int i = 0; i < bar.size(); i++) {
            for (int j = i + 1; j < bar.size(); j++) {
                check(!overlap(bar.get(i).getValue(), bar.get(j).getValue()),
                        at + bar.get(i).getKey() + " 和 " + bar.get(j).getKey() + " 重叠");
            }
        }
    }

    @GameTest(template = EMPTY)
    public static void moonlitLayoutSizes(GameTestHelper helper) {
        for (float[] s : new float[][] {{427, 240}, {640, 360}, {960, 540}, {1280, 720}, {1920, 1080}}) {
            invariants(s[0], s[1], false);
            invariants(s[0], s[1], true);
        }
        LibraryLayout l = layout(960, 540, false);
        check(MoonlitSky.bannerHeight(540) == 96 && l.body().y() == 132, "960×540 窗台 96、三张纸从 132 起：" + l.body());
        check(l.has(Slot.SOURCE) && l.slot(Slot.SOURCE).x() == l.inner().x(), "来源切换在顶栏最左：" + l.slot(Slot.SOURCE));
        check(l.slot(Slot.TITLE).y() == 14f && l.slot(Slot.TITLE).x() == MoonlitLayout.TITLE_X, "标题在窗景左上");
        check(l.slot(Slot.SOURCE).y() == 96f, "来源书签从窗台下沿垂下来：" + l.slot(Slot.SOURCE));
        float head = MoonlitKit.SHEET_HEAD;
        check(l.categories().y() == 132f + head && l.list().y() == 132f + head, "分类栏、列表栏让出纸头：" + l.list());
        Rect d = l.detail();
        check(l.header().x() == d.x() + MoonlitLayout.SHEET_PAD_X
                        && l.params().right() <= d.right() - MoonlitLayout.SHEET_PAD_X + 0.01f
                        && l.applyBar().bottom() <= d.bottom() - MoonlitLayout.SHEET_PAD_BOTTOM + 0.01f
                        && l.header().y() >= d.y() + MoonlitLayout.SHEET_PAD_TOP,
                "详情的名称、预览、参数、应用条都收在详情纸里：" + l.header() + " " + l.params() + " " + l.applyBar());
        check(!overlap(l.preview(), l.params()) && !overlap(l.summary(), l.params()) && l.preview().bottom() <= l.summary().y(),
                "收进纸里后预览、摘要、参数仍不重叠");
        LibraryLayout big = layout(1920, 1080, false);
        check(big.win().w() == LibraryLayout.MAX_W && big.win().x() == 410f, "超大界面三张纸居中：" + big.win());
        check(!layout(427, 240, false).has(Slot.TITLE), "窗景太矮时不写标题");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void moonlitSkyCycle(GameTestHelper helper) {
        try {
            MoonlitSky.reset();
            MoonlitSky.update(1000, false, false);
            check(MoonlitSky.light() == 0f && MoonlitSky.position() == 0, "第一次停在暮色");
            MoonlitSky.update(1000, true, false);
            MoonlitSky.update(2300, true, false);
            check(MoonlitSky.position() == 1300 && Math.abs(MoonlitSky.light() - 0.5f) < 0.01f, "走到一半："
                    + MoonlitSky.position() + " / " + MoonlitSky.light());
            MoonlitSky.update(2300, false, false);
            MoonlitSky.update(2400, false, false);
            check(MoonlitSky.position() == 1450, "切回后继续往前（剩下 3900 用 2600 毫秒走完）：" + MoonlitSky.position());
            MoonlitSky.update(2300 + 2600, false, false);
            check(MoonlitSky.position() == 0 && MoonlitSky.light() == 0f, "绕回暮色：" + MoonlitSky.position());
            MoonlitSky.update(5000, true, true);
            check(MoonlitSky.light() == 1f, "减少动效时直接到月夜");
        } finally {
            MoonlitSky.reset();
        }
        check(Skins.of(UiThemeId.MOONLIT) == MoonlitSkin.INSTANCE && Skins.implemented(UiThemeId.MOONLIT),
                "月夜像素已登记");
        check(UiThemeId.DEFAULT == UiThemeId.MOONLIT, "新玩家默认月夜像素");
        helper.succeed();
    }
}
