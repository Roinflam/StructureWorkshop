package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.IntSupplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.theme.BookPage;
import pers.roinflam.structworkshop.client.ui.theme.SpriteRef;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;

/**
 * 图册右页底的页脚：原版书的翻页箭头（上一页在左、下一页在右，到头的那个不画）和「第 N 页 / 共 M 页」。
 * 一个结构一页，翻页就是选中列表里的上一个 / 下一个。
 */
final class BookPageFooter extends SwWidget {
    static final int ARROW_W = 23, ARROW_H = 13;
    private static final SpriteRef NEXT = arrow(0, 192), NEXT_H = arrow(23, 192);
    private static final SpriteRef PREV = arrow(0, 205), PREV_H = arrow(23, 205);

    private final IntSupplier page;
    private final IntSupplier pages;
    private final Runnable onPrev;
    private final Runnable onNext;
    /** 按下时在哪个箭头上：-1 上一页、1 下一页、0 不在。 */
    private int pressArrow;

    BookPageFooter(IntSupplier page, IntSupplier pages, Runnable onPrev, Runnable onNext) {
        super(Component.empty());
        this.page = page;
        this.pages = pages;
        this.onPrev = onPrev;
        this.onNext = onNext;
    }

    private static SpriteRef arrow(int u, int v) {
        return new SpriteRef(BookPage.BOOK, BookPage.TEX, BookPage.TEX, u, v, ARROW_W, ARROW_H);
    }

    private boolean hasPrev() {
        return page.getAsInt() > 0;
    }

    private boolean hasNext() {
        int p = page.getAsInt();
        return p >= 0 && p < pages.getAsInt() - 1;
    }

    /** 鼠标在哪个箭头上：-1 / 1 / 0。箭头贴在页脚左右两端，竖直居中。 */
    private int arrowAt(double mx, double my) {
        float ay = arrowY();
        if (my < ay || my >= ay + ARROW_H) {
            return 0;
        }
        float x0 = (float) Math.floor(fx());
        float x1 = (float) Math.floor(fx() + fw());
        if (hasPrev() && mx >= x0 && mx < x0 + ARROW_W) {
            return -1;
        }
        if (hasNext() && mx >= x1 - ARROW_W && mx < x1) {
            return 1;
        }
        return 0;
    }

    private float arrowY() {
        return (float) Math.floor(fy() + (fh() - ARROW_H) / 2f);
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        return interactive() && arrowAt(mx, my) != 0 ? Cursor.HAND : null;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        if (button != 0) {
            return false;
        }
        pressArrow = arrowAt(mx, my);
        pressed = pressArrow != 0;
        return pressed;
    }

    @Override
    public void onClick(double mx, double my) {
        int a = arrowAt(mx, my);
        if (a != 0 && a == pressArrow) {
            (a < 0 ? onPrev : onNext).run();
        }
        pressArrow = 0;
    }

    @Override
    protected void playPressSound() {
        playClickSound();
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        int n = pages.getAsInt();
        int p = page.getAsInt();
        if (n <= 0 || p < 0) {
            return;
        }
        int hov = isHovered && interactive() ? arrowAt(mx, my) : 0;
        try (UiBatch b = UiBatch.begin(g)) {
            float ay = arrowY();
            float x0 = (float) Math.floor(fx());
            float x1 = (float) Math.floor(fx() + fw());
            // 按下往下沉 1
            if (hasPrev()) {
                float dy = pressed && pressArrow < 0 && hov < 0 ? 1f : 0f;
                b.sprite(hov < 0 ? PREV_H : PREV, x0, ay + dy, ARROW_W, ARROW_H, 0xFFFFFFFF);
            }
            if (hasNext()) {
                float dy = pressed && pressArrow > 0 && hov > 0 ? 1f : 0f;
                b.sprite(hov > 0 ? NEXT_H : NEXT, x1 - ARROW_W, ay + dy, ARROW_W, ARROW_H, 0xFFFFFFFF);
            }
            Component t = Names.t("book.page", p + 1, n);
            float tw = UiText.width(t, TextRole.BODY);
            float tx = (float) Math.floor(fx() + (fw() - tw) / 2f);
            b.text(t, tx, UiText.centerY(fy(), fh(), TextRole.BODY), TextRole.BODY, Ui.text(Tone.SECONDARY));
        }
    }
}
