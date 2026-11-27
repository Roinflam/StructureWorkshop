package pers.roinflam.structworkshop.gametest.uikit;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementLayout;
import pers.roinflam.structworkshop.client.ui.theme.BookLayout;
import pers.roinflam.structworkshop.client.ui.theme.ClassicLayout;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopLayout;

/**
 * 「我的结构 | 游戏内结构」来源切换在四套版式里的落点：够宽时给槽、不够时不给（进「…」菜单），
 * 给了就在窗口里、不压别的槽；「游戏内结构」来源下简易 / 专业、新建、导入、新建分类都不给槽。
 * 尺寸按 427×240、960×540 和最大窗口，外加各主题门槛两侧各一个宽度。
 */
public final class NativeLayoutTests {
    private static final String EMPTY = "empty";
    /** 来源分段在倍数 2 时的实际字宽（中文两段 + 内边距）。 */
    private static final float SOURCE_W = 132f;

    private NativeLayoutTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static LayoutStrategy.TopBar bar(boolean natives) {
        Map<Slot, Float> wants = new EnumMap<>(Slot.class);
        wants.put(Slot.SOURCE, SOURCE_W);
        if (natives) {
            wants.put(Slot.MODE, 0f);
            wants.put(Slot.NEW, 0f);
            wants.put(Slot.IMPORT, 0f);
            wants.put(Slot.NEW_CATEGORY, 0f);
        }
        return new LayoutStrategy.TopBar(54f, 48f, 74f, 48f, 18f, 66f, wants);
    }

    private record Case(String name, LayoutStrategy strategy) {
    }

    private static List<Case> cases() {
        return List.of(new Case("工坊", WorkshopLayout.INSTANCE), new Case("图册", BookLayout.INSTANCE),
                new Case("经典", ClassicLayout.INSTANCE), new Case("进度", AdvancementLayout.INSTANCE));
    }

    private static boolean overlaps(Rect a, Rect b) {
        return a.x() < b.right() - 0.01f && b.x() < a.right() - 0.01f && a.y() < b.bottom() - 0.01f
                && b.y() < a.bottom() - 0.01f;
    }

    private static void slotsSane(LibraryLayout l, String what) {
        List<Map.Entry<Slot, Rect>> es = new ArrayList<>();
        for (Slot s : Slot.values()) {
            if (s != Slot.PAGE_FOOTER && l.has(s) && !l.slot(s).isEmpty()) {
                es.add(Map.entry(s, l.slot(s)));
            }
        }
        for (int i = 0; i < es.size(); i++) {
            for (int j = i + 1; j < es.size(); j++) {
                check(!overlaps(es.get(i).getValue(), es.get(j).getValue()),
                        what + es.get(i).getKey() + " 和 " + es.get(j).getKey() + " 重叠：" + es.get(i).getValue()
                                + " / " + es.get(j).getValue());
            }
        }
    }

    /** 每套版式给来源切换的门槛：工坊看窗口内宽，图册看是否摊开，经典看界面宽，进度看窗口宽。 */
    private static boolean expectSource(String name, LibraryLayout l, float uiW) {
        return switch (name) {
            case "工坊" -> l.inner().w() >= LibraryLayout.SOURCE_WORKSHOP_FROM;
            case "图册" -> uiW >= BookLayout.SINGLE_BELOW;
            case "经典" -> Math.floor(uiW) >= LibraryLayout.SOURCE_CLASSIC_FROM;
            default -> l.win().w() >= LibraryLayout.SOURCE_ADVANCEMENT_FROM;
        };
    }

    @GameTest(template = EMPTY)
    public static void sourceSlot(GameTestHelper helper) {
        float[][] sizes = {{427f, 240f}, {960f, 540f}, {1920f, 1080f}, {599f, 300f}, {600f, 300f}, {735f, 400f},
                {760f, 400f}, {780f, 420f}, {800f, 450f}};
        for (Case c : cases()) {
            for (float[] s : sizes) {
                for (int mode = 0; mode < 2; mode++) {
                    boolean natives = mode == 1;
                    LibraryLayout l = c.strategy().compute(new LayoutStrategy.Input(s[0], s[1], false, false, false,
                            false, bar(natives)));
                    String what = c.name() + " " + s[0] + "×" + s[1] + (natives ? " 游戏内结构：" : " 我的结构：");
                    boolean want = expectSource(c.name(), l, s[0]);
                    // 图册摊开但标题行放不下时不给槽，切换改在「…」菜单里，两种都算对
                    boolean either = c.name().equals("图册") && want && !l.has(Slot.SOURCE) && s[0] < 760f;
                    check(either || l.has(Slot.SOURCE) == want, what + "来源切换应" + (want ? "有" : "没有") + "槽");
                    if (l.has(Slot.SOURCE)) {
                        Rect r = l.slot(Slot.SOURCE);
                        check(r.w() == SOURCE_W && r.h() > 0f, what + "来源切换的宽应是量好的宽：" + r);
                        check(r.x() >= l.win().x() && r.right() <= l.win().right() + 0.01f, what + "来源切换出了窗口：" + r);
                    }
                    if (natives) {
                        for (Slot gone : new Slot[] {Slot.MODE, Slot.NEW, Slot.IMPORT, Slot.NEW_CATEGORY}) {
                            check(!l.has(gone), what + gone + " 不该有槽");
                        }
                    }
                    slotsSane(l, what);
                }
            }
        }
        // 960×540 时四套都给来源切换；427×240 时都不给
        for (Case c : cases()) {
            check(c.strategy().compute(new LayoutStrategy.Input(960f, 540f, false, false, false, false, bar(true)))
                    .has(Slot.SOURCE), c.name() + " 960×540 应有来源切换");
            check(!c.strategy().compute(new LayoutStrategy.Input(427f, 240f, false, false, false, false, bar(false)))
                    .has(Slot.SOURCE), c.name() + " 427×240 不该有来源切换");
        }
        helper.succeed();
    }

    /** 没传来源切换的宽（旧调用方）时哪套都不给槽，别的槽和以前一样。 */
    @GameTest(template = EMPTY)
    public static void sourceSlotNotRequested(GameTestHelper helper) {
        LayoutStrategy.TopBar plain = new LayoutStrategy.TopBar(54f, 48f, 74f, 48f, 18f, 66f);
        for (Case c : cases()) {
            LibraryLayout l = c.strategy().compute(new LayoutStrategy.Input(960f, 540f, false, false, false, false,
                    plain));
            check(!l.has(Slot.SOURCE), c.name() + " 没量来源切换时不该给槽");
            check(l.has(Slot.MODE) || c.name().equals("图册") || l.has(Slot.MORE), c.name() + " 其余槽照旧");
        }
        helper.succeed();
    }
}
