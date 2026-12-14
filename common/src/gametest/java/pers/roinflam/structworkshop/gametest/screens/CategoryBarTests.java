package pers.roinflam.structworkshop.gametest.screens;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel.Category;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows.Action;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows.Row;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryRows.Type;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery.Filter;
import pers.roinflam.structworkshop.client.ui.theme.LayoutStrategy;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout.Slot;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopLayout;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;

// 不碰客户端类，专用服的 GameTest 里能直接跑
public final class CategoryBarTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation OVERWORLD = ResourceLocation.tryParse("minecraft:overworld");

    private CategoryBarTests() {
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

    private static EntrySummary summary(String id, String category) {
        return new EntrySummary(id, id, category, List.of(), "Roinflam", true, new Vec3i(8, 8, 8), 256, 0, 0, "",
                PlacementMode.GRID, 32, 8, 1f, List.of(OVERWORLD), 0, 1L, 1, 1L, 0, -1f, "");
    }

    private static String shape(List<Row> rows) {
        StringBuilder sb = new StringBuilder();
        for (Row r : rows) {
            sb.append(switch (r.type()) {
                case ITEM -> r.category() == null ? "?" : r.category().key().isEmpty() ? "none" : r.category().key();
                case HEADER -> "[" + r.group() + "]";
                case SEPARATOR -> "-";
                case NEW -> "+";
            }).append('@').append((int) r.y()).append(' ');
        }
        return sb.toString().trim();
    }

    @GameTest(template = EMPTY)
    public static void rowsMatchPrototype(GameTestHelper helper) {
        run(helper, () -> {
            List<EntrySummary> all = List.of(summary("a", "@house"), summary("b", "海岛系列"), summary("c", ""));
            List<Category> cats = CategoryModel.build(true, List.of("海岛系列", "朋友投稿"), all);
            List<Row> rows = CategoryRows.layout(cats, true, false, CategoryRows.Metrics.WORKSHOP);
            String want = "@@0 [PRESET]@19 @house@34 @ruin@53 @dungeon@72 @tower@91 @decor@110 [CUSTOM]@129 "
                    + "海岛系列@144 朋友投稿@163 -@182 none@188";
            check(shape(rows).equals(want), "分类栏的排法：\n期望 " + want + "\n实际 " + shape(rows));
            check(CategoryRows.height(rows) == 206f, "整列高 206，实际 " + CategoryRows.height(rows));
            check(CategoryRows.rowAt(rows, 18.5f) == -1 && CategoryRows.rowAt(rows, 34f) == 2
                    && CategoryRows.rowAt(rows, 205.9f) == rows.size() - 1, "按 y 找行（行间的缝不算）");
            List<Row> pick = CategoryRows.layout(cats, false, true, CategoryRows.Metrics.WORKSHOP);
            String s = shape(pick);
            check(s.startsWith("[PRESET]@0 @house@15") && s.endsWith("none@169 -@188 +@194"), "弹层的排法：" + s);
            String bare = shape(CategoryRows.layout(CategoryModel.build(false, List.of(), List.of()), true, false,
                    CategoryRows.Metrics.WORKSHOP));
            check(bare.equals("@@0 -@19 none@25"), "空表的排法：" + bare);
            check(CategoryRows.indexOf(rows, "朋友投稿") == 9 && CategoryRows.indexOf(rows, "没有") == -1, "按键找行");
        });
    }

    @GameTest(template = EMPTY)
    public static void barAndFilterShareSelection(GameTestHelper helper) {
        run(helper, () -> {
            List<EntrySummary> all = List.of(summary("a", "@house"), summary("b", "海岛系列"), summary("c", ""),
                    summary("d", "@house"));
            Filter f = Filter.NONE;
            check(CategoryModel.selected(f.categories(), CategoryModel.ALL), "没筛时「全部」选中");
            f = f.withCategories(CategoryModel.click("@house"));
            check(CategoryModel.selected(f.categories(), "@house") && !CategoryModel.selected(f.categories(),
                    CategoryModel.ALL), "点一项后只有它选中");
            check(ids(all, f).equals(List.of("a", "d")), "列表只剩民居：" + ids(all, f));
            check("@house".equals(CategoryRows.dropdownKey(f.categories())), "下拉显示民居");
            f = f.withCategories(CategoryModel.toggle(f.categories(), "海岛系列"));
            check(CategoryModel.selected(f.categories(), "@house") && CategoryModel.selected(f.categories(), "海岛系列"),
                    "两项都选中");
            check(ids(all, f).equals(List.of("a", "b", "d")), "列表是两类之和：" + ids(all, f));
            check(CategoryRows.dropdownKey(f.categories()) == null, "选了两项时下拉写个数");
            check(f.activeCount() == 1, "分类算筛选里的一节条件");
            f = f.withCategories(CategoryModel.toggle(f.categories(), "@house"));
            check(f.categories().equals(Set.of("海岛系列")), "Ctrl 点掉一项");
            f = f.withCategories(CategoryModel.toggle(f.categories(), CategoryModel.ALL));
            check(f.categories().isEmpty() && CategoryModel.ALL.equals(CategoryRows.dropdownKey(f.categories())),
                    "Ctrl 点「全部」清空");
            f = f.withCategories(CategoryModel.click(""));
            check(ids(all, f).equals(List.of("c")), "只看未分类：" + ids(all, f));
        });
    }

    private static List<String> ids(List<EntrySummary> all, Filter f) {
        List<String> out = new ArrayList<>();
        for (EntrySummary s : LibraryQuery.apply(all, "", f, LibraryQuery.Sort.NAME, true)) {
            out.add(s.id());
        }
        return out;
    }

    @GameTest(template = EMPTY)
    public static void menuActionsAndMoveTargets(GameTestHelper helper) {
        run(helper, () -> {
            List<String> table = List.of("甲", "乙", "丙");
            List<EntrySummary> all = List.of(summary("x", "表外"));
            List<Category> cats = CategoryModel.build(true, table, all);
            for (Category c : cats) {
                Set<Action> a = CategoryRows.actions(c, table);
                Set<Action> want = switch (c.key()) {
                    case "甲" -> Set.of(Action.RENAME, Action.MOVE_DOWN, Action.DELETE);
                    case "乙" -> Set.of(Action.RENAME, Action.MOVE_UP, Action.MOVE_DOWN, Action.DELETE);
                    case "丙" -> Set.of(Action.RENAME, Action.MOVE_UP, Action.DELETE);
                    case "表外" -> Set.of(Action.RENAME, Action.DELETE);
                    default -> Set.of();
                };
                check(a.equals(want), "「" + c.key() + "」的菜单：期望 " + want + "，实际 " + a);
            }
            check(CategoryRows.moveUpTarget(table, "乙").equals("甲") && CategoryRows.moveUpTarget(table, "甲") == null,
                    "上移挪到前一项前面");
            check(CategoryRows.moveDownTarget(table, "甲").equals("丙") && CategoryRows.moveDownTarget(table, "乙")
                    .equals("") && CategoryRows.moveDownTarget(table, "丙") == null, "下移挪到后面第二项前面，到底挪到最后");
            check(CategoryRows.moveUpTarget(table, "表外") == null && CategoryRows.moveDownTarget(table, "表外") == null,
                    "表外的不能挪");
            check("@ruin".equals(CategoryRows.commonKey(List.of("@ruin", "@ruin")))
                    && CategoryRows.commonKey(List.of("@ruin", "")) == null && CategoryRows.commonKey(List.of()) == null,
                    "「移动到分类…」的选中项：都一样时才有");
        });
    }

    private static Rect rel(Rect r, LibraryLayout l) {
        return new Rect(r.x() - l.win().x(), r.y() - l.win().y(), r.w(), r.h());
    }

    private static void rect(Rect got, float x, float y, float w, float h, String what) {
        check(got.x() == x && got.y() == y && got.w() == w && got.h() == h,
                what + "：期望 (" + x + ", " + y + ", " + w + ", " + h + ")，实际 " + got);
    }

    @GameTest(template = EMPTY)
    public static void workshopCategoryPlacement(GameTestHelper helper) {
        run(helper, () -> {
            LayoutStrategy.TopBar bar = new LayoutStrategy.TopBar(54f, 48f, 74f, 48f, 18f, 66f);
            LibraryLayout l = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(960f, 540f, false, false,
                    false, false, bar));
            rect(rel(l.categories(), l), 8f, 36f, 112f, 472f, "960×540 分类栏");
            rect(rel(l.list(), l), 128f, 36f, 200f, 472f, "960×540 列表");
            rect(rel(l.detail(), l), 336f, 36f, 592f, 472f, "960×540 详情");
            rect(rel(l.preview(), l), 336f, 76f, 272f, 374f, "960×540 预览");
            check(rel(l.params(), l).x() == 616f && l.params().w() == 312f, "960×540 参数栏 616 / 312：" + l.params());
            rect(rel(l.slot(Slot.NEW_CATEGORY), l), 10f, 492f, 108f, 14f, "960×540 新建分类");
            check(!l.has(Slot.CATEGORY_DROPDOWN), "有分类栏时没有分类下拉");

            LibraryLayout s = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(427f, 240f, false, false,
                    false, false, bar));
            check(s.categories().isEmpty() && !s.has(Slot.NEW_CATEGORY), "427×240 没有分类栏");
            rect(rel(s.slot(Slot.CATEGORY_DROPDOWN), s), 12f, 34f, 395f, 18f, "427×240 分类下拉");
            LibraryLayout sd = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(427f, 240f, true, false,
                    false, false, bar));
            check(!sd.has(Slot.CATEGORY_DROPDOWN), "单栏详情页没有分类下拉");

            LibraryLayout md = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(854f, 480f, false, false,
                    false, false, bar));
            check(md.categories().isEmpty() && md.has(Slot.CATEGORY_DROPDOWN), "854×480（MD）分类收成下拉");

            LibraryLayout big = WorkshopLayout.INSTANCE.compute(new LayoutStrategy.Input(1280f, 720f, false, false,
                    false, false, bar));
            check(big.categories().w() == 128f && big.list().w() == 240f
                    && big.list().x() == big.categories().right() + 8f, "内容宽 1084：分类栏 128、列表 240");
        });
    }
}
