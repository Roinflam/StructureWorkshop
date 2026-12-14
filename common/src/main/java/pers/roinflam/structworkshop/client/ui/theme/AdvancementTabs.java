package pers.roinflam.structworkshop.client.ui.theme;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Tab;
import pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks;

final class AdvancementTabs implements TabColumn {
    static final AdvancementTabs INSTANCE = new AdvancementTabs();

    static final float OUT = 4f, IN = 3f;
    static final float ICON_L = 6f, ICON_R = 4f, NAME_L = 26f, NAME_R = 24f, NAME_TAIL = 5f;
    static final float COUNT_W = 17f, COUNT_DY = 9f;

    // 凹槽背景跟当前分类换：画窗口时只拿得到矩形，所以分类标签画的时候记下这一帧选中了哪几张，下一帧画窗口时取用，慢一帧看不出来；
    // 这一帧没画分类标签（单栏进了详情）就沿用上一次的，只在渲染线程用
    private static final java.util.Set<String> catPicks = new java.util.HashSet<>();
    private static boolean catSeen;
    private static String background = "stone";

    private static final java.util.List<String> pickIcons = new java.util.ArrayList<>();
    private static final java.util.List<Component> pickNames = new java.util.ArrayList<>();
    static String rootIcon = "category.all";
    @Nullable
    static Component rootName;
    static int rootPicks;

    static String takeBackground() {
        if (catSeen) {
            rootPicks = pickIcons.size();
            rootIcon = rootPicks == 1 ? pickIcons.get(0) : "category.all";
            rootName = rootPicks == 1 ? pickNames.get(0) : null;
            String only = catPicks.size() == 1 ? catPicks.iterator().next() : "";
            background = switch (only) {
                case "category.house", "category.decor" -> "husbandry";
                case "category.ruin", "category.tower" -> "adventure";
                default -> "stone";
            };
        }
        catSeen = false;
        catPicks.clear();
        pickIcons.clear();
        pickNames.clear();
        return background;
    }

    private AdvancementTabs() {
    }

    @Override
    public float tabH() {
        return AdvancementLayout.liveTabH;
    }

    @Override
    public float groupGap() {
        return tabH() >= 28f ? 4f : 1f;
    }

    @Override
    public boolean left(Rect area) {
        return area.x() + area.w() / 2f < AdvancementLayout.liveMidX;
    }

    @Override
    public Rect cell(Rect row, boolean selected, boolean left) {
        if (!selected) {
            return row;
        }
        float x = left ? row.x() - OUT : row.x() - IN;
        return new Rect(x, row.y(), row.w() + OUT + IN, row.h());
    }

    @Override
    public float nameWidth(Rect row, boolean left) {
        if (row.w() <= AdvancementLayout.TAB_ICON_W) {
            return 0f;
        }
        return Math.max(0f, row.w() - NAME_TAIL - (left ? NAME_L : NAME_R));
    }

    @Override
    public void paint(UiBatch b, Rect row, PartState st, boolean left, @Nullable String icon, Component name,
                      @Nullable String count, boolean mine, boolean small) {
        boolean sel = st.selected();
        Rect c = cell(row, sel, left);
        Tab k = left ? (sel ? Tab.L_SEL : st.hovered() ? Tab.L_HI : Tab.L_UN)
                : (sel ? Tab.R_SEL : st.hovered() ? Tab.R_HI : Tab.R_UN);
        AdvancementPaint.tab(b, k, c.x(), c.y(), c.w(), c.h());
        // 内容按没选中时的格摆（选中的那张只是底往两边伸出去，图标和字不动）
        float x0 = row.x();
        float h = row.h();
        float iy = row.y() + (float) Math.floor((h - 16f) / 2f);
        if (mine) {
            float my = row.y() + 4f;
            b.quad(x0 + 3f, my, x0 + 4f, row.y() + h - 4f, 0xFFDBA213);
            b.quad(x0 + 4f, my, x0 + 5f, row.y() + h - 4f, 0xFF8A6408);
        }
        float ix = x0 + (left ? ICON_L : ICON_R);
        if (small) {
            AdvancementMasks.PLUS.paint(b, x0 + 10f + (float) Math.floor((8f - AdvancementMasks.PLUS.w()) / 2f),
                    iy + 4f + (float) Math.floor((8f - AdvancementMasks.PLUS.h()) / 2f));
        } else {
            AdvancementPaint.item(b, icon, ix, iy);
        }
        float nx = x0 + (left ? NAME_L : NAME_R);
        float room = nameWidth(row, left);
        if (room > 0f) {
            FormattedCharSequence seq = UiText.ellipsize(name, room, TextRole.BODY);
            float ty = row.y() + (float) Math.floor((h - 8f) / 2f);
            b.text(seq, nx, ty, TextRole.BODY, Ui.style(st.disabled() ? Tone.DISABLED : Tone.PRIMARY, Surface.CHROME));
        }
        if (count != null && left) {
            catSeen = true;
            if (sel && icon != null) {
                catPicks.add(icon);
                pickIcons.add(icon);
                pickNames.add(name);
            }
        }
        if (count != null && !small) {
            Component t = Component.literal(count);
            float tw = UiText.width(t, TextRole.BODY);
            b.text(t, (float) Math.floor(ix + COUNT_W - tw), iy + COUNT_DY, TextRole.BODY,
                    Ui.style(Tone.PRIMARY, Surface.BASE));
        }
    }
}
