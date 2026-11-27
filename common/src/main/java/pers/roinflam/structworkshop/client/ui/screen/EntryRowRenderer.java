package pers.roinflam.structworkshop.client.ui.screen;

import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.preview.ThumbnailAtlas;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.PlacementMode;

/**
 * 列表里一行（设计 10.2）：左边缩略图，第一行名称、第二行「12×8×15 · 1.2k 块」，右上稀有度徽标，右下小开关；
 * 紧凑密度时缩略图 16、元信息并到名称后面。停用的名称变暗、缩略图半透明；有问题的缩略图右上挂个标记
 * （缺方块红色小方块，别的问题琥珀圆点）。
 *
 * <p>小开关的位置每帧记下来，列表的点击回调据此判断点的是开关还是行本身。
 */
final class EntryRowRenderer implements SwList.RowRenderer<String> {
    private final LibraryClientState st = LibraryClientState.get();
    private final SwScreen screen;
    /** 这一帧画出来的开关位置：id → {x, y, w, h}。 */
    private final Map<String, float[]> toggles = new HashMap<>();

    EntryRowRenderer(SwScreen screen) {
        this.screen = screen;
    }

    @Override
    public float height(String item, boolean compact) {
        if (Ui.skin().buttonRows()) {
            return ClassicRows.ROW_H;
        }
        if (Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin) {
            EntrySummary s = st.summary(item);
            return s == null ? AdvancementRows.ROW_H
                    : AdvancementRows.height(s, advRoot(item), item.equals(selectedId()));
        }
        if (Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin) {
            return BookRows.ROW_H;
        }
        return compact ? 22f : 32f;
    }

    @Override
    public float rowGap() {
        // 经典菜单和图册的行一行挨一行（图册步距就是行高 26）
        return Ui.skin().buttonRows() || Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin
                ? 0f : SwList.RowRenderer.super.rowGap();
    }

    @Override
    public boolean paintsOwnRows() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
    }

    /** 进度主题：不分组时第一行顶上带分类的「根」进度。 */
    private boolean advRoot(String id) {
        if (!(screen instanceof StructureLibraryScreen l) || l.rowsGrouped()) {
            return false;
        }
        java.util.List<String> v = l.visibleIds();
        return !v.isEmpty() && v.get(0).equals(id);
    }

    @Nullable
    private String selectedId() {
        return screen instanceof StructureLibraryScreen l ? l.selectedId() : null;
    }

    /** 这一帧画了「根」进度的那一行的顶（只有一行）。 */
    @Nullable
    private String rootId;
    private float rootY;

    /** 点在第一行顶上的「根」进度上：不算点了这个结构。 */
    boolean overRoot(String id, double my) {
        return id.equals(rootId) && AdvancementRows.overRoot(rootY, my);
    }

    /** (mx, my) 落在这一行的小开关上。 */
    boolean overToggle(String id, double mx, double my) {
        float[] r = toggles.get(id);
        return r != null && mx >= r[0] - 2 && mx < r[0] + r[2] + 2 && my >= r[1] - 2 && my < r[1] + r[3] + 2;
    }

    @Override
    public void render(GuiGraphics g, String id, float x, float y, float w, float h, SwList.RowState state, float mx,
                       float my) {
        EntrySummary s = st.summary(id);
        if (s == null) {
            return;
        }
        if (Ui.skin().buttonRows()) {
            Draft cd = st.draft(id);
            toggles.put(id, ClassicRows.structureRow(g, s, id, cd != null && cd.dirty(), x, y, w, state, mx, my));
            if (state.hovered() && LibraryQuery.hasProblem(s) && ClassicRows.overFlag(mx, my, x, y, w)) {
                screen.offerTooltip("problem:" + id, new SwTooltip(Names.t("library.has_problems"), problems(s), null));
            }
            return;
        }
        if (Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin) {
            Draft ad = st.draft(id);
            boolean root = advRoot(id);
            java.util.List<String> v = screen instanceof StructureLibraryScreen l ? l.visibleIds() : java.util.List.of();
            boolean first = !v.isEmpty() && v.get(0).equals(id);
            boolean last = v.isEmpty() || v.get(v.size() - 1).equals(id);
            if (root) {
                rootId = id;
                rootY = y;
            } else if (id.equals(rootId)) {
                rootId = null;
            }
            float[] r = AdvancementRows.structureRow(g, s, id, ad != null && ad.dirty(), x, y, w, h, state, mx, my,
                    root, first, last, v.size());
            toggles.put(id, new float[] {r[0], r[1], r[2], r[3]});
            if (state.hovered() && AdvancementRows.overFlag(r, mx, my)) {
                screen.offerTooltip("problem:" + id, new SwTooltip(Names.t("library.has_problems"), problems(s), null));
            }
            return;
        }
        if (Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin) {
            Draft bd = st.draft(id);
            toggles.put(id, BookRows.structureRow(g, s, id, bd != null && bd.dirty(), x, y, w, state, mx, my));
            if (state.hovered() && LibraryQuery.hasProblem(s) && BookRows.overFlag(mx, my, x, y, w)) {
                screen.offerTooltip("problem:" + id, new SwTooltip(Names.t("library.has_problems"), problems(s), null));
            }
            return;
        }
        boolean compact = state.compact();
        float thumb = compact ? 16f : 24f;
        float tx = x + UiTheme.S3;
        float ty = y + (h - thumb) / 2f;
        boolean drawn = !s.hash().isEmpty() && ThumbnailAtlas.get().draw(g, id, s.hash(), s.blocks(), tx, ty, thumb);
        Draft d = st.draft(id);
        boolean dirty = d != null && d.dirty();
        try (UiBatch b = UiBatch.begin(g)) {
            // 缩略图占位、停用遮罩、问题圆点和稀有度徽标还是工坊的画法（只工坊用），原版风三套到加主题那几批再接
            if (!drawn) {
                // 缩略图还没出来：图纸底上三条色带占位
                UiDraw.roundRect(b, tx, ty, thumb, thumb, UiTheme.R_SM, UiTheme.BLUEPRINT);
                float bh = thumb / 5f;
                b.quad(tx + 3f, ty + bh, tx + thumb - 3f, ty + bh * 1.6f, UiTheme.withAlpha(UiTheme.WOOD, 0.9f));
                b.quad(tx + 3f, ty + bh * 2.3f, tx + thumb - 6f, ty + bh * 2.9f,
                        UiTheme.withAlpha(UiTheme.BLUEPRINT_INK, 0.7f));
                b.quad(tx + 3f, ty + bh * 3.6f, tx + thumb - 9f, ty + bh * 4.2f, UiTheme.withAlpha(UiTheme.ACCENT_DEEP,
                        0.8f));
            }
            if (!s.enabled()) {
                UiDraw.roundRect(b, tx, ty, thumb, thumb, UiTheme.R_SM, 0x80221E1A);
            }
            // 问题标记挂在缩略图右上角，分两种：缺方块是 5 见方的小方块（圆角 1），别的问题是 5 的圆点；
            // 两种都有时只画缺方块（更要紧），悬停说明照样列全
            if ((s.flags() & EntrySummary.MISSING_BLOCKS) != 0) {
                UiDraw.roundRect(b, tx + thumb - 3f, ty - 2f, 5f, 5f, 1f, Ui.palette().issueMissing());
            } else if (LibraryQuery.hasProblem(s)) {
                // 圆心和小方块的中心同一点，直径 5 的边落在整像素上
                UiDecor.dot(b, tx + thumb - 0.5f, ty + 0.5f, 2.5f, Ui.palette().issueWarn());
            }
            float textX = tx + thumb + UiTheme.S4;
            float right = x + w - UiTheme.S3;
            // 徽标
            RarityBadge badge = RarityBadge.of(s);
            Component bt = badgeText(badge);
            float bw = UiDecor.badgeWidth(bt);
            float by = compact ? y + (h - UiDecor.badgeHeight()) / 2f : y + 3f;
            // 和 SwToggle 小号同尺寸，免得同一个开关在列表里小一号
            float tgW = 16f;
            float tgH = 9f;
            if (compact) {
                float tgx = right - tgW;
                drawToggle(b, id, tgx, y + (float) Math.floor((h - tgH) / 2f), tgW, tgH, s.enabled(), state.hovered());
                right = tgx - UiTheme.S2;
                badgeAt(b, bt, badge, right - bw, by);
                right -= bw + UiTheme.S2;
            } else {
                badgeAt(b, bt, badge, right - bw, by);
                drawToggle(b, id, right - tgW, y + h - tgH - 4f, tgW, tgH, s.enabled(), state.hovered());
            }
            int nameColor = Ui.text(s.enabled() ? Tone.PRIMARY : Tone.SECONDARY);
            Component name = Component.literal(s.name().isEmpty() ? s.id() : s.name());
            Component meta = Names.t("library.row_meta", s.size().getX(), s.size().getY(), s.size().getZ(),
                    Names.shortCount(s.blocks()));
            if (compact) {
                float nameMax = Math.max(10f, right - textX);
                float nw = Math.min(nameMax, UiText.width(name, TextRole.BODY));
                b.textEllipsized(name, textX, UiText.centerY(y, h, TextRole.BODY), nameMax, TextRole.BODY, nameColor);
                float mxs = textX + nw + UiTheme.S3;
                if (right - mxs > 24f) {
                    b.textEllipsized(meta, mxs, UiText.centerY(y, h, TextRole.CAPTION), right - mxs, TextRole.CAPTION,
                            Ui.text(Tone.HINT));
                }
            } else {
                float nameMax = Math.max(10f, x + w - UiTheme.S3 - bw - UiTheme.S3 - textX);
                b.textEllipsized(name, textX, y + 4f, nameMax, TextRole.BODY, nameColor);
                b.textEllipsized(meta, textX, y + 5f + UiText.lineHeight(TextRole.BODY), Math.max(10f,
                        x + w - UiTheme.S3 - tgW - UiTheme.S3 - textX), TextRole.CAPTION, Ui.text(Tone.SECONDARY));
            }
            if (dirty) {
                // 只工坊主题用：颜色直接取 UiTheme，原版风主题落地时改问主题
                UiDecor.dot(b, textX - 3f, y + (compact ? h / 2f : 8f), 1.5f, UiTheme.AMBER);
            }
        }
        if (state.hovered() && LibraryQuery.hasProblem(s) && mx >= tx && mx < tx + thumb && my >= ty
                && my < ty + thumb) {
            screen.offerTooltip("problem:" + id, new SwTooltip(Names.t("library.has_problems"), problems(s), null));
        }
    }

    private static Component badgeText(RarityBadge b) {
        if (b.mode() == PlacementMode.FIXED) {
            return Names.t("library.badge.fixed");
        }
        if (b.mode() == PlacementMode.RINGS) {
            return Names.t("library.badge.rings", b.rings());
        }
        return Component.translatable(b.rarity().langKey());
    }

    private static void badgeAt(UiBatch b, Component text, RarityBadge badge, float x, float y) {
        if (badge.mode() == PlacementMode.GRID) {
            UiDecor.rarityBadge(b, text, x, y, badge.tier());
        } else {
            UiDecor.badgeNeutral(b, text, x, y);
        }
    }

    private void drawToggle(UiBatch b, String id, float x, float y, float w, float h, boolean on, boolean rowHover) {
        toggles.put(id, new float[] {x, y, w, h});
        Ui.paint(b, Part.TOGGLE, Variant.SECONDARY, PartState.NORMAL.withSelected(on), x, y, w, h);
    }

    @Nullable
    static Component problems(EntrySummary s) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean first = true;
        for (Problem p : problemLines(s)) {
            if (!first) {
                out.append("\n");
            }
            first = false;
            out.append("· ").append(p.text());
        }
        return first ? null : out;
    }

    /** severe：模板、文件坏了或缺方块（生成不了或会缺东西），列表里标红；别的标黄。 */
    record Problem(int bit, Component text, boolean severe) {
    }

    static java.util.List<Problem> problemLines(EntrySummary s) {
        int[] bits = {EntrySummary.TEMPLATE_MISSING, EntrySummary.TEMPLATE_BROKEN, EntrySummary.JSON_BROKEN,
                EntrySummary.NO_BIOME_MATCH, EntrySummary.NEWER_FORMAT, EntrySummary.TOO_BIG_NATURAL,
                EntrySummary.MISSING_BLOCKS, EntrySummary.HAS_WARNINGS, EntrySummary.NEW_IMPORT,
                EntrySummary.FIXED_STALE};
        String[] keys = {"structworkshop.status.template_missing", "structworkshop.status.template_broken",
                "structworkshop.status.json_broken", "structworkshop.status.no_biome_match",
                "structworkshop.status.newer_format", "structworkshop.status.too_big_natural",
                "structworkshop.library.status.missing_blocks", "structworkshop.library.status.has_warnings",
                "structworkshop.status.new_import", "structworkshop.library.status.fixed_stale"};
        int severe = EntrySummary.TEMPLATE_MISSING | EntrySummary.TEMPLATE_BROKEN | EntrySummary.JSON_BROKEN
                | EntrySummary.MISSING_BLOCKS;
        java.util.List<Problem> out = new java.util.ArrayList<>();
        for (int i = 0; i < bits.length; i++) {
            if ((s.flags() & bits[i]) != 0) {
                out.add(new Problem(bits[i], Component.translatable(keys[i], "?"), (bits[i] & severe) != 0));
            }
        }
        return out;
    }
}
