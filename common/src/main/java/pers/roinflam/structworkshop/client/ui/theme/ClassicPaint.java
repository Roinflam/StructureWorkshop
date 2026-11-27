package pers.roinflam.structworkshop.client.ui.theme;

import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.theme.NineSlice.Fill;
import pers.roinflam.structworkshop.client.ui.theme.masks.ClassicMasks;

/**
 * 经典菜单各部件的画法：按钮、滑条、复选框、泥土、感叹号、提示条都取原版界面贴图（资源包换了原版界面就跟着换），
 * 输入框、弹出层、选中行、滚动条、物品格这些原版本来就是代码画的，照原版的色画 1 像素线和色块。
 *
 * <p>入口把坐标吸到整界面像素（左上 floor、宽高 round）：原版贴图按 1 贴图像素 = 1 界面像素画，落在半格上会糊。
 */
public final class ClassicPaint {
    // 1.21.1 把原版界面贴图拆成了 gui/sprites 下的单张图，这里当普通贴图整张绑定（不走 GUI 图集）
    static final ResourceLocation BUTTON = sprite("widget/button");
    static final ResourceLocation BUTTON_HI = sprite("widget/button_highlighted");
    static final ResourceLocation BUTTON_OFF = sprite("widget/button_disabled");
    static final ResourceLocation SLIDER = sprite("widget/slider");
    static final ResourceLocation SLIDER_HI = sprite("widget/slider_highlighted");
    static final ResourceLocation HANDLE = sprite("widget/slider_handle");
    static final ResourceLocation HANDLE_HI = sprite("widget/slider_handle_highlighted");
    // 下标 = 选上 2 + 悬停 1
    private static final ResourceLocation[] CHECKBOX = {
            sprite("widget/checkbox"), sprite("widget/checkbox_highlighted"),
            sprite("widget/checkbox_selected"), sprite("widget/checkbox_selected_highlighted")};
    static final ResourceLocation CHECKMARK = sprite("icon/checkmark");
    // 1.21.1 删了 options_background.png，block/dirt.png 和它逐像素相同
    static final ResourceLocation DIRT = ResourceLocation.withDefaultNamespace("textures/block/dirt.png");
    // 只有悬停版的感叹号和 1.20.1 那块一致；图 32×32，感叹号在 (6, 5)
    static final ResourceLocation WARN_TEX = sprite("world_list/warning_highlighted");
    static final ResourceLocation ERR_TEX = sprite("world_list/error_highlighted");
    static final ResourceLocation TOASTS = sprite("toast/advancement");

    /** 按钮三种状态，各是一张图。 */
    private static final int BTN_D = 0, BTN_N = 1, BTN_H = 2;
    static final SpriteRef DIRT_TILE = new SpriteRef(DIRT, 16, 16, 0, 0, 16, 16);
    /** 原版 renderDirtBackground 的比例：16 像素的图铺成 32 界面像素一格；两档顶点色。 */
    static final int DIRT_CELL = 32, DIRT_HI = 0xFF404040, DIRT_LO = 0xFF202020;
    static final SpriteRef CHECK = new SpriteRef(CHECKMARK, 9, 8, 0, 0, 9, 8);
    static final SpriteRef WARN = new SpriteRef(WARN_TEX, 32, 32, 6, 5, 6, 22);
    static final SpriteRef ERR = new SpriteRef(ERR_TEX, 32, 32, 6, 5, 6, 22);
    private static final NineSlice TOAST = new NineSlice(TOASTS, 160, 32, 0, 0, 160, 32, 4, 4, 4, 4,
            Fill.STRETCH, Fill.STRETCH, 0xFFFFFFFF);

    static final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000, GRAY = 0xFF808080, BORDER = 0xFFA0A0A0;
    static final int YELLOW = 0xFFFFFF55, PALE = 0xFFFFFFA0, DARK_YELLOW = 0xFFA0A050;
    static final int RED = 0xFFFF5555, GOLD = 0xFFFFAA00, RED_DIM = 0xFF7F2A2A, GOLD_DIM = 0xFF7F5500;

    private ClassicPaint() {
    }

    static ResourceLocation sprite(String name) {
        return ResourceLocation.withDefaultNamespace("textures/gui/sprites/" + name + ".png");
    }

    static void paint(UiBatch b, Part part, Variant v, PartState st, float fx, float fy, float fw, float fh) {
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        int w = Math.round(fw);
        int h = Math.round(fh);
        if (w <= 0 || h <= 0) {
            return;
        }
        switch (part) {
            case BUTTON, ICON_BUTTON, TAB, SEGMENT, CHIP -> button(b, part, v, st, x, y, w, h);
            case CHECKBOX -> checkbox(b, v, st, x, y, w, h);
            case TOGGLE -> {
                int s = Math.min(w, h);
                checkSprite(b, st, x, y + (h - s) / 2, s);
            }
            case SCREEN_BG -> {
                if (v == Variant.SECONDARY) {
                    dirt(b, x, y, w, h, DIRT_HI);
                } else {
                    // 盖在世界上（保存框）：原版的暗化渐变
                    b.tri(x, y, 0xC0101010, x, y + h, 0xD0101010, x + w, y + h, 0xD0101010);
                    b.tri(x, y, 0xC0101010, x + w, y + h, 0xD0101010, x + w, y, 0xC0101010);
                }
            }
            case WINDOW -> {
                dirt(b, x, y, w, h, DIRT_HI);
                band(b, x, y + ClassicLayout.TOP_H, w, h - ClassicLayout.TOP_H - ClassicLayout.FOOT_H);
            }
            case DIALOG -> dirt(b, x, y, w, h, DIRT_LO);
            case DIALOG_HEADER -> {
                dirt(b, x, y, w, h, DIRT_HI);
                shadowDown(b, x, y + h, w);
            }
            case DIALOG_FOOTER -> {
                dirt(b, x, y, w, h, DIRT_HI);
                shadowUp(b, x, y, w);
            }
            case INPUT -> {
                b.quad(x, y, x + w, y + h, BLACK);
                frame(b, x, y, w, h, edgeColor(st, st.focused()));
            }
            case INPUT_EDGE -> frame(b, x, y, w, h, edgeColor(st, st.focused()));
            case DROPDOWN -> {
                b.quad(x, y, x + w, y + h, BLACK);
                frame(b, x, y, w, h, edgeColor(st, !st.disabled() && (st.hovered() || st.open() || st.focused())));
            }
            case POPUP, VALUE_BUBBLE -> {
                b.quad(x, y, x + w, y + h, BLACK);
                frame(b, x, y, w, h, BORDER);
            }
            case LIST_ROW, CATEGORY_ROW -> {
                if (st.selected() || st.multi()) {
                    b.quad(x, y, x + w, y + h, BLACK);
                    frame(b, x, y, w, h, st.focused() ? WHITE : GRAY);
                }
            }
            case SCROLL_TRACK -> b.quad(x, y, x + w, y + h, BLACK);
            case SCROLL_THUMB -> {
                int dark = st.pressed() || st.hovered() ? BORDER : GRAY;
                int light = st.pressed() ? WHITE : st.hovered() ? 0xFFE0E0E0 : 0xFFC0C0C0;
                b.quad(x, y, x + w, y + h, dark);
                b.quad(x, y, x + w - 1, y + h - 1, light);
            }
            case SLIDER_TRACK -> {
                if (h >= 12) {
                    b.nineSlice(slider(st.focused() ? SLIDER_HI : SLIDER), x, y, w, h);
                } else {
                    b.quad(x, y, x + w, y + h, BLACK);
                    frame(b, x, y, w, h, GRAY);
                }
            }
            case SLIDER_HANDLE -> {
                if (st.disabled()) {
                    b.nineSlice(widgets(BTN_D), x, y, w, h);
                } else {
                    b.nineSlice(handle(st.hovered() || st.pressed()), x, y, w, h);
                }
            }
            case STEP_NODE -> {
                if (st.selected()) {
                    b.nineSlice(handle(st.hovered() || st.pressed()), x, y, w, h);
                }
            }
            case TOOLTIP -> tooltip(b, x, y, w, h);
            case TOAST -> b.nineSlice(TOAST, x, y, w, h);
            case APPLY_BAR -> b.quad(x, y, x + 2, y + h, GOLD);
            case NOTICE -> b.quad(x, y, x + 2, y + h, switch (v) {
                case WARNING -> GOLD;
                case DANGER, DANGER_GHOST -> RED;
                case SUCCESS -> 0xFF55FF55;
                default -> GRAY;
            });
            case PREVIEW_FRAME -> previewFrame(b, x, y, w, h);
            case SLOT -> slot(b, st, x, y, w, h);
            case SCRIM, PANEL, SECTION_BODY, DANGER_ZONE, DIALOG_EDGE, SEGMENT_TRACK, TAB_STRIP, TAB_INDICATOR,
                 POPUP_ITEM, ROW_ACTION, SLIDER_FILL, STEP_TRACK, STEPPER_DEC, STEPPER_INC, BADGE, RADIO,
                 SECTION_HEADER -> {
                // 原版菜单里没有这些底：选中、悬停靠字色和外层的框表示
            }
        }
    }

    /** 键盘焦点：按钮一类换成悬停那张贴图（原版就是这样），别的部件描 1 像素白边。 */
    static void focus(UiBatch b, Part part, float fx, float fy, float fw, float fh) {
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        int w = Math.round(fw);
        int h = Math.round(fh);
        if (w <= 0 || h <= 0) {
            return;
        }
        switch (part) {
            case BUTTON, ICON_BUTTON, CHIP -> buttonSprite(b, BTN_H, x, y, w, h);
            case TAB, SEGMENT, SEGMENT_TRACK, TOGGLE, CHECKBOX, RADIO -> {
                // 页签、几选一的当前项和勾选框的焦点在部件自己的画法里（悬停那一格），这里不再叠
            }
            default -> frame(b, x, y, w, h, WHITE);
        }
    }

    // ================================================================ 按钮

    /**
     * 按钮、页签、几选一、词条、图标按钮同一种画法：普通 / 悬停 / 禁用三张贴图；选中 = 普通贴图 + 内框底边 1 像素淡黄线
     * （左右各让 2），禁用但选中换暗黄线；按下没有单独的贴图，按着就是悬停那张。危险按钮在内框左侧多一条 2 宽竖条。
     */
    private static void button(UiBatch b, Part part, Variant v, PartState st, int x, int y, int w, int h) {
        boolean selected = st.selected() || part == Part.ICON_BUTTON && st.open();
        // 当前页签、几选一的当前项再点没反应，悬停也不换贴图；能来回点的开关（图标按钮开着）照常换
        boolean hoverable = !selected || part == Part.ICON_BUTTON || part == Part.CHIP;
        int vy = st.disabled() ? BTN_D : (st.hovered() || st.pressed() || st.focused()) && hoverable ? BTN_H : BTN_N;
        buttonSprite(b, vy, x, y, w, h);
        if (selected && w > 4 && h > 3) {
            b.quad(x + 2, y + h - 2, x + w - 2, y + h - 1, st.disabled() ? DARK_YELLOW : PALE);
        }
        if ((v == Variant.DANGER || v == Variant.DANGER_GHOST) && h > 2) {
            int c = v == Variant.DANGER ? (st.disabled() ? RED_DIM : RED) : (st.disabled() ? GOLD_DIM : GOLD);
            b.quad(x + 2, y + 1, x + 4, y + h - 1, c);
        }
    }

    /** 高 20、宽不超过 200 时照原版左右各取一半拼（右半取贴图最右那段，边框才完整）；其余按四边 3 的九宫格平铺。 */
    static void buttonSprite(UiBatch b, int state, int x, int y, int w, int h) {
        if (h == 20 && w <= 200) {
            ResourceLocation tex = buttonTex(state);
            int left = w / 2;
            int right = w - left;
            b.sprite(new SpriteRef(tex, 200, 20, 0, 0, left, 20), x, y, left, 20, 0xFFFFFFFF);
            b.sprite(new SpriteRef(tex, 200, 20, 200 - right, 0, right, 20), x + left, y, right, 20, 0xFFFFFFFF);
            return;
        }
        b.nineSlice(widgets(state), x, y, w, h);
    }

    private static ResourceLocation buttonTex(int state) {
        return state == BTN_D ? BUTTON_OFF : state == BTN_H ? BUTTON_HI : BUTTON;
    }

    private static NineSlice widgets(int state) {
        return new NineSlice(buttonTex(state), 200, 20, 0, 0, 200, 20, 3, 3, 3, 3, Fill.TILE, Fill.TILE, 0xFFFFFFFF);
    }

    private static NineSlice slider(ResourceLocation tex) {
        return new NineSlice(tex, 200, 20, 0, 0, 200, 20, 3, 3, 3, 3, Fill.TILE, Fill.TILE, 0xFFFFFFFF);
    }

    /**
     * 手柄图 1.21.1 只剩 8×20（1.20.1 是 200 宽的一条），四边照它 mcmeta 的左 2 上 2 右 2 下 3 切、中间 4 列平铺；
     * 宽 8 高 20 时和原来左右各取 4 列拼出来的逐像素相同。还照四边 4 切的话中间源宽为 0，宽过 8 的手柄中间会空。
     */
    private static NineSlice handle(boolean hot) {
        return new NineSlice(hot ? HANDLE_HI : HANDLE, 8, 20, 0, 0, 8, 20, 2, 2, 2, 3, Fill.TILE, Fill.TILE,
                0xFFFFFFFF);
    }

    // ================================================================ 复选框

    /**
     * DEFAULT 是原版勾选框（左列普通、右列悬停 / 焦点，上排空、下排勾上），排除态在框上叠红叉；
     * SECONDARY 是整张卡片当勾选框（群系、维度卡、主题对话框的行）：选中黑底白边、排除黑底红边、悬停灰边。
     */
    private static void checkbox(UiBatch b, Variant v, PartState st, int x, int y, int w, int h) {
        if (v == Variant.GHOST) {
            return;
        }
        if (v == Variant.SECONDARY) {
            if (st.selected() || st.excluded()) {
                b.quad(x, y, x + w, y + h, BLACK);
                frame(b, x, y, w, h, st.excluded() ? RED : WHITE);
            } else if (st.hovered() && !st.disabled()) {
                frame(b, x, y, w, h, GRAY);
            }
            return;
        }
        int s = Math.min(w, h);
        checkSprite(b, st, x, y, s);
        if (st.excluded()) {
            ClassicMasks.draw(b, ClassicMasks.CROSS, x + (s - 7) / 2, y + (s - 7) / 2, RED);
        }
    }

    /** 按钮、列表里「选上」的原版绿勾（9×8）或「排除」的红叉（7×7），以高 h 的一行竖直居中；返回占的宽。 */
    public static float mark(UiBatch b, boolean excluded, float x, float y, float h) {
        if (excluded) {
            ClassicMasks.draw(b, ClassicMasks.CROSS, x, (float) Math.floor(y + (h - 7) / 2f), RED);
            return 7f;
        }
        b.sprite(CHECK, x, (float) Math.floor(y + (h - 8) / 2f), 9, 8, 0xFFFFFFFF);
        return 9f;
    }

    private static void checkSprite(UiBatch b, PartState st, int x, int y, int s) {
        int hot = !st.disabled() && (st.hovered() || st.focused()) ? 1 : 0;
        int on = st.selected() && !st.excluded() ? 2 : 0;
        b.sprite(new SpriteRef(CHECKBOX[on + hot], 20, 20, 0, 0, 20, 20), x, y, s, s, 0xFFFFFFFF);
    }

    // ================================================================ 底、框

    /** 泥土平铺：起点对齐屏幕左上 (0, 0)，16 像素的图铺 32 一格，顶点色压暗。 */
    static void dirt(UiBatch b, int x, int y, int w, int h, int tint) {
        b.tile(DIRT_TILE, x, y, w, h, Fill.TILE, Fill.TILE, 0f, 0f, DIRT_CELL, DIRT_CELL, tint);
    }

    /** 中间暗带：更暗的泥土，上下交界各 4 像素阴影（黑 100% / 75% / 50% / 25%，一档 1 像素）。 */
    static void band(UiBatch b, int x, int y, int w, int h) {
        if (h <= 0) {
            return;
        }
        dirt(b, x, y, w, h, DIRT_LO);
        shadowDown(b, x, y, w);
        shadowUp(b, x, y + h, w);
    }

    private static final int[] SHADE = {0xFF000000, 0xBF000000, 0x80000000, 0x40000000};

    /** 从 y 往下 4 行由深到浅。 */
    static void shadowDown(UiBatch b, int x, int y, int w) {
        for (int i = 0; i < 4; i++) {
            b.quad(x, y + i, x + w, y + i + 1, SHADE[i]);
        }
    }

    /** 到 y 为止往上 4 行由深到浅（最贴近 y 的最深）。 */
    static void shadowUp(UiBatch b, int x, int y, int w) {
        for (int i = 0; i < 4; i++) {
            b.quad(x, y - 1 - i, x + w, y - i, SHADE[i]);
        }
    }

    static void frame(UiBatch b, int x, int y, int w, int h, int c) {
        b.quad(x, y, x + w, y + 1, c);
        b.quad(x, y + h - 1, x + w, y + h, c);
        b.quad(x, y + 1, x + 1, y + h - 1, c);
        b.quad(x + w - 1, y + 1, x + w, y + h - 1, c);
    }

    private static int edgeColor(PartState st, boolean lit) {
        if (st.error()) {
            return RED;
        }
        return lit && !st.disabled() ? WHITE : BORDER;
    }

    /** 黑底灰边，四角各一个 5×5 黄折角（离边 3），是选区杖框线的意思。 */
    private static void previewFrame(UiBatch b, int x, int y, int w, int h) {
        b.quad(x, y, x + w, y + h, BLACK);
        frame(b, x, y, w, h, GRAY);
        if (w < 16 || h < 16) {
            return;
        }
        int l = x + 3;
        int t = y + 3;
        int r = x + w - 3;
        int bt = y + h - 3;
        b.quad(l, t, l + 5, t + 1, YELLOW);
        b.quad(l, t + 1, l + 1, t + 5, YELLOW);
        b.quad(r - 5, t, r, t + 1, YELLOW);
        b.quad(r - 1, t + 1, r, t + 5, YELLOW);
        b.quad(l, bt - 1, l + 5, bt, YELLOW);
        b.quad(l, bt - 5, l + 1, bt - 1, YELLOW);
        b.quad(r - 5, bt - 1, r, bt, YELLOW);
        b.quad(r - 1, bt - 5, r, bt - 1, YELLOW);
    }

    /** 原版物品栏格：灰底，内圈左上深灰、右下白各 1 像素；能点的悬停盖一层半透明白。 */
    private static void slot(UiBatch b, PartState st, int x, int y, int w, int h) {
        b.quad(x, y, x + w, y + h, 0xFF8B8B8B);
        b.quad(x, y, x + w - 1, y + 1, 0xFF373737);
        b.quad(x, y + 1, x + 1, y + h - 1, 0xFF373737);
        b.quad(x + 1, y + h - 1, x + w, y + h, WHITE);
        b.quad(x + w - 1, y, x + w, y + h - 1, WHITE);
        if (st.hovered() && !st.disabled()) {
            b.quad(x + 1, y + 1, x + w - 1, y + h - 1, 0x80FFFFFF);
        }
    }

    /**
     * 原版提示框（TooltipRenderUtil）：#F0100010 底，四角各缺 1 像素；内圈 1 像素边从 #505000FF 渐变到 #5028007F。
     * 传进来的是整个框，内边距 5 里含这两圈。
     */
    private static void tooltip(UiBatch b, int x, int y, int w, int h) {
        int bg = 0xF0100010;
        b.quad(x + 1, y, x + w - 1, y + 1, bg);
        b.quad(x + 1, y + h - 1, x + w - 1, y + h, bg);
        b.quad(x, y + 1, x + w, y + h - 1, bg);
        int top = 0x505000FF;
        int bot = 0x5028007F;
        b.quad(x + 1, y + 1, x + w - 1, y + 2, top);
        b.quad(x + 1, y + h - 2, x + w - 1, y + h - 1, bot);
        gradientV(b, x + 1, y + 2, 1, h - 4, top, bot);
        gradientV(b, x + w - 2, y + 2, 1, h - 4, top, bot);
    }

    private static void gradientV(UiBatch b, int x, int y, int w, int h, int top, int bottom) {
        if (h <= 0) {
            return;
        }
        b.tri(x, y, top, x, y + h, bottom, x + w, y + h, bottom);
        b.tri(x, y, top, x + w, y + h, bottom, x + w, y, top);
    }

    /** 列表行右侧的原版感叹号（黄 = 留意，红 = 缺方块），6×22。 */
    public static void issue(UiBatch b, boolean missing, int x, int y) {
        b.sprite(missing ? ERR : WARN, x, y, 6, 22, 0xFFFFFFFF);
    }
}
