package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * 经典菜单的二级窗口：原版没有浮在中间的小窗口，选择世界、资源包、编辑服务器信息、确认删除都是整屏换界面，这里照办。
 * 标题区 48（带上下文行时 58）、底栏 36，标题白字居中在 y = 8，按钮排在离底 8 的一行：两个按钮各 150 隔 8，
 * 一个 200，三个以上每个 100 隔 4，窗口窄时按主体宽均分。正文宽 = min(主体宽, 弹窗想要的宽)，居中。
 * 确认框、单行输入（centered）没有暗带，标题、正文、按钮一起竖直居中（原版「确认删除世界」的排法）。
 * 没有关闭钮：Esc 或「取消」回上一层。
 */
public final class ClassicDialog implements DialogStrategy {
    public static final ClassicDialog INSTANCE = new ClassicDialog();

    /** 上下文行让标题区加高的量、它的 y（标题下 2）。 */
    public static final int CONTEXT_H = 10, CONTEXT_Y = 18;
    /** 正文顶上没有搜索行的窗口（界面主题、回收站）标题区只有 32，和原版「选择资源包」一样。 */
    public static final int BARE_TOP_H = 32;
    /** 正文离暗带上下沿的距离（原版列表顶上留的那一条）。 */
    public static final int BODY_INSET = 4;
    /** 居中排法：标题到正文 22，正文到按钮 18（原型一行正文时按钮顶在正文顶下 27，正文控件一行高 9）。 */
    public static final int CENTER_TITLE_TO_BODY = 22, CENTER_BODY_TO_BUTTONS = 18;
    /** 底栏按钮排上方那一行让底栏加高的量、它离底栏顶的距离（选群系原型的已选词条在暗带下 6，16 高）。 */
    public static final int FOOT_ROW_H = 20, FOOT_ROW_DY = 6, FOOT_ROW_ROW = 16;
    /** 标题区那排控件离暗带上沿的距离（和结构库顶排一样：20 高，下面空 6）。 */
    public static final int HEAD_ROW_FROM_BAND = 26;

    private ClassicDialog() {
    }

    @Override
    public Box compute(Input in) {
        return compute(in, false, false);
    }

    @Override
    public Box compute(Input in, boolean context, boolean centered) {
        return compute(in, context, centered, false);
    }

    @Override
    public Box compute(Input in, boolean context, boolean centered, boolean bareHeader) {
        return compute(in, context, centered, bareHeader, false);
    }

    @Override
    public Box compute(Input in, boolean context, boolean centered, boolean bareHeader, boolean footRow) {
        int gw = (int) Math.floor(in.uiW());
        int gh = (int) Math.floor(in.uiH());
        int bigW = Math.max(0, Math.min(gw - 2 * ClassicLayout.EDGE, ClassicLayout.MAX_W));
        int cw = Math.max(0, Math.min(bigW, (int) Math.floor(in.preferredW())));
        int x0 = Math.floorDiv(gw - cw, 2);
        int n = in.buttonWs().length;
        Rect panel = new Rect(0, 0, gw, gh);
        if (centered) {
            int bodyH = (int) Math.ceil(in.bodyH().applyAsDouble(cw));
            int h = 8 + 14 + bodyH + CENTER_BODY_TO_BUTTONS + ClassicLayout.ROW_H;
            int y = Math.max(16, Math.floorDiv(gh - h, 2) - 9);
            int by = y + CENTER_TITLE_TO_BODY + bodyH + CENTER_BODY_TO_BUTTONS;
            // 矮界面放不下时按钮贴到离底 8，正文让出高度
            int maxBy = gh - ClassicLayout.FOOT_BTN_FROM_BOTTOM;
            int shown = bodyH;
            if (by > maxBy) {
                shown = Math.max(0, bodyH - (by - maxBy));
                by = maxBy;
            }
            return new Box(panel, panel, new Rect(ClassicLayout.EDGE, y - 4, Math.max(0, gw - 2 * ClassicLayout.EDGE), 16),
                    true, new Rect(x0, y + CENTER_TITLE_TO_BODY, cw + 4, shown), Rect.EMPTY, Rect.EMPTY,
                    buttons(n, bigW, gw, by));
        }
        int top = (bareHeader ? BARE_TOP_H : ClassicLayout.TOP_H) + (context ? CONTEXT_H : 0);
        int footH = ClassicLayout.FOOT_H + (footRow ? FOOT_ROW_H : 0);
        int footTop = gh - footH;
        Rect header = new Rect(0, 0, gw, top);
        Rect footer = new Rect(0, footTop, gw, footH);
        int bodyY = top + BODY_INSET;
        Rect body = new Rect(x0, bodyY, cw + 4, Math.max(0, footTop - BODY_INSET - bodyY));
        return new Box(panel, header,
                new Rect(ClassicLayout.EDGE, ClassicLayout.TITLE_Y - 4, Math.max(0, gw - 2 * ClassicLayout.EDGE), 16),
                true, body, footer, Rect.EMPTY, buttons(n, bigW, gw, gh - ClassicLayout.FOOT_BTN_FROM_BOTTOM));
    }

    @Override
    public Rect contextLine(Box box) {
        if (box.header().h() != ClassicLayout.TOP_H + CONTEXT_H) {
            return Rect.EMPTY;
        }
        return new Rect(ClassicLayout.EDGE, CONTEXT_Y, Math.max(0f, box.panel().w() - 2 * ClassicLayout.EDGE), 8);
    }

    @Override
    public Rect headerRow(Box box) {
        if (box.header().h() < ClassicLayout.TOP_H || box.body().isEmpty()) {
            return Rect.EMPTY;
        }
        return new Rect(box.body().x(), box.header().bottom() - HEAD_ROW_FROM_BAND, Math.max(0f, box.body().w() - 4),
                ClassicLayout.ROW_H);
    }

    @Override
    public Rect footerRow(Box box) {
        if (box.footer().h() <= ClassicLayout.FOOT_H || box.body().isEmpty()) {
            return Rect.EMPTY;
        }
        return new Rect(box.body().x(), box.footer().y() + FOOT_ROW_DY, Math.max(0f, box.body().w() - 4),
                FOOT_ROW_ROW);
    }

    /** 按钮排：两个各 150 隔 8（共 308），一个 200，三个以上每个 100 隔 4；总宽不超过主体宽，整排居中。 */
    static List<Rect> buttons(int n, int bigW, int gw, int y) {
        List<Rect> out = new ArrayList<>(n);
        if (n == 0) {
            return out;
        }
        int gap = n == 2 ? 8 : 4;
        int want = n == 1 ? 200 : n == 2 ? 308 : n * 100 + (n - 1) * gap;
        int total = Math.min(bigW, want);
        int[] ws = ClassicLayout.row(n, total, gap);
        int x = Math.floorDiv(gw - total, 2);
        for (int i = 0; i < n; i++) {
            out.add(new Rect(x, y, Math.max(0, ws[i]), ClassicLayout.ROW_H));
            x += ws[i] + gap;
        }
        return out;
    }
}
