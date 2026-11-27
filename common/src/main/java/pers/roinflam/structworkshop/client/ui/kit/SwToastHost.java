package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.Palette;
import pers.roinflam.structworkshop.client.ui.theme.Part;
import pers.roinflam.structworkshop.client.ui.theme.PartState;
import pers.roinflam.structworkshop.client.ui.theme.Surface;
import pers.roinflam.structworkshop.client.ui.theme.Tone;
import pers.roinflam.structworkshop.client.ui.theme.Ui;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.data.ToastKind;

/**
 * 界面内的提示条（每个 SwScreen 一个，用 {@link SwScreen#toasts()} 取）：底部居中的胶囊，最多同时三条，新的在最下面。
 * 停留普通 4 s、带操作 6 s、出错 8 s，鼠标停在上面时不走表；进出 160 ms 上滑淡入 / 淡出。
 */
public final class SwToastHost {
    private static final int MAX = 3;
    private static final float H = 18f;
    private static final float GAP = UiTheme.S2;
    private static final float BOTTOM = 14f;

    private ToastKind lastKind;
    private Component lastText;
    private final List<Entry> entries = new ArrayList<>();

    private static final class Entry {
        final ToastKind kind;
        final Component text;
        @Nullable
        final Component action;
        @Nullable
        final Runnable onAction;
        final long durationMs;
        final Anim appear = new Anim(0f);
        final Anim slot = new Anim(0f);
        long remainingMs;
        long lastNs;
        boolean leaving;
        // 这一帧的位置
        float x;
        float y;
        float w;
        float h = H;
        float actionX;
        float actionW;

        Entry(ToastKind kind, Component text, @Nullable Component action, @Nullable Runnable onAction) {
            this.kind = kind;
            this.text = text;
            this.action = action;
            this.onAction = onAction;
            this.durationMs = LayoutMath.toastDurationMs(action != null, kind == ToastKind.ERROR);
            this.remainingMs = durationMs;
            this.lastNs = System.nanoTime();
            appear.animateTo(1f, slideRight() ? SLIDE_MS : Ui.motion().base(), Easing.OUT_CUBIC);
        }
    }

    /**
     * 原版进度提示条的样子（Motion.toast = SLIDE_RIGHT）：右上角一条条往下排，32 高、至少 160 宽，从右边滑进滑出；
     * 图标 16 在 8, 8（主题按 16 的格换成物品图标），字从 30 起，一行时竖直居中、两行时在 7 和 18。
     */
    private static final float V_H = 32f, V_MIN_W = 160f, V_TEXT_X = 30f, V_PAD_R = 8f;
    /** 原版提示条滑进滑出各 600 ms。 */
    private static final int SLIDE_MS = 600;

    private static boolean slideRight() {
        return Ui.motion().toast() == pers.roinflam.structworkshop.client.ui.theme.Motion.ToastMotion.SLIDE_RIGHT;
    }

    public void show(ToastKind kind, Component text) {
        show(kind, text, null, null);
    }

    /** 带一个操作按钮的提示，点按钮时执行 onAction。 */
    public void show(ToastKind kind, Component text, @Nullable Component action, @Nullable Runnable onAction) {
        this.lastKind = kind;
        this.lastText = text;
        entries.add(new Entry(kind, text, action, onAction));
        int alive = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            if (!e.leaving && ++alive > MAX) {
                leave(e);
            }
        }
    }

    /** 最近一条提示的种类，没有时为 null。 */
    @Nullable
    public ToastKind lastKind() {
        return lastKind;
    }

    /** 最近一条提示的文字，没有时为 null。 */
    @Nullable
    public Component lastText() {
        return lastText;
    }

    /** 现在还显示着几条。 */
    public int visibleCount() {
        int n = 0;
        for (Entry e : entries) {
            if (!e.leaving) {
                n++;
            }
        }
        return n;
    }

    private static void leave(Entry e) {
        if (!e.leaving) {
            e.leaving = true;
            e.appear.animateTo(0f, slideRight() ? SLIDE_MS : Ui.motion().base(), Easing.IN_CUBIC);
        }
    }

    static UiIcon iconOf(ToastKind kind) {
        return switch (kind) {
            case OK -> UiIcon.SUCCESS;
            case WARN -> UiIcon.WARNING;
            case ERROR -> UiIcon.ERROR;
            default -> UiIcon.INFO;
        };
    }

    /** 提示种类的图标色，取 p 这套配色里的成功 / 警告 / 危险 / 信息色。 */
    static int colorOf(ToastKind kind, Palette p) {
        return switch (kind) {
            case OK -> p.success();
            case WARN -> p.warning();
            case ERROR -> p.danger();
            default -> p.info();
        };
    }

    private void layout(float uiW, float uiH) {
        if (slideRight()) {
            layoutRight(uiW);
            return;
        }
        float y = uiH - BOTTOM;
        int index = 0;
        for (int i = entries.size() - 1; i >= 0; i--) {
            Entry e = entries.get(i);
            float textW = UiText.width(e.text, TextRole.BODY);
            float actW = e.action == null ? 0f : UiText.width(e.action, TextRole.BODY) + UiTheme.S4;
            float maxText = Math.min(360f, uiW - 40f) - actW;
            e.w = UiTheme.S4 + UiTheme.ICON + UiTheme.S3 + Math.min(textW, maxText) + actW + UiTheme.S5;
            e.x = LayoutMath.snap((uiW - e.w) / 2f, UiCanvas.current().s());
            if (!e.leaving) {
                e.slot.animateTo(index, Ui.motion().base(), Easing.IN_OUT_CUBIC);
                index++;
            }
            e.y = y - H - e.slot.value() * (H + GAP);
            e.actionW = actW;
            e.actionX = e.x + e.w - UiTheme.S5 - actW + UiTheme.S4;
        }
    }

    /** 字最宽多少：一行放不下就折成两行（第二行再放不下截短）。 */
    private static float rightTextMax(float uiW, float actW) {
        return Math.max(40f, Math.min(240f, uiW - 40f) - actW);
    }

    private void layoutRight(float uiW) {
        int index = 0;
        for (Entry e : entries) {
            float textW = UiText.width(e.text, TextRole.BODY);
            float actW = e.action == null ? 0f : UiText.width(e.action, TextRole.BODY) + UiTheme.S4;
            float text = Math.min(textW, rightTextMax(uiW, actW));
            e.w = (float) Math.ceil(Math.max(V_MIN_W, V_TEXT_X + text + actW + V_PAD_R));
            e.h = V_H;
            e.x = uiW - e.w;
            // 走的那条原地滑出，后面的直接补位（原版不挪动画）
            e.y = index * V_H;
            if (!e.leaving) {
                index++;
            }
            e.actionW = actW;
            e.actionX = e.x + e.w - V_PAD_R - actW + UiTheme.S4;
        }
    }

    private void renderRight(UiBatch b, Entry e, float uiW, float mx, float my, boolean hover) {
        float x = b.snap(e.x + (1f - e.appear.value()) * e.w);
        float y = b.snap(e.y);
        Ui.paint(b, Part.TOAST, PartState.NORMAL, x, y, e.w, V_H);
        b.icon(iconOf(e.kind), x + 8f, y + 8f, 16f, colorOf(e.kind, Ui.palette()));
        float tx = x + V_TEXT_X;
        float max = rightTextMax(uiW, e.actionW);
        List<net.minecraft.util.FormattedCharSequence> lines = UiText.width(e.text, TextRole.BODY) <= max
                ? List.of(e.text.getVisualOrderText()) : UiText.wrap(e.text, max, TextRole.BODY);
        if (lines.size() <= 1) {
            if (!lines.isEmpty()) {
                b.text(lines.get(0), tx, y + 12f, TextRole.BODY, Ui.style(Tone.PRIMARY, Surface.TOAST));
            }
        } else {
            b.text(lines.get(0), tx, y + 7f, TextRole.BODY, Ui.style(Tone.PRIMARY, Surface.TOAST));
            b.text(lines.get(1), tx, y + 18f, TextRole.BODY, Ui.style(Tone.PRIMARY, Surface.TOAST));
        }
        if (e.action != null) {
            boolean overAction = hover && mx >= e.actionX - UiTheme.S2;
            b.text(e.action, x + e.w - V_PAD_R - e.actionW + UiTheme.S4, y + 12f, TextRole.BODY,
                    Ui.style(overAction ? Tone.LINK_HOVER : Tone.LINK, Surface.TOAST));
        }
    }

    boolean contains(float mx, float my, float uiW, float uiH) {
        if (entries.isEmpty()) {
            return false;
        }
        layout(uiW, uiH);
        for (Entry e : entries) {
            if (!e.leaving && mx >= e.x && mx < e.x + e.w && my >= e.y && my < e.y + e.h) {
                return true;
            }
        }
        return false;
    }

    boolean mouseClicked(float mx, float my, int button, float uiW, float uiH) {
        if (!contains(mx, my, uiW, uiH)) {
            return false;
        }
        for (Entry e : entries) {
            if (e.leaving || !(mx >= e.x && mx < e.x + e.w && my >= e.y && my < e.y + e.h)) {
                continue;
            }
            if (e.onAction != null && mx >= e.actionX - UiTheme.S2) {
                e.onAction.run();
            }
            leave(e);
            return true;
        }
        return true;
    }

    void render(GuiGraphics g, float uiW, float uiH, float mx, float my) {
        if (entries.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        layout(uiW, uiH);
        for (Entry e : new ArrayList<>(entries)) {
            boolean hover = mx >= e.x && mx < e.x + e.w && my >= e.y && my < e.y + e.h;
            long dt = (now - e.lastNs) / 1_000_000L;
            e.lastNs = now;
            if (!hover && !e.leaving) {
                e.remainingMs -= dt;
                if (e.remainingMs <= 0) {
                    leave(e);
                }
            }
            float a = e.appear.value();
            if (e.leaving && !e.appear.running()) {
                entries.remove(e);
                continue;
            }
            if (slideRight()) {
                try (UiBatch b = UiBatch.begin(g)) {
                    renderRight(b, e, uiW, mx, my, hover);
                }
                continue;
            }
            float lift = (1f - a) * 6f;
            Opacity.push(a);
            try (UiBatch b = UiBatch.begin(g)) {
                float y = b.snap(e.y + lift);
                Ui.paint(b, Part.TOAST, PartState.NORMAL, e.x, y, e.w, H);
                float ix = e.x + UiTheme.S4;
                b.icon(iconOf(e.kind), ix, y + (H - UiTheme.ICON) / 2f, UiTheme.ICON, colorOf(e.kind, Ui.palette()));
                float tx = ix + UiTheme.ICON + UiTheme.S3;
                float maxText = e.w - (tx - e.x) - UiTheme.S5 - e.actionW;
                b.textEllipsized(e.text, tx, UiText.centerY(y, H, TextRole.BODY), maxText, TextRole.BODY,
                        Ui.text(Tone.PRIMARY, Surface.TOAST));
                if (e.action != null) {
                    boolean overAction = hover && mx >= e.actionX - UiTheme.S2;
                    b.text(e.action, e.actionX, UiText.centerY(y, H, TextRole.BODY), TextRole.BODY,
                            Ui.text(overAction ? Tone.LINK_HOVER : Tone.LINK, Surface.TOAST));
                }
            } finally {
                Opacity.pop();
            }
        }
    }
}
