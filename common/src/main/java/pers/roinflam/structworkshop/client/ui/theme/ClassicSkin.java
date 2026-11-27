package pers.roinflam.structworkshop.client.ui.theme;

import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.theme.masks.ClassicMasks;

import java.util.List;

/**
 * 经典菜单主题：原版的菜单界面。泥土平铺整屏，上下标题区亮一点、中间列表区暗一点，控件全用原版界面贴图；
 * 字一律带原版阴影（右下 1 个字体像素、色为字色 × 0.25，由字体自己算），字级全部等于界面倍数。
 * 没有动效：悬停、按下、展开直接切换，滚动取整。取值来自规格 3.2 节，画法在 {@link ClassicPaint}。
 */
public final class ClassicSkin implements UiSkin {
    public static final ClassicSkin INSTANCE = new ClassicSkin();

    private static final Metrics METRICS = new Metrics(
            20, 16, 20, 6, 20,
            20,
            20, 20, 44,
            20, 0, 4,
            36, 36, 32,
            16, 16,
            16, 24,
            12, 1,
            6, 6, 20,
            0, 8, 8,
            4, 6, 10,
            0, 12, 30,
            0,
            20,
            160, 32, 4000,
            200, 5,
            0,
            0,
            ClassicLayout.TOP_H, ClassicLayout.FOOT_H);

    private static final Motion MOTION = new Motion(false, 0, 0, 0, 0, 300, false, Motion.ToastMotion.NONE);

    /**
     * 只给少数直接画色块的地方用（密度示意、估算卡、预览底）；部件本身靠贴图。泥土两档取原版泥土贴图平均色
     * 乘 0x40 / 0x20 的近似值。
     */
    private static final Palette PALETTE = new Palette(
            0xFF211810, 0xFF211810, 0xFF211810, 0xFF100C08, 0xFF000000, 0xFF000000, 0xC0101010, 0xD0101010,
            0xFFA0A0A0, 0xFFFFFFFF, 0xFF404040,
            0xFFFFFF55, 0xFFFFFFA0, 0xFFFFFFA0, 0xFFFFFF55, 0xFFFFFF55, 0xFFFFFFFF,
            0xFF55FF55, 0xFFFFAA00, 0xFFFF5555, 0xFFFF5555, 0xFFFFFFFF,
            List.of(0xFFAAAAAA, 0xFFFFFFFF, 0xFF55FF55, 0xFFFFFF55, 0xFF55FFFF, 0xFFFF55FF),
            0xFFFFFF55, 0xFFFF5555,
            0xFF000000, 0xFF262626, 0xFF262626, 0xFF808080,
            1f);

    private ClassicSkin() {
    }

    @Override
    public UiThemeId id() {
        return UiThemeId.CLASSIC;
    }

    @Override
    public Palette palette() {
        return PALETTE;
    }

    @Override
    public Metrics metrics() {
        return METRICS;
    }

    @Override
    public Motion motion() {
        return MOTION;
    }

    @Override
    public LayoutStrategy libraryLayout() {
        return ClassicLayout.INSTANCE;
    }

    @Override
    public DialogStrategy dialogLayout() {
        return ClassicDialog.INSTANCE;
    }

    @Override
    public Decor decor() {
        return Decor.NONE;
    }

    @Override
    public boolean buttonRows() {
        return true;
    }

    @Override
    public boolean stateText() {
        return true;
    }

    @Override
    public boolean centeredTitle() {
        return true;
    }

    @Override
    public boolean plainControls() {
        return true;
    }

    /** 原版列表滚动条：6 宽黑槽，内容超出就常显，内容让出 8。 */
    @Override
    public float fixedScrollbar() {
        return 6f;
    }

    @Override
    public boolean shadowAllText() {
        return true;
    }

    /** ↺ 恢复默认、骰子、折叠三角用像素小图，字体里没有这几个字，矢量图标在原版界面里太细。 */
    @Override
    public boolean icon(UiBatch b, UiIcon icon, float x, float y, float size, int argb) {
        if (icon == UiIcon.MORE) {
            // 原版的「…」按钮直接写三个点
            net.minecraft.network.chat.Component dots = net.minecraft.network.chat.Component.literal("...");
            float tw = pers.roinflam.structworkshop.client.ui.kit.UiText.width(dots,
                    TextRole.BODY);
            b.text(dots, (float) Math.floor(x + (size - tw) / 2f), (float) Math.floor(y + (size - 8f) / 2f),
                    TextRole.BODY, argb);
            return true;
        }
        String[] mask = switch (icon) {
            case UNDO -> ClassicMasks.RESET;
            case DICE -> ClassicMasks.DICE;
            case CHEVRON_DOWN -> ClassicMasks.DOWN;
            case CHEVRON_RIGHT -> ClassicMasks.RIGHT;
            default -> null;
        };
        if (mask == null) {
            return false;
        }
        float mx = (float) Math.floor(x + (size - ClassicMasks.width(mask)) / 2f);
        float my = (float) Math.floor(y + (size - ClassicMasks.height(mask)) / 2f);
        if (icon == UiIcon.DICE) {
            ClassicMasks.draw(b, mask, mx, my, 0xFFFFFFFF);
            ClassicMasks.draw(b, ClassicMasks.DICE_PIPS, mx, my, 0xFF000000);
        } else {
            ClassicMasks.draw(b, mask, mx, my, argb);
        }
        return true;
    }

    /**
     * 按钮上：普通白字，悬停 / 焦点 #FFFFA0（借 LINK_HOVER），选中 #FFFFA0，禁用 #A0A0A0，禁用但选中 #A0A050；
     * 危险按钮也是白字，危险只靠左侧竖条表示。弹出层：当前项 #FFFF55、禁用 #707070。
     * 外框上（CHROME）的 HINT 是二级窗口标题下那行上下文的 #A0A0A0。
     */
    @Override
    public TextStyle text(Tone tone, Surface on) {
        // 阴影由 UiBatch 按 shadowAllText 统一加；按钮上报带阴影的话 SwButton 会再手画一层
        return on == Surface.BUTTON ? TextStyle.plain(color(tone, on)) : TextStyle.shadowed(color(tone, on));
    }

    static int color(Tone tone, Surface on) {
        if (on == Surface.BUTTON) {
            switch (tone) {
                case LINK_HOVER, LINK_PRESSED, SELECTED -> {
                    return ClassicPaint.PALE;
                }
                case DISABLED -> {
                    return 0xFFA0A0A0;
                }
                case SELECTED_DISABLED -> {
                    return ClassicPaint.DARK_YELLOW;
                }
                case DANGER, DANGER_SOFT, ON_DANGER, ON_ACCENT, PRIMARY, TITLE -> {
                    return 0xFFFFFFFF;
                }
                default -> {
                }
            }
        }
        if (on == Surface.POPUP) {
            switch (tone) {
                case SELECTED -> {
                    return ClassicPaint.YELLOW;
                }
                case DISABLED, HINT -> {
                    return 0xFF707070;
                }
                default -> {
                }
            }
        }
        if (on == Surface.TOOLTIP && tone == Tone.SECONDARY) {
            return 0xFFAAAAAA;
        }
        if (on == Surface.TOAST && tone == Tone.TITLE) {
            return ClassicPaint.YELLOW;
        }
        if (on == Surface.CHROME && tone == Tone.HINT) {
            return 0xFFA0A0A0;
        }
        return switch (tone) {
            case PRIMARY, TITLE, ON_ACCENT, ON_DANGER -> 0xFFFFFFFF;
            case SECONDARY -> 0xFF808080;
            case HINT -> 0xFF707070;
            case DISABLED -> 0xFFA0A0A0;
            case LINK, ACCENT, SELECTED -> ClassicPaint.YELLOW;
            case LINK_HOVER, LINK_PRESSED -> ClassicPaint.PALE;
            case SELECTED_DISABLED -> ClassicPaint.DARK_YELLOW;
            case DANGER, DANGER_SOFT -> ClassicPaint.RED;
            case WARNING -> ClassicPaint.GOLD;
            case SUCCESS -> 0xFF55FF55;
            case VALUE -> 0xFFE0E0E0;
        };
    }

    /** 原版界面的字不另放大：所有字级一个字体像素 = 界面倍数个物理像素。 */
    @Override
    public int textScale(TextRole role, int s) {
        return Math.max(1, s);
    }

    @Override
    public void paint(UiBatch b, Part part, Variant v, PartState st, float x, float y, float w, float h) {
        ClassicPaint.paint(b, part, v, st, x, y, w, h);
    }

    @Override
    public void paintFocus(UiBatch b, Part part, float x, float y, float w, float h) {
        ClassicPaint.focus(b, part, x, y, w, h);
    }
}
