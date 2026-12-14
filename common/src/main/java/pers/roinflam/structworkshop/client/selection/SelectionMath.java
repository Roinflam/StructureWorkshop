package pers.roinflam.structworkshop.client.selection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.Direction;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;

// 拆出来是为了能在 GameTest（专用服环境）里直接测，所以只许引用公共类
public final class SelectionMath {
    /** 同一个方块、同一个点在这么短时间里再点一次就吞掉（手抖、鼠标连击）。 */
    public static final long REPEAT_SWALLOW_MS = 250L;
    /** 选区改过之后，不拿选区杖也继续画这么久。 */
    public static final long RECENT_SHOW_MS = 30_000L;

    private SelectionMath() {
    }

    // 按这个面的长边定间隔，这样一个面上最多三十来条线，顶点数有上限
    public static int gridStep(int longSide) {
        if (longSide <= 0) {
            return 0;
        }
        if (longSide <= 32) {
            return 1;
        }
        if (longSide <= 128) {
            return 4;
        }
        if (longSide <= 512) {
            return 16;
        }
        return 0;
    }

    // 和距离成正比，屏幕上看起来大小基本不变；太近太远都夹住
    public static float labelScale(double distance) {
        double k = 0.0032 * distance;
        if (k < 0.02) {
            return 0.02f;
        }
        if (k > 0.25) {
            return 0.25f;
        }
        return (float) k;
    }

    // 不跟系统区域走，免得有的系统写成 1.440
    public static String formatCount(long n) {
        return String.format(Locale.ROOT, "%,d", n);
    }

    public static boolean recentlyChanged(long nowMs, long changedAtMs) {
        return changedAtMs != Long.MIN_VALUE && nowMs - changedAtMs >= 0 && nowMs - changedAtMs < RECENT_SHOW_MS;
    }

    public enum HudWarn {
        NONE, TOO_BIG_AXIS, TOO_BIG_VOLUME, OTHER_DIM, NATURAL, SHADER
    }

    // 超上限（红）先于不在同一维度，再是超过自然生成宽度（黄），最后是光影提示。
    // sx / sy / sz、volume 只在选区完整时有意义，不完整时传 0
    public static HudWarn pickWarn(boolean complete, int sx, int sy, int sz, long volume, int maxAxis, long maxVolume,
                                   int naturalMax, boolean otherDim, boolean shaderWarn) {
        if (complete && (sx > maxAxis || sy > maxAxis || sz > maxAxis)) {
            return HudWarn.TOO_BIG_AXIS;
        }
        if (complete && volume > maxVolume) {
            return HudWarn.TOO_BIG_VOLUME;
        }
        if (otherDim) {
            return HudWarn.OTHER_DIM;
        }
        if (complete && (sx > naturalMax || sz > naturalMax)) {
            return HudWarn.NATURAL;
        }
        if (shaderWarn) {
            return HudWarn.SHADER;
        }
        return HudWarn.NONE;
    }

    // 攻击键按住时 continueAttack 每 tick 都会发一次交互事件，使用键按住时每 4 tick 重发一次；
    // 只放过「从松开到按下」后的第一次，按键松开（每 tick 开头采样）才复位
    public static final class PressGate {
        private boolean held;

        public boolean onEvent() {
            if (held) {
                return false;
            }
            held = true;
            return true;
        }

        public void sample(boolean down) {
            if (!down) {
                held = false;
            }
        }

        public boolean held() {
            return held;
        }

        public void reset() {
            held = false;
        }
    }

    public static final class RepeatFilter {
        private int lastWhich = -1;
        private long lastPos;
        private long lastMs;

        public boolean accept(int which, long posKey, long nowMs) {
            boolean dup = which == lastWhich && posKey == lastPos && nowMs - lastMs >= 0
                    && nowMs - lastMs < REPEAT_SWALLOW_MS;
            if (dup) {
                return false;
            }
            lastWhich = which;
            lastPos = posKey;
            lastMs = nowMs;
            return true;
        }

        public void reset() {
            lastWhich = -1;
        }
    }

    // 一个 tick 里滚了好几格，同一种操作同一个方向合成一个包，免得快速滚动时一格一个包撞上服务端限流
    public static final class OpCoalescer {
        /** 单个包最多累加这么多；再多就拆成下一个包，服务端那边照样会按上限截。 */
        public static final int MAX_AMOUNT = 64;
        private final List<C2SSelectionOp> pending = new ArrayList<>();

        public void add(SelOp op, Direction dir, int amount) {
            if (amount <= 0 && op != SelOp.CLEAR) {
                return;
            }
            if (!pending.isEmpty()) {
                C2SSelectionOp last = pending.get(pending.size() - 1);
                if (last.op() == op && last.dir() == dir && op != SelOp.CLEAR && last.amount() < MAX_AMOUNT) {
                    int merged = Math.min(MAX_AMOUNT, last.amount() + amount);
                    pending.set(pending.size() - 1, new C2SSelectionOp(op, dir, merged));
                    int rest = last.amount() + amount - merged;
                    if (rest > 0) {
                        pending.add(new C2SSelectionOp(op, dir, rest));
                    }
                    return;
                }
            }
            pending.add(new C2SSelectionOp(op, dir, op == SelOp.CLEAR ? 0 : amount));
        }

        public List<C2SSelectionOp> drain() {
            if (pending.isEmpty()) {
                return List.of();
            }
            List<C2SSelectionOp> out = List.copyOf(pending);
            pending.clear();
            return out;
        }

        public boolean isEmpty() {
            return pending.isEmpty();
        }

        public void clear() {
            pending.clear();
        }
    }
}
