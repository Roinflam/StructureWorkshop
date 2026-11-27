package pers.roinflam.structworkshop.client.ui.theme;

/**
 * 画一个部件时它的状态。各标志按部件解释：selected = 按钮 / 页签 / 几选一的当前项、复选框和开关的「开」、
 * 列表行和分类行的选中；open = 下拉展开、分组展开、图标按钮的弹层开着；excluded = 复选框 / 词条的「排除」；
 * inactive = 列表行的条目没启用（行照样能点，和 disabled 不是一回事）；multi = 列表行多选中；error = 输入出错。
 * 几个标志可以同时为真，比如「禁用但选中」= disabled &amp;&amp; selected。
 *
 * <p>hoverT / pressT 是控件现有的悬停、按下过渡量（0..1），工坊拿它们做渐变；贴图主题只看 {@link #look()}。
 * selectT 是「选中 / 开」的过渡量：复选框的勾淡入、开关的滑块位置（带回弹时会略超出 0..1），没有过渡的部件
 * 等于 selected 折成的 0 或 1。滑条的已选段（SLIDER_FILL）借它传已选的比例。
 *
 * <p>tint 是部件的数据色（ARGB），由内容决定、不由主题决定，比如档位滑条每一档的稀有度色；0 = 没有，主题自己取色。
 * 主题可以不理它（贴图主题的档位按自己的样子画）。
 */
public record PartState(boolean hovered, boolean pressed, boolean disabled, boolean focused,
                        boolean selected, boolean error, boolean open,
                        boolean excluded, boolean inactive, boolean multi,
                        float hoverT, float pressT, float selectT, int tint) {
    public static final PartState NORMAL = new PartState(false, false, false, false, false, false, false,
            false, false, false, 0f, 0f);

    /** 没有数据色的部件。 */
    public PartState(boolean hovered, boolean pressed, boolean disabled, boolean focused,
                     boolean selected, boolean error, boolean open,
                     boolean excluded, boolean inactive, boolean multi,
                     float hoverT, float pressT, float selectT) {
        this(hovered, pressed, disabled, focused, selected, error, open, excluded, inactive, multi,
                hoverT, pressT, selectT, 0);
    }

    /** 没有选中过渡的部件：selectT 跟着 selected 取 0 或 1。 */
    public PartState(boolean hovered, boolean pressed, boolean disabled, boolean focused,
                     boolean selected, boolean error, boolean open,
                     boolean excluded, boolean inactive, boolean multi,
                     float hoverT, float pressT) {
        this(hovered, pressed, disabled, focused, selected, error, open, excluded, inactive, multi,
                hoverT, pressT, selected ? 1f : 0f, 0);
    }

    public PartState withSelected(boolean v) {
        return new PartState(hovered, pressed, disabled, focused, v, error, open, excluded, inactive, multi,
                hoverT, pressT, v ? 1f : 0f, tint);
    }

    /** 选中过渡量；selected 按 0.5 为界折成布尔。 */
    public PartState withSelectT(float t) {
        return new PartState(hovered, pressed, disabled, focused, t >= 0.5f, error, open, excluded, inactive, multi,
                hoverT, pressT, t, tint);
    }

    public PartState withFocused(boolean v) {
        return new PartState(hovered, pressed, disabled, v, selected, error, open, excluded, inactive, multi,
                hoverT, pressT, selectT, tint);
    }

    public PartState withError(boolean v) {
        return new PartState(hovered, pressed, disabled, focused, selected, v, open, excluded, inactive, multi,
                hoverT, pressT, selectT, tint);
    }

    public PartState withOpen(boolean v) {
        return new PartState(hovered, pressed, disabled, focused, selected, error, v, excluded, inactive, multi,
                hoverT, pressT, selectT, tint);
    }

    public PartState withExcluded(boolean v) {
        return new PartState(hovered, pressed, disabled, focused, selected, error, open, v, inactive, multi,
                hoverT, pressT, selectT, tint);
    }

    public PartState withInactive(boolean v) {
        return new PartState(hovered, pressed, disabled, focused, selected, error, open, excluded, v, multi,
                hoverT, pressT, selectT, tint);
    }

    public PartState withMulti(boolean v) {
        return new PartState(hovered, pressed, disabled, focused, selected, error, open, excluded, inactive, v,
                hoverT, pressT, selectT, tint);
    }

    public PartState withTint(int argb) {
        return new PartState(hovered, pressed, disabled, focused, selected, error, open, excluded, inactive, multi,
                hoverT, pressT, selectT, argb);
    }

    /** 禁用压过按下，按下压过悬停；别的标志不影响基本外观态，由主题另叠覆盖层。 */
    public Look look() {
        if (disabled) {
            return Look.DISABLED;
        }
        if (pressed) {
            return Look.PRESSED;
        }
        if (hovered) {
            return Look.HOVER;
        }
        return Look.NORMAL;
    }

    /**
     * 悬停、按下用控件真实的状态（拖滑条把手时鼠标移出控件仍算按下），过渡量只给工坊做渐变。
     */
    public static PartState of(boolean hovered, boolean pressed, float hoverT, float pressT, boolean disabled,
                               boolean focused, boolean selected) {
        return new PartState(hovered, pressed, disabled, focused, selected, false, false,
                false, false, false, hoverT, pressT);
    }

    /** 只有过渡量时用：悬停、按下以 0.5 为界折成布尔，贴图主题看的就是这两个布尔。 */
    public static PartState of(float hoverT, float pressT, boolean disabled, boolean focused, boolean selected) {
        return new PartState(hoverT >= 0.5f, pressT >= 0.5f, disabled, focused, selected, false, false,
                false, false, false, hoverT, pressT);
    }
}
