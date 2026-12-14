package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Bar;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Box;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Cell;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Frame26;
import pers.roinflam.structworkshop.client.ui.theme.AdvancementSprites.Tab;
import pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks;
import pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.Mask;

import java.util.HashMap;
import java.util.Map;

// 图集不可用时每块贴图换成同样配色的代码框；资源包换色没命中时悬停改画白外圈、按下改画蓝条。
// 坐标进来先吸附：左上 floor、宽高 round，贴图主题要求整数，九宫格的 1 像素边才不发虚
public final class AdvancementPaint {
    private static final ResourceLocation STONE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/advancements/backgrounds/stone.png");
    private static final SpriteRef STONE_REF = new SpriteRef(STONE, 16, 16, 0, 0, 16, 16);
    private static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF;
    private static final Map<Cell, NineSlice> NINES = new HashMap<>();
    private static final Map<String, ItemStack> ITEMS = new HashMap<>();

    private AdvancementPaint() {
    }

    private static NineSlice nine(Cell c, int l, int t, int r, int bt) {
        return NINES.computeIfAbsent(c, k -> new NineSlice(SkinTextures.ADVANCEMENT, AdvancementSprites.ATLAS_W,
                AdvancementSprites.ATLAS_H, c.x(), c.y(), c.w(), c.h(), l, t, r, bt, NineSlice.Fill.STRETCH,
                NineSlice.Fill.STRETCH, 0xFFFFFFFF));
    }

    private static void frame(UiBatch b, float x, float y, float w, float h, int outer, int edge, int fill) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        b.quad(x, y, x + w, y + h, outer);
        if (w > 2f && h > 2f) {
            b.quad(x + 1, y + 1, x + w - 1, y + h - 1, edge);
        }
        if (w > 4f && h > 4f) {
            b.quad(x + 2, y + 2, x + w - 2, y + h - 2, fill);
        }
    }

    private static void outline(UiBatch b, float x, float y, float w, float h, int c) {
        b.quad(x, y, x + w, y + 1, c);
        b.quad(x, y + h - 1, x + w, y + h, c);
        b.quad(x, y + 1, x + 1, y + h - 1, c);
        b.quad(x + w - 1, y + 1, x + w, y + h - 1, c);
    }

    private static boolean isHi(Bar k) {
        return k == Bar.GOLD_HI || k == Bar.BLUE_HI || k == Bar.DARK_HI || k == Bar.BTN_HI || k == Bar.RED_HI;
    }

    private static Bar base(Bar k) {
        return switch (k) {
            case GOLD_HI -> Bar.GOLD;
            case BLUE_HI -> Bar.BLUE;
            case DARK_HI -> Bar.DARK;
            case BTN_HI -> Bar.BTN;
            case RED_HI -> Bar.RED;
            default -> k;
        };
    }

    static void bar(UiBatch b, Bar k, float x, float y, float w, float h) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        if (SkinTextures.ready()) {
            if (isHi(k) && SkinTextures.hoverMissed()) {
                b.nineSlice(nine(base(k).cell(), 2, 2, 2, 2), x, y, w, h);
                outline(b, x, y, w, h, WHITE);
                return;
            }
            if ((k == Bar.BLUE_DOWN || k == Bar.GOLD_DOWN || k == Bar.RED_DOWN) && SkinTextures.pressMissed()) {
                k = Bar.BLUE;
            }
            b.nineSlice(nine(k.cell(), 2, 2, 2, 2), x, y, w, h);
            return;
        }
        int outer = isHi(k) ? WHITE : BLACK;
        switch (base(k)) {
            case GOLD -> frame(b, x, y, w, h, outer, 0xFFDBA213, 0xFFB98F2C);
            case GOLD_DOWN -> frame(b, x, y, w, h, outer, 0xFF493606, 0xFFB98F2C);
            case BLUE -> frame(b, x, y, w, h, outer, 0xFF0489C1, 0xFF036A96);
            case BLUE_DOWN -> frame(b, x, y, w, h, outer, 0xFF012E40, 0xFF036A96);
            case DARK -> frame(b, x, y, w, h, outer, 0xFF555555, 0xFF212121);
            case FOCUS -> frame(b, x, y, w, h, outer, WHITE, 0xFF212121);
            case OFF -> frame(b, x, y, w, h, outer, 0xFF3A3A3A, 0xFF262626);
            case BTN -> frame(b, x, y, w, h, outer, 0xFF707070, 0xFF2F2F2F);
            case RED -> frame(b, x, y, w, h, outer, 0xFFC43A3A, 0xFF8F1D1D);
            case RED_DOWN -> frame(b, x, y, w, h, outer, 0xFF3F0A0A, 0xFF8F1D1D);
            default -> frame(b, x, y, w, h, outer, 0xFF555555, 0xFF212121);
        }
    }

    static void box(UiBatch b, Box k, float x, float y, float w, float h) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        boolean hi = k == Box.GOLD_HI || k == Box.GRAY_HI;
        if (SkinTextures.ready()) {
            if (hi && SkinTextures.hoverMissed()) {
                b.nineSlice(nine((k == Box.GOLD_HI ? Box.GOLD : Box.GRAY).cell(), 2, 2, 2, 2), x, y, w, h);
                outline(b, x, y, w, h, WHITE);
                return;
            }
            b.nineSlice(nine(k.cell(), 2, 2, 2, 2), x, y, w, h);
            return;
        }
        int outer = hi ? WHITE : BLACK;
        switch (k) {
            case GOLD, GOLD_HI -> frame(b, x, y, w, h, outer, 0xFFDBA213, 0xFFAA7E0F);
            case GOLD_DOWN -> frame(b, x, y, w, h, outer, 0xFF493606, 0xFFAA7E0F);
            case GRAY, GRAY_HI -> frame(b, x, y, w, h, outer, WHITE, 0xFFC6C6C6);
            case GRAY_DOWN -> frame(b, x, y, w, h, outer, 0xFF555555, 0xFFB4B4B4);
            case OFF -> frame(b, x, y, w, h, 0xFF373737, 0xFFA8A8A8, 0xFF8B8B8B);
        }
    }

    public static final float STRUCT_ROW_H = 26f, TREE_INDENT = 20f;
    private static final float TREE_X = 12f;
    public static final float DETAILS_Y = 13f;

    public static void structureRow(UiBatch b, float x0, float y0, float w0, float rowH, boolean hov, boolean sel,
                                    boolean on, int tier, float lineTop, float lineBottom) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        float w = Math.round(w0);
        float cy = y + (float) Math.floor(STRUCT_ROW_H / 2f);
        float lt = (float) Math.floor(lineTop);
        float lb = Math.max(cy + 2f, (float) Math.floor(lineBottom));
        b.quad(x + TREE_X, lt, x + TREE_X + 3f, lb, BLACK);
        b.quad(x + TREE_X, cy - 1f, x + TREE_INDENT, cy + 2f, BLACK);
        b.quad(x + TREE_X + 1f, lt + 1f, x + TREE_X + 2f, lb == cy + 2f ? cy + 1f : lb, WHITE);
        b.quad(x + TREE_X + 1f, cy, x + TREE_INDENT, cy + 1f, WHITE);
        if (rowH > STRUCT_ROW_H) {
            bar(b, Bar.DARK, x + TREE_INDENT, y + DETAILS_Y, w - TREE_INDENT, Math.round(rowH) - DETAILS_Y);
        }
        Bar k = sel ? (hov ? Bar.BLUE_HI : Bar.BLUE) : hov ? Bar.DARK_HI : Bar.DARK;
        bar(b, k, x + TREE_INDENT, y + 3f, w - TREE_INDENT, 20f);
        int shape = Math.max(0, Math.min(2, tier / 2));
        Frame26 f = switch (shape) {
            case 0 -> on ? (hov ? Frame26.TASK_GOLD_HI : Frame26.TASK_GOLD) : hov ? Frame26.TASK_GRAY_HI : Frame26.TASK_GRAY;
            case 1 -> on ? (hov ? Frame26.GOAL_GOLD_HI : Frame26.GOAL_GOLD) : hov ? Frame26.GOAL_GRAY_HI : Frame26.GOAL_GRAY;
            default -> on ? (hov ? Frame26.CHAL_GOLD_HI : Frame26.CHAL_GOLD) : hov ? Frame26.CHAL_GRAY_HI : Frame26.CHAL_GRAY;
        };
        frame26(b, f, x + TREE_INDENT, y);
    }

    public static void pickRow(UiBatch b, float x0, float y0, float w0, boolean picked, boolean hov, boolean current,
                               String itemId, net.minecraft.network.chat.Component name, float nameW,
                               net.minecraft.network.chat.Component desc,
                               @javax.annotation.Nullable net.minecraft.network.chat.Component tag) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        float w = Math.round(w0);
        bar(b, picked ? (hov ? Bar.BLUE_HI : Bar.BLUE) : hov ? Bar.DARK_HI : Bar.DARK, x, y + 3f, w, 20f);
        frame26(b, current ? (hov ? Frame26.GOAL_GOLD_HI : Frame26.GOAL_GOLD) : hov ? Frame26.GOAL_GRAY_HI
                : Frame26.GOAL_GRAY, x, y);
        ItemStack s = ITEMS.computeIfAbsent("id:" + itemId, k -> {
            ResourceLocation rl = ResourceLocation.tryParse(itemId);
            return rl == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(rl));
        });
        b.item(s, x + 5f, y + 5f);
        float ty = y + 9f;
        float right = x + w - 6f;
        if (picked) {
            Mask t = AdvancementMasks.TICK_S;
            t.paint(b, right - t.w(), y + 3f + (float) Math.floor((20f - t.h()) / 2f));
            right -= t.w() + 6f;
        }
        var kit = pers.roinflam.structworkshop.client.ui.kit.TextRole.BODY;
        if (tag != null) {
            float tw = pers.roinflam.structworkshop.client.ui.kit.UiText.width(tag, kit);
            b.text(tag, (float) Math.floor(right - tw), ty, kit, Ui.style(Tone.SUCCESS, Surface.BASE));
            right -= tw + 6f;
        }
        float nx = x + 32f;
        b.textEllipsized(name, nx, ty, Math.min(nameW, right - nx), kit, Ui.text(Tone.PRIMARY, Surface.BASE));
        float dx = nx + nameW + 8f;
        if (right - dx > 8f) {
            b.textEllipsized(desc, dx, ty, right - dx, kit, Ui.text(Tone.SECONDARY, Surface.BASE));
        }
    }

    public static void titleRow(UiBatch b, float x0, float y0, float w0, boolean on, int tier) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        bar(b, Bar.DARK, x, y + 3f, Math.round(w0), 20f);
        int shape = Math.max(0, Math.min(2, tier / 2));
        Frame26 f = switch (shape) {
            case 0 -> on ? Frame26.TASK_GOLD : Frame26.TASK_GRAY;
            case 1 -> on ? Frame26.GOAL_GOLD : Frame26.GOAL_GRAY;
            default -> on ? Frame26.CHAL_GOLD : Frame26.CHAL_GRAY;
        };
        frame26(b, f, x, y);
    }

    public static String rootIcon() {
        return AdvancementTabs.rootIcon;
    }

    @javax.annotation.Nullable
    public static net.minecraft.network.chat.Component rootName() {
        return AdvancementTabs.rootName;
    }

    public static int rootPicks() {
        return AdvancementTabs.rootPicks;
    }

    public static void rootRow(UiBatch b, float x0, float y0, float w0, @javax.annotation.Nullable String icon) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        bar(b, Bar.DARK, x, y + 3f, Math.round(w0), 20f);
        frame26(b, Frame26.GOAL_GOLD, x, y);
        item(b, icon, x + 5f, y + 5f);
    }

    public static float issue(UiBatch b, boolean missing, float x, float y) {
        Mask m = missing ? AdvancementMasks.MISSING : AdvancementMasks.BANG;
        m.paint(b, (float) Math.floor(x), (float) Math.floor(y));
        return m.w();
    }

    public static float issueWidth(boolean missing) {
        return (missing ? AdvancementMasks.MISSING : AdvancementMasks.BANG).w();
    }

    public static void tag(UiBatch b, float x, float y, float w) {
        bar(b, Bar.GOLD, (float) Math.floor(x), (float) Math.floor(y), Math.round(w), 14f);
    }

    public static void item(UiBatch b, @javax.annotation.Nullable String key, float x, float y) {
        ItemStack s = key == null ? ItemStack.EMPTY : ITEMS.computeIfAbsent(key, k -> {
            String id = AdvancementSkin.ITEM_ICONS.get(k);
            ResourceLocation rl = id == null ? null : ResourceLocation.tryParse(id);
            return rl == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(rl));
        });
        b.item(s, x, y);
    }

    static boolean icon(UiBatch b, pers.roinflam.structworkshop.client.ui.kit.UiIcon icon, float x, float y,
                        float size) {
        String key = switch (icon) {
            case FILTER -> "filter";
            case LOCATE -> "locate";
            case ROTATE -> "preview.rotate";
            case ORTHO -> "preview.view";
            case SLICE -> "preview.layers";
            case GROUND -> "preview.ground";
            case GRID -> "preview.grid";
            case EXPAND -> "preview.fullscreen";
            case SUCCESS -> size >= 16f ? "toast.saved" : null;
            case ERROR -> size >= 16f ? "toast.deleted" : null;
            case INFO -> size >= 16f ? "toast.category" : null;
            case WARNING -> size >= 16f ? "toast.denied" : null;
            default -> null;
        };
        float cx = x + size / 2f;
        float cy = y + size / 2f;
        if (key != null) {
            item(b, key, (float) Math.floor(cx - 8f), (float) Math.floor(cy - 8f));
            return true;
        }
        Mask m = size < 10f ? null : switch (icon) {
            case CLOSE -> AdvancementMasks.CLOSE;
            case MORE -> AdvancementMasks.MORE;
            case DICE -> AdvancementMasks.DICE;
            default -> null;
        };
        if (m == null) {
            return false;
        }
        m.paint(b, (float) Math.floor(cx - m.w() / 2f), (float) Math.floor(cy - m.h() / 2f));
        return true;
    }

    static void rarityStep(UiBatch b, int i, PartState st, float x0, float y0) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        boolean on = st.selected();
        boolean hov = st.hovered() && !st.disabled();
        Frame26 f = switch (Math.max(0, Math.min(2, i / 2))) {
            case 0 -> on ? (hov ? Frame26.TASK_GOLD_HI : Frame26.TASK_GOLD) : hov ? Frame26.TASK_GRAY_HI : Frame26.TASK_GRAY;
            case 1 -> on ? (hov ? Frame26.GOAL_GOLD_HI : Frame26.GOAL_GOLD) : hov ? Frame26.GOAL_GRAY_HI : Frame26.GOAL_GRAY;
            default -> on ? (hov ? Frame26.CHAL_GOLD_HI : Frame26.CHAL_GOLD) : hov ? Frame26.CHAL_GRAY_HI : Frame26.CHAL_GRAY;
        };
        frame26(b, f, x, y);
        item(b, "rarity." + i, x + 5f, y + 5f);
    }

    public static void dropdownCaret(UiBatch b, float x, float y, float w, float h, boolean open) {
        float tx = (float) Math.floor(x + w - 14f);
        float ty = (float) Math.floor(y + (h - 8f) / 2f) + 2f;
        (open ? AdvancementMasks.UP : AdvancementMasks.DOWN).paint(b, tx, ty);
    }

    public static void collapseGlyph(UiBatch b, float x, float y, float w, float h, boolean collapse) {
        center(b, collapse ? AdvancementMasks.UP : AdvancementMasks.DOWN, (float) Math.floor(x), (float) Math.floor(y),
                Math.round(w), Math.round(h));
    }

    public static boolean menuIcon(UiBatch b, @javax.annotation.Nullable pers.roinflam.structworkshop.client.ui.kit.UiIcon icon,
                                   boolean danger, float x, float y) {
        if (icon == null) {
            return false;
        }
        String key = switch (icon) {
            case TRASH -> danger ? "detail.delete" : "menu.trash";
            case IMPORT -> "menu.import";
            case REFRESH -> "menu.reload";
            case SPARKLE -> "menu.theme";
            case SLIDERS -> "menu.mode";
            case EDIT -> "detail.rename";
            case COPY -> "detail.duplicate";
            case TAG -> "detail.changeId";
            case FOLDER -> "detail.move";
            case EXPORT -> "detail.export";
            case FILTER -> "filter";
            case WAND -> "detail.update";
            default -> null;
        };
        if (key == null) {
            return false;
        }
        item(b, key, x, y);
        return true;
    }

    static void tab(UiBatch b, Tab k, float x, float y, float w, float h) {
        if (SkinTextures.ready()) {
            NineSlice n = switch (k) {
                case L_UN, L_HI -> nine(k.cell(), 3, 3, 1, 3);
                case L_SEL -> nine(k.cell(), 3, 3, 4, 3);
                case R_UN, R_HI -> nine(k.cell(), 1, 3, 3, 3);
                case R_SEL -> nine(k.cell(), 4, 3, 3, 3);
            };
            b.nineSlice(n, x, y, w, h);
            return;
        }
        int fill = k == Tab.L_SEL || k == Tab.R_SEL ? 0xFFC6C6C6 : k == Tab.L_HI || k == Tab.R_HI ? 0xFF9D9D9D
                : 0xFF8B8B8B;
        frame(b, x, y, w, h, BLACK, WHITE, fill);
    }

    private static void frame26(UiBatch b, Frame26 k, float x, float y) {
        if (SkinTextures.ready()) {
            Cell c = k.cell();
            b.sprite(new SpriteRef(SkinTextures.ADVANCEMENT, AdvancementSprites.ATLAS_W, AdvancementSprites.ATLAS_H,
                    c.x(), c.y(), c.w(), c.h()), x, y, 26f, 26f, 0xFFFFFFFF);
            return;
        }
        boolean gold = k.name().contains("GOLD");
        box(b, gold ? Box.GOLD : Box.GRAY, x + 1, y + 1, 24f, 24f);
    }

    private static void win(UiBatch b, float x, float y, float w, float h) {
        if (SkinTextures.ready()) {
            b.nineSlice(nine(AdvancementSprites.WIN, 3, 3, 3, 3), x, y, w, h);
        } else {
            b.quad(x, y, x + w, y + h, BLACK);
            b.quad(x + 1, y + 1, x + w - 1, y + h - 1, WHITE);
            b.quad(x + 2, y + 2, x + w - 1, y + h - 1, 0xFF555555);
            b.quad(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFC6C6C6);
        }
    }

    private static final Map<String, SpriteRef> BACKGROUNDS = new HashMap<>();

    private static SpriteRef background(String name) {
        return BACKGROUNDS.computeIfAbsent(name, n -> new SpriteRef(
                ResourceLocation.fromNamespaceAndPath("minecraft", "textures/gui/advancements/backgrounds/" + n + ".png"), 16, 16, 0, 0,
                16, 16));
    }

    static void well(UiBatch b, float x, float y, float w, float h) {
        well(b, STONE_REF, x, y, w, h);
    }

    static void well(UiBatch b, SpriteRef bg, float x, float y, float w, float h) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        b.tile(bg, x, y, w, h, NineSlice.Fill.TILE, x, y);
        if (SkinTextures.ready()) {
            b.nineSlice(nine(AdvancementSprites.WELL, 6, 6, 6, 6), x, y, w, h);
        } else {
            b.quad(x, y, x + w, y + 1, 0xFF373737);
            b.quad(x, y + 1, x + 1, y + h, 0xFF373737);
            b.quad(x + 1, y + h - 1, x + w, y + h, WHITE);
            b.quad(x + w - 1, y + 1, x + w, y + h - 1, WHITE);
        }
    }

    private static void center(UiBatch b, Mask m, float x, float y, float w, float h) {
        m.paint(b, x + (float) Math.floor((w - m.w()) / 2f), y + (float) Math.floor((h - m.h()) / 2f));
    }

    private static Bar button(Variant v, PartState st) {
        boolean primary = v == Variant.PRIMARY;
        boolean danger = v == Variant.DANGER;
        return switch (st.look()) {
            case DISABLED -> Bar.OFF;
            case PRESSED -> primary ? Bar.GOLD_DOWN : danger ? Bar.RED_DOWN : Bar.BLUE_DOWN;
            case HOVER -> primary ? Bar.GOLD_HI : danger ? Bar.RED_HI : st.selected() ? Bar.BLUE_HI : Bar.BTN_HI;
            case NORMAL -> primary ? Bar.GOLD : danger ? Bar.RED : st.selected() ? Bar.BLUE : Bar.BTN;
        };
    }

    private static Box iconBox(PartState st) {
        return switch (st.look()) {
            case DISABLED -> Box.OFF;
            case PRESSED -> st.selected() ? Box.GOLD_DOWN : Box.GRAY_DOWN;
            case HOVER -> st.selected() ? Box.GOLD_HI : Box.GRAY_HI;
            case NORMAL -> st.selected() ? Box.GOLD : Box.GRAY;
        };
    }

    private static Bar dark(PartState st) {
        if (st.disabled()) {
            return Bar.OFF;
        }
        if (st.selected() || st.multi()) {
            return st.hovered() ? Bar.BLUE_HI : Bar.BLUE;
        }
        return st.hovered() ? Bar.DARK_HI : Bar.DARK;
    }

    static void paint(UiBatch b, Part part, Variant v, PartState st, float x0, float y0, float w0, float h0) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        float w = Math.round(w0);
        float h = Math.round(h0);
        switch (part) {
            case SCREEN_BG -> gradient(b, x, y, w, h, v == Variant.SECONDARY ? 1f : 0f, 1f);
            case SCRIM -> gradient(b, x, y, w, h, 0f, st.selectT());
            case WINDOW -> {
                win(b, x, y, w, h);
                Rect wl = AdvancementLayout.well(new Rect(x, y, w, h));
                well(b, background(AdvancementTabs.takeBackground()), wl.x(), wl.y(), wl.w(), wl.h());
            }
            case DIALOG -> win(b, x, y, w, h);
            case DIALOG_HEADER -> {
                // 凹槽放在 header（AdvancementDialog）里：方块背景加内阴影
                well(b, x, y, w, h);
                if (!st.inactive()) {
                    float in = st.selected() ? AdvancementDialog.WELL_PAD : 3f;
                    bar(b, Bar.DARK, x + in, y + in, w - 2 * in, h - 2 * in);
                }
            }
            case BUTTON, DROPDOWN -> {
                if (part == Part.BUTTON && st.selected() && w == h) {
                    box(b, iconBox(st), x, y, w, h);
                    return;
                }
                Bar k = part == Part.DROPDOWN && st.open() && !st.disabled() ? Bar.BTN_HI : button(v, st);
                bar(b, k, x, y, w, h);
                if (st.error()) {
                    outline(b, x, y, w, h, AdvancementSkin.RED);
                }
            }
            case ICON_BUTTON, ROW_ACTION -> box(b, iconBox(st), x, y, w, h);
            case SLOT -> box(b, st.selected() ? Box.GOLD : st.hovered() ? Box.GRAY_HI : Box.GRAY, x, y, w, h);
            case INPUT -> {
                Bar k = st.disabled() ? Bar.OFF : st.focused() ? Bar.FOCUS : st.hovered() ? Bar.DARK_HI : Bar.DARK;
                bar(b, k, x, y, w, h);
                if (st.error()) {
                    outline(b, x, y, w, h, AdvancementSkin.RED);
                }
            }
            case POPUP -> bar(b, Bar.DARK, x, y, w, h);
            case POPUP_ITEM -> bar(b, v == Variant.DANGER ? Bar.RED : Bar.BLUE, x, y, w, h);
            // 结构列表的行由行渲染器自己画进度树那一套（structureRow），列表不会为它们调到这里
            case LIST_ROW -> {
                bar(b, dark(st), x, y, w, h);
                if (h >= 26f) {
                    Frame26 f = st.inactive() ? (st.hovered() ? Frame26.TASK_GRAY_HI : Frame26.TASK_GRAY)
                            : (st.hovered() ? Frame26.TASK_GOLD_HI : Frame26.TASK_GOLD);
                    frame26(b, f, x, y + (float) Math.floor((h - 26f) / 2f));
                }
            }
            case CATEGORY_ROW -> tab(b, st.selected() ? Tab.L_SEL : st.hovered() ? Tab.L_HI : Tab.L_UN, x, y, w, h);
            case CHECKBOX, TOGGLE, RADIO -> check(b, part, v, st, x, y, w, h);
            case SEGMENT_TRACK -> bar(b, Bar.BTN, x, y, w, h);
            case SEGMENT -> bar(b, st.disabled() ? Bar.OFF : st.pressed() ? Bar.BLUE_DOWN
                    : st.selected() ? Bar.BLUE : st.hovered() ? Bar.BTN_HI : Bar.BTN, x, y, w, h);
            case CHIP -> bar(b, v == Variant.GHOST ? (st.hovered() ? Bar.BTN_HI : Bar.BTN)
                    : st.excluded() ? Bar.OFF : dark(st), x, y, w, h);
            case SLIDER_TRACK, VALUE_BUBBLE, PREVIEW_FRAME, APPLY_BAR -> bar(b, Bar.DARK, x, y, w, h);
            case SLIDER_FILL -> fill(b, v, st, x, y, w, h);
            case SLIDER_HANDLE -> {
                float cx = x + (float) Math.floor(w / 2f);
                Box k = st.disabled() ? Box.OFF : st.pressed() ? Box.GOLD_DOWN : st.hovered() ? Box.GOLD_HI : Box.GOLD;
                box(b, k, cx - 4f, y, 8f, h);
            }
            case STEP_NODE -> box(b, st.selected() ? Box.GOLD : Box.GRAY, x, y, w, h);
            case SCROLL_TRACK -> b.quad(x, y, x + w, y + h, BLACK);
            case SCROLL_THUMB -> box(b, st.pressed() ? Box.GRAY_DOWN : st.hovered() ? Box.GRAY_HI : Box.GRAY,
                    x, y, w, h);
            case SECTION_HEADER -> {
                boolean danger = v == Variant.DANGER || v == Variant.DANGER_GHOST;
                bar(b, danger ? (st.hovered() ? Bar.RED_HI : Bar.RED) : (st.hovered() ? Bar.BLUE_HI : Bar.BLUE),
                        x, y, w, h);
            }
            case SECTION_BODY -> {
                bar(b, v == Variant.GHOST ? Bar.BTN : Bar.DARK, x, y, w, h);
                if (st.tint() != 0) {
                    outline(b, x, y, w, h, st.tint() | 0xFF000000);
                }
            }
            case DANGER_ZONE -> {
                bar(b, Bar.DARK, x, y, w, h);
                b.quad(x + 2, y + 2, x + w - 2, y + 4, 0xFFC43A3A);
            }
            case NOTICE -> {
                bar(b, Bar.DARK, x, y, w, h);
                int c = switch (v) {
                    case WARNING -> AdvancementSkin.YELLOW;
                    case DANGER, DANGER_GHOST -> AdvancementSkin.RED;
                    case SUCCESS -> 0xFFDBA213;
                    default -> 0xFF0489C1;
                };
                b.quad(x + 2, y + 2, x + 4, y + h - 2, c);
            }
            case TAB_STRIP -> b.quad(x, y + h - 1, x + w, y + h, 0xFF555555);
            case TAB_INDICATOR -> b.quad(x, y, x + w, y + h, 0xFF0489C1);
            case TOOLTIP -> tooltip(b, x, y, w, h);
            case TOAST -> {
                if (SkinTextures.toastReady()) {
                    b.nineSlice(nine(AdvancementSprites.TOAST, 4, 4, 4, 4), x, y, w, h);
                } else {
                    frame(b, x, y, w, h, BLACK, 0xFF555555, 0xFF212121);
                }
            }
            default -> {
            }
        }
    }

    private static void check(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        boolean on = part == Part.TOGGLE ? st.selected() || st.selectT() >= 0.5f : st.selected();
        if (part == Part.CHECKBOX && (v == Variant.SECONDARY || v == Variant.GHOST)) {
            Bar k = st.disabled() || st.excluded() ? Bar.OFF : on ? (st.hovered() ? Bar.BLUE_HI : Bar.BLUE)
                    : st.hovered() ? Bar.BTN_HI : Bar.BTN;
            bar(b, k, x, y, w, h);
            return;
        }
        Box k;
        if (st.disabled() || st.excluded()) {
            k = Box.OFF;
        } else if (st.pressed()) {
            k = on ? Box.GOLD_DOWN : Box.GRAY_DOWN;
        } else if (st.hovered()) {
            k = on ? Box.GOLD_HI : Box.GRAY_HI;
        } else {
            k = on ? Box.GOLD : Box.GRAY;
        }
        box(b, k, x, y, w, h);
        if (st.excluded()) {
            center(b, AdvancementMasks.CROSS, x, y, w, h);
        } else if (on) {
            center(b, w >= 14f && part != Part.RADIO ? AdvancementMasks.TICK : AdvancementMasks.TICK_S, x, y, w, h);
        }
    }

    private static void fill(UiBatch b, Variant v, PartState st, float x, float y, float w, float h) {
        float x0 = x + 2;
        float x1 = v == Variant.SECONDARY ? x + w - 2 : x0 + Math.round((w - 4) * Math.max(0f, Math.min(1f, st.selectT())));
        float y0 = y + 2;
        float y1 = y + h - 2;
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        b.quad(x0, y0, x1, y1, 0xFF0F5F7C);
        b.quad(x0, y0, x1, y0 + 1, 0xFF1D8FB8);
        b.quad(x0, y1 - 1, x1, y1, 0xFF08384A);
    }

    private static void gradient(UiBatch b, float x, float y, float w, float h, float opaque, float k) {
        int ta = opaque > 0f ? 0xFF : Math.round(0xC0 * k);
        int ba = opaque > 0f ? 0xFF : Math.round(0xD0 * k);
        int top = ta << 24 | 0x101010;
        int bot = ba << 24 | 0x101010;
        b.tri(x, y, top, x, y + h, bot, x + w, y + h, bot);
        b.tri(x, y, top, x + w, y + h, bot, x + w, y, top);
    }

    private static void tooltip(UiBatch b, float x, float y, float w, float h) {
        int bg = 0xF0100010;
        b.quad(x + 1, y, x + w - 1, y + h, bg);
        b.quad(x, y + 1, x + 1, y + h - 1, bg);
        b.quad(x + w - 1, y + 1, x + w, y + h - 1, bg);
        int top = 0x505000FF;
        int bot = 0x5028007F;
        b.quad(x + 1, y + 1, x + w - 1, y + 2, top);
        b.quad(x + 1, y + h - 2, x + w - 1, y + h - 1, bot);
        b.tri(x + 1, y + 2, top, x + 1, y + h - 2, bot, x + 2, y + h - 2, bot);
        b.tri(x + 1, y + 2, top, x + 2, y + h - 2, bot, x + 2, y + 2, top);
        b.tri(x + w - 2, y + 2, top, x + w - 2, y + h - 2, bot, x + w - 1, y + h - 2, bot);
        b.tri(x + w - 2, y + 2, top, x + w - 1, y + h - 2, bot, x + w - 1, y + 2, top);
    }

    static void focus(UiBatch b, Part part, float x0, float y0, float w0, float h0) {
        float x = (float) Math.floor(x0);
        float y = (float) Math.floor(y0);
        outline(b, x, y, Math.round(w0), Math.round(h0), WHITE);
    }
}
