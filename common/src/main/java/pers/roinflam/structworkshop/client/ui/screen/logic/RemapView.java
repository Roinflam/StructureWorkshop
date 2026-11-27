package pers.roinflam.structworkshop.client.ui.screen.logic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;

/**
 * 缺失方块处理框（规格 7.3）的版式和结果归纳：一种方块一张卡的各块位置、批量行、选方块网格的格子、
 * 应用结果的计数。都是纯算术，不碰客户端类，GameTest 直接测。坐标是界面像素，相对卡片 / 网格左上角。
 */
public final class RemapView {
    /** 卡片内边距、两行之间、同一行元素之间。 */
    public static final float PAD = 6f, LINE_GAP = 4f, GAP = 6f;
    /** 第一行（缺失贴图 16 + ID + 数量）和第二行（三选一 + 目标）的高。 */
    public static final float HEAD_H = 16f, CTRL_H = 18f;
    /** 第二行右边的目标方块 / 说明至少要这么宽，不够就挪到第三行。 */
    public static final float MIN_TRAIL = 96f;
    /** 批量行按钮之间。 */
    public static final float BULK_GAP = 4f;
    /** 选方块网格：格子最窄、格子高、格间距。 */
    public static final float CELL_MIN_W = 64f, CELL_H = 40f, CELL_GAP = 6f;

    private RemapView() {
    }

    public enum Choice {
        KEEP, REPLACE, CLEAR;

        public static Choice of(RemapRule r) {
            return r.action() == RemapAction.REPLACE ? REPLACE : r.action() == RemapAction.VOID ? CLEAR : KEEP;
        }
    }

    public record Box(float x, float y, float w, float h) {
        public float right() {
            return x + w;
        }

        public float bottom() {
            return y + h;
        }
    }

    /** 一张卡里各块的位置；trail 是目标方块下拉或「留空位」「保留原样」那段说明。 */
    public record Row(Box icon, Box id, Box count, Box segment, Box trail, float height, boolean stacked) {
    }

    /**
     * 卡片宽 w、数量字宽 countW、三选一宽 segW 时的版式。ID 夹在贴图和数量之间，至少留 0 宽（字由调用方截短）；
     * 第二行放不下 {@link #MIN_TRAIL} 的目标时目标挪到第三行、占满内宽。
     */
    public static Row row(float w, float countW, float segW) {
        float inner = Math.max(0f, w - 2 * PAD);
        Box icon = new Box(PAD, PAD, HEAD_H, HEAD_H);
        float cx = Math.max(PAD + HEAD_H + GAP, w - PAD - countW);
        Box count = new Box(cx, PAD, Math.max(0f, w - PAD - cx), HEAD_H);
        float idX = PAD + HEAD_H + GAP;
        Box id = new Box(idX, PAD, Math.max(0f, cx - GAP - idX), HEAD_H);
        float y2 = PAD + HEAD_H + LINE_GAP;
        float sw = Math.min(segW, inner);
        Box seg = new Box(PAD, y2, sw, CTRL_H);
        float tx = PAD + sw + GAP;
        float tw = w - PAD - tx;
        if (tw >= MIN_TRAIL) {
            return new Row(icon, id, count, seg, new Box(tx, y2, tw, CTRL_H), y2 + CTRL_H + PAD, false);
        }
        float y3 = y2 + CTRL_H + LINE_GAP;
        return new Row(icon, id, count, seg, new Box(PAD, y3, inner, CTRL_H), y3 + CTRL_H + PAD, true);
    }

    /** 批量行：按钮从左排，统计靠右、在按钮高里竖直居中；排不下时统计换到下一行靠右。返回各按钮、统计的位置和整行高。 */
    public record Bulk(List<Box> buttons, Box stats, float height) {
    }

    public static Bulk bulk(float w, float[] buttonW, float buttonH, float statsW, float lineH) {
        List<Box> out = new ArrayList<>(buttonW.length);
        float x = 0f;
        for (int i = 0; i < buttonW.length; i++) {
            if (i > 0) {
                x += BULK_GAP;
            }
            out.add(new Box(x, 0f, buttonW[i], buttonH));
            x += buttonW[i];
        }
        float sx = w - statsW;
        if (sx >= x + GAP) {
            return new Bulk(out, new Box(sx, 0f, statsW, buttonH), buttonH);
        }
        float sy = buttonH + LINE_GAP;
        return new Bulk(out, new Box(Math.max(0f, sx), sy, Math.min(statsW, w), lineH), sy + lineH);
    }

    public static int columns(float w) {
        return Math.max(1, (int) ((w + CELL_GAP) / (CELL_MIN_W + CELL_GAP)));
    }

    /** 网格第 i 格；各列按整像素分，左右都贴边，列宽最多差 1。 */
    public static Box cell(int i, float w) {
        int cols = columns(w);
        int c = i % cols;
        int r = i / cols;
        float span = w + CELL_GAP;
        float x0 = Math.round(c * span / cols);
        float x1 = Math.round((c + 1) * span / cols) - CELL_GAP;
        return new Box(x0, r * (CELL_H + CELL_GAP), x1 - x0, CELL_H);
    }

    public static float gridHeight(int n, float w) {
        int cols = columns(w);
        int rows = (n + cols - 1) / cols;
        return rows == 0 ? 0f : rows * CELL_H + (rows - 1) * CELL_GAP;
    }

    /** 网格内 (x, y) 落在第几格；落在间隙里或超出返回 -1。 */
    public static int cellAt(float x, float y, float w, int n) {
        if (x < 0 || y < 0 || x >= w) {
            return -1;
        }
        int cols = columns(w);
        int r = (int) (y / (CELL_H + CELL_GAP));
        for (int c = 0; c < cols; c++) {
            int i = r * cols + c;
            if (i >= n) {
                return -1;
            }
            Box b = cell(i, w);
            if (x >= b.x() && x < b.right() && y >= b.y() && y < b.bottom()) {
                return i;
            }
        }
        return -1;
    }

    /** 搜索：ID 或显示名里含有关键词（不分大小写），关键词去掉首尾空白，空串全部通过。 */
    public static boolean matches(String query, String id, String name) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        return q.isEmpty() || id.toLowerCase(Locale.ROOT).contains(q) || name.toLowerCase(Locale.ROOT).contains(q);
    }

    /** 应用结果的计数：成功几个、失败几个（含取消的）、换了几种、清空几种、去掉几个命令方块，以及失败的那几项。 */
    public record Outcome(int ok, int failed, int replaced, int voided, int commandBlocks, List<RemapItem> failures) {
        public boolean allOk() {
            return failed == 0;
        }
    }

    public static Outcome outcome(S2CRemapResult r) {
        if (r.status() != RemapStatus.OK) {
            return new Outcome(0, 0, 0, 0, 0, List.of());
        }
        int ok = 0;
        int cmd = 0;
        List<RemapItem> bad = new ArrayList<>();
        for (RemapItem it : r.items()) {
            if (it.ok()) {
                ok++;
                cmd += it.strippedCommandBlocks();
            } else {
                bad.add(it);
            }
        }
        return new Outcome(ok, bad.size(), r.replacedKinds(), r.voidedKinds(), cmd, List.copyOf(bad));
    }
}
