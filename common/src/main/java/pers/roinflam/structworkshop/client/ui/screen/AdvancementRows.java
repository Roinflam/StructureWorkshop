package pers.roinflam.structworkshop.client.ui.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.preview.ThumbnailAtlas;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;

import java.util.ArrayList;
import java.util.List;

/**
 * 进度主题的结构行：进度树连线挂着一个 26 的进度框（框里是缩略图），右边接一条 20 高的标题条。
 * 标题条里从左到右：名称（离条左 32）、尺寸（条宽 ≥ 250 才有）、问题标记、「固定」金条、稀有度字、行尾 14 的复选；
 * 元素之间隔 6，复选离条右 3、在条里竖直居中。
 */
final class AdvancementRows {
    static final float ROW_H = AdvancementPaint.STRUCT_ROW_H;
    private static final float CX = AdvancementPaint.TREE_INDENT;
    private static final float BAR_Y = 3f, BAR_H = 20f, NAME_X = 32f, GAP = 6f, CHECK = 14f, CHECK_R = 3f,
            SIZE_FROM = 250f, TAG_PAD = 4f, TAG_H = 14f, THUMB = 20f;
    /** 列表自己隔 1，行底再让 3，行间凑成 notes 的 4。 */
    private static final float SLOT_GAP = 3f;
    /** 「根」进度一行 26，下面空 6 才是第一个结构（原型 y = 32）。 */
    static final float ROOT_H = 26f, ROOT_GAP = 6f;
    /** 展开的说明框：第一行字在行顶下 27，行距 10，框底再留 4（行高 = 13 + 14 + 10n + 4）。 */
    private static final float DETAIL_TEXT_Y = 27f, DETAIL_LINE = 10f, DETAIL_TAIL = 4f, DETAIL_R = 6f;

    record Line(Component text, Tone tone) {
    }

    private AdvancementRows() {
    }

    /** 选中行展开的说明：尺寸和方块数、已停用、各条问题。 */
    static List<Line> details(EntrySummary s) {
        List<Line> out = new ArrayList<>();
        out.add(new Line(Names.t("library.row_meta", s.size().getX(), s.size().getY(), s.size().getZ(),
                Names.shortCount(s.blocks())), Tone.SECONDARY));
        if (!s.enabled()) {
            out.add(new Line(Names.t("library.filter.disabled"), Tone.DISABLED));
        }
        for (EntryRowRenderer.Problem p : EntryRowRenderer.problemLines(s)) {
            Tone t = p.severe() ? Tone.DANGER : p.bit() == EntrySummary.NEW_IMPORT ? Tone.SECONDARY : Tone.WARNING;
            out.add(new Line(p.text(), t));
        }
        return out;
    }

    /** 一行占的高：root 时顶上带分类的「根」进度；选中时标题条下面展开说明框。 */
    static float height(EntrySummary s, boolean root, boolean selected) {
        float h = selected ? Math.max(ROW_H, AdvancementPaint.DETAILS_Y + 14f + DETAIL_LINE * details(s).size()
                + DETAIL_TAIL) : ROW_H;
        return (root ? ROOT_H + ROOT_GAP : 0f) + h + SLOT_GAP;
    }

    /** (mx, my) 落在 root 行顶上的「根」进度那一段（点了不选中结构）。 */
    static boolean overRoot(float rowY, double my) {
        return my < Math.floor(rowY) + ROOT_H + ROOT_GAP;
    }

    /**
     * 画一行，返回 {复选 x, y, w, h, 问题标记 x, y, w, h}（没有问题标记时后四个是 0）。fh 是列表给这一行的高；
     * root 时先画「根」进度（count 是列表里的结构数），first / last 决定进度树竖线从哪起、画不画到行底。
     */
    static float[] structureRow(GuiGraphics g, EntrySummary s, String id, boolean dirty, float fx, float fy,
                                float fw, float fh, SwList.RowState state, float mx, float my, boolean root,
                                boolean first, boolean last, int count) {
        float x = (float) Math.floor(fx);
        float top = (float) Math.floor(fy);
        float w = (float) Math.floor(fw);
        float y = root ? top + ROOT_H + ROOT_GAP : top;
        float rowH = Math.round(fh) - SLOT_GAP - (y - top);
        boolean hov = state.hovered() && my >= y;
        RarityBadge badge = RarityBadge.of(s);
        float lineTop = root ? top + ROOT_H - 2f : first ? y : y - 4f;
        float lineBottom = last ? 0f : top + Math.round(fh);
        try (UiBatch b = UiBatch.begin(g)) {
            if (root) {
                AdvancementPaint.rootRow(b, x, top, w, AdvancementPaint.rootIcon());
            }
            AdvancementPaint.structureRow(b, x, y, w, rowH, hov, state.selected(), s.enabled(), badge.tier(),
                    lineTop, lineBottom);
        }
        if (root) {
            rootText(g, x, top, w, count);
        }
        if (rowH > ROW_H) {
            try (UiBatch b = UiBatch.begin(g)) {
                float lx = x + CX + NAME_X;
                float room = x + w - DETAIL_R - lx;
                List<Line> lines = details(s);
                for (int i = 0; i < lines.size(); i++) {
                    float ly = y + DETAIL_TEXT_Y + DETAIL_LINE * i;
                    if (ly + 8f > y + rowH) {
                        break;
                    }
                    b.text(UiText.ellipsize(lines.get(i).text(), room, TextRole.BODY), lx, ly, TextRole.BODY,
                            Ui.style(lines.get(i).tone(), Surface.BASE));
                }
            }
        }
        state = new SwList.RowState(hov, state.selected(), state.focused(), state.compact());
        float fx0 = x + CX;
        if (!s.hash().isEmpty()) {
            ThumbnailAtlas.get().draw(g, id, s.hash(), s.blocks(), fx0 + 3f, y + 3f, THUMB);
        }
        float barX = fx0;
        float barR = x + w;
        float ty = y + BAR_Y + (float) Math.floor((BAR_H - 8f) / 2f);
        float cbx = barR - CHECK_R - CHECK;
        float cby = y + BAR_Y + (float) Math.floor((BAR_H - CHECK) / 2f);
        float[] out = new float[8];
        out[0] = cbx;
        out[1] = cby;
        out[2] = CHECK;
        out[3] = CHECK;
        try (UiBatch b = UiBatch.begin(g)) {
            boolean overCb = state.hovered() && mx >= cbx && mx < cbx + CHECK && my >= cby && my < cby + CHECK;
            Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT,
                    PartState.of(overCb, false, overCb ? 1f : 0f, 0f, false, false, s.enabled()), cbx, cby, CHECK,
                    CHECK);
            float right = cbx - GAP;
            // 稀有度字（网格分布按档上色；环形只写灰字）
            Component rar;
            int rarColor;
            if (badge.mode() == PlacementMode.RINGS) {
                rar = Names.t("library.badge.rings", badge.rings());
                rarColor = Ui.text(Tone.SECONDARY);
            } else {
                rar = Component.translatable(badge.rarity().langKey());
                rarColor = Ui.palette().rarity(badge.tier());
            }
            float rw = UiText.width(rar, TextRole.BODY);
            float textL = barX + NAME_X;
            if (right - rw > textL) {
                b.text(rar, (float) Math.floor(right - rw), ty, TextRole.BODY, styled(rarColor));
                right -= rw + GAP;
            }
            if (badge.mode() == PlacementMode.FIXED) {
                Component fixed = Names.t("library.badge.fixed");
                float tw = UiText.width(fixed, TextRole.BODY) + 2f * TAG_PAD;
                if (right - tw > textL) {
                    float tx = (float) Math.floor(right - tw);
                    float tagY = y + BAR_Y + (float) Math.floor((BAR_H - TAG_H) / 2f);
                    AdvancementPaint.tag(b, tx, tagY, tw);
                    b.text(fixed, tx + TAG_PAD, tagY + (float) Math.floor((TAG_H - 8f) / 2f), TextRole.BODY,
                            Ui.style(Tone.PRIMARY, Surface.BASE));
                    right = tx - GAP;
                }
            }
            boolean missing = (s.flags() & EntrySummary.MISSING_BLOCKS) != 0;
            if (missing || LibraryQuery.hasProblem(s)) {
                float iw = AdvancementPaint.issueWidth(missing);
                if (right - iw > textL) {
                    float ix = (float) Math.floor(right - iw);
                    float iy = y + BAR_Y + (float) Math.floor((BAR_H - 8f) / 2f);
                    AdvancementPaint.issue(b, missing, ix, iy);
                    out[4] = ix;
                    out[5] = iy;
                    out[6] = iw;
                    out[7] = 8f;
                    right = ix - GAP;
                }
            }
            // 尺寸靠右排在问题标记前面，名字占剩下的
            if (w - CX >= SIZE_FROM) {
                Component size = Component.literal(s.size().getX() + "×" + s.size().getY() + "×" + s.size().getZ());
                float sw = UiText.width(size, TextRole.BODY);
                if (right - sw > textL + 40f) {
                    b.text(size, (float) Math.floor(right - sw), ty, TextRole.BODY, Ui.style(Tone.SECONDARY, Surface.BASE));
                    right -= sw + GAP;
                }
            }
            Component name = Component.literal(s.name().isEmpty() ? s.id() : s.name());
            float room = Math.max(10f, right - textL);
            b.text(UiText.ellipsize(name, room, TextRole.BODY), textL, ty, TextRole.BODY,
                    Ui.style(Tone.PRIMARY, Surface.BASE));
            if (dirty) {
                b.quad(textL - 4f, ty + 3f, textL - 2f, ty + 5f, Ui.palette().issueWarn());
            }
        }
        return out;
    }

    /** 名字左端离标题条左边的距离，详情头双击改名时按它判位置。 */
    static final float HEAD_NAME_X = NAME_X;

    /**
     * 详情顶上的标题条：进度框 + 缩略图，名称白字在条左 32，右边依次是 ID（灰，最宽条宽 0.3）、「已启用 / 已停用」，
     * 都靠 textRight 排；条本身画满 barW（复选和「…」压在条上）。返回名称占的宽。
     */
    static float detailHeader(GuiGraphics g, @javax.annotation.Nullable EntrySummary s, String id, String name,
                              boolean dirty, boolean on, float fx, float fy, float textRight, float barW) {
        float x = (float) Math.floor(fx);
        float y = (float) Math.floor(fy);
        int tier = s == null ? 0 : RarityBadge.of(s).tier();
        try (UiBatch b = UiBatch.begin(g)) {
            AdvancementPaint.titleRow(b, x, y, barW, on, tier);
        }
        if (s != null && !s.hash().isEmpty()) {
            ThumbnailAtlas.get().draw(g, id, s.hash(), s.blocks(), x + 3f, y + 3f, THUMB);
        }
        float ty = y + BAR_Y + (float) Math.floor((BAR_H - 8f) / 2f);
        float textL = x + NAME_X;
        float right = (float) Math.floor(textRight);
        try (UiBatch b = UiBatch.begin(g)) {
            if (barW >= 300f) {
                Component st = Names.t(on ? "library.head_enabled" : "library.head_disabled");
                float sw = UiText.width(st, TextRole.BODY);
                if (right - sw > textL + 40f) {
                    b.text(st, right - sw, ty, TextRole.BODY, Ui.style(on ? Tone.SUCCESS : Tone.DISABLED, Surface.BASE));
                    right -= sw + 8f;
                }
            }
            Component idc = Component.literal(id);
            float iw = Math.min(UiText.width(idc, TextRole.BODY), (float) Math.floor(barW * 0.3f));
            if (right - iw > textL + 40f) {
                net.minecraft.util.FormattedCharSequence seq = UiText.ellipsize(idc, iw, TextRole.BODY);
                b.text(seq, (float) Math.floor(right - UiText.width(seq, TextRole.BODY)), ty, TextRole.BODY,
                        Ui.style(Tone.SECONDARY, Surface.BASE));
                right -= iw + GAP;
            }
            net.minecraft.util.FormattedCharSequence n = UiText.ellipsize(Component.literal(name), Math.max(10f,
                    right - textL), TextRole.BODY);
            float nw = UiText.width(n, TextRole.BODY);
            b.text(n, textL, ty, TextRole.BODY, Ui.style(Tone.PRIMARY, Surface.BASE));
            if (dirty) {
                b.quad(textL - 4f, ty + 3f, textL - 2f, ty + 5f, Ui.palette().issueWarn());
            }
            return nw;
        }
    }

    /** 「根」进度的字：分类名（条左 32）白字，个数灰字靠条右 6。 */
    private static void rootText(GuiGraphics g, float x, float y, float w, int count) {
        Component name = AdvancementPaint.rootName();
        if (name == null) {
            int picks = AdvancementPaint.rootPicks();
            name = picks > 1 ? Names.t("library.root_multi", picks) : Names.t("category.all");
        }
        Component n = Names.t("library.root_count", count);
        float ty = y + BAR_Y + (float) Math.floor((BAR_H - 8f) / 2f);
        try (UiBatch b = UiBatch.begin(g)) {
            float nw = UiText.width(n, TextRole.BODY);
            float nx = (float) Math.floor(x + w - GAP - nw);
            float textL = x + NAME_X;
            b.text(n, nx, ty, TextRole.BODY, Ui.style(Tone.SECONDARY, Surface.BASE));
            float room = Math.max(10f, nx - GAP - textL);
            b.text(UiText.ellipsize(name, room, TextRole.BODY), textL, ty, TextRole.BODY,
                    Ui.style(Tone.PRIMARY, Surface.BASE));
        }
    }

    private static pers.roinflam.structworkshop.client.ui.theme.TextStyle styled(int color) {
        return pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(color);
    }

    /** (mx, my) 在问题标记上；r 是 {@link #structureRow} 的返回值。 */
    static boolean overFlag(float[] r, double mx, double my) {
        return r[6] > 0f && mx >= r[4] - 2f && mx < r[4] + r[6] + 2f && my >= r[5] - 2f && my < r[5] + r[7] + 2f;
    }
}
