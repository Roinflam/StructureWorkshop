package pers.roinflam.structworkshop.gametest.screens;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Choice;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel.Row;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerPage;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerPage.Card;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerPage.Line;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.StructureEntry.LootOverride;
import pers.roinflam.structworkshop.data.StructureEntry.LootRules;

/**
 * 容器页（规格 7.2）的纯逻辑：页签下标和简易 / 专业互切、每组卡片的显示状态（禁用、选表行、默认表）、
 * 四种模式写回、默认表这一行什么时候能用、页底统计行、预览点容器时找到第几组。
 */
public final class ContainerPageTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation CHEST = ResourceLocation.tryParse("minecraft:chest");
    private static final ResourceLocation FURNACE = ResourceLocation.tryParse("minecraft:furnace");
    private static final ResourceLocation DEF = ResourceLocation.tryParse("minecraft:chests/simple_dungeon");
    private static final ResourceLocation OWN = ResourceLocation.tryParse("minecraft:chests/village/village_fisher");

    private ContainerPageTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static ContainerInfo chest(int x) {
        return new ContainerInfo(new BlockPos(x, 1, 0), CHEST, true, 2, 9, "");
    }

    private static ContainerInfo furnace(int x) {
        return new ContainerInfo(new BlockPos(x, 1, 0), FURNACE, false, 1, 3, "");
    }

    @GameTest(template = EMPTY)
    public static void tabIndicesAndModeSwitch(GameTestHelper helper) {
        check(ContainerPage.toPro(ContainerPage.SIMPLE_CONTAINERS) == ContainerPage.PRO_CONTAINERS, "简易容器 → 专业容器");
        check(ContainerPage.toSimple(ContainerPage.PRO_CONTAINERS) == ContainerPage.SIMPLE_CONTAINERS, "专业容器 → 简易容器");
        check(ContainerPage.toPro(ContainerPage.SIMPLE_OVERVIEW) == ContainerPage.PRO_OVERVIEW, "概览对概览");
        check(ContainerPage.toPro(ContainerPage.SIMPLE_GEN) == ContainerPage.PRO_SPREAD, "生成 → 分布");
        for (int p : new int[] {ContainerPage.PRO_SPREAD, ContainerPage.PRO_POSITION, ContainerPage.PRO_PLACING,
                ContainerPage.PRO_ADVANCED}) {
            check(ContainerPage.toSimple(p) == ContainerPage.SIMPLE_GEN, "专业第 " + p + " 页 → 生成");
        }
        check(ContainerPage.PRO_CONTAINERS == 4 && ContainerPage.PRO_ADVANCED == 5 && ContainerPage.SIMPLE_CONTAINERS == 2,
                "容器页简易排第三、专业排第五");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void cardStateAndWriteBack(GameTestHelper helper) {
        List<ContainerInfo> items = List.of(chest(0), furnace(1));
        LootRules r = new LootRules(LootMode.KEEP, DEF, List.of());
        List<Row> rows = ContainerModel.rows(r, items);
        Card c0 = ContainerPage.card(r, rows.get(0));
        check(c0.choice() == Choice.FOLLOW && c0.tableAllowed() && !c0.full() && !c0.showTable(), "箱子默认跟随：" + c0);
        Card c1 = ContainerPage.card(r, rows.get(1));
        check(!c1.tableAllowed(), "熔炉不能选战利品表");
        check(!ContainerPage.defaultTableUsed(r, rows), "整体原样、没人用默认表");

        BlockPos p0 = items.get(0).pos();
        LootRules t = ContainerModel.choose(r, p0, Choice.TABLE);
        rows = ContainerModel.rows(t, items);
        c0 = ContainerPage.card(t, rows.get(0));
        check(c0.showTable() && c0.defaultTable() && c0.table().equals(DEF.toString()), "选了战利品表没选表时写默认表：" + c0);
        check(ContainerPage.defaultTableUsed(t, rows), "单设战利品表没选表时用到默认表");
        check(t.overrides().size() == 1 && t.overrides().get(0).mode() == LootMode.TABLE, "写回 mode table：" + t);

        LootRules own = ContainerModel.pickTable(t, p0, OWN);
        c0 = ContainerPage.card(own, ContainerModel.rows(own, items).get(0));
        check(!c0.defaultTable() && c0.table().equals(OWN.toString()), "选过表后写自己的表：" + c0);
        check(!ContainerPage.defaultTableUsed(own, ContainerModel.rows(own, items)), "选了自己的表就不用默认表");

        LootRules keep = ContainerModel.choose(own, p0, Choice.KEEP);
        check(keep.overrides().get(0).mode() == LootMode.KEEP, "固定内容写 keep");
        LootRules empty = ContainerModel.choose(keep, items.get(1).pos(), Choice.EMPTY);
        check(empty.overrides().size() == 2 && empty.overrides().get(1).mode() == LootMode.EMPTY, "熔炉清空写 empty");
        LootRules follow = ContainerModel.choose(empty, p0, Choice.FOLLOW);
        check(follow.overrides().size() == 1 && !follow.byPos().containsKey(p0), "跟随整体删掉那一项");
        check(ContainerPage.defaultTableUsed(new LootRules(LootMode.TABLE, DEF, List.of()), rows), "整体战利品表时总用默认表");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void fullListLocksOthers(GameTestHelper helper) {
        List<LootOverride> many = new ArrayList<>();
        for (int i = 0; i < LootRules.MAX_OVERRIDES; i++) {
            many.add(new LootOverride(new BlockPos(i, 2, 0), LootMode.EMPTY, null));
        }
        LootRules r = new LootRules(LootMode.KEEP, DEF, List.copyOf(many));
        List<ContainerInfo> items = List.of(chest(0), new ContainerInfo(new BlockPos(0, 2, 0), CHEST, true, 0, 0, ""));
        List<Row> rows = ContainerModel.rows(r, items);
        check(ContainerPage.card(r, rows.get(0)).full(), "满 256 条后没设过的容器锁住");
        check(!ContainerPage.card(r, rows.get(1)).full(), "已设过的照样能改");
        ContainerModel.Stats s = ContainerModel.stats(r, items, 1500, 1502);
        List<Line> f = ContainerPage.footer(r, s, 1024);
        check(f.size() == 4, "统计、截断、已满、缺失四行：" + f.size());
        check(f.get(0).key().equals("container.stats") && f.get(0).args()[0].equals(1500), "首行写总数");
        check(f.get(1).key().equals("container.truncated") && f.get(1).args()[0].equals(1024), "截断写 1024");
        check(f.get(2).key().equals("container.full") && f.get(3).key().equals("container.missing")
                && f.get(3).args()[0].equals(2), "已满、缺失 2 个");
        List<Line> plain = ContainerPage.footer(new LootRules(LootMode.KEEP, DEF, List.of()),
                ContainerModel.stats(LootRules.DEFAULT, items, 2, 2), 1024);
        check(plain.size() == 1, "没截断、没满、没缺失只有一行");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void pickedBlockFindsGroup(GameTestHelper helper) {
        List<ContainerInfo> items = List.of(chest(0), furnace(3), chest(5));
        check(ContainerPage.indexOf(items, new BlockPos(5, 1, 0)) == 2, "找到第三组");
        check(ContainerPage.indexOf(items, new BlockPos(9, 1, 0)) == -1, "清单外的返回 -1");
        check(ContainerPage.indexOf(items, null) == -1, "null 返回 -1");
        helper.succeed();
    }
}
