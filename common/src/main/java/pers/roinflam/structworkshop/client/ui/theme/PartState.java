package pers.roinflam.structworkshop.client.ui.theme;

// inactive：列表行的条目没启用，行照样能点，和 disabled 不是一回事。
// tint 是由内容决定的数据色（ARGB，如档位滑条每一档的稀有度色），0 = 没有，主题可以不理。
public record PartState(boolean hovered, boolean pressed, boolean disabled, boolean focused,
                        boolean selected, boolean error, boolean open,
                        boolean excluded, boolean inactive, boolean multi,
                        float hoverT, float pressT, float selectT, int tint) {
    public static final PartState NORMAL = new PartState(false, false, false, false, false, false, false,
            false, false, false, 0f, 0f);

    public PartState(boolean hovered, boolean pressed, boolean disabled, boolean focused,
                     boolean selected, boolean error, boolean open,
                     boolean excluded, boolean inactive, boolean multi,
                     float hoverT, float pressT, float selectT) {
        this(hovered, pressed, disabled, focused, selected, error, open, excluded, inactive, multi,
                hoverT, pressT, selectT, 0);
    }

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

    // 拖滑条把手时鼠标移出控件仍算按下，所以用控件真实的状态
    public static PartState of(boolean hovered, boolean pressed, float hoverT, float pressT, boolean disabled,
                               boolean focused, boolean selected) {
        return new PartState(hovered, pressed, disabled, focused, selected, false, false,
                false, false, false, hoverT, pressT);
    }

    public static PartState of(float hoverT, float pressT, boolean disabled, boolean focused, boolean selected) {
        return new PartState(hoverT >= 0.5f, pressT >= 0.5f, disabled, focused, selected, false, false,
                false, false, false, hoverT, pressT);
    }
}
