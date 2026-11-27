package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 复选框：10×10、R_XS 圆角，没勾时深井底 + 暖白描边，勾上是铜色底 + 深棕勾；标签在右边，整行可点，Space / Enter 切换。
 * 对话框里「以后不再询问」之类的勾选项用它（开关 SwToggle 用于设置项）。
 */
public class SwCheckbox extends SwWidget {
    private static final float BOX = 10f;
    /** 图册的方框贴图 11×10（框 9×9 在左下，勾尖甩出右上角），字隔 2 跟在后面。 */
    private static final float BOOK_BOX_W = 11f, BOOK_GAP = 2f;

    private static boolean book() {
        return Ui.skin() instanceof pers.roinflam.structworkshop.client.ui.theme.BookSkin;
    }

    /** 经典菜单：原版 20 见方的复选框，字在框右 4，白字。 */
    private static final float PLAIN_BOX = 20f, PLAIN_GAP = 4f;

    private static boolean plain() {
        return Ui.skin().plainControls();
    }

    private float square;
    private float squareGap;

    /** 大于 0 时画成这么大的方框、字隔 gap 白字（进度主题表单里的 20 见方复选框），不看主题的默认尺寸。 */
    public SwCheckbox square(float size, float gap) {
        this.square = size;
        this.squareGap = gap;
        return this;
    }

    private float boxW() {
        return square > 0f ? square : book() ? BOOK_BOX_W : plain() ? PLAIN_BOX : BOX;
    }

    private float boxH() {
        return square > 0f ? square : plain() ? PLAIN_BOX : BOX;
    }

    private float textGap() {
        return square > 0f ? squareGap : book() ? BOOK_GAP : plain() ? PLAIN_GAP : UiTheme.S3;
    }

    private final BooleanConsumer onChange;
    private boolean value;
    private final Anim check;

    public SwCheckbox(Component label, boolean value, BooleanConsumer onChange) {
        super(label);
        this.value = value;
        this.onChange = onChange;
        this.check = new Anim(value ? 1f : 0f);
    }

    public boolean value() {
        return value;
    }

    public void setValue(boolean v, boolean notify) {
        this.value = v;
        check.animateTo(v ? 1f : 0f, Ui.motion().fast(), Easing.OUT_CUBIC);
        if (notify) {
            onChange.accept(v);
        }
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
        if (interactive()) {
            setValue(!value, true);
        }
    }

    @Override
    public float preferredWidth() {
        return boxW() + textGap() + UiText.width(getMessage(), TextRole.BODY);
    }

    @Override
    public float preferredHeight(float width) {
        return square > 0f ? square : plain() ? PLAIN_BOX : Ui.metrics().buttonSmallH();
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        float hover = hoverAmount();
        float c = Math.max(0f, Math.min(1f, check.value()));
        try (UiBatch b = UiBatch.begin(g)) {
            float bx = fx();
            float bh = boxH();
            float by = b.snap(fy() + (fh() - bh) / 2f);
            float bw = boxW();
            Ui.paint(b, Part.CHECKBOX, partState(hover, 0f).withSelectT(c), bx, by, bw, bh);
            if (showFocusRing()) {
                drawFocus(b, Part.CHECKBOX, bx, by, bw, bh);
            }
            b.textEllipsized(getMessage(), bx + bw + textGap(), UiText.centerY(fy(), fh(), TextRole.BODY),
                    fw() - bw - textGap(), TextRole.BODY,
                    stateColor(Ui.text(value || plain() || square > 0f ? Tone.PRIMARY : Tone.SECONDARY)));
        }
    }
}
