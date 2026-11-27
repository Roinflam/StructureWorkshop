package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks;

/**
 * 图册结构库里印在纸上的几样线（书页本身是 WINDOW 部件）：分类栏和列表之间的竖线、结构名下面的双线、
 * 图版的框和方格。工坊这几处是面板和装饰，图册没有面板，单独画在书页上、控件下面。
 */
public final class BookChrome {
    private BookChrome() {
    }

    /**
     * @param showing 右页翻到了一个结构（没选中时右页空着，不画双线和图版）
     */
    public static void library(UiBatch b, LibraryLayout l, boolean showing) {
        Rect c = l.categories();
        if (!c.isEmpty() && l.listVisible()) {
            BookPaint.vline(b, c.right() + BookLayout.RULE_PAD, c.y(), c.bottom(), BookSkin.RULE);
        }
        if (!showing || !l.detailVisible()) {
            return;
        }
        Rect h = l.header();
        if (!h.isEmpty()) {
            Rect p = l.preview();
            // 纸宽时双线在详情头下 3；纸窄时详情头和小图版并排，双线在两者里更低的那个下面 3
            float bottom = Math.max(h.bottom(), l.sideBySide() ? h.bottom() : p.bottom());
            Rect d = l.detail();
            BookPaint.doubleRule(b, d.x(), bottom + BookLayout.RULE_GAP, d.w());
        }
        Rect p = l.preview();
        if (!p.isEmpty() && !l.previewCollapsed()) {
            BookPaint.paint(b, Part.PREVIEW_FRAME, Variant.DEFAULT, PartState.NORMAL, p.x(), p.y(), p.w(), p.h());
        }
    }

    /** 稀有度火漆印 9×9（左上角在 x, y）；停用的只剩压痕。 */
    public static void seal(UiBatch b, int tier, boolean off, float x, float y) {
        int t = Math.max(0, Math.min(BookSkin.RARITY.size() - 1, tier));
        int tint = BookSkin.RARITY.get(t);
        BookPaint.mask(b, BookMasks.SEAL, off ? BookMasks.SEAL_OFF_COLORS : BookMasks.sealColors(tint, t == 5), x, y);
    }

    /** 问题记号 9×9：缺方块是红圆感叹号，别的是橙色三角。 */
    public static void flag(UiBatch b, boolean missing, float x, float y) {
        BookPaint.mask(b, missing ? BookMasks.FLAG_MISSING : BookMasks.FLAG_WARN,
                missing ? BookMasks.FLAG_MISSING_COLORS : BookMasks.FLAG_WARN_COLORS, x, y);
    }

    /** 红戳签条（「固定」「定位」）：高 10，1 像素红框，字左右各留 3、上留 1。返回宽。 */
    public static float stamp(UiBatch b, Component label, float x, float y) {
        float w = (float) Math.ceil(UiText.width(label, TextRole.BODY)) + 6f;
        BookPaint.frame(b, x, y, w, 10f, BookSkin.RED);
        b.text(label, x + 3f, y + 1f, TextRole.BODY, BookSkin.RED);
        return w;
    }
}
