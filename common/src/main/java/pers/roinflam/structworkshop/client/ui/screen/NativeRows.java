package pers.roinflam.structworkshop.client.ui.screen;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.SwList;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwTooltip;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiDecor;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState.Key;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementPaint;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSkin;
import pers.roinflam.structworkshop.client.ui.theme.BookChrome;
import pers.roinflam.structworkshop.client.ui.theme.BookSkin;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.data.PlacementMode;

/**
 * 「游戏内结构」列表的行（17.10）：行高和画法照各主题「我的结构」的行，内容换成结构 ID 的路径、
 * 所在结构集和实际间距、稀有度、在世界中生成的开关。键是 {@link NativeQuery#structureKey}、
 * {@link NativeQuery#orphanKey} 或顶上那一行 {@link NativeQuery#GLOBAL_ROW}。
 */
final class NativeRows implements SwList.RowRenderer<String> {
    private final NativeClientState st = NativeClientState.get();
    private final SwScreen screen;
    /** 列表里现在显示的键（进度主题画树线要知道首尾）。 */
    private final Supplier<List<String>> visible;
    private final Map<String, float[]> toggles = new HashMap<>();

    NativeRows(SwScreen screen, Supplier<List<String>> visible) {
        this.screen = screen;
        this.visible = visible;
    }

    private static boolean adv() {
        return Ui.skin() instanceof AdvancementSkin;
    }

    private static boolean book() {
        return Ui.skin() instanceof BookSkin;
    }

    @Override
    public float height(String item, boolean compact) {
        if (Ui.skin().buttonRows()) {
            return ClassicRows.ROW_H;
        }
        if (adv()) {
            return AdvancementPaint.STRUCT_ROW_H + 3f;
        }
        if (book()) {
            return BookRows.ROW_H;
        }
        return compact ? 22f : 32f;
    }

    @Override
    public float rowGap() {
        return Ui.skin().buttonRows() || book() ? 0f : SwList.RowRenderer.super.rowGap();
    }

    @Override
    public boolean paintsOwnRows() {
        return adv();
    }

    boolean overToggle(String key, double mx, double my) {
        float[] r = toggles.get(key);
        return r != null && mx >= r[0] - 2 && mx < r[0] + r[2] + 2 && my >= r[1] - 2 && my < r[1] + r[3] + 2;
    }

    /** 一行要写的东西，四套画法共用。 */
    private record Info(Component name, Component meta, @Nullable Component badge, int tier, boolean on,
                        boolean modified, boolean toggle, UiIcon icon, @Nullable Component tip) {
    }

    @Nullable
    private Info info(String key) {
        if (NativeQuery.GLOBAL_ROW.equals(key)) {
            float k = st.global().scale();
            NativeQuery.Totals t = NativeQuery.totals(st.structures(), st.sets());
            Component meta = Names.t("native.row.global_meta", scaleText(k), t.modifiedStructures());
            boolean mod = Math.abs(k - 1f) > 1e-4f || t.modifiedStructures() > 0 || t.modifiedSets() > 0;
            return new Info(Names.t("native.global"), meta, null, -1, true, mod, false, UiIcon.SLIDERS, null);
        }
        if (NativeQuery.isOrphanKey(key)) {
            OrphanInfo o = orphan(key);
            if (o == null) {
                return null;
            }
            Component meta = Names.t("native.row.orphan_meta", Names.t("native.kind." + o.kind().name()
                    .toLowerCase(Locale.ROOT)));
            return new Info(Component.literal(o.id().getPath()), meta, null, -1, false, true, false, UiIcon.WARNING,
                    Component.literal(o.id().toString()));
        }
        ResourceLocation id = NativeQuery.structureOf(key);
        NativeStructureSummary s = id == null ? null : st.structure(id);
        if (s == null) {
            return null;
        }
        NativeQuery.Context ctx = st.context();
        NativeQuery.SpreadInfo sp = NativeQuery.spread(s, ctx);
        MutableComponent meta = spreadText(sp);
        if (!s.replacedBy().isEmpty()) {
            EntrySummary by = LibraryClientState.get().summary(s.replacedBy());
            String n = by == null || by.name().isEmpty() ? s.replacedBy() : by.name();
            meta = meta.append(" → ").append(n);
        }
        Component badge = null;
        int tier = -1;
        if (sp.set() != null && NativeQuery.gridSpread(sp.kind())) {
            RarityBadge rb = RarityBadge.of(PlacementMode.GRID, sp.set().effSpacing(), sp.set().frequency(), 0);
            tier = rb.tier();
            badge = Component.translatable(rb.rarity().langKey());
        } else if (sp.kind() == PlacementKind.RINGS && sp.set() != null) {
            badge = Names.t("native.badge.rings");
        }
        boolean mod = NativeQuery.modified(s, ctx) || dirty(s);
        return new Info(Component.literal(s.id().getPath()), meta, badge, tier, s.enabled(), mod, true,
                icon(s.klass()), Component.literal(s.id().toString()));
    }

    private boolean dirty(NativeStructureSummary s) {
        var d = st.draft(new Key(NativeKind.STRUCTURE, s.id()));
        if (d != null && d.dirty()) {
            return true;
        }
        if (!s.sets().isEmpty()) {
            var ds = st.draft(new Key(NativeKind.SET, s.sets().get(0)));
            return ds != null && ds.dirty();
        }
        return false;
    }

    @Nullable
    private OrphanInfo orphan(String key) {
        for (OrphanInfo o : st.orphans()) {
            if (NativeQuery.orphanKey(o).equals(key)) {
                return o;
            }
        }
        return null;
    }

    static UiIcon icon(ContentClass k) {
        return switch (k) {
            case JIGSAW -> UiIcon.GRID;
            case TEMPLATE -> UiIcon.CHEST;
            case CODE -> UiIcon.SPARKLE;
        };
    }

    static String scaleText(float k) {
        return String.format(Locale.ROOT, "%.2f", k);
    }

    /** 第二行：「villages · 34 / 8」；环形、其它摆放写种类；不在任何集里写「不自然生成」。 */
    static MutableComponent spreadText(NativeQuery.SpreadInfo sp) {
        NativeSetSummary set = sp.set();
        if (set == null) {
            return Names.t("native.row.no_set");
        }
        String path = set.id().getPath();
        return switch (sp.kind()) {
            case RANDOM_SPREAD, RANDOM_SPREAD_OWN -> Names.t("native.row.grid", path, set.effSpacing(),
                    set.effSeparation());
            case RINGS -> Names.t("native.row.rings", path);
            case OTHER -> Names.t("native.row.other", path, set.placementType().getPath());
        };
    }

    @Override
    public void render(GuiGraphics g, String key, float x, float y, float w, float h, SwList.RowState state,
                       float mx, float my) {
        Info in = info(key);
        if (in == null) {
            return;
        }
        if (Ui.skin().buttonRows()) {
            classic(g, key, in, x, y, w, state, mx, my);
        } else if (adv()) {
            advancement(g, key, in, x, y, w, h, state, mx, my);
        } else if (book()) {
            bookRow(g, key, in, x, y, w, state, mx, my);
        } else {
            workshop(g, key, in, x, y, w, h, state);
        }
        if (state.hovered() && in.tip() != null && mx < x + w * 0.6f) {
            screen.offerTooltip("native:" + key, SwTooltip.of(in.tip()));
        }
    }

    private void workshop(GuiGraphics g, String key, Info in, float x, float y, float w, float h,
                          SwList.RowState state) {
        boolean compact = state.compact();
        float thumb = compact ? 16f : 24f;
        float tx = x + UiTheme.S3;
        float ty = y + (float) Math.floor((h - thumb) / 2f);
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.SLOT, PartState.NORMAL, tx, ty, thumb, thumb);
            float is = UiTheme.ICON;
            b.icon(in.icon(), tx + (float) Math.floor((thumb - is) / 2f), ty + (float) Math.floor((thumb - is) / 2f),
                    is, Ui.text(in.on() ? Tone.SECONDARY : Tone.DISABLED));
            float textX = tx + thumb + UiTheme.S4;
            float right = x + w - UiTheme.S3;
            float bw = in.badge() == null ? 0f : UiDecor.badgeWidth(in.badge());
            float by = compact ? y + (h - UiDecor.badgeHeight()) / 2f : y + 3f;
            float tgW = 16f;
            float tgH = 9f;
            if (compact) {
                if (in.toggle()) {
                    float tgx = right - tgW;
                    toggle(b, key, tgx, y + (float) Math.floor((h - tgH) / 2f), tgW, tgH, in.on());
                    right = tgx - UiTheme.S2;
                }
                if (in.badge() != null) {
                    badge(b, in, right - bw, by);
                    right -= bw + UiTheme.S2;
                }
            } else {
                if (in.badge() != null) {
                    badge(b, in, right - bw, by);
                }
                if (in.toggle()) {
                    toggle(b, key, right - tgW, y + h - tgH - 4f, tgW, tgH, in.on());
                }
            }
            int nameColor = Ui.text(in.on() ? Tone.PRIMARY : Tone.SECONDARY);
            float nameMax;
            if (compact) {
                nameMax = Math.max(10f, right - textX);
                float nw = b.textEllipsized(in.name(), textX, UiText.centerY(y, h, TextRole.BODY), nameMax,
                        TextRole.BODY, nameColor);
                modDot(b, in, textX + nw + 4f, y + h / 2f);
                float ms = textX + nw + UiTheme.S3 + 6f;
                if (right - ms > 24f) {
                    b.textEllipsized(in.meta(), ms, UiText.centerY(y, h, TextRole.CAPTION), right - ms,
                            TextRole.CAPTION, Ui.text(Tone.HINT));
                }
            } else {
                nameMax = Math.max(10f, x + w - UiTheme.S3 - bw - UiTheme.S3 - textX - 8f);
                float nw = b.textEllipsized(in.name(), textX, y + 4f, nameMax, TextRole.BODY, nameColor);
                modDot(b, in, textX + nw + 4f, y + 8f);
                float metaRight = x + w - UiTheme.S3 - (in.toggle() ? tgW + UiTheme.S3 : 0f);
                b.textEllipsized(in.meta(), textX, y + 5f + UiText.lineHeight(TextRole.BODY), Math.max(10f,
                        metaRight - textX), TextRole.CAPTION, Ui.text(Tone.SECONDARY));
            }
        }
    }

    private static void modDot(UiBatch b, Info in, float x, float cy) {
        if (in.modified()) {
            UiDecor.dot(b, x, cy, 1.5f, Ui.palette().issueWarn());
        }
    }

    private static void badge(UiBatch b, Info in, float x, float y) {
        if (in.tier() >= 0) {
            UiDecor.rarityBadge(b, in.badge(), x, y, in.tier());
        } else {
            UiDecor.badgeNeutral(b, in.badge(), x, y);
        }
    }

    private void toggle(UiBatch b, String key, float x, float y, float w, float h, boolean on) {
        toggles.put(key, new float[] {x, y, w, h});
        Ui.paint(b, Part.TOGGLE, Variant.SECONDARY, PartState.NORMAL.withSelected(on), x, y, w, h);
    }

    /** 经典菜单：36 高，左边 32 见方的格子里画类别图标，三行字，右端 20 的复选框。 */
    private void classic(GuiGraphics g, String key, Info in, float fx, float fy, float fw, SwList.RowState state,
                         float mx, float my) {
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        int w = (int) Math.floor(fw);
        int check = 20;
        int cbx = x + w - 3 - check;
        int cby = y + 8;
        int textX = x + 38;
        int textR = in.toggle() ? cbx - 4 : x + w - 4;
        try (UiBatch b = UiBatch.begin(g)) {
            b.quad(x + 3, y + 3, x + 35, y + 35, 0xFF000000);
            b.quad(x + 4, y + 4, x + 34, y + 34, 0xFF262626);
            b.icon(in.icon(), x + 11, y + 11, 16f, Ui.text(in.on() ? Tone.SECONDARY : Tone.DISABLED));
            if (in.toggle()) {
                boolean over = state.hovered() && mx >= cbx && mx < cbx + check && my >= cby && my < cby + check;
                Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT, PartState.of(over, false, over ? 1f : 0f, 0f, false,
                        false, in.on()), cbx, cby, check, check);
                toggles.put(key, new float[] {cbx, cby, check, check});
            }
            int room = Math.max(10, textR - textX);
            b.textEllipsized(in.name(), textX, y + 4, room, TextRole.BODY, Ui.text(Tone.PRIMARY));
            if (in.modified()) {
                b.quad(textX - 3, y + 7, textX - 1, y + 9, Ui.palette().issueWarn());
            }
            b.textEllipsized(in.meta(), textX, y + 15, room, TextRole.BODY, Ui.text(Tone.SECONDARY));
            int cx = textX;
            if (in.badge() != null) {
                int color = in.tier() >= 0 ? Ui.palette().rarity(in.tier()) : Ui.text(Tone.SECONDARY);
                if (in.tier() >= 0) {
                    // 六根信号格，同「我的结构」的第三行
                    int base = y + 26 + 8;
                    for (int i = 0; i < 6; i++) {
                        b.quad(cx + i * 3, base - 3 - i, cx + i * 3 + 2, base, i <= in.tier() ? color : 0xFF404040);
                    }
                    cx += 6 * 3 - 1 + 4;
                }
                cx += (int) Math.ceil(b.textEllipsized(in.badge(), cx, y + 26, Math.max(0, textR - cx), TextRole.BODY,
                        color));
            }
            if (in.toggle() && !in.on() && textR - cx > 12) {
                Component off = Component.literal(in.badge() == null ? "" : " · ").append(Names.t("native.row.off"));
                b.textEllipsized(off, cx, y + 26, textR - cx, TextRole.BODY, Ui.text(Tone.DANGER));
            }
        }
    }

    /** 图册：26 高，左边方框管生成，类别图标在小格里，两行字，右边一枚稀有度印章。 */
    private void bookRow(GuiGraphics g, String key, Info in, float fx, float fy, float fw, SwList.RowState state,
                         float mx, float my) {
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        int w = (int) Math.floor(fw);
        int rightW = 40;
        int rx = x + w - 4 - rightW;
        boolean off = !in.on();
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.SLOT, PartState.NORMAL, x + 18, y + 3, 20, 20);
            b.icon(in.icon(), x + 23, y + 8, UiTheme.ICON, Ui.text(off ? Tone.DISABLED : Tone.SECONDARY));
            if (in.toggle()) {
                int bx = x + 4;
                int by = y + 8;
                boolean over = state.hovered() && mx >= bx && mx < bx + 11 && my >= by && my < by + 10;
                Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT, PartState.of(over, false, over ? 1f : 0f, 0f, false,
                        false, in.on()), bx, by, 11, 10);
                toggles.put(key, new float[] {bx, by, 11, 10});
            }
            int textX = x + 42;
            int room = Math.max(10, rx - 4 - textX);
            b.textEllipsized(in.name(), textX, y + 5, room, TextRole.BODY, Ui.text(off ? Tone.SECONDARY : Tone.PRIMARY));
            if (in.modified()) {
                b.quad(textX - 3, y + 8, textX - 1, y + 10, Ui.palette().issueWarn());
            }
            b.textEllipsized(in.meta(), textX, y + 17, room, TextRole.BODY, Ui.text(Tone.SECONDARY));
            if (in.badge() != null && in.tier() >= 0) {
                BookChrome.seal(b, in.tier(), off, rx, y + 3);
                b.textEllipsized(in.badge(), rx + 12, y + 4, rightW - 12, TextRole.BODY,
                        Ui.text(off ? Tone.SECONDARY : Tone.PRIMARY));
            } else if (in.badge() != null) {
                b.textEllipsized(in.badge(), rx, y + 4, rightW, TextRole.BODY, Ui.text(Tone.SECONDARY));
            }
        }
    }

    /** 进度主题：一行一枚进度条（同「我的结构」不展开说明的那一行），右端复选框管生成。 */
    private void advancement(GuiGraphics g, String key, Info in, float fx, float fy, float fw, float fh,
                             SwList.RowState state, float mx, float my) {
        float x = (float) Math.floor(fx);
        float y = (float) Math.floor(fy);
        float w = (float) Math.floor(fw);
        float rowH = Math.round(fh) - 3f;
        List<String> v = visible.get();
        boolean first = !v.isEmpty() && v.get(0).equals(key);
        boolean last = v.isEmpty() || v.get(v.size() - 1).equals(key);
        float lineTop = first ? y : y - 4f;
        float lineBottom = last ? 0f : y + Math.round(fh);
        try (UiBatch b = UiBatch.begin(g)) {
            AdvancementPaint.structureRow(b, x, y, w, rowH, state.hovered(), state.selected(), in.on(),
                    Math.max(0, in.tier()), lineTop, lineBottom);
        }
        float bx = x + AdvancementPaint.TREE_INDENT;
        float ty = y + 3f + (float) Math.floor((20f - 8f) / 2f);
        float check = 14f;
        float cbx = x + w - 3f - check;
        float cby = y + 3f + (float) Math.floor((20f - check) / 2f);
        try (UiBatch b = UiBatch.begin(g)) {
            b.icon(in.icon(), bx + 5f, y + 3f + 5f, UiTheme.ICON, Ui.text(in.on() ? Tone.SECONDARY : Tone.DISABLED));
            float right = x + w - 6f;
            if (in.toggle()) {
                boolean over = state.hovered() && mx >= cbx && mx < cbx + check && my >= cby && my < cby + check;
                Ui.paint(b, Part.CHECKBOX, Variant.DEFAULT, PartState.of(over, false, over ? 1f : 0f, 0f, false,
                        false, in.on()), cbx, cby, check, check);
                toggles.put(key, new float[] {cbx, cby, check, check});
                right = cbx - 6f;
            }
            float textL = bx + 32f;
            if (in.badge() != null) {
                float rw = UiText.width(in.badge(), TextRole.BODY);
                if (right - rw > textL + 40f) {
                    int c = in.tier() >= 0 ? Ui.palette().rarity(in.tier()) : Ui.text(Tone.SECONDARY);
                    b.text(in.badge(), (float) Math.floor(right - rw), ty, TextRole.BODY, pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(c));
                    right -= rw + 6f;
                }
            }
            float mw = UiText.width(in.meta(), TextRole.BODY);
            // 名字要整个放下才排集名，宁可不显示集名也不截名字
            float nw = UiText.width(in.name(), TextRole.BODY);
            if (w - AdvancementPaint.TREE_INDENT >= 250f && right - mw - 6f >= textL + nw) {
                b.text(in.meta(), (float) Math.floor(right - mw), ty, TextRole.BODY, Ui.style(Tone.SECONDARY,
                        Surface.BASE));
                right -= mw + 6f;
            }
            b.text(UiText.ellipsize(in.name(), Math.max(10f, right - textL), TextRole.BODY), textL, ty, TextRole.BODY,
                    Ui.style(Tone.PRIMARY, Surface.BASE));
            if (in.modified()) {
                b.quad(textL - 4f, ty + 3f, textL - 2f, ty + 5f, Ui.palette().issueWarn());
            }
        }
    }
}
