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

final class AdvancementRows {
    static final float ROW_H = AdvancementPaint.STRUCT_ROW_H;
    private static final float CX = AdvancementPaint.TREE_INDENT;
    private static final float BAR_Y = 3f, BAR_H = 20f, NAME_X = 32f, GAP = 6f, CHECK = 14f, CHECK_R = 3f,
            SIZE_FROM = 250f, TAG_PAD = 4f, TAG_H = 14f, THUMB = 20f;
    private static final float SLOT_GAP = 3f;
    static final float ROOT_H = 26f, ROOT_GAP = 6f;
    private static final float DETAIL_TEXT_Y = 27f, DETAIL_LINE = 10f, DETAIL_TAIL = 4f, DETAIL_R = 6f;

    record Line(Component text, Tone tone) {
    }

    private AdvancementRows() {
    }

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

    static float height(EntrySummary s, boolean root, boolean selected) {
        float h = selected ? Math.max(ROW_H, AdvancementPaint.DETAILS_Y + 14f + DETAIL_LINE * details(s).size()
                + DETAIL_TAIL) : ROW_H;
        return (root ? ROOT_H + ROOT_GAP : 0f) + h + SLOT_GAP;
    }

    static boolean overRoot(float rowY, double my) {
        return my < Math.floor(rowY) + ROOT_H + ROOT_GAP;
    }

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

    static final float HEAD_NAME_X = NAME_X;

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

    static boolean overFlag(float[] r, double mx, double my) {
        return r[6] > 0f && mx >= r[4] - 2f && mx < r[4] + r[6] + 2f && my >= r[5] - 2f && my < r[5] + r[7] + 2f;
    }
}
