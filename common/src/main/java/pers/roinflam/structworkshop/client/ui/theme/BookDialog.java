package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.List;

/**
 * 图册的弹窗版式：小册子 = 一本单页小书，居中的标题 + 双线，下面是正文，按钮排在书下面（隔 6，矮界面隔 4），
 * 没有关闭钮（靠「取消」）。宽 {@code min(界面宽 − 46, 设计宽)}；高按正文收，最矮 90（再矮书页上下两个角会叠在一起），
 * 最高和结构库那本书一样（界面高 − 42，矮界面 − 32，且不超过 500），放不下的正文在中间滚动。
 *
 * <p>竖直方向把「书 + 间隔 + 按钮排」当一整块居中：书顶 {@code max(8, floor((界面高 − 书高 − 26) / 2))}，
 * 矮界面固定 4（和结构库那本书同一个算法，叠在上面时两本书顶对齐）。
 */
public final class BookDialog implements DialogStrategy {
    public static final BookDialog INSTANCE = new BookDialog();

    public static final int MIN_H = 90;
    /** 标题 10 高，双线在标题下 3、占 3，正文再往下 4：正文顶离书顶 12 + 10 + 3 + 3 + 4。 */
    public static final int TITLE_H = 10, RULE_GAP = 3, RULE_H = 3, BODY_GAP = 4;
    public static final int BODY_TOP = BookLayout.PAD_TOP + TITLE_H + RULE_GAP + RULE_H + BODY_GAP;
    /** 正文最后一行下面再空 4，不贴着纸边。 */
    public static final int TAIL = 4;
    public static final int CHROME = BODY_TOP + TAIL + BookLayout.PAD_BOTTOM;
    /** 正文滚动区比内容宽多出的滚动条位（和工坊弹窗同一个约定：内容按 innerW 排，滚动区 innerW + 4）。 */
    public static final int SCROLL_EXTRA = 4;

    private BookDialog() {
    }

    @Override
    public Box compute(Input in) {
        boolean small = in.uiH() < BookLayout.SHORT_BELOW;
        int m = small ? 32 : 42;
        int gap = small ? 4 : 6;
        float w = (float) Math.floor(BookLayout.bookletW(in.uiW(), in.preferredW()));
        float cw = Math.max(0f, w - BookLayout.PAD_SINGLE_L - BookLayout.PAD_SINGLE_R);
        float chrome = CHROME;
        float maxH = Math.max(MIN_H, Math.min((float) Math.floor(in.uiH()) - m, BookLayout.MAX_BOOK_H));
        float bodyH = (float) Math.ceil(in.bodyH().applyAsDouble(cw - SCROLL_EXTRA));
        float h = Math.max(MIN_H, Math.min(maxH, chrome + bodyH));
        float x = (float) Math.floor((in.uiW() - w) / 2f);
        float y = small ? 4f : (float) Math.max(8, Math.floor((in.uiH() - h - (gap + BookLayout.BUTTON_H)) / 2f));
        Rect panel = new Rect(x, y, w, h);
        float tx = x + BookLayout.PAD_SINGLE_L;
        float ty = y + BookLayout.PAD_TOP;
        Rect title = new Rect(tx, ty, cw, TITLE_H);
        // DIALOG_HEADER 传标题加双线那一条，图册在它底下 3 像素画双线
        Rect header = new Rect(tx, ty, cw, TITLE_H + RULE_GAP + RULE_H);
        Rect body = new Rect(tx, y + BODY_TOP, cw, Math.max(0f, h - chrome));
        List<Rect> buttons = BookLayout.buttonRow(in.uiW(), y + h + gap, in.buttonWs());
        return new Box(panel, header, title, true, body, Rect.EMPTY, Rect.EMPTY, List.copyOf(buttons));
    }

    /** #101010 × 80%。 */
    public static final int BUTTON_BACKING = 0xCC101010;

    @Override
    public boolean hideCoveredButtons() {
        return true;
    }

    @Override
    public int stackedButtonBacking() {
        return BUTTON_BACKING;
    }

    /** 叠开时上层按钮排压到下面那本书上，后面垫的暗化条：比按钮排四周各多 2。 */
    public static Rect buttonBacking(List<Rect> buttons) {
        if (buttons.isEmpty()) {
            return Rect.EMPTY;
        }
        Rect a = buttons.get(0);
        Rect z = buttons.get(buttons.size() - 1);
        return new Rect(a.x() - 2, a.y() - 2, z.right() - a.x() + 4, a.h() + 4);
    }
}
