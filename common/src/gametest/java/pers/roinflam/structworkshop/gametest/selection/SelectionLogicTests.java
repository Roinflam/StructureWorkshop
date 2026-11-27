package pers.roinflam.structworkshop.gametest.selection;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.client.selection.SelectionMath;
import pers.roinflam.structworkshop.client.selection.SelectionMath.HudWarn;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;

/**
 * 选区杖客户端里和客户端类无关的逻辑：按下沿（按住 3 秒只处理一次）、250 ms 重复点击过滤、滚轮合包、
 * 网格间隔、标签缩放、HUD 警告的优先级、千分位。
 */
public final class SelectionLogicTests {
    private static final String EMPTY = "empty";

    private SelectionLogicTests() {
    }

    /**
     * 模拟原版的派发节奏：攻击键按住时每 tick 开头采样一次，startAttack 只在按下那一 tick 发一次，
     * continueAttack 每 tick 都发；使用键按住时每 4 tick 重发。按住 60 tick（3 秒）只放过一次，松开再按又能放过。
     */
    @GameTest(template = EMPTY)
    public static void pressGateHoldOnce(GameTestHelper helper) {
        run(helper, () -> {
            SelectionMath.PressGate attack = new SelectionMath.PressGate();
            int handled = 0;
            for (int tick = 0; tick < 60; tick++) {
                attack.sample(true);
                if (tick == 0 && attack.onEvent()) {
                    handled++;          // startAttack
                }
                if (attack.onEvent()) {
                    handled++;          // continueAttack，每 tick 一次
                }
            }
            check(handled == 1, "按住攻击键 3 秒应只处理一次，实际 " + handled);
            attack.sample(false);
            attack.sample(true);
            check(attack.onEvent(), "松开再按应能再处理一次");

            SelectionMath.PressGate use = new SelectionMath.PressGate();
            handled = 0;
            for (int tick = 0; tick < 60; tick++) {
                use.sample(true);
                if (tick % 4 == 0 && use.onEvent()) {
                    handled++;
                }
            }
            check(handled == 1, "按住使用键 3 秒应只处理一次，实际 " + handled);

            // 一 tick 之内按下又松开：采样时已经松开，事件还是要放过；下一 tick 采样复位
            SelectionMath.PressGate quick = new SelectionMath.PressGate();
            quick.sample(false);
            check(quick.onEvent(), "两次采样之间的快速点击应被处理");
            check(!quick.onEvent(), "同一 tick 里的第二个事件应被挡掉");
            quick.sample(false);
            check(quick.onEvent(), "下一 tick 复位后又能处理");
        });
    }

    @GameTest(template = EMPTY)
    public static void repeatFilter(GameTestHelper helper) {
        run(helper, () -> {
            SelectionMath.RepeatFilter f = new SelectionMath.RepeatFilter();
            long pos = new BlockPos(10, 64, -3).asLong();
            long other = new BlockPos(11, 64, -3).asLong();
            check(f.accept(0, pos, 1000), "第一次点击应放过");
            check(!f.accept(0, pos, 1100), "250 ms 内同一点同一方块应吞掉");
            check(!f.accept(0, pos, 1249), "249 ms 时还应吞掉");
            check(f.accept(0, pos, 1350), "隔够 250 ms 应放过");
            check(f.accept(1, pos, 1360), "换成另一个点应放过");
            check(f.accept(1, other, 1370), "换个方块应放过");
        });
    }

    @GameTest(template = EMPTY)
    public static void opCoalescer(GameTestHelper helper) {
        run(helper, () -> {
            SelectionMath.OpCoalescer c = new SelectionMath.OpCoalescer();
            c.add(SelOp.EXPAND, Direction.UP, 1);
            c.add(SelOp.EXPAND, Direction.UP, 1);
            c.add(SelOp.EXPAND, Direction.UP, 1);
            c.add(SelOp.CONTRACT, Direction.UP, 1);
            c.add(SelOp.EXPAND, Direction.NORTH, 1);
            List<C2SSelectionOp> out = c.drain();
            check(out.equals(List.of(new C2SSelectionOp(SelOp.EXPAND, Direction.UP, 3),
                    new C2SSelectionOp(SelOp.CONTRACT, Direction.UP, 1),
                    new C2SSelectionOp(SelOp.EXPAND, Direction.NORTH, 1))), "合并结果不对：" + out);
            check(c.isEmpty() && c.drain().isEmpty(), "取走之后应清空");

            c.add(SelOp.CLEAR, Direction.UP, 0);
            c.add(SelOp.CLEAR, Direction.UP, 0);
            check(c.drain().size() == 2, "清除不合并");

            for (int i = 0; i < 70; i++) {
                c.add(SelOp.SHIFT, Direction.EAST, 1);
            }
            List<C2SSelectionOp> big = c.drain();
            check(big.size() == 2 && big.get(0).amount() == SelectionMath.OpCoalescer.MAX_AMOUNT
                    && big.get(1).amount() == 70 - SelectionMath.OpCoalescer.MAX_AMOUNT, "超过单包上限应拆开：" + big);

            c.add(SelOp.EXPAND, Direction.UP, 0);
            check(c.isEmpty(), "数量为 0 的伸缩不该排进去");
        });
    }

    @GameTest(template = EMPTY)
    public static void gridAndLabel(GameTestHelper helper) {
        run(helper, () -> {
            check(SelectionMath.gridStep(0) == 0, "0 不画");
            check(SelectionMath.gridStep(1) == 1 && SelectionMath.gridStep(32) == 1, "≤ 32 每格");
            check(SelectionMath.gridStep(33) == 4 && SelectionMath.gridStep(128) == 4, "≤ 128 每 4 格");
            check(SelectionMath.gridStep(129) == 16 && SelectionMath.gridStep(512) == 16, "≤ 512 每 16 格");
            check(SelectionMath.gridStep(513) == 0 && SelectionMath.gridStep(2048) == 0, "更大不画");
            // 每个面的线数有上限：一个方向最多 32 条左右
            for (int side = 1; side <= 512; side++) {
                int step = SelectionMath.gridStep(side);
                check(side / step <= 32, "边长 " + side + " 的网格线太多");
            }
            check(SelectionMath.labelScale(0) == 0.02f, "近处夹到 0.02");
            check(SelectionMath.labelScale(1000) == 0.25f, "远处夹到 0.25");
            check(Math.abs(SelectionMath.labelScale(20) - 0.064f) < 1e-6, "20 格处应为 0.064");
            check(SelectionMath.formatCount(1440).equals("1,440"), "千分位：" + SelectionMath.formatCount(1440));
            check(SelectionMath.formatCount(4194304).equals("4,194,304"), "千分位：" + SelectionMath.formatCount(4194304));
            check(SelectionMath.recentlyChanged(31_000, 2_000) && !SelectionMath.recentlyChanged(32_000, 2_000),
                    "30 秒内算刚改过");
            check(!SelectionMath.recentlyChanged(5_000, Long.MIN_VALUE), "从没改过不算");
        });
    }

    @GameTest(template = EMPTY)
    public static void hudWarnPriority(GameTestHelper helper) {
        run(helper, () -> {
            check(SelectionMath.pickWarn(true, 300, 10, 10, 30000, 256, 4194304, 248, true, true)
                    == HudWarn.TOO_BIG_AXIS, "超边长最优先");
            check(SelectionMath.pickWarn(true, 200, 200, 200, 8000000, 256, 4194304, 248, true, true)
                    == HudWarn.TOO_BIG_VOLUME, "其次是超总格数");
            check(SelectionMath.pickWarn(true, 250, 10, 10, 25000, 256, 4194304, 248, true, true)
                    == HudWarn.OTHER_DIM, "不在同一维度先于自然生成宽度");
            check(SelectionMath.pickWarn(true, 10, 10, 250, 25000, 256, 4194304, 248, false, true)
                    == HudWarn.NATURAL, "Z 超过 248 也算");
            check(SelectionMath.pickWarn(true, 10, 300, 10, 30000, 512, 4194304, 248, false, false)
                    == HudWarn.NONE, "高度不受 248 限制");
            check(SelectionMath.pickWarn(true, 10, 10, 10, 1000, 256, 4194304, 248, false, true)
                    == HudWarn.SHADER, "最后才是光影提示");
            check(SelectionMath.pickWarn(false, 0, 0, 0, 0, 256, 4194304, 248, false, false)
                    == HudWarn.NONE, "不完整时没有尺寸警告");
        });
    }

    @FunctionalInterface
    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }
}
