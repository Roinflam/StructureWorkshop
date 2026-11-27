package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.client.ui.theme.Decor;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.core.SwIds;

/**
 * 「工坊暖色」的装饰件：品牌线、木纹、图纸底、四角括号、分组标记、等轴小方块、徽标。
 * 都是形状组合，批版本往开着的 {@link UiBatch} 里加；木纹是贴图，直接拿 GuiGraphics 画（批开着时不能调）。
 * 界面、预览、HUD 共用，保证同一种装饰在哪里都长一个样。
 */
public final class UiDecor {
    /** 顶栏、对话框标题栏的木纹平铺小贴图（64×32，无缝）。 */
    public static final ResourceLocation WOOD = ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "textures/gui/wood.png");
    /** 木纹贴图一个周期在界面上占多大（界面像素）。 */
    private static final float WOOD_TILE_W = 48f;
    private static final float WOOD_TILE_H = 24f;
    /** 木纹的透明度：6% 时顶栏和窗口底只差一级灰，等于没画。 */
    public static final float WOOD_ALPHA = 0.11f;

    private static ByteBufferBuilder woodBuffer;

    private UiDecor() {
    }

    /** 当前主题不画装饰（Decor.NONE）时，下面的装饰方法直接返回；徽标、圆点和窗口 / 面板底不在此列，它们换成主题的部件。 */
    private static boolean off() {
        return Skins.current().decor() == Decor.NONE;
    }

    // ================================================================ 品牌线

    /**
     * 窗口、对话框、HUD、提示框顶边那条 2 物理像素的铜→琥珀渐变线：两端透明，14% 处铜暗，34% 铜，50% 琥珀，再对称回去。
     * 两端淡出，所以贴着圆角窗口的顶边画也不会戳出圆角。
     */
    public static void brandLine(UiBatch b, float x, float y, float w) {
        if (off()) {
            return;
        }
        brandLine(b, x, y, w, 2f);
    }

    public static void brandLine(UiBatch b, float x, float y, float w, float thicknessPx) {
        if (off()) {
            return;
        }
        if (w <= 0f) {
            return;
        }
        float h = thicknessPx * b.px();
        float y0 = b.snap(y);
        float[] stops = {0f, 0.14f, 0.34f, 0.5f, 0.66f, 0.86f, 1f};
        int[] colors = {UiTheme.ACCENT_DEEP & 0xFFFFFF, UiTheme.ACCENT_DEEP, UiTheme.ACCENT, UiTheme.AMBER,
                UiTheme.ACCENT, UiTheme.ACCENT_DEEP, UiTheme.ACCENT_DEEP & 0xFFFFFF};
        for (int i = 0; i < stops.length - 1; i++) {
            float xa = x + w * stops[i];
            float xb = x + w * stops[i + 1];
            int ca = colors[i];
            int cb = colors[i + 1];
            b.tri(xa, y0, ca, xa, y0 + h, ca, xb, y0 + h, cb);
            b.tri(xa, y0, ca, xb, y0 + h, cb, xb, y0, cb);
        }
    }

    /** 提示框里那种短一点的：铜→琥珀单向渐变，左右各缩进 inset。 */
    public static void brandLineShort(UiBatch b, float x, float y, float w, float inset) {
        if (off()) {
            return;
        }
        float x0 = x + inset;
        float x1 = x + w - inset;
        if (x1 <= x0) {
            return;
        }
        float h = 2f * b.px();
        float y0 = b.snap(y);
        b.tri(x0, y0, UiTheme.ACCENT_DEEP, x0, y0 + h, UiTheme.ACCENT_DEEP, x1, y0 + h, UiTheme.AMBER);
        b.tri(x0, y0, UiTheme.ACCENT_DEEP, x1, y0 + h, UiTheme.AMBER, x1, y0, UiTheme.AMBER);
    }

    // ================================================================ 木纹

    /** 窗口、弹窗标题栏上的木纹：标题栏在外壳顶上，只有上面两个角是圆的（外壳的 R_XL）。批开着时不能调。 */
    public static void titleBarGrain(GuiGraphics g, float x, float y, float w, float h) {
        if (off()) {
            return;
        }
        woodGrain(g, x, y, w, h, UiTheme.R_XL, 0f);
    }

    /**
     * 在 (x, y, w, h) 里平铺木纹，透明度 {@link #WOOD_ALPHA}。topR / bottomR 是所在面板上下两边的圆角半径：
     * 圆角那几行按物理像素一行一行收进去，木纹不会戳出圆角。批开着时不能调。
     */
    public static void woodGrain(GuiGraphics g, float x, float y, float w, float h, float topR, float bottomR) {
        if (off()) {
            return;
        }
        if (UiBatch.isOpen()) {
            throw new IllegalStateException("UiDecor.woodGrain 直接画贴图，批开着时不能调用：请在批关掉之后再画");
        }
        if (w <= 0f || h <= 0f) {
            return;
        }
        int alpha = Math.round(255f * WOOD_ALPHA * Opacity.get());
        if (alpha <= 0) {
            return;
        }
        g.flush();
        int s = UiCanvas.current().s();
        float px = 1f / s;
        if (woodBuffer == null) {
            woodBuffer = new ByteBufferBuilder(8 * 1024);
        }
        BufferBuilder buf = new BufferBuilder(woodBuffer, VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        Matrix4f m = g.pose().last().pose();
        float x0 = LayoutMath.snap(x, s);
        float y0 = LayoutMath.snap(y, s);
        float x1 = LayoutMath.snap(x + w, s);
        float y1 = LayoutMath.snap(y + h, s);
        float tr = Math.min(topR, Math.min(x1 - x0, y1 - y0) / 2f);
        float br = Math.min(bottomR, Math.min(x1 - x0, y1 - y0) / 2f);
        // 中间不受圆角影响的一整块
        float midTop = y0 + tr;
        float midBottom = y1 - br;
        if (midBottom > midTop) {
            woodQuad(buf, m, x0, midTop, x1, midBottom, alpha);
        }
        // 上下圆角那几行逐行收进
        for (float yy = y0; yy < midTop - 1e-4f; yy += px) {
            float d = tr - (yy + px / 2f - y0);
            float inset = tr - (float) Math.sqrt(Math.max(0f, tr * tr - d * d));
            woodQuad(buf, m, x0 + inset, yy, x1 - inset, Math.min(midTop, yy + px), alpha);
        }
        for (float yy = Math.max(midBottom, y0); yy < y1 - 1e-4f; yy += px) {
            float d = (yy + px / 2f) - midBottom;
            float inset = br - (float) Math.sqrt(Math.max(0f, br * br - d * d));
            woodQuad(buf, m, x0 + inset, yy, x1 - inset, Math.min(y1, yy + px), alpha);
        }
        MeshData rb = buf.build();
        if (rb == null) {
            return;
        }
        RenderSystem.setShaderTexture(0, WOOD);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        BufferUploader.drawWithShader(rb);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** 贴图按界面坐标取 UV（贴图是 REPEAT 环绕），相邻的块接得上。 */
    private static void woodQuad(BufferBuilder buf, Matrix4f m, float x0, float y0, float x1, float y1, int alpha) {
        if (x1 <= x0 || y1 <= y0) {
            return;
        }
        float u0 = x0 / WOOD_TILE_W;
        float u1 = x1 / WOOD_TILE_W;
        float v0 = y0 / WOOD_TILE_H;
        float v1 = y1 / WOOD_TILE_H;
        buf.addVertex(m, x0, y0, 0f).setColor(255, 255, 255, alpha).setUv(u0, v0);
        buf.addVertex(m, x0, y1, 0f).setColor(255, 255, 255, alpha).setUv(u0, v1);
        buf.addVertex(m, x1, y1, 0f).setColor(255, 255, 255, alpha).setUv(u1, v1);
        buf.addVertex(m, x1, y0, 0f).setColor(255, 255, 255, alpha).setUv(u1, v0);
    }

    // ================================================================ 图纸

    /**
     * 图纸底：图纸蓝底色 + 两级网格（细格 minor、粗格 major，界面像素）+ 淡蓝描边。3D 预览、列表缩略图、密度图、估算小地图都垫它。
     * 网格线 1 物理像素，碰到圆角时按圆弧收短。
     */
    public static void blueprint(UiBatch b, float x, float y, float w, float h, float r, float minor, float major) {
        if (off()) {
            return;
        }
        UiDraw.roundRect(b, x, y, w, h, r, UiTheme.BLUEPRINT);
        float px = b.px();
        float rr = Math.max(0f, Math.min(r, Math.min(w, h) / 2f));
        if (minor > 0f) {
            grid(b, x, y, w, h, rr, minor, major, px, UiTheme.BLUEPRINT_GRID_MINOR, false);
        }
        if (major > 0f) {
            grid(b, x, y, w, h, rr, major, 0f, px, UiTheme.BLUEPRINT_GRID_MAJOR, true);
        }
        UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.BLUEPRINT_BORDER);
    }

    /** 默认网格密度（细 6、粗 30 界面像素）的图纸底。 */
    public static void blueprint(UiBatch b, float x, float y, float w, float h, float r) {
        if (off()) {
            return;
        }
        blueprint(b, x, y, w, h, r, 6f, 30f);
    }

    private static void grid(UiBatch b, float x, float y, float w, float h, float r, float step, float skipEvery,
                             float px, int color, boolean major) {
        int count = 0;
        for (float gx = x + step; gx < x + w - px; gx += step) {
            count++;
            if (!major && skipEvery > 0f && isMultiple(gx - x, skipEvery)) {
                continue;
            }
            float sx = b.snap(gx);
            float inset = cornerInset(Math.min(sx - x, x + w - sx), r);
            b.quad(sx, y + inset, sx + px, y + h - inset, color);
            if (count > 400) {
                break;
            }
        }
        count = 0;
        for (float gy = y + step; gy < y + h - px; gy += step) {
            count++;
            if (!major && skipEvery > 0f && isMultiple(gy - y, skipEvery)) {
                continue;
            }
            float sy = b.snap(gy);
            float inset = cornerInset(Math.min(sy - y, y + h - sy), r);
            b.quad(x + inset, sy, x + w - inset, sy + px, color);
            if (count > 400) {
                break;
            }
        }
    }

    private static boolean isMultiple(float v, float of) {
        float k = v / of;
        return Math.abs(k - Math.round(k)) < 1e-3f;
    }

    /** 离边 d 处的线，在半径 r 的圆角里要收进多少。 */
    private static float cornerInset(float d, float r) {
        if (d >= r || r <= 0f) {
            return 0f;
        }
        float t = r - d;
        return r - (float) Math.sqrt(Math.max(0f, r * r - t * t));
    }

    /** 四角铜色 L 形括号：离边 inset，臂长 len，粗 thicknessPx 物理像素。 */
    public static void cornerBrackets(UiBatch b, float x, float y, float w, float h, float inset, float len,
                                      float thicknessPx, int argb) {
        if (off()) {
            return;
        }
        float t = thicknessPx * b.px();
        float x0 = b.snap(x + inset);
        float y0 = b.snap(y + inset);
        float x1 = b.snap(x + w - inset);
        float y1 = b.snap(y + h - inset);
        // 左上
        b.quad(x0, y0, x0 + len, y0 + t, argb);
        b.quad(x0, y0 + t, x0 + t, y0 + len, argb);
        // 右上
        b.quad(x1 - len, y0, x1, y0 + t, argb);
        b.quad(x1 - t, y0 + t, x1, y0 + len, argb);
        // 左下
        b.quad(x0, y1 - t, x0 + len, y1, argb);
        b.quad(x0, y1 - len, x0 + t, y1 - t, argb);
        // 右下
        b.quad(x1 - len, y1 - t, x1, y1, argb);
        b.quad(x1 - t, y1 - len, x1, y1 - t, argb);
    }

    // ================================================================ 分组标记、虚线

    /** 小标题前方块的边长；SectionHeader、摘要卡、测试卡都用这一个。 */
    public static final float SECTION_MARK = 3f;

    /**
     * 标题字离方块左边多远：有方块时 = 方块 + 4；没有装饰的主题不画方块，标题位置照旧留 9。
     */
    public static float sectionMarkAdvance() {
        return off() ? 9f : SECTION_MARK + UiTheme.S2;
    }

    /** 分组标题前的两色小方块：左上半琥珀、右下半铜暗，边长 size。 */
    public static void sectionMark(UiBatch b, float x, float y, float size) {
        if (off()) {
            return;
        }
        float x0 = b.snap(x);
        float y0 = b.snap(y);
        float x1 = b.snap(x + size);
        float y1 = b.snap(y + size);
        b.tri(x0, y0, UiTheme.AMBER, x0, y1, UiTheme.AMBER, x1, y0, UiTheme.AMBER);
        b.tri(x1, y0, UiTheme.ACCENT_DEEP, x0, y1, UiTheme.ACCENT_DEEP, x1, y1, UiTheme.ACCENT_DEEP);
    }

    /** 水平虚线（分组标题后面那条图纸蓝的）：1 物理像素高，dash / gap 是界面像素。 */
    public static void dashedHLine(UiBatch b, float x0, float x1, float y, float dash, float gap, int argb) {
        float px = b.px();
        float sy = b.snap(y);
        float period = Math.max(px * 2f, dash + gap);
        for (float xx = x0; xx < x1; xx += period) {
            b.quad(b.snap(xx), sy, b.snap(Math.min(x1, xx + dash)), sy + px, argb);
        }
    }

    /** 分组标题后面那条线的默认颜色（图纸蓝 30%）。 */
    public static final int SECTION_RULE = 0x4D6FA8DC;

    // ================================================================ 等轴小方块

    /**
     * 等轴小方块（维度 / 群系卡片的图标、LOGO 同款）：中心 (cx, cy)，宽 size；顶面 top、左面 left、右面 right。
     */
    public static void isoCube(UiBatch b, float cx, float cy, float size, int top, int left, int right) {
        if (off()) {
            return;
        }
        float hw = size / 2f;
        float q = size / 4f;
        float h = size * 0.5f;
        // 顶面菱形：上、右、下、左
        float tx = cx;
        float ty = cy - h / 2f - q;
        float rx = cx + hw;
        float ry = cy - h / 2f;
        float bx = cx;
        float by = cy - h / 2f + q;
        float lx = cx - hw;
        float ly = cy - h / 2f;
        b.tri(tx, ty, top, rx, ry, top, bx, by, top);
        b.tri(tx, ty, top, bx, by, top, lx, ly, top);
        // 左面
        b.tri(lx, ly, left, bx, by, left, bx, by + h, left);
        b.tri(lx, ly, left, bx, by + h, left, lx, ly + h, left);
        // 右面
        b.tri(bx, by, right, rx, ry, right, rx, ry + h, right);
        b.tri(bx, by, right, rx, ry + h, right, bx, by + h, right);
    }

    /** 用一个基色画等轴小方块：顶面提亮、右面压暗。 */
    public static void isoCube(UiBatch b, float cx, float cy, float size, int base) {
        if (off()) {
            return;
        }
        int topC = UiTheme.lerp(base, 0xFFFFFFFF, 0.22f) | (base & 0xFF000000);
        int rightC = UiTheme.lerp(base, 0xFF000000, 0.28f) | (base & 0xFF000000);
        isoCube(b, cx, cy, size, topC, base, rightC);
    }

    // ================================================================ 徽标

    /** 徽标（稀有度、状态）的高度。 */
    public static float badgeHeight() {
        return UiText.glyphHeight(TextRole.CAPTION) + 2f * UiTheme.S1 + 1f;
    }

    /** 徽标的宽度。 */
    public static float badgeWidth(Component text) {
        return UiText.width(text, TextRole.CAPTION) + 2f * UiTheme.S2;
    }

    /** 胶囊徽标：档位色 16% 底 + 档位色字，左上角在 (x, y)。返回宽度。 */
    public static float badge(UiBatch b, Component text, float x, float y, int color) {
        float w = badgeWidth(text);
        float h = badgeHeight();
        UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.withAlpha(color | 0xFF000000, 0.16f));
        b.text(text, x + UiTheme.S2, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION, color);
        return w;
    }

    /** 中性徽标（SURFACE_3 底、次级字）。 */
    public static float badgeNeutral(UiBatch b, Component text, float x, float y) {
        float w = badgeWidth(text);
        float h = badgeHeight();
        UiDraw.roundRect(b, x, y, w, h, h / 2f, UiTheme.SURFACE_3);
        b.text(text, x + UiTheme.S2, UiText.centerY(y, h, TextRole.CAPTION), TextRole.CAPTION,
                UiTheme.TEXT_SECONDARY);
        return w;
    }

    /** 稀有度徽标，tier 0..5 对应很常见 ... 传说。 */
    public static float rarityBadge(UiBatch b, Component text, float x, float y, int tier) {
        int t = Math.max(0, Math.min(UiTheme.RARITY.length - 1, tier));
        return badge(b, text, x, y, UiTheme.RARITY[t]);
    }

    /** 小红点 / 琥珀点这类状态点。 */
    public static void dot(UiBatch b, float cx, float cy, float radius, int argb) {
        UiDraw.disc(b, cx, cy, radius, argb);
    }

    // ================================================================ 面板

    /**
     * 窗口 / 对话框的外壳：阴影、WINDOW_BG 圆角底、暖白描边、顶边品牌线。木纹标题栏另外调 {@link #woodGrain}。
     */
    public static void windowFrame(UiBatch b, float x, float y, float w, float h, float r) {
        UiDraw.shadow(b, x, y, w, h, r, UiTheme.SHADOW_WINDOW);
        UiDraw.roundRect(b, x, y, w, h, r, UiTheme.WINDOW_BG);
        UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.BORDER_SUBTLE);
        brandLine(b, x, y, w);
    }

    /** 普通面板（SURFACE_1 + 细描边），卡片平时不加阴影。 */
    public static void panel(UiBatch b, float x, float y, float w, float h, float r) {
        UiDraw.roundRect(b, x, y, w, h, r, UiTheme.SURFACE_1);
        UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.BORDER_SUBTLE);
    }

    /** 选中的卡片：铜色 16% 底 + 铜描边。 */
    public static void selectedCard(UiBatch b, float x, float y, float w, float h, float r) {
        UiDraw.roundRect(b, x, y, w, h, r, UiTheme.accentSoft());
        UiDraw.roundRectStroke(b, x, y, w, h, r, 1f, UiTheme.withAlpha(UiTheme.accent(), 0.62f));
    }

    /** 列表选中行左侧的铜条：3 物理像素宽，上下各收进 inset。 */
    public static void selectionBar(UiBatch b, float x, float y, float h, float inset) {
        float w = Math.max(b.px() * 3f, 1f);
        UiDraw.roundRect(b, x, y + inset, w, h - 2f * inset, w / 2f, UiTheme.accent());
    }
}
