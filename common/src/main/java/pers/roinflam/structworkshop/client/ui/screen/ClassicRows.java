package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.preview.ThumbnailAtlas;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.ClassicPaint;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;

/**
 * 经典菜单的结构行（选择世界那种 36 高的行）：32×32 缩略图从 (3,3) 起，三行字从 x = 38 起、y = 4 / 15 / 26
 * （名称、尺寸和方块数、稀有度信号格和档名）；右端 20×20 复选框管启用，离右 3、y = 8，问题感叹号在它左边隔 4。
 */
final class ClassicRows {
    static final float ROW_H = 36f;
    private static final int CHECK = 20;

    private ClassicRows() {
    }

    /** 画一行，返回复选框的 {x, y, w, h}。 */
    static float[] structureRow(GuiGraphics g, EntrySummary s, String id, boolean dirty, float fx, float fy,
                                float fw, SwList.RowState state, float mx, float my) {
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        int w = (int) Math.floor(fw);
        boolean drawn = !s.hash().isEmpty() && ThumbnailAtlas.get().draw(g, id, s.hash(), s.blocks(), x + 3, y + 3, 32);
        int cbx = x + w - 3 - CHECK;
        int cby = y + 8;
        boolean missing = (s.flags() & EntrySummary.MISSING_BLOCKS) != 0;
        boolean flag = missing || LibraryQuery.hasProblem(s);
        int textX = x + 38;
        int textR = cbx - 4 - (flag ? 10 : 0);
        try (UiBatch b = UiBatch.begin(g)) {
            if (!drawn) {
                b.quad(x + 3, y + 3, x + 35, y + 35, 0xFF000000);
                b.quad(x + 4, y + 4, x + 34, y + 34, 0xFF262626);
            }
            if (!s.enabled()) {
                b.quad(x + 3, y + 3, x + 35, y + 35, 0x80000000);
            }
            boolean overCb = state.hovered() && mx >= cbx && mx < cbx + CHECK && my >= cby && my < cby + CHECK;
            Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT,
                    PartState.of(overCb, false, overCb ? 1f : 0f, 0f, false, false, s.enabled()), cbx, cby, CHECK,
                    CHECK);
            if (flag) {
                ClassicPaint.issue(b, missing, cbx - 4 - 6, y + 7);
            }
            int room = Math.max(10, textR - textX);
            Component name = Component.literal(s.name().isEmpty() ? s.id() : s.name());
            // 停用不压暗名字，第三行末尾的红字已经写明
            b.textEllipsized(name, textX, y + 4, room, TextRole.BODY, Ui.text(Tone.PRIMARY));
            if (dirty) {
                b.quad(textX - 3, y + 7, textX - 1, y + 9, Ui.palette().issueWarn());
            }
            Component meta = Names.t("library.row_meta", s.size().getX(), s.size().getY(), s.size().getZ(),
                    Names.shortCount(s.blocks()));
            b.textEllipsized(meta, textX, y + 15, room, TextRole.BODY, Ui.text(Tone.SECONDARY));
            line3(b, s, textX, y + 26, textR);
        }
        return new float[] {cbx, cby, CHECK, CHECK};
    }

    /** 第三行：网格分布是六根信号格 + 档名（档色），别的放法只写灰字；停用的后面跟红字「 · 已停用」。 */
    private static void line3(UiBatch b, EntrySummary s, int x, int y, int right) {
        RarityBadge badge = RarityBadge.of(s);
        int cx = x;
        Component label;
        int color;
        if (badge.mode() == PlacementMode.GRID) {
            int tier = badge.tier();
            color = Ui.palette().rarity(tier);
            // 六根 2 宽竖条，高 3～8、间隔 1，底边齐字的底；到当前档为止亮，后面的压暗
            int base = y + 8;
            for (int i = 0; i < 6; i++) {
                int bh = 3 + i;
                int bx = cx + i * 3;
                b.quad(bx, base - bh, bx + 2, base, i <= tier ? color : 0xFF404040);
            }
            cx += 6 * 3 - 1 + 4;
            label = Component.translatable(badge.rarity().langKey());
        } else {
            color = Ui.text(Tone.SECONDARY);
            label = badge.mode() == PlacementMode.FIXED ? Names.t("library.badge.fixed")
                    : Names.t("library.badge.rings", badge.rings());
        }
        float lw = b.textEllipsized(label, cx, y, Math.max(0, right - cx), TextRole.BODY, color);
        if (!s.enabled()) {
            float sx = cx + lw;
            Component off = Component.literal(" · ").append(Names.t("library.filter.disabled"));
            if (right - sx > 12) {
                b.textEllipsized(off, sx, y, right - sx, TextRole.BODY, Ui.text(Tone.DANGER));
            }
        }
    }

    /** (mx, my) 在问题感叹号上（行从 (x, y) 起、宽 w）。 */
    static boolean overFlag(float mx, float my, float x, float y, float w) {
        int fx = (int) Math.floor(x) + (int) Math.floor(w) - 3 - CHECK - 4 - 6;
        int fy = (int) Math.floor(y) + 7;
        return mx >= fx && mx < fx + 6 && my >= fy && my < fy + 22;
    }
}
