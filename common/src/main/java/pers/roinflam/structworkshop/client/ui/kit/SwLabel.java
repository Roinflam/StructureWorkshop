package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.Variant;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class SwLabel extends SwWidget {
    public enum Tone { PLAIN, INFO, WARNING, DANGER, SUCCESS }

    private Component text;
    private TextRole role = TextRole.BODY;
    private int color;
    // 画的时候再取，换主题跟着变；为空时用 color
    @Nullable
    private pers.roinflam.structworkshop.client.ui.theme.Tone textTone =
            pers.roinflam.structworkshop.client.ui.theme.Tone.SECONDARY;
    private Tone tone = Tone.PLAIN;
    @Nullable
    private UiIcon icon;
    private int maxLines = Integer.MAX_VALUE;
    private boolean centered;

    public SwLabel(Component text) {
        super(text);
        this.text = text;
    }

    public SwLabel text(Component text) {
        this.text = text;
        setMessage(text);
        return this;
    }

    public Component text() {
        return text;
    }

    public SwLabel role(TextRole role) {
        this.role = role;
        return this;
    }

    public SwLabel color(int argb) {
        this.color = argb;
        this.textTone = null;
        return this;
    }

    public SwLabel color(pers.roinflam.structworkshop.client.ui.theme.Tone tone) {
        this.textTone = tone;
        return this;
    }

    private int baseColor() {
        return textTone != null ? Ui.text(textTone) : color;
    }

    public SwLabel tone(Tone tone) {
        this.tone = tone;
        if (icon == null) {
            icon = switch (tone) {
                case INFO -> UiIcon.INFO;
                case WARNING -> UiIcon.WARNING;
                case DANGER -> UiIcon.ERROR;
                case SUCCESS -> UiIcon.SUCCESS;
                default -> null;
            };
        }
        return this;
    }

    public SwLabel icon(@Nullable UiIcon icon) {
        this.icon = icon;
        return this;
    }

    public SwLabel centered(boolean v) {
        this.centered = v;
        return this;
    }

    private float lineH;

    public SwLabel lineHeight(float v) {
        this.lineH = v;
        return this;
    }

    private float lh() {
        return lineH > 0f ? lineH : UiText.lineHeight(role);
    }

    public SwLabel maxLines(int n) {
        this.maxLines = Math.max(1, n);
        return this;
    }

    private float padX() {
        return tone == Tone.PLAIN ? 0f : UiTheme.S4;
    }

    private float padY() {
        return tone == Tone.PLAIN ? 0f : UiTheme.S3;
    }

    private float textX() {
        return padX() + (icon != null ? UiTheme.ICON + UiTheme.S3 : 0f);
    }

    private List<FormattedCharSequence> lines(float width) {
        List<FormattedCharSequence> l = UiText.wrap(text, Math.max(8f, width - textX() - padX()), role);
        return l.size() > maxLines ? l.subList(0, maxLines) : l;
    }

    @Override
    public float preferredHeight(float width) {
        int n = Math.max(1, lines(width).size());
        return n * lh() - 1f + 2f * padY();
    }

    private int toneColor() {
        return switch (tone) {
            case INFO -> Ui.palette().info();
            case WARNING -> Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.WARNING);
            case DANGER -> Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.DANGER);
            case SUCCESS -> Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.SUCCESS);
            default -> baseColor();
        };
    }

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        List<FormattedCharSequence> l = lines(fw());
        boolean cut = UiText.wrap(text, Math.max(8f, fw() - textX() - padX()), role).size() > l.size();
        try (UiBatch b = UiBatch.begin(g)) {
            int tc = toneColor();
            int fg = baseColor();
            if (tone != Tone.PLAIN) {
                Variant v = switch (tone) {
                    case WARNING -> Variant.WARNING;
                    case DANGER -> Variant.DANGER;
                    case SUCCESS -> Variant.SUCCESS;
                    default -> Variant.INFO;
                };
                Ui.paint(b, Part.NOTICE, v, PartState.NORMAL, fx(), fy(), fw(), fh());
                fg = UiTheme.lerp(tc, Ui.text(pers.roinflam.structworkshop.client.ui.theme.Tone.PRIMARY), 0.55f);
            }
            if (icon != null) {
                b.icon(icon, fx() + padX(), fy() + padY() + (UiText.glyphHeight(role) - UiTheme.ICON) / 2f,
                        UiTheme.ICON, tone == Tone.PLAIN ? baseColor() : tc);
            }
            float lh = lh();
            for (int i = 0; i < l.size(); i++) {
                FormattedCharSequence seq = l.get(i);
                if (cut && i == l.size() - 1) {
                    b.text(UiText.ellipsize(Component.literal(toPlain(seq) + "…"), fw() - textX() - padX(),
                            role), fx() + textX(), fy() + padY() + i * lh, role, fg);
                } else if (centered) {
                    float room = fw() - textX() - padX();
                    float lx = (float) Math.floor(fx() + textX() + Math.max(0f, (room - UiText.width(seq, role)) / 2f));
                    b.text(seq, lx, fy() + padY() + i * lh, role, fg);
                } else {
                    b.text(seq, fx() + textX(), fy() + padY() + i * lh, role, fg);
                }
            }
        }
    }

    private static String toPlain(FormattedCharSequence seq) {
        StringBuilder sb = new StringBuilder();
        seq.accept((idx, style, cp) -> {
            sb.appendCodePoint(cp);
            return true;
        });
        return sb.toString();
    }
}
