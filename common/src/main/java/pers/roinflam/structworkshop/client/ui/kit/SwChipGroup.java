package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 一组 chip（设计 10.5）：高 14 的胶囊，自动换行。NORMAL 是 SURFACE_2 + 细描边；SELECTED 铜色 16% 底 + 铜描边 + 勾；
 * EXCLUDED 红色柔和底 + 红描边 + 「−」；DISABLED（计数 0）整体 40%。标签类带「#」，可移除的右边一个 ×，
 * 计数（≥ 0 时）跟在名字后面用辅助色。紧凑模式最多 maxRows 行，多出的折成「+N」（点它展开全部）；
 * 末尾可接一个「＋ 添加」虚线 chip。左键 onClick、右键 onRightClick（排除 / 取消排除之类）。
 */
public class SwChipGroup<T> extends SwWidget {
    public enum ChipState { NORMAL, SELECTED, EXCLUDED, DISABLED }

    public record Chip<T>(T value, Component label, ChipState state, int count, boolean removable, boolean tag) {
    }

    private static final float H = 14f;
    private static final float GAP = 3f;
    private static final float PAD = UiTheme.S3;

    private final Consumer<T> onClick;
    @Nullable
    private final Consumer<T> onRightClick;
    @Nullable
    private final Consumer<T> onRemove;
    private List<Chip<T>> chips = List.of();
    private int maxRows = Integer.MAX_VALUE;
    @Nullable
    private Component addLabel;
    @Nullable
    private Runnable onAdd;
    private boolean expanded;

    /** 排版结果：每个可见 chip 的位置；kind 0 = chip、1 = 「+N」、2 = 添加。 */
    private record Slot(int kind, int index, float x, float y, float w) {
    }

    private final List<Slot> slots = new ArrayList<>();
    private float laidW = -1f;
    private int pressSlot = -1;
    private int pressButton;

    public SwChipGroup(Consumer<T> onClick, @Nullable Consumer<T> onRightClick, @Nullable Consumer<T> onRemove) {
        super(Component.empty());
        this.onClick = onClick;
        this.onRightClick = onRightClick;
        this.onRemove = onRemove;
    }

    public void setChips(List<Chip<T>> chips) {
        this.chips = List.copyOf(chips);
        laidW = -1f;
    }

    public List<Chip<T>> chips() {
        return chips;
    }

    /** 最多显示几行，多出的折成「+N」。 */
    public SwChipGroup<T> maxRows(int rows) {
        this.maxRows = Math.max(1, rows);
        laidW = -1f;
        return this;
    }

    /** 末尾的「＋ 添加」虚线胶囊；两个都给 null 则不显示。 */
    public SwChipGroup<T> addButton(@Nullable Component label, @Nullable Runnable onAdd) {
        this.addLabel = label;
        this.onAdd = onAdd;
        laidW = -1f;
        return this;
    }

    // ================================================================ 排版

    private Component text(Chip<T> c) {
        return c.tag() ? Component.literal("#").append(c.label()) : c.label();
    }

    private static boolean ink() {
        return Ui.skin().inkChips();
    }

    private float h() {
        return bars ? 16f : ink() ? 10f : plain() ? PLAIN_H : H;
    }

    /**
     * 进度主题专业页的词条：16 高暗条（选中蓝条、排除禁用条），白字离左 6、上 4，标签类前面金色「#」隔 3，
     * 可删的后面 10 宽一格放 6×6 小叉，右边留 4（不可删留 6）；「添加」是 16 高的小按钮，白加号隔 4 再写字。
     * 词条之间空 2，整组离顶 2。
     */
    private boolean bars;

    public SwChipGroup<T> bars(boolean v) {
        this.bars = v;
        return this;
    }

    private boolean plusOnly;

    /** 词条条画法下「添加」只画成 18 宽的加号小按钮（进度主题「放法」一节）。 */
    public SwChipGroup<T> addPlusOnly(boolean v) {
        this.plusOnly = v;
        return this;
    }

    // 参数行里的词条离顶 2；「放法」一节（只有加号按钮那种）不在参数行里，不留
    private float top() {
        return bars && !plusOnly ? 2f : 0f;
    }

    // 经典菜单：词条是 16 高的原版小按钮，字左右各 4，词条之间空 2
    private static final float PLAIN_H = 16f;

    /** 词条画成原版小按钮（进度主题的筛选弹层）：16 高、字左右各 6、选中蓝条，不看主题的词条画法。 */
    private boolean buttons;

    public SwChipGroup<T> buttons(boolean v) {
        this.buttons = v;
        return this;
    }

    private boolean plain() {
        return buttons || !ink() && Ui.skin().plainControls();
    }

    private float plainPad() {
        return buttons ? 6f : 4f;
    }

    private float gap() {
        return plain() || bars ? 2f : GAP;
    }

    private static final Component X = Component.literal("×"), MINUS = Component.literal("−"),
            HASH = Component.literal("#");

    private static float bw(Component t) {
        return (float) Math.ceil(UiText.width(t, TextRole.BODY));
    }

    private float chipWidth(Chip<T> c) {
        if (bars) {
            float w = 6f + bw(c.label());
            if (c.tag()) {
                w += bw(HASH) + 3f;
            }
            if (c.state() == ChipState.EXCLUDED) {
                w += bw(MINUS) + 3f;
            }
            if (c.count() >= 0) {
                w += 4f + bw(Component.literal(Integer.toString(c.count())));
            }
            return w + (c.removable() ? 16f : 6f);
        }
        if (plain()) {
            float w = 2f * plainPad() + bw(text(c));
            if (c.state() == ChipState.EXCLUDED) {
                w += bw(MINUS);
            }
            if (c.count() >= 0) {
                w += 4f + bw(Component.literal(Integer.toString(c.count())));
            }
            if (c.removable()) {
                w += 4f + bw(X);
            }
            return w;
        }
        if (ink()) {
            float w = 6f + bw(text(c));
            if (c.state() == ChipState.EXCLUDED) {
                w += bw(MINUS);
            }
            if (c.count() >= 0) {
                w += 2f + bw(Component.literal(Integer.toString(c.count())));
            }
            if (c.removable()) {
                w += 2f + bw(X);
            }
            return w;
        }
        float w = 2f * PAD + UiText.width(text(c), TextRole.CAPTION);
        if (c.state() == ChipState.SELECTED || c.state() == ChipState.EXCLUDED) {
            w += UiTheme.ICON_SMALL + UiTheme.S1;
        }
        if (c.count() >= 0) {
            w += UiTheme.S2 + UiText.width(Integer.toString(c.count()), TextRole.CAPTION);
        }
        if (c.removable()) {
            w += UiTheme.ICON_SMALL + UiTheme.S1;
        }
        return w;
    }

    private Component moreText(int n) {
        return Component.literal("+" + n);
    }

    private Component addText() {
        return addLabel != null ? addLabel : Component.translatable("structworkshop.ui.add");
    }

    private float addWidth() {
        if (bars) {
            return plusOnly ? 18f : 22f + bw(addText());
        }
        if (ink()) {
            return bw(addText());
        }
        if (plain()) {
            return 2f * plainPad() + bw(addText());
        }
        return 2f * PAD + UiTheme.ICON_SMALL + UiTheme.S1 + UiText.width(addText(), TextRole.CAPTION);
    }

    private float moreWidth(int n) {
        return bars ? 12f + bw(moreText(n)) : 2f * PAD + UiText.width(moreText(n), TextRole.CAPTION);
    }

    /** 按宽度 width 排版，返回总高。 */
    private float layout(float width) {
        slots.clear();
        boolean hasAdd = addLabel != null || onAdd != null;
        int rowsAllowed = expanded ? Integer.MAX_VALUE : maxRows;
        float x = 0f;
        int row = 0;
        int i = 0;
        for (; i < chips.size(); i++) {
            float w = Math.min(width, chipWidth(chips.get(i)));
            if (x > 0f && x + w > width) {
                row++;
                x = 0f;
            }
            if (row >= rowsAllowed) {
                break;
            }
            // 最后一行要给「+N」留位置
            if (row == rowsAllowed - 1 && i < chips.size() - 1) {
                float reserve = gap() + moreWidth(chips.size() - i);
                if (x + w + reserve > width && !fitsRest(i, x, width)) {
                    break;
                }
            }
            slots.add(new Slot(0, i, x, top() + row * (h() + gap()), w));
            x += w + gap();
        }
        if (i < chips.size()) {
            int rest = chips.size() - i;
            float w = moreWidth(rest);
            if (x > 0f && x + w > width) {
                row++;
                x = 0f;
            }
            slots.add(new Slot(1, rest, x, top() + row * (h() + gap()), w));
            x += w + gap();
        }
        if (hasAdd) {
            float w = addWidth();
            if (x > 0f && x + w > width) {
                row++;
                x = 0f;
            }
            slots.add(new Slot(2, -1, x, top() + row * (h() + gap()), w));
        }
        if (slots.isEmpty()) {
            return 0f;
        }
        return top() + (row + 1) * h() + row * gap();
    }

    /** 从第 i 个开始，剩下的是不是在这一行都放得下（放得下就不用「+N」）。 */
    private boolean fitsRest(int i, float x, float width) {
        float xx = x;
        for (int k = i; k < chips.size(); k++) {
            xx += Math.min(width, chipWidth(chips.get(k))) + gap();
        }
        if (addLabel != null || onAdd != null) {
            xx += addWidth() + gap();
        }
        return xx - gap() <= width;
    }

    @Override
    public float preferredHeight(float width) {
        return Math.max(h(), layout(width));
    }

    private int slotAt(double mx, double my) {
        if (laidW != fw()) {
            layout(fw());
            laidW = fw();
        }
        for (int k = 0; k < slots.size(); k++) {
            Slot s = slots.get(k);
            float sx = fx() + s.x();
            float sy = fy() + s.y();
            if (mx >= sx && mx < sx + s.w() && my >= sy && my < sy + h()) {
                return k;
            }
        }
        return -1;
    }

    private boolean overRemove(Slot s, double mx) {
        if (bars) {
            return s.kind() == 0 && chips.get(s.index()).removable() && mx >= fx() + s.x() + s.w() - 14f;
        }
        if (ink()) {
            return s.kind() == 0 && chips.get(s.index()).removable() && mx >= fx() + s.x() + s.w() - 4f - bw(X);
        }
        if (plain()) {
            return s.kind() == 0 && chips.get(s.index()).removable()
                    && mx >= fx() + s.x() + s.w() - plainPad() - bw(X) - 2f;
        }
        return s.kind() == 0 && chips.get(s.index()).removable()
                && mx >= fx() + s.x() + s.w() - PAD - UiTheme.ICON_SMALL - 1f;
    }

    // ================================================================ 事件

    @Override
    @Nullable
    protected Cursor hoverCursor(float mx, float my) {
        return interactive() && slotAt(mx, my) >= 0 ? Cursor.HAND : null;
    }

    @Override
    protected boolean onMouseDown(double mx, double my, int button) {
        pressSlot = slotAt(mx, my);
        pressButton = button;
        pressed = pressSlot >= 0;
        return pressed;
    }

    @Override
    protected boolean onMouseUp(double mx, double my, int button) {
        if (!pressed) {
            return false;
        }
        pressed = false;
        int k = slotAt(mx, my);
        if (k < 0 || k != pressSlot || !interactive()) {
            return true;
        }
        Slot s = slots.get(k);
        switch (s.kind()) {
            case 1:
                expanded = true;
                laidW = -1f;
                return true;
            case 2:
                if (onAdd != null) {
                    playClickSound();
                    onAdd.run();
                }
                return true;
            default:
                break;
        }
        Chip<T> c = chips.get(s.index());
        if (pressButton == 0 && overRemove(s, mx) && onRemove != null) {
            onRemove.accept(c.value());
        } else if (pressButton == 1 && onRightClick != null) {
            onRightClick.accept(c.value());
        } else if (pressButton == 0 && c.state() != ChipState.DISABLED) {
            onClick.accept(c.value());
        }
        return true;
    }

    // ================================================================ 绘制

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        hoverAmount();
        layout(fw());
        laidW = fw();
        int hover = isHovered && interactive() ? slotAt(mx, my) : -1;
        try (UiBatch b = UiBatch.begin(g)) {
            for (int k = 0; k < slots.size(); k++) {
                Slot s = slots.get(k);
                float x = fx() + s.x();
                float y = fy() + s.y();
                boolean hov = k == hover;
                if (bars) {
                    drawBar(b, s, (float) Math.floor(x), (float) Math.floor(y), hov, mx);
                    continue;
                }
                if (ink()) {
                    drawInk(b, s, x, y, hov, mx);
                    continue;
                }
                if (s.kind() == 2 && plain()) {
                    // 原版小按钮，白字不带加号；没接添加动作时灰字
                    boolean dis = onAdd == null;
                    Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov && !dis, dis, false, false), x, y, s.w(),
                            PLAIN_H);
                    b.text(addText(), x + plainPad(), UiText.centerY(y, PLAIN_H, TextRole.BODY), TextRole.BODY,
                            Ui.text(dis ? Tone.DISABLED : hov ? Tone.LINK_HOVER : Tone.PRIMARY));
                    continue;
                }
                if (s.kind() == 2) {
                    Ui.paint(b, Part.CHIP, Variant.GHOST, chipState(hov, false, false, false), x, y, s.w(), h());
                    int c = Ui.text(hov ? Tone.SECONDARY : Tone.HINT);
                    b.icon(UiIcon.PLUS, x + PAD, y + (h() - UiTheme.ICON_SMALL) / 2f, UiTheme.ICON_SMALL, c);
                    b.text(addText(), x + PAD + UiTheme.ICON_SMALL + UiTheme.S1, UiText.centerY(y, h(), TextRole.CAPTION),
                            TextRole.CAPTION, c);
                    continue;
                }
                if (s.kind() == 1) {
                    Ui.paint(b, Part.CHIP, Variant.SECONDARY, chipState(hov, false, false, false), x, y, s.w(), h());
                    b.text(moreText(s.index()), x + PAD, UiText.centerY(y, h(), TextRole.CAPTION), TextRole.CAPTION,
                            Ui.text(Tone.SECONDARY));
                    continue;
                }
                Chip<T> c = chips.get(s.index());
                drawChip(b, c, x, y, s.w(), hov, hov && overRemove(s, mx));
            }
        }
    }

    private void drawBar(UiBatch b, Slot s, float x, float y, boolean hov, float mx) {
        float ty = y + 4f;
        if (s.kind() == 2) {
            boolean dis = onAdd == null;
            Ui.paint(b, Part.BUTTON, Variant.DEFAULT, chipState(hov && !dis, dis, false, false), x, y, s.w(), 16f);
            int c = Ui.text(dis ? Tone.DISABLED : Tone.PRIMARY);
            if (!dis) {
                pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.PLUS_W.paint(b, x + 6f, ty + 1f);
            }
            if (!plusOnly) {
                b.text(addText(), x + 16f, ty, TextRole.BODY, c);
            }
            return;
        }
        if (s.kind() == 1) {
            Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov, false, false, false), x, y, s.w(), 16f);
            b.text(moreText(s.index()), x + 6f, ty, TextRole.BODY, Ui.text(Tone.PRIMARY));
            return;
        }
        Chip<T> c = chips.get(s.index());
        boolean dis = c.state() == ChipState.DISABLED;
        boolean ex = c.state() == ChipState.EXCLUDED;
        boolean overX = hov && overRemove(s, mx);
        Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov && !overX, dis, c.state() == ChipState.SELECTED, ex),
                x, y, s.w(), 16f);
        float cx = x + 6f;
        if (ex) {
            b.text(MINUS, cx, ty, TextRole.BODY, Ui.text(Tone.DANGER));
            cx += bw(MINUS) + 3f;
        }
        if (c.tag()) {
            b.text(HASH, cx, ty, TextRole.BODY, Ui.text(Tone.ACCENT));
            cx += bw(HASH) + 3f;
        }
        b.text(c.label(), cx, ty, TextRole.BODY, Ui.text(dis ? Tone.DISABLED : ex ? Tone.DANGER : Tone.PRIMARY));
        cx += bw(c.label());
        if (c.count() >= 0) {
            b.text(Component.literal(Integer.toString(c.count())), cx + 4f, ty, TextRole.BODY,
                    Ui.text(Tone.SECONDARY));
        }
        if (c.removable()) {
            var m = overX ? pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.REMOVE_HI
                    : pers.roinflam.structworkshop.client.ui.theme.masks.AdvancementMasks.REMOVE;
            m.paint(b, x + s.w() - 12f, ty + 1f);
        }
    }

    /** 词条交给主题画底时的状态；词条组只有悬停，没有按下过渡。 */
    private static PartState chipState(boolean hov, boolean disabled, boolean selected, boolean excluded) {
        return PartState.of(hov, false, hov ? 1f : 0f, 0f, disabled, false, selected).withExcluded(excluded);
    }

    /** 原版小按钮：普通白字，选上淡黄字加底边线（按钮贴图画），排除红字前面一个红「−」，数量和「×」灰字隔 4。 */
    private void drawPlainChip(UiBatch b, Chip<T> c, float x, float y, float w, boolean hov, boolean overX) {
        boolean dis = c.state() == ChipState.DISABLED;
        boolean sel = c.state() == ChipState.SELECTED;
        boolean ex = c.state() == ChipState.EXCLUDED;
        if (buttons) {
            Ui.paint(b, Part.BUTTON, Variant.SECONDARY, chipState(hov && !overX, dis, sel, ex), x, y, w, PLAIN_H);
        } else {
            Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov && !overX, dis, sel, ex), x, y, w, PLAIN_H);
        }
        float ty = UiText.centerY(y, PLAIN_H, TextRole.BODY);
        float cx = x + plainPad();
        int fg = Ui.text(dis ? Tone.DISABLED : ex ? Tone.DANGER : (sel && !buttons) || hov && !overX ? Tone.LINK_HOVER
                : Tone.PRIMARY);
        if (ex) {
            b.text(MINUS, cx, ty, TextRole.BODY, fg);
            cx += bw(MINUS);
        }
        float right = x + w - plainPad();
        float tail = 0f;
        Component count = c.count() >= 0 ? Component.literal(Integer.toString(c.count())) : null;
        if (count != null) {
            tail += 4f + bw(count);
        }
        if (c.removable()) {
            tail += 4f + bw(X);
        }
        float tw;
        if (c.tag() && !dis && !ex) {
            // 标签前的「#」是灰字，名字照常
            b.text(HASH, cx, ty, TextRole.BODY, Ui.text(Tone.SECONDARY));
            float hw = bw(HASH);
            tw = hw + b.textEllipsized(c.label(), cx + hw, ty, Math.max(0f, right - tail - cx - hw), TextRole.BODY, fg);
        } else {
            tw = b.textEllipsized(text(c), cx, ty, Math.max(0f, right - tail - cx), TextRole.BODY, fg);
        }
        float nx = cx + tw;
        if (count != null) {
            b.text(count, nx + 4f, ty, TextRole.BODY, Ui.text(Tone.SECONDARY));
            nx += 4f + bw(count);
        }
        if (c.removable()) {
            b.text(X, nx + 4f, ty, TextRole.BODY, Ui.text(overX ? Tone.DANGER : Tone.SECONDARY));
        }
    }

    private void drawChip(UiBatch b, Chip<T> c, float x, float y, float w, boolean hov, boolean overX) {
        if (plain()) {
            drawPlainChip(b, c, x, y, w, hov, overX);
            return;
        }
        int fg = Ui.text(switch (c.state()) {
            case SELECTED -> Tone.SELECTED;
            case EXCLUDED -> Tone.DANGER_SOFT;
            default -> Tone.SECONDARY;
        });
        boolean dis = c.state() == ChipState.DISABLED;
        if (dis) {
            Opacity.push(Ui.palette().disabledAlpha());
        }
        try {
            Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov, dis, c.state() == ChipState.SELECTED,
                    c.state() == ChipState.EXCLUDED), x, y, w, H);
            float cx = x + PAD;
            float iy = y + (H - UiTheme.ICON_SMALL) / 2f;
            if (c.state() == ChipState.SELECTED) {
                b.icon(UiIcon.CHECK, cx, iy, UiTheme.ICON_SMALL, fg);
                cx += UiTheme.ICON_SMALL + UiTheme.S1;
            } else if (c.state() == ChipState.EXCLUDED) {
                float my = b.snap(y + H / 2f);
                b.quad(cx + 1.5f, my - b.px(), cx + UiTheme.ICON_SMALL - 1.5f, my + b.px(), Ui.text(Tone.DANGER));
                cx += UiTheme.ICON_SMALL + UiTheme.S1;
            }
            float right = x + w - PAD - (c.removable() ? UiTheme.ICON_SMALL + UiTheme.S1 : 0f);
            String count = c.count() >= 0 ? Integer.toString(c.count()) : null;
            float countW = count == null ? 0f : UiText.width(count, TextRole.CAPTION) + UiTheme.S2;
            float tw = b.textEllipsized(text(c), cx, UiText.centerY(y, H, TextRole.CAPTION), right - cx - countW,
                    TextRole.CAPTION, hov && c.state() == ChipState.NORMAL ? Ui.text(Tone.PRIMARY) : fg);
            if (count != null) {
                b.text(Component.literal(count), cx + tw + UiTheme.S2, UiText.centerY(y, H, TextRole.CAPTION),
                        TextRole.CAPTION, Ui.text(Tone.HINT));
            }
            if (c.removable()) {
                b.icon(UiIcon.CLOSE, x + w - PAD - UiTheme.ICON_SMALL, iy, UiTheme.ICON_SMALL,
                        Ui.text(overX ? Tone.PRIMARY : Tone.HINT));
            }
        } finally {
            if (dis) {
                Opacity.pop();
            }
        }
    }

    private void drawInk(UiBatch b, Slot s, float x, float y, boolean hov, float mx) {
        x = (float) Math.floor(x);
        y = (float) Math.floor(y);
        if (s.kind() == 2) {
            int c = Ui.text(onAdd == null ? Tone.DISABLED : hov ? Tone.LINK_HOVER : Tone.LINK);
            Component t = addText();
            b.text(t, x, y + 1f, TextRole.BODY, c);
            b.quad(x, y + 9f, x + bw(t), y + 10f, c);
            return;
        }
        if (s.kind() == 1) {
            Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov, false, false, false), x, y, s.w(), 10f);
            b.text(moreText(s.index()), x + 3f, y + 1f, TextRole.BODY, Ui.text(Tone.PRIMARY));
            return;
        }
        Chip<T> c = chips.get(s.index());
        boolean dis = c.state() == ChipState.DISABLED;
        boolean red = c.state() == ChipState.SELECTED || c.state() == ChipState.EXCLUDED;
        Ui.paint(b, Part.CHIP, Variant.DEFAULT, chipState(hov && !overRemove(s, mx), dis,
                c.state() == ChipState.SELECTED, c.state() == ChipState.EXCLUDED), x, y, s.w(), 10f);
        int fg = Ui.text(dis ? Tone.DISABLED : red ? Tone.SELECTED : Tone.PRIMARY);
        float cx = x + 3f;
        if (c.state() == ChipState.EXCLUDED) {
            b.text(MINUS, cx, y + 1f, TextRole.BODY, fg);
            cx += bw(MINUS);
        }
        if (c.tag() && !dis && !red) {
            // 原型 .tag .h：普通标签前的「#」是褪色墨
            b.text(HASH, cx, y + 1f, TextRole.BODY, Ui.text(Tone.SECONDARY));
            b.text(c.label(), cx + bw(HASH), y + 1f, TextRole.BODY, fg);
        } else {
            b.text(text(c), cx, y + 1f, TextRole.BODY, fg);
        }
        cx += bw(text(c));
        if (c.count() >= 0) {
            Component n = Component.literal(Integer.toString(c.count()));
            b.text(n, cx + 2f, y + 1f, TextRole.BODY, Ui.text(Tone.SECONDARY));
            cx += 2f + bw(n);
        }
        if (c.removable()) {
            b.text(X, cx + 2f, y + 1f, TextRole.BODY, Ui.text(hov && overRemove(s, mx) ? Tone.PRIMARY : Tone.SECONDARY));
        }
    }
}
