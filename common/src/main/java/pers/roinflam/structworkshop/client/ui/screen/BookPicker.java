package pers.roinflam.structworkshop.client.ui.screen;

import java.util.function.DoubleSupplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.kit.SwButton;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTextField;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.widget.Box;
import pers.roinflam.structworkshop.client.ui.theme.BookDialog;
import pers.roinflam.structworkshop.client.ui.theme.BookLayout;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.masks.BookMasks;

/**
 * 图册里选群系、选方块、选表几本小册子共用的：搜索行（前面可放圈字，放大镜 + 一条横线，后面可放下拉）和书高上限。
 * 小册子的正文比书页窄出滚动条那 6，原型里搜索行和列表都在滚动区外面、占满整页宽，所以这几样都往右多伸 6。
 */
final class BookPicker {
    static final float HEAD_H = 16f, HEAD_GAP = 2f, EXTRA = 6f;
    private static final float LENS_W = 7f, LENS_GAP = 3f, LEAD_GAP = 8f, TRAIL_GAP = 6f;

    private BookPicker() {
    }

    static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    /**
     * 正文最多能有多高。原型给每本册子定了书高上限（选群系 420，别的 400），再不超过结构库那本书
     * （界面高 − 42，矮界面 − 32）。
     */
    static float maxBodyH(@Nullable SwScreen s, float designMax) {
        float uiH = s == null ? 540f : s.uiH();
        float m = uiH < BookLayout.SHORT_BELOW ? 32f : 42f;
        float book = Math.min(Math.min((float) Math.floor(uiH) - m, BookLayout.MAX_BOOK_H), designMax);
        return Math.max(BookDialog.MIN_H, book) - BookDialog.CHROME;
    }

    /** 下拉画成可点文字时的宽：当前项的字 + 小三角。 */
    static float linkW(Component label) {
        return (float) Math.ceil(UiText.width(label, TextRole.BODY)) + SwButton.CARET_GAP + SwButton.CARET_W;
    }

    /** 16 高的搜索行：圈字在行顶下 1，放大镜下 5，横线（12 高）下 2，下拉贴右边。 */
    static final class SearchRow extends Box {
        private final SwTextField field;
        @Nullable
        private final SwWidget lead;
        @Nullable
        private final SwWidget trail;
        @Nullable
        private final DoubleSupplier trailW;
        private float lensX;

        SearchRow(SwTextField field, @Nullable SwWidget lead, @Nullable SwWidget trail,
                  @Nullable DoubleSupplier trailW) {
            this.lead = lead == null ? null : add(lead);
            this.field = add(field.flush(true));
            this.trail = trail == null ? null : add(trail);
            this.trailW = trailW;
        }

        @Override
        public float preferredHeight(float width) {
            return HEAD_H;
        }

        @Override
        protected void layout() {
            float x = (float) Math.floor(fx());
            float y = (float) Math.floor(fy());
            float right = (float) Math.floor(fx() + fw() + EXTRA);
            if (lead != null) {
                float lw = (float) Math.ceil(lead.preferredWidth());
                lead.bounds(x, y + 1f, lw, 14f);
                x += lw + LEAD_GAP;
            }
            lensX = x;
            x += LENS_W + LENS_GAP;
            float end = right;
            if (trail != null && trailW != null) {
                float tw = (float) Math.ceil(trailW.getAsDouble());
                trail.bounds(right - tw, y + 2f, tw, 12f);
                end = right - tw - TRAIL_GAP;
            }
            field.bounds(x, y + 2f, Math.max(0f, end - x), 12f);
        }

        @Override
        protected void drawBack(GuiGraphics g, float mx, float my, float pt) {
            try (UiBatch b = UiBatch.begin(g)) {
                float y = (float) Math.floor(fy()) + 5f;
                for (BookMasks.Mask.Run r : BookMasks.LENS.runs()) {
                    b.quad(lensX + r.x(), y + r.y(), lensX + r.x() + r.len(), y + r.y() + 1f, BookSkin.SEPIA);
                }
            }
        }
    }
}
