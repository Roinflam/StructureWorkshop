package pers.roinflam.structworkshop.client.ui.kit;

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

/**
 * 世界里（没开界面时）弹的提示，挂在原版的提示队列上（右上角滑入滑出由原版管）。
 * 外观和界面内的一致：SURFACE_1 底、暖白描边、顶边品牌线、左侧按种类着色的图标；标题一行、正文一行（超长省略）；只有标题时宽度随文字加到 260，还放不下就折两行。
 * 用游戏自己的 GUI 缩放画（{@link UiCanvas#withGameScale}）。普通停留 5 s，出错 8 s。
 *
 * <p>它挂在原版的提示队列上、和原版的提示排在一起，所以不跟界面主题，一直按工坊的配色和圆角画。
 */
public final class SwWorldToast implements Toast {
    private static final int MIN_W = 160;
    private static final int MAX_W = 260;
    private static final int H = 32;
    /** 固定的外观，不跟当前主题。 */
    private static final UiSkin LOOK = WorkshopSkin.INSTANCE;
    /** 图标和文字左边的位置：左边距 8 + 图标 + 6。 */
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
            try (UiBatch b = UiBatch.begin(g)) {
                float r = LOOK.metrics().radius();
                UiDraw.roundRect(b, 0f, 0f, W, H, r, 0xF5221E1A);
                UiDraw.roundRectStroke(b, 0f, 0f, W, H, r, 1f, LOOK.palette().borderStrong());
                UiDecor.brandLine(b, 0f, 0f, W);
                float ix = 8f;
                b.icon(SwToastHost.iconOf(kind), ix, (H - UiTheme.ICON) / 2f, UiTheme.ICON,
                        SwToastHost.colorOf(kind, LOOK.palette()));
                float tx = TEXT_X;
                float maxW = W - tx - 6f;
                if (body == null) {
                    // 只有一句话时放得下就一行居中，放不下折成两行，不在半句话处截断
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

    /** 第二行往后的文字拼回一串（超过两行时第二行带省略号）。 */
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

    /** 宽度随文字在 160～260 之间取，长的一句话再折成两行。 */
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
