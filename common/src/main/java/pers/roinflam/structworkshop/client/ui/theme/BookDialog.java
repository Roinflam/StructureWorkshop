package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.Rect;

import java.util.List;

// 没有关闭钮，靠「取消」；竖直方向把「书 + 间隔 + 按钮排」当一整块居中，
// 和结构库那本书同一个算法，叠在上面时两本书顶对齐
public final class BookDialog implements DialogStrategy {
    public static final BookDialog INSTANCE = new BookDialog();

    public static final int MIN_H = 90;
    public static final int TITLE_H = 10, RULE_GAP = 3, RULE_H = 3, BODY_GAP = 4;
    public static final int BODY_TOP = BookLayout.PAD_TOP + TITLE_H + RULE_GAP + RULE_H + BODY_GAP;
    public static final int TAIL = 4;
    public static final int CHROME = BODY_TOP + TAIL + BookLayout.PAD_BOTTOM;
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

    public static Rect buttonBacking(List<Rect> buttons) {
        if (buttons.isEmpty()) {
            return Rect.EMPTY;
        }
        Rect a = buttons.get(0);
        Rect z = buttons.get(buttons.size() - 1);
        return new Rect(a.x() - 2, a.y() - 2, z.right() - a.x() + 4, a.h() + 4);
    }
}
