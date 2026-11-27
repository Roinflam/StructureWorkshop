package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 只有图标的小按钮（16×16、幽灵样式），必须带悬停提示（提示里写快捷键）；可当开关用（toggled 时铜色 16% 底 + 亮铜图标）。
 * 尺寸 SM 14、MD 16、LG 22。
 */
public class SwIconButton extends SwWidget {
    private final UiIcon icon;
    private final Runnable onPress;
    private boolean toggled;
    private SwButton.Size size = SwButton.Size.MD;

    public SwIconButton(UiIcon icon, Component tooltip, Runnable onPress) {
        super(tooltip);
        this.icon = icon;
        this.onPress = onPress;
        tooltip(SwTooltip.of(tooltip));
    }

    private Component text;

    /** 不画图标、写一段可点的字（图册详情头里名字后面的「…」）；平时蓝字，悬停、按下变黑。 */
    public SwIconButton text(Component text) {
        this.text = text;
        return this;
    }

    public SwIconButton toggled(boolean v) {
        this.toggled = v;
        return this;
    }

    public boolean toggled() {
        return toggled;
    }

    public SwIconButton size(SwButton.Size size) {
        this.size = size;
        return this;
    }

    public UiIcon icon() {
        return icon;
    }

    private float side;

    /** 指定边长（进度主题 20 的方框按钮），不看 size。 */
    public SwIconButton side(float v) {
        this.side = v;
        return this;
    }

    /** 边长。 */
    public float side() {
        if (side > 0f) {
            return side;
        }
        return switch (size) {
            case SM -> 14f;
            case LG -> 22f;
            default -> 16f;
        };
    }

    @Override
    public float preferredHeight(float width) {
        return side();
    }

    @Override
    public float preferredWidth() {
        return side();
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
            onPress.run();
        }
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        float press = pressAmount();
        float x = fx();
        float y = fy();
        float w = fw();
        float h = fh();
        try (UiBatch b = UiBatch.begin(g)) {
            Ui.paint(b, Part.ICON_BUTTON, partState(hover, press).withSelected(toggled), x, y, w, h);
            if (showFocusRing()) {
                drawFocus(b, Part.ICON_BUTTON, x, y, w, h);
            }
            if (text != null) {
                int c = Ui.text(!active ? Tone.DISABLED : hover > 0.5f || press > 0.5f ? Tone.LINK_HOVER : Tone.LINK);
                b.text(text, x, y + 1f, TextRole.BODY, c);
                return;
            }
            int color = toggled ? Ui.text(Tone.LINK_HOVER, Surface.BUTTON)
                    : UiTheme.lerp(Ui.text(Tone.SECONDARY, Surface.BUTTON), Ui.text(Tone.PRIMARY, Surface.BUTTON), hover);
            if (Ui.skin().stateText()) {
                // 贴图主题和带字按钮一样只看状态：原版灰按钮上的弱字几乎看不见
                color = Ui.text(!active ? Tone.DISABLED : toggled || hover >= 0.5f || press >= 0.5f ? Tone.LINK_HOVER
                        : Tone.PRIMARY, Surface.BUTTON);
            }
            float is = size == SwButton.Size.LG ? 12f : UiTheme.ICON;
            float dy = press > 0.5f ? Ui.metrics().pressSink() * b.px() : 0f;
            b.icon(icon, x + (w - is) / 2f, y + (h - is) / 2f + dy, is, color);
        }
    }
}
