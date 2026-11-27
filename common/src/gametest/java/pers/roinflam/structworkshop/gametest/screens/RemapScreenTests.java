package pers.roinflam.structworkshop.gametest.screens;

import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapDraft;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView.Box;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapView.Choice;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;

/**
 * 缺失方块处理框（规格 7.3）的纯逻辑：三选一和规则的对应、卡片在 960×540 / 427×240 两种弹窗宽下各块不重叠不出界、
 * 批量行放不下时统计换行、选方块网格贴边且格子不重叠、搜索、应用结果的计数。
 */
public final class RemapScreenTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation STONE = ResourceLocation.tryParse("minecraft:stone");

    private RemapScreenTests() {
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

    private static boolean overlaps(Box a, Box b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    private static boolean inside(Box a, float w, float h) {
        return a.x() >= 0 && a.y() >= 0 && a.right() <= w + 0.001f && a.bottom() <= h + 0.001f;
    }

    @GameTest(template = EMPTY)
    public static void choicesFollowDraft(GameTestHelper helper) {
        run(helper, () -> {
            RemapDraft d = new RemapDraft(List.of(
                    new MissingKind("create:casing", 86, 1, RemapAction.REPLACE, STONE),
                    new MissingKind("quark:rope", 12, 2, RemapAction.VOID, null),
                    new MissingKind("mod:gone", 3, 1, RemapAction.KEEP, null)), 0);
            check(Choice.of(d.row(0).choice()) == Choice.REPLACE, "remembered replace prefilled");
            check(Choice.of(d.row(1).choice()) == Choice.CLEAR, "remembered clear prefilled");
            check(Choice.of(d.row(2).choice()) == Choice.KEEP, "unremembered defaults to keep");
            d.allKeep();
            check(d.stats().kept() == 3, "keep all");
            d.allReplace(STONE);
            check(d.stats().replaced() == 3 && Choice.of(d.row(2).choice()) == Choice.REPLACE, "replace all");
            d.clear(0);
            check(Choice.of(d.row(0).choice()) == Choice.CLEAR && d.stats().voided() == 1, "single clear");
            check(Choice.of(RemapRule.KEEP) == Choice.KEEP, "keep rule");
        });
    }

    @GameTest(template = EMPTY)
    public static void rowLayoutFits(GameTestHelper helper) {
        run(helper, () -> {
            // 960×540 弹窗 460 宽，正文内宽 460 − 24 − 6；427×240 弹窗 411 宽
            for (float w : new float[] {430f, 381f, 200f}) {
                RemapView.Row r = RemapView.row(w, 30f, 116f);
                List<Box> all = List.of(r.icon(), r.id(), r.count(), r.segment(), r.trail());
                for (int i = 0; i < all.size(); i++) {
                    check(inside(all.get(i), w, r.height()), "inside card at " + w + ": " + i);
                    for (int j = i + 1; j < all.size(); j++) {
                        check(!overlaps(all.get(i), all.get(j)) || all.get(i).w() == 0 || all.get(j).w() == 0,
                                "no overlap at " + w + ": " + i + "/" + j);
                    }
                }
                check(r.icon().x() == RemapView.PAD && r.segment().x() == RemapView.PAD, "left edge shared");
                check(Math.abs(r.count().right() - (w - RemapView.PAD)) < 0.001f, "count right aligned");
                check(r.id().y() == r.icon().y() && r.id().h() == r.icon().h(), "head line shares center");
            }
            RemapView.Row wide = RemapView.row(430f, 30f, 116f);
            check(!wide.stacked() && wide.height() == 50f, "two lines, 50 high like the prototype card");
            check(RemapView.row(200f, 30f, 116f).stacked(), "narrow card moves target to third line");
        });
    }

    @GameTest(template = EMPTY)
    public static void bulkRowWraps(GameTestHelper helper) {
        run(helper, () -> {
            float[] bw = {50f, 50f, 60f};
            RemapView.Bulk wide = RemapView.bulk(430f, bw, 14f, 120f, 9f);
            check(wide.height() == 14f && Math.abs(wide.stats().right() - 430f) < 0.001f, "stats right on same line");
            check(wide.buttons().get(2).right() + RemapView.GAP <= wide.stats().x(), "stats clear of buttons");
            RemapView.Bulk narrow = RemapView.bulk(250f, bw, 14f, 120f, 9f);
            check(narrow.stats().y() >= 14f && narrow.height() > 14f, "stats wrap below");
        });
    }

    @GameTest(template = EMPTY)
    public static void gridCellsTile(GameTestHelper helper) {
        run(helper, () -> {
            for (float w : new float[] {424f, 375f, 130f, 64f}) {
                int cols = RemapView.columns(w);
                check(cols >= 1, "at least one column");
                Box first = RemapView.cell(0, w);
                Box last = RemapView.cell(cols - 1, w);
                check(first.x() == 0f && last.right() == w, "flush both edges at " + w);
                for (int i = 0; i < cols * 2; i++) {
                    Box c = RemapView.cell(i, w);
                    check(c.w() >= RemapView.CELL_MIN_W - 1 && c.x() == Math.round(c.x()), "integer cell " + i);
                    check(RemapView.cellAt(c.x() + 1, c.y() + 1, w, cols * 2) == i, "hit test " + i);
                    if (i + 1 < cols * 2 && (i + 1) % cols != 0) {
                        check(RemapView.cell(i + 1, w).x() - c.right() == RemapView.CELL_GAP, "gap " + i);
                    }
                }
            }
            check(RemapView.gridHeight(13, 424f) == 3 * 40f + 2 * 6f, "six per row at 424");
            check(RemapView.cellAt(1f, 41f, 424f, 13) == -1, "gap is not a cell");
            check(RemapView.matches(" STONE ", "minecraft:stone", "Stone"), "id match ignores case");
            check(RemapView.matches("石", "minecraft:stone", "石头"), "name match");
            check(!RemapView.matches("glass", "minecraft:stone", "石头"), "no match");
        });
    }

    @GameTest(template = EMPTY)
    public static void outcomeCounts(GameTestHelper helper) {
        run(helper, () -> {
            S2CRemapResult r = new S2CRemapResult(1, RemapStatus.OK, "", List.of(
                    new RemapItem("a.nbt", true, "a", "", List.of("2", "1", "1", "0"), 2),
                    new RemapItem("b.nbt", false, "", "msg.cancelled", List.of(), 0),
                    new RemapItem("c.nbt", true, "c", "", List.of("0", "1", "1", "0"), 0)), 1, 1);
            RemapView.Outcome o = RemapView.outcome(r);
            check(o.ok() == 2 && o.failed() == 1 && !o.allOk(), "counts");
            check(o.replaced() == 1 && o.voided() == 1 && o.commandBlocks() == 2, "kinds and command blocks");
            check(o.failures().get(0).name().equals("b.nbt"), "failure listed");
            RemapView.Outcome bad = RemapView.outcome(new S2CRemapResult(2, RemapStatus.INVALID_RULE, "x",
                    List.of(), 0, 0));
            check(bad.ok() == 0 && bad.allOk(), "invalid rule does nothing");
        });
    }
}
