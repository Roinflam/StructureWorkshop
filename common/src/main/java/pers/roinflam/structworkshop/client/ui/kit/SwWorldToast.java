package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Ui;
import pers.roinflam.structworkshop.client.ui.theme.UiSkin;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopSkin;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import pers.roinflam.structworkshop.data.ToastKind;

// 挂在原版的提示队列上，和原版的提示排在一起，所以只跟月夜像素（结构库外也是像素画法），别的主题一律按工坊的配色和圆角画。
// 用游戏自己的 GUI 缩放画（UiCanvas.withGameScale）。
public final class SwWorldToast implements Toast {
    private static final int MIN_W = 160;
    private static final int MAX_W = 260;
    private static final int H = 32;
    private static final UiSkin LOOK = WorkshopSkin.INSTANCE;
    private static final float TEXT_X = 8f + UiTheme.ICON + 6f;

    private final ToastKind kind;
    private final Component title;
    @Nullable
    private final Component body;
    private final long durationMs;
    private int w = -1;

    private SwWorldToast(ToastKind kind, Component title, @Nullable Component body) {
        this.kind = kind;
        this.title = title;
        this.body = body;
        this.durationMs = kind == ToastKind.ERROR ? 8000L : 5000L;
    }

    public static void show(ToastKind kind, Component title, @Nullable Component body) {
        Minecraft.getInstance().getToasts().addToast(new SwWorldToast(kind, title, body));
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent toasts, long timeSinceLastVisible) {
        int W = width();
        UiCanvas.withGameScale(g, () -> {
            boolean pixel = pers.roinflam.structworkshop.client.ui.theme.MoonlitKit.on();
            if (pixel) {
                pers.roinflam.structworkshop.client.ui.theme.MoonlitChrome.settle();
            }
            try (UiBatch b = UiBatch.begin(g)) {
                if (pixel) {
                    pers.roinflam.structworkshop.client.ui.theme.MoonlitChrome.toast(b, 0f, 0f, W - 2f, H - 2f);
                } else {
                    float r = LOOK.metrics().radius();
                    UiDraw.roundRect(b, 0f, 0f, W, H, r, 0xF5221E1A);
                    UiDraw.roundRectStroke(b, 0f, 0f, W, H, r, 1f, LOOK.palette().borderStrong());
                    UiDecor.brandLine(b, 0f, 0f, W);
                }
                float ix = 8f;
                b.icon(SwToastHost.iconOf(kind), ix, (H - UiTheme.ICON) / 2f, UiTheme.ICON,
                        SwToastHost.colorOf(kind, pixel ? Ui.palette() : LOOK.palette()));
                float tx = TEXT_X;
                float maxW = W - tx - 6f;
                if (body == null) {
                    List<FormattedCharSequence> lines = UiText.wrap(title, maxW, TextRole.BODY);
                    if (lines.size() <= 1) {
                        b.textEllipsized(title, tx, UiText.centerY(0f, H, TextRole.BODY), maxW, TextRole.BODY,
                                UiTheme.TEXT_PRIMARY);
                    } else {
                        b.text(lines.get(0), tx, 6f, TextRole.BODY, UiTheme.TEXT_PRIMARY);
                        FormattedCharSequence second = lines.size() == 2 ? lines.get(1)
                                : UiText.ellipsize(Component.literal(rest(lines)), maxW, TextRole.BODY);
                        b.text(second, tx, 17f, TextRole.BODY, UiTheme.TEXT_PRIMARY);
                    }
                } else {
                    b.textEllipsized(title, tx, 7f, maxW, TextRole.BODY, UiTheme.TEXT_PRIMARY);
                    b.textEllipsized(body, tx, 18f, maxW, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
                }
            }
        });
        return timeSinceLastVisible >= durationMs ? Visibility.HIDE : Visibility.SHOW;
    }

    private static String rest(List<FormattedCharSequence> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < lines.size(); i++) {
            lines.get(i).accept((idx, style, cp) -> {
                sb.appendCodePoint(cp);
                return true;
            });
        }
        return sb.toString();
    }

    @Override
    public int width() {
        if (w < 0) {
            float text = UiText.width(title, TextRole.BODY);
            if (body != null) {
                text = Math.max(text, UiText.width(body, TextRole.CAPTION));
            }
            w = Math.max(MIN_W, Math.min(MAX_W, (int) Math.ceil(TEXT_X + text + 8f)));
        }
        return w;
    }

    @Override
    public int height() {
        return H;
    }
}
