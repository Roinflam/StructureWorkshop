package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.preview.ThumbnailAtlas;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.client.ui.theme.BookChrome;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;

/**
 * 图册的结构行（26 高，原型 .row）：方框 11×10 在 (4, 8)，20×20 缩略图在 (18, 3)，名称和尺寸两行从 x = 42 起
 * （y = 5 / 17）；右边一列 40 宽离右 4：上面火漆印 + 稀有度名（y = 3），下面问题记号或红戳「固定」（y = 13）。
 * 选中的红圈和悬停的灰圈由列表按 LIST_ROW 画。
 */
final class BookRows {
    static final float ROW_H = 26f;
    private static final int BOX_X = 4, BOX_Y = 8, BOX_W = 11, BOX_H = 10;
    private static final int THUMB_X = 18, THUMB_Y = 3, THUMB = 20, TEXT_X = 42, RIGHT_W = 40, PAD = 4;

    private BookRows() {
    }

    /** 画一行，返回方框的 {x, y, w, h}。 */
    static float[] structureRow(GuiGraphics g, EntrySummary s, String id, boolean dirty, float fx, float fy,
                                float fw, SwList.RowState state, float mx, float my) {
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        int w = (int) Math.floor(fw);
        boolean drawn = !s.hash().isEmpty()
                && ThumbnailAtlas.get().draw(g, id, s.hash(), s.blocks(), x + THUMB_X, y + THUMB_Y, THUMB);
        int rx = x + w - PAD - RIGHT_W;
        boolean off = !s.enabled();
        try (UiBatch b = UiBatch.begin(g)) {
            if (!drawn) {
                Ui.paint(b, Part.SLOT, PartState.NORMAL, x + THUMB_X, y + THUMB_Y, THUMB, THUMB);
            }
            int bx = x + BOX_X;
            int by = y + BOX_Y;
            boolean overBox = state.hovered() && mx >= bx && mx < bx + BOX_W && my >= by && my < by + BOX_H;
            Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT,
                    PartState.of(overBox, false, overBox ? 1f : 0f, 0f, false, false, s.enabled()), bx, by, BOX_W,
                    BOX_H);
            int room = Math.max(10, rx - PAD - (x + TEXT_X));
            Component name = Component.literal(s.name().isEmpty() ? s.id() : s.name());
            b.textEllipsized(name, x + TEXT_X, y + 5, room, TextRole.BODY, Ui.text(off ? Tone.SECONDARY : Tone.PRIMARY));
            if (dirty) {
                b.quad(x + TEXT_X - 3, y + 8, x + TEXT_X - 1, y + 10, Ui.palette().issueWarn());
            }
            Component meta = Names.t("library.row_meta", s.size().getX(), s.size().getY(), s.size().getZ(),
                    Names.shortCount(s.blocks()));
            b.textEllipsized(meta, x + TEXT_X, y + 17, room, TextRole.BODY, Ui.text(Tone.SECONDARY));

            RarityBadge badge = RarityBadge.of(s);
            if (badge.mode() == PlacementMode.GRID) {
                BookChrome.seal(b, badge.tier(), off, rx, y + 3);
                b.textEllipsized(Component.translatable(badge.rarity().langKey()), rx + 12, y + 4, RIGHT_W - 12,
                        TextRole.BODY, Ui.text(off ? Tone.SECONDARY : Tone.PRIMARY));
            } else if (badge.mode() == PlacementMode.RINGS) {
                b.textEllipsized(Names.t("library.badge.rings", badge.rings()), rx, y + 4, RIGHT_W, TextRole.BODY,
                        Ui.text(Tone.SECONDARY));
            }
            boolean missing = (s.flags() & EntrySummary.MISSING_BLOCKS) != 0;
            if (missing || LibraryQuery.hasProblem(s)) {
                BookChrome.flag(b, missing, rx, y + 13);
            } else if (badge.mode() == PlacementMode.FIXED) {
                BookChrome.stamp(b, Names.t("library.badge.fixed"), rx, y + 13);
            }
        }
        return new float[] {x + BOX_X, y + BOX_Y, BOX_W, BOX_H};
    }

    /** (mx, my) 在问题记号上。 */
    static boolean overFlag(float mx, float my, float x, float y, float w) {
        float fx = (float) Math.floor(x) + (float) Math.floor(w) - PAD - RIGHT_W;
        float fy = (float) Math.floor(y) + 13;
        return mx >= fx && mx < fx + 9 && my >= fy && my < fy + 9;
    }
}
