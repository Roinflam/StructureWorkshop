package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 开关（设计 10.5）：轨道 20×11（小号 16×9）胶囊，关是 SURFACE_3 + 暖白描边，开是铜色渐变；
 * 奶白滑块直径 8 带一点投影，BASE 时长 easeOutBack 滑过去，按住时拉宽到 10。
 * 有标签时标签在左、开关靠右，整行可点；Space / Enter 切换。
 */
public class SwToggle extends SwWidget {
    private final BooleanConsumer onChange;
    private boolean value;
    private boolean small;
    private float square;
    private final Anim knob;

    public SwToggle(Component label, boolean value, BooleanConsumer onChange) {
        super(label);
        this.value = value;
        this.onChange = onChange;
        this.knob = new Anim(value ? 1f : 0f);
    }

    public boolean value() {
        return value;
    }

    /** notify 为真时回调 onChange（值没变也回调，由调用方决定要不要先比较）。 */
    public void setValue(boolean v, boolean notify) {
        this.value = v;
        knob.animateTo(v ? 1f : 0f, Ui.motion().base(), Easing.OUT_BACK);
        if (notify) {
            onChange.accept(v);
        }
    }

    public SwToggle small(boolean v) {
        this.small = v;
        return this;
    }

    public boolean isSmall() {
        return small;
    }

    /** 大于 0 时画成这么大的方框（进度主题的标题条复选），不看主题的开关尺寸。 */
    public SwToggle square(float size) {
        this.square = size;
        return this;
    }

    private boolean stateText;

    /** 方框右边隔 6 写「开 / 关」（进度主题专业页的开关行），高度就是方框高。 */
    public SwToggle stateText(boolean v) {
        this.stateText = v;
        return this;
    }

    private Component stateLabel() {
        return Component.translatable(value ? "structworkshop.ui.toggle.on" : "structworkshop.ui.toggle.off");
    }

    private float trackW() {
        if (square > 0f) {
            return square;
        }
        if (Ui.skin().plainControls()) {
            return CHECK;
        }
        return small ? 16f : 20f;
    }

    /** 经典菜单画成原版复选框：20 见方的框在左、字在框右 4。 */
    private static final float CHECK = 20f, CHECK_GAP = 4f;

    private float trackH() {
        if (square > 0f) {
            return square;
        }
        if (Ui.skin().plainControls()) {
            return CHECK;
        }
        return small ? 9f : 11f;
    }

    @Override
    public float preferredWidth() {
        if (stateText) {
            return trackW() + 6f + (float) Math.ceil(UiText.width(stateLabel(), TextRole.BODY));
        }
        float label = getMessage().getString().isEmpty() ? 0f
                : UiText.width(getMessage(), TextRole.BODY) + (Ui.skin().plainControls() ? CHECK_GAP : UiTheme.S5);
        return label + trackW();
    }

    @Override
    public float preferredHeight(float width) {
        if (stateText) {
            return trackH();
        }
        return getMessage().getString().isEmpty() ? trackH() + 4f : Ui.metrics().buttonH();
    }

    @Override
    protected boolean clickable() {
        return true;
    }

    @Override
    protected void playPressSound() {
        playClickSound();
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        if (active && !readOnly()) {
            setValue(!value, true);
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        float press = pressAmount();
        float tw = trackW();
        float th = trackH();
        boolean hasLabel = !getMessage().getString().isEmpty();
        try (UiBatch b = UiBatch.begin(g)) {
            boolean plain = Ui.skin().plainControls();
            float tx = hasLabel && !plain ? fx() + fw() - tw : fx();
            float ty = b.snap(fy() + (fh() - th) / 2f);
            tx = b.snap(tx);
            Ui.paint(b, Part.TOGGLE, partState(hover, press).withSelectT(knob.value()), tx, ty, tw, th);
            if (showFocusRing()) {
                drawFocus(b, Part.TOGGLE, tx, ty, tw, th);
            }
            if (stateText) {
                b.text(stateLabel(), tx + tw + 6f, UiText.centerY(ty, th, TextRole.BODY), TextRole.BODY,
                        Ui.text(active ? Tone.PRIMARY : Tone.DISABLED));
            } else if (hasLabel && plain) {
                b.textEllipsized(getMessage(), tx + tw + CHECK_GAP, UiText.centerY(fy(), fh(), TextRole.BODY),
                        fw() - tw - CHECK_GAP, TextRole.BODY, stateColor(Ui.text(Tone.PRIMARY)));
            } else if (hasLabel) {
                b.textEllipsized(getMessage(), fx(), UiText.centerY(fy(), fh(), TextRole.BODY),
                        fw() - tw - UiTheme.S4, TextRole.BODY, Ui.text(Tone.PRIMARY));
            }
        }
    }
}
