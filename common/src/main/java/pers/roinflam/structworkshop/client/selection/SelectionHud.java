package pers.roinflam.structworkshop.client.selection;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiBatch;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.item.Wands;

/**
 * 选区杖拿在手上时屏幕边上的小卡片（设计 10.8）：标题和尺寸、两个点的坐标、总格数和维度（或一条警告）、按键提示。
 * 用游戏自己的 GUI 缩放（整段包在 UiCanvas.withGameScale 里），不走结构库界面的倍数。
 * 出现 / 消失 150 ms 淡入淡出带 4 像素位移；F1、F3 时不画。
 */
final class SelectionHud {
    static final SelectionHud INSTANCE = new SelectionHud();

    /**
     * 形状、文字、图标经 ui-kit（UiBatch / UiDraw）画。设成 false 时改用 GuiGraphics.fill / drawString
     * 画个朴素版（ui-kit 出问题时的退路）。
     */
    static final boolean USE_UI_KIT = true;

    private static final float CARD_W = 136f;
    private static final float MARGIN = 6f;
    private static final float PAD = 6f;
    private static final float ROW_GAP = 3f;
    private static final float FADE_MS = 150f;
    private static final float SLIDE = 4f;
    /** 卡片底色 SURFACE_1 的 88% 不透明度。 */
    private static final int CARD_ALPHA = 0xE0;
    private static final long SHADER_WARN_MS = 10_000L;
    /** 按键胶囊：左右内边距、键名和说明之间、两对之间的间距。 */
    private static final float CHIP_PAD_X = 3f;
    private static final float KEY_GAP = 3f;
    private static final float PAIR_GAP = 8f;

    private float shown;
    private long lastFrameMs = Long.MIN_VALUE;
    /** 光影提示：本次游戏里第一次碰到开着光影时显示 10 秒，之后不再出现。 */
    private long shaderWarnStart = Long.MIN_VALUE;
    @Nullable
    private ItemStack iconStack;
    private boolean iconRegistered;

    private SelectionHud() {
    }

    void render(GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        float dt = lastFrameMs == Long.MIN_VALUE ? 0f : Math.min(100f, Math.max(0f, now - lastFrameMs));
        lastFrameMs = now;
        boolean want = wanted(mc);
        if (reduceMotion()) {
            shown = want ? 1f : 0f;
        } else {
            shown = Math.max(0f, Math.min(1f, shown + (want ? dt : -dt) / FADE_MS));
        }
        if (shown <= 0f || mc.player == null || mc.level == null) {
            return;
        }
        // 进入 easeOutCubic、离开 easeInCubic
        float t = want ? 1f - (float) Math.pow(1f - shown, 3) : shown * shown * shown;
        UiCanvas.withGameScale(g, () -> draw(mc, g, screenWidth, screenHeight, t, now));
    }

    private static boolean wanted(Minecraft mc) {
        if (mc.player == null || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen() || !RemoteMod.present()) {
            return false;
        }
        try {
            if (!SwClientConfig.HUD_ENABLED.get()) {
                return false;
            }
        } catch (IllegalStateException notLoaded) {
            // 配置没加载按默认（开）
        }
        return WandInput.holdsWandAnyHand(mc.player);
    }

    private static boolean reduceMotion() {
        try {
            return SwClientConfig.UI_REDUCE_MOTION.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // 内容和排版
    // ------------------------------------------------------------------

    /** 一行里连着画的几段文字（尺寸的 X×Y×Z 三色就是这样拼的）。 */
    private record Seg(Component text, int color) {
    }

    /** 按键提示里的一对：胶囊里的键名 + 后面的说明。 */
    private record Hint(Component key, Component action) {
    }

    private void draw(Minecraft mc, GuiGraphics g, int screenW, int screenH, float t, long now) {
        Font font = mc.font;
        SelectionBox sel = ClientSelection.INSTANCE.current();
        boolean complete = sel != null && sel.complete();
        ResourceKey<Level> here = mc.level.dimension();
        Limits lim = ClientSession.limits();

        int sx = 0, sy = 0, sz = 0;
        long volume = 0;
        if (complete) {
            sx = sel.size().getX();
            sy = sel.size().getY();
            sz = sel.size().getZ();
            volume = sel.volume();
        }
        boolean otherDim = sel != null && !sel.dim().equals(here);
        SelectionMath.HudWarn warn = SelectionMath.pickWarn(complete, sx, sy, sz, volume, lim.maxAxis(),
                lim.maxVolume(), lim.naturalMaxHorizontal(), otherDim, shaderWarnActive(now));

        float inner = CARD_W - 2 * PAD;
        float lhBody = UiText.lineHeight(TextRole.BODY);
        float lhCap = UiText.lineHeight(TextRole.CAPTION);

        // 第三行：警告或者「共 N 格 · 维度」
        Component infoText;
        int infoColor;
        switch (warn) {
            case TOO_BIG_AXIS -> {
                infoText = Component.translatable("structworkshop.hud.warn.too_big", lim.maxAxis());
                infoColor = UiTheme.DANGER;
            }
            case TOO_BIG_VOLUME -> {
                infoText = Component.translatable("structworkshop.hud.warn.too_many",
                        SelectionMath.formatCount(lim.maxVolume()));
                infoColor = UiTheme.DANGER;
            }
            case OTHER_DIM -> {
                infoText = Component.translatable("structworkshop.hud.warn.other_dim", dimName(sel.dim()));
                infoColor = UiTheme.WARNING;
            }
            case NATURAL -> {
                infoText = Component.translatable("structworkshop.hud.warn.natural", lim.naturalMaxHorizontal());
                infoColor = UiTheme.WARNING;
            }
            case SHADER -> {
                infoText = Component.translatable("structworkshop.hud.warn.shader");
                infoColor = UiTheme.WARNING;
            }
            default -> {
                if (complete) {
                    infoText = Component.translatable("structworkshop.hud.total", SelectionMath.formatCount(volume),
                            dimName(sel.dim()));
                } else if (sel != null) {
                    infoText = Component.translatable("structworkshop.hud.incomplete", dimName(sel.dim()));
                } else {
                    infoText = Component.translatable("structworkshop.hud.empty");
                }
                infoColor = UiTheme.TEXT_SECONDARY;
            }
        }
        // 没有编辑权限时杖点了也只会被拒，「还没有选区」和按键说明都不对
        boolean denied = !ClientSession.can(pers.roinflam.structworkshop.core.Perm.EDIT);
        if (denied) {
            infoText = Component.translatable("structworkshop.hud.no_permission");
            infoColor = UiTheme.WARNING;
        }
        List<Component> infoLines = wrap(font, infoText, inner, TextRole.CAPTION);

        // 按键提示：AUTO 下保存过 3 次以后只留第二行（潜行操作不常用，容易忘）
        List<List<Hint>> hintGroups = new ArrayList<>();
        SwClientConfig.HudHints hintsMode = hintsMode();
        List<Hint> clickHints = List.of(
                new Hint(Component.translatable("structworkshop.hud.key.left"),
                        Component.translatable("structworkshop.hud.act.point1")),
                new Hint(Component.translatable("structworkshop.hud.key.right"),
                        Component.translatable("structworkshop.hud.act.point2")));
        List<Hint> sneakHints = List.of(
                new Hint(Component.translatable("structworkshop.hud.key.sneak_right"),
                        Component.translatable("structworkshop.hud.act.save")),
                new Hint(Component.translatable("structworkshop.hud.key.sneak_scroll"),
                        Component.translatable("structworkshop.hud.act.scroll")));
        if (denied) {
            // 潜行右键照样能打开结构库，别的按键都会被拒；连看库的权限都没有时一条也不提示
            if (ClientSession.can(pers.roinflam.structworkshop.core.Perm.VIEW)) {
                hintGroups.add(List.of(new Hint(Component.translatable("structworkshop.hud.key.sneak_right"),
                        Component.translatable("structworkshop.hud.act.library"))));
            }
        } else if (hintsMode == SwClientConfig.HudHints.ALWAYS
                || (hintsMode == SwClientConfig.HudHints.AUTO && ClientSelection.INSTANCE.savedCount() < 3)) {
            hintGroups.add(clickHints);
            hintGroups.add(sneakHints);
        } else if (hintsMode == SwClientConfig.HudHints.AUTO) {
            hintGroups.add(sneakHints);
        }

        // 胶囊排版：一组从新的一行开始，组内放不下就换行
        float chipH = lhCap + 2f;
        List<float[]> chipPos = new ArrayList<>();      // {x, y, keyW}
        List<Hint> chipHint = new ArrayList<>();
        float hy = 0f;
        float hintsH = 0f;
        for (List<Hint> group : hintGroups) {
            float hx = 0f;
            boolean lineUsed = false;
            for (Hint h : group) {
                float kw = UiText.width(h.key(), TextRole.CAPTION);
                float aw = UiText.width(h.action(), TextRole.CAPTION);
                float pw = kw + 2 * CHIP_PAD_X + KEY_GAP + aw;
                if (lineUsed && hx + pw > inner) {
                    hy += chipH + 2f;
                    hx = 0f;
                }
                chipPos.add(new float[] {hx, hy, kw});
                chipHint.add(h);
                hx += pw + PAIR_GAP;
                lineUsed = true;
            }
            hy += chipH + 2f;
        }
        if (!chipHint.isEmpty()) {
            hintsH = hy - 2f;
        }

        // 总高
        float titleH = Math.max(UiTheme.ICON, lhBody);
        float h = PAD + titleH + 4f + (lhBody + ROW_GAP) * 2 + infoLines.size() * (lhCap + 1f) - 1f + PAD;
        if (hintsH > 0f) {
            h += 4f + 1f + 4f + hintsH;
        }

        // 位置
        SwClientConfig.HudAnchor anchor = anchor();
        float x;
        float y;
        float slideDir;
        switch (anchor) {
            case TOP_LEFT -> {
                x = MARGIN;
                y = MARGIN;
                slideDir = -1f;
            }
            case TOP_RIGHT -> {
                x = screenW - MARGIN - CARD_W;
                y = MARGIN;
                slideDir = 1f;
            }
            case BOTTOM_LEFT -> {
                x = MARGIN;
                y = screenH - MARGIN - h;
                slideDir = -1f;
            }
            case BOTTOM_RIGHT -> {
                x = screenW - MARGIN - CARD_W;
                y = screenH - MARGIN - h;
                slideDir = 1f;
            }
            default -> {
                // 左侧、竖直 38% 处，避开右上角常见的小地图
                x = MARGIN;
                y = Math.max(MARGIN, Math.min(screenH - MARGIN - h, screenH * 0.38f - h / 2f));
                slideDir = -1f;
            }
        }
        x += slideDir * SLIDE * (1f - t);

        // 画
        Layout lay = new Layout(x, y, h, t, sel, complete, sx, sy, sz, infoLines, infoColor, chipPos, chipHint,
                chipH, lhBody, lhCap, titleH, hintsH);
        if (USE_UI_KIT) {
            try (UiBatch b = UiBatch.begin(g)) {
                paint(new KitPainter(b), lay);
            }
        } else {
            paint(new PlainPainter(g, font, this), lay);
        }
    }

    /** 排好版的一帧：位置、内容和各行的度量。 */
    private record Layout(float x, float y, float h, float t, @Nullable SelectionBox sel, boolean complete,
                          int sx, int sy, int sz, List<Component> infoLines, int infoColor, List<float[]> chipPos,
                          List<Hint> chipHint, float chipH, float lhBody, float lhCap, float titleH, float hintsH) {
    }

    private static void paint(Painter p, Layout l) {
        float t = l.t();
        float x = l.x();
        float y = l.y();
        float inner = CARD_W - 2 * PAD;
        p.rect(x, y, CARD_W, l.h(), UiTheme.R_LG, fade((CARD_ALPHA << 24) | (UiTheme.SURFACE_1 & 0xFFFFFF), t));
        p.stroke(x, y, CARD_W, l.h(), UiTheme.R_LG, fade(UiTheme.BORDER_SUBTLE, t));

        float cx = x + PAD;
        float cy = y + PAD;
        float titleH = l.titleH();
        float lhBody = l.lhBody();

        // 标题行：[杖] 选区              12×8×15
        p.wandIcon(cx, cy + (titleH - UiTheme.ICON) / 2f, UiTheme.ICON, fade(UiTheme.accent(), t));
        p.text(Component.translatable("structworkshop.hud.title"), cx + UiTheme.ICON + 4f,
                cy + (titleH - lhBody) / 2f, TextRole.BODY, fade(UiTheme.TEXT_PRIMARY, t));
        if (l.complete()) {
            List<Seg> segs = List.of(
                    new Seg(Component.literal(Integer.toString(l.sx())), UiTheme.AXIS_X),
                    new Seg(Component.literal("×"), UiTheme.TEXT_TERTIARY),
                    new Seg(Component.literal(Integer.toString(l.sy())), UiTheme.AXIS_Y),
                    new Seg(Component.literal("×"), UiTheme.TEXT_TERTIARY),
                    new Seg(Component.literal(Integer.toString(l.sz())), UiTheme.AXIS_Z));
            float total = 0f;
            for (Seg s : segs) {
                total += UiText.width(s.text(), TextRole.BODY);
            }
            float sxPos = cx + inner - total;
            for (Seg s : segs) {
                p.text(s.text(), sxPos, cy + (titleH - lhBody) / 2f, TextRole.BODY, fade(s.color(), t));
                sxPos += UiText.width(s.text(), TextRole.BODY);
            }
        }
        cy += titleH + 4f;

        // 两个点
        SelectionBox sel = l.sel();
        Component l1 = Component.translatable("structworkshop.hud.point1");
        Component l2 = Component.translatable("structworkshop.hud.point2");
        float labelCol = Math.max(UiText.width(l1, TextRole.BODY), UiText.width(l2, TextRole.BODY)) + 6f;
        // 没有权限时点不了，「左键方块」这类引导就不写了
        boolean denied = !ClientSession.can(pers.roinflam.structworkshop.core.Perm.EDIT);
        Component unset = Component.translatable("structworkshop.hud.point_unset_denied");
        cy = pointRow(p, cx, cy, inner, labelCol, l1, sel == null ? null : sel.p1(),
                denied ? unset : Component.translatable("structworkshop.hud.point1_unset"), UiTheme.SEL_P1, lhBody, t);
        cy = pointRow(p, cx, cy, inner, labelCol, l2, sel == null ? null : sel.p2(),
                denied ? unset : Component.translatable("structworkshop.hud.point2_unset"), UiTheme.SEL_P2, lhBody, t);

        // 总数 / 警告
        for (Component line : l.infoLines()) {
            p.text(line, cx, cy, TextRole.CAPTION, fade(l.infoColor(), t));
            cy += l.lhCap() + 1f;
        }
        cy -= 1f;

        // 按键提示：键名放在 SURFACE_3 的小胶囊里
        if (l.hintsH() > 0f) {
            cy += 4f;
            p.rect(cx, cy, inner, 1f, 0f, fade(UiTheme.DIVIDER, t));
            cy += 1f + 4f;
            float chipH = l.chipH();
            for (int i = 0; i < l.chipHint().size(); i++) {
                float[] pos = l.chipPos().get(i);
                Hint hint = l.chipHint().get(i);
                float px = cx + pos[0];
                float py = cy + pos[1];
                float kw = pos[2];
                p.rect(px, py, kw + 2 * CHIP_PAD_X, chipH, chipH / 2f, fade(UiTheme.SURFACE_3, t));
                p.text(hint.key(), px + CHIP_PAD_X, py + 1f, TextRole.CAPTION, fade(UiTheme.TEXT_PRIMARY, t));
                p.text(hint.action(), px + kw + 2 * CHIP_PAD_X + KEY_GAP, py + 1f, TextRole.CAPTION,
                        fade(UiTheme.TEXT_SECONDARY, t));
            }
        }
    }

    /** ● 点1   128, 64, -32；没设时说明用哪个键设（TERTIARY）。返回下一行的 y。 */
    private static float pointRow(Painter p, float cx, float cy, float inner, float labelCol, Component label,
                                  @Nullable BlockPos pos, Component unset, int dotColor, float lh, float t) {
        p.disc(cx + 2.5f, cy + lh / 2f - 0.5f, 2.5f, fade(dotColor, t));
        p.text(label, cx + 8f, cy, TextRole.BODY, fade(UiTheme.TEXT_SECONDARY, t));
        float vx = cx + 8f + labelCol;
        if (pos == null) {
            p.text(unset, vx, cy, TextRole.BODY, fade(UiTheme.TEXT_TERTIARY, t));
        } else {
            Component coords = Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
            // 坐标特别长（离原点几百万格）时换小一号，免得撑出卡片
            TextRole role = UiText.width(coords, TextRole.BODY) <= cx + inner - vx ? TextRole.BODY : TextRole.CAPTION;
            p.text(coords, vx, cy, role, fade(UiTheme.TEXT_PRIMARY, t));
        }
        return cy + lh + ROW_GAP;
    }

    /** 按宽度把一段文字拆成几行（警告句子比卡片宽时要折行）；颜色由调用方统一给，样式不要紧。 */
    private static List<Component> wrap(Font font, Component text, float maxWidth, TextRole role) {
        float unit = UiText.lineHeight(role) / font.lineHeight;
        int fontPx = Math.max(1, (int) Math.floor(maxWidth / unit));
        List<FormattedText> parts = font.getSplitter().splitLines(text, fontPx, Style.EMPTY);
        List<Component> out = new ArrayList<>(parts.size());
        for (FormattedText ft : parts) {
            out.add(Component.literal(ft.getString()));
        }
        if (out.isEmpty()) {
            out.add(Component.empty());
        }
        return out;
    }

    /** 维度名：三个原版维度有自己的文字，模组维度直接显示 ID。 */
    static Component dimName(ResourceKey<Level> dim) {
        String key = "structworkshop.hud.dim." + dim.location().getNamespace() + "." + dim.location().getPath();
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(dim.location().toString());
    }

    private boolean shaderWarnActive(long now) {
        if (shaderWarnStart != Long.MIN_VALUE) {
            return now - shaderWarnStart < SHADER_WARN_MS;
        }
        if (ShaderProbe.shaderPackInUse()) {
            shaderWarnStart = now;
            return true;
        }
        return false;
    }

    private static SwClientConfig.HudHints hintsMode() {
        try {
            return SwClientConfig.HUD_HINTS.get();
        } catch (IllegalStateException notLoaded) {
            return SwClientConfig.HudHints.AUTO;
        }
    }

    private static SwClientConfig.HudAnchor anchor() {
        try {
            return SwClientConfig.HUD_ANCHOR.get();
        } catch (IllegalStateException notLoaded) {
            return SwClientConfig.HudAnchor.LEFT_MIDDLE;
        }
    }

    /** 颜色的不透明度乘上淡入淡出系数。 */
    private static int fade(int argb, float t) {
        int a = Math.round(((argb >>> 24) & 0xFF) * t);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    ItemStack iconStack() {
        // 连到不注册杖物品的服时杖会被注册表同步摘掉，换回来要重新取
        boolean registered = SwRegistries.WAND.isPresent();
        if (iconStack == null || iconRegistered != registered) {
            iconStack = Wands.displayStack();
            iconRegistered = registered;
        }
        return iconStack;
    }

    // ------------------------------------------------------------------
    // 两种画法：ui-kit 的批，或者原版 GuiGraphics 的朴素版
    // ------------------------------------------------------------------

    private interface Painter {
        void rect(float x, float y, float w, float h, float r, int argb);

        void stroke(float x, float y, float w, float h, float r, int argb);

        void disc(float cx, float cy, float radius, int argb);

        void text(Component text, float x, float y, TextRole role, int argb);

        void wandIcon(float x, float y, float size, int argb);
    }

    /** 走 ui-kit：形状进批，文字和图标登记到批里，关批时画在形状之上。 */
    private record KitPainter(UiBatch b) implements Painter {
        @Override
        public void rect(float x, float y, float w, float h, float r, int argb) {
            UiDraw.roundRect(b, x, y, w, h, r, argb);
        }

        @Override
        public void stroke(float x, float y, float w, float h, float r, int argb) {
            UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, argb);
        }

        @Override
        public void disc(float cx, float cy, float radius, int argb) {
            UiDraw.disc(b, cx, cy, radius, argb);
        }

        @Override
        public void text(Component text, float x, float y, TextRole role, int argb) {
            b.text(text, x, y, role, argb);
        }

        @Override
        public void wandIcon(float x, float y, float size, int argb) {
            b.icon(UiIcon.WAND, x, y, size, argb);
        }
    }

    /** ui-kit 还没实现时的朴素画法：直角矩形、原版字体按字级缩放、物品图标代替杖的图标。 */
    private record PlainPainter(GuiGraphics g, Font font, SelectionHud hud) implements Painter {
        @Override
        public void rect(float x, float y, float w, float h, float r, int argb) {
            if ((argb >>> 24) == 0) {
                return;
            }
            g.fill(Math.round(x), Math.round(y), Math.round(x + w), Math.round(y + h), argb);
        }

        @Override
        public void stroke(float x, float y, float w, float h, float r, int argb) {
            if ((argb >>> 24) == 0) {
                return;
            }
            int x0 = Math.round(x), y0 = Math.round(y), x1 = Math.round(x + w), y1 = Math.round(y + h);
            g.fill(x0, y0, x1, y0 + 1, argb);
            g.fill(x0, y1 - 1, x1, y1, argb);
            g.fill(x0, y0 + 1, x0 + 1, y1 - 1, argb);
            g.fill(x1 - 1, y0 + 1, x1, y1 - 1, argb);
        }

        @Override
        public void disc(float cx, float cy, float radius, int argb) {
            rect(cx - radius, cy - radius, radius * 2, radius * 2, 0f, argb);
        }

        @Override
        public void text(Component text, float x, float y, TextRole role, int argb) {
            // 原版字体把不透明度很低的颜色当成不透明，淡出的最后几帧干脆不画字
            if ((argb >>> 24) < 8) {
                return;
            }
            float unit = UiText.lineHeight(role) / font.lineHeight;
            g.pose().pushPose();
            g.pose().translate(x, y, 0f);
            g.pose().scale(unit, unit, 1f);
            g.drawString(font, text, 0, 0, argb, false);
            g.pose().popPose();
        }

        @Override
        public void wandIcon(float x, float y, float size, int argb) {
            g.pose().pushPose();
            g.pose().translate(x, y, 0f);
            g.pose().scale(size / 16f, size / 16f, 1f);
            g.renderItem(hud.iconStack(), 0, 0);
            g.pose().popPose();
        }
    }
}
