package pers.roinflam.structworkshop.client.ui.kit;

import pers.roinflam.structworkshop.client.ui.theme.MoonlitKit;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.core.SwIds;

// 抗锯齿靠半个物理像素的羽化边：实心部分的轮廓收进 px/2，再从这条轮廓到外扩 px/2 的轮廓（透明）拉一圈渐变。
// 轴对齐的直边落在物理像素边界上，所以直边照样锐利，只有圆弧和斜线是柔的。
public final class UiDraw {
    // 512×512，16×16 格、每格 32 px，白色字形 + alpha
    public static final ResourceLocation ICONS = ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "textures/gui/icons.png");

    // 一个圆角矩形最多 4 × 11 个点，圆最多 96 个点；只在渲染线程用
    private static final float[] PA = new float[2 * 128];
    private static final float[] PB = new float[2 * 128];
    private static final float[] PC = new float[2 * 128];
    private static final float[] PD = new float[2 * 128];

    private static ByteBufferBuilder iconBuffer;

    private UiDraw() {
    }

    record IconOp(Matrix4f pose, UiIcon icon, float x, float y, float size, int argb) {
    }

    public static void pushOpacity(float alpha) {
        Opacity.push(alpha);
    }

    public static void popOpacity() {
        Opacity.pop();
    }

    public static float opacity() {
        return Opacity.get();
    }

    public static void roundRect(UiBatch b, float x, float y, float w, float h, float r, int argb) {
        if (w <= 0f || h <= 0f || (argb >>> 24) == 0) {
            return;
        }
        if (MoonlitKit.on()) {
            MoonlitKit.block(b, x, y, w, h, pixelCut(r, w, h), argb);
            return;
        }
        float x0 = b.snap(x);
        float y0 = b.snap(y);
        float x1 = b.snap(x + w);
        float y1 = b.snap(y + h);
        float ww = x1 - x0;
        float hh = y1 - y0;
        if (ww <= 0f || hh <= 0f) {
            return;
        }
        float px = b.px();
        float rr = Math.max(0f, Math.min(r, Math.min(ww, hh) / 2f));
        if (rr < px) {
            b.quad(x0, y0, x1, y1, argb);
            return;
        }
        int n = LayoutMath.cornerSegments(rr, px);
        int cnt = contour(PA, x0, y0, ww, hh, rr, -px / 2f, n);
        fan(b, PA, cnt, x0 + ww / 2f, y0 + hh / 2f, argb);
        contour(PB, x0, y0, ww, hh, rr, px / 2f, n);
        strip(b, PA, PB, cnt, argb, argb & 0xFFFFFF);
    }

    public static void roundRectStroke(UiBatch b, float x, float y, float w, float h, float r, float thicknessPx,
                                       int argb) {
        if (w <= 0f || h <= 0f || (argb >>> 24) == 0 || thicknessPx <= 0f) {
            return;
        }
        if (MoonlitKit.on()) {
            MoonlitKit.outline(b, x, y, w, h, pixelCut(r, w, h), argb);
            return;
        }
        float x0 = b.snap(x);
        float y0 = b.snap(y);
        float ww = b.snap(x + w) - x0;
        float hh = b.snap(y + h) - y0;
        float px = b.px();
        float t = thicknessPx * px;
        float rr = Math.max(0f, Math.min(r, Math.min(ww, hh) / 2f));
        int n = rr < px ? 0 : LayoutMath.cornerSegments(rr, px);
        // 实心带 [−t + px/2, −px/2]；比一个像素还细时两条收成中线
        float a = -px / 2f;
        float c = -t + px / 2f;
        if (c > a) {
            a = -t / 2f;
            c = a;
        }
        int cnt = contour(PA, x0, y0, ww, hh, rr, a, n);
        contour(PB, x0, y0, ww, hh, rr, px / 2f, n);
        int clear = argb & 0xFFFFFF;
        strip(b, PA, PB, cnt, argb, clear);
        contour(PC, x0, y0, ww, hh, rr, c, n);
        if (c < a) {
            strip(b, PC, PA, cnt, argb, argb);
        }
        contour(PD, x0, y0, ww, hh, rr, -t - px / 2f, n);
        strip(b, PC, PD, cnt, argb, clear);
    }

    public static void roundRectGradientV(UiBatch b, float x, float y, float w, float h, float r, int top, int bottom) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        if (MoonlitKit.on()) {
            pixelGradient(b, x, y, w, h, pixelCut(r, w, h), top, bottom);
            return;
        }
        float x0 = b.snap(x);
        float y0 = b.snap(y);
        float ww = b.snap(x + w) - x0;
        float hh = b.snap(y + h) - y0;
        if (ww <= 0f || hh <= 0f) {
            return;
        }
        float px = b.px();
        float rr = Math.max(0f, Math.min(r, Math.min(ww, hh) / 2f));
        if (rr < px) {
            b.tri(x0, y0, top, x0, y0 + hh, bottom, x0 + ww, y0 + hh, bottom);
            b.tri(x0, y0, top, x0 + ww, y0 + hh, bottom, x0 + ww, y0, top);
            return;
        }
        int n = LayoutMath.cornerSegments(rr, px);
        int cnt = contour(PA, x0, y0, ww, hh, rr, -px / 2f, n);
        contour(PB, x0, y0, ww, hh, rr, px / 2f, n);
        float cx = x0 + ww / 2f;
        float cy = y0 + hh / 2f;
        int cc = UiTheme.lerp(top, bottom, 0.5f);
        for (int i = 0; i < cnt; i++) {
            int j = (i + 1) % cnt;
            float ax = PA[2 * i];
            float ay = PA[2 * i + 1];
            float bx = PA[2 * j];
            float by = PA[2 * j + 1];
            int ca = gradAt(top, bottom, y0, hh, ay);
            int cb = gradAt(top, bottom, y0, hh, by);
            b.tri(cx, cy, cc, ax, ay, ca, bx, by, cb);
            float ox = PB[2 * i];
            float oy = PB[2 * i + 1];
            float qx = PB[2 * j];
            float qy = PB[2 * j + 1];
            int co = gradAt(top, bottom, y0, hh, oy) & 0xFFFFFF;
            int cq = gradAt(top, bottom, y0, hh, qy) & 0xFFFFFF;
            b.tri(ax, ay, ca, bx, by, cb, ox, oy, co);
            b.tri(ox, oy, co, bx, by, cb, qx, qy, cq);
        }
    }

    private static int gradAt(int top, int bottom, float y0, float h, float y) {
        return UiTheme.lerp(top, bottom, (y - y0) / h);
    }

    // 衰减取近似高斯的二次曲线，分四圈，比一圈线性渐变柔和
    public static void shadow(UiBatch b, float x, float y, float w, float h, float r, float blur, float dy, int argb) {
        if (w <= 0f || h <= 0f || (argb >>> 24) == 0) {
            return;
        }
        if (MoonlitKit.on()) {
            float o = Math.max(2f, Math.round(dy));
            MoonlitKit.block(b, x + 2f, y + o, w, h, pixelCut(r, w, h), argb);
            return;
        }
        float yy = y + dy;
        float rr = Math.max(0f, Math.min(r, Math.min(w, h) / 2f));
        float inner = -Math.min(blur * 0.3f, Math.min(w, h) / 2f - 0.01f);
        int n = Math.max(3, LayoutMath.cornerSegments(rr + blur, b.px()));
        int cnt = contour(PA, x, yy, w, h, rr, inner, n);
        fan(b, PA, cnt, x + w / 2f, yy + h / 2f, argb);
        int rings = 4;
        float[] prev = PA;
        float[] next = PB;
        int prevColor = argb;
        int alpha = argb >>> 24;
        for (int k = 1; k <= rings; k++) {
            float t = k / (float) rings;
            float off = inner + (blur - inner) * t;
            float fall = (1f - t) * (1f - t);
            int color = (Math.round(alpha * fall) << 24) | (argb & 0xFFFFFF);
            contour(next, x, yy, w, h, rr, off, n);
            strip(b, prev, next, cnt, prevColor, color);
            float[] tmp = prev;
            prev = next;
            next = tmp == PA ? PC : tmp;
            prevColor = color;
        }
    }

    public static void shadow(UiBatch b, float x, float y, float w, float h, float r, UiTheme.Shadow spec) {
        int a = Math.round(spec.alpha() * 255f);
        shadow(b, x, y, w, h, r, spec.blur(), spec.dy(), a << 24);
    }

    public static void disc(UiBatch b, float cx, float cy, float radius, int argb) {
        if (radius <= 0f || (argb >>> 24) == 0) {
            return;
        }
        float px = b.px();
        int n = circleSegments(radius, px);
        int cnt = circle(PA, cx, cy, Math.max(0f, radius - px / 2f), n, 0f, 360f, true);
        fan(b, PA, cnt, cx, cy, argb);
        circle(PB, cx, cy, radius + px / 2f, n, 0f, 360f, true);
        strip(b, PA, PB, cnt, argb, argb & 0xFFFFFF);
    }

    public static void ring(UiBatch b, float cx, float cy, float radius, float thicknessPx, int argb) {
        arcBand(b, cx, cy, radius, thicknessPx, 0f, 360f, argb, true);
    }

    // 角度 0° 朝右、顺时针为正（屏幕 y 向下），from 到 to 可以跨过 360°
    public static void arc(UiBatch b, float cx, float cy, float radius, float thicknessPx, float fromDeg, float toDeg,
                           int argb) {
        arcBand(b, cx, cy, radius, thicknessPx, fromDeg, toDeg, argb, false);
    }

    private static void arcBand(UiBatch b, float cx, float cy, float radius, float thicknessPx, float fromDeg,
                                float toDeg, int argb, boolean closed) {
        if (radius <= 0f || thicknessPx <= 0f || (argb >>> 24) == 0 || toDeg == fromDeg) {
            return;
        }
        float px = b.px();
        float t = Math.min(radius, thicknessPx * px);
        float span = Math.min(360f, Math.abs(toDeg - fromDeg));
        int n = Math.max(2, Math.round(circleSegments(radius, px) * span / 360f));
        float from = Math.min(fromDeg, toDeg);
        float to = from + span;
        float a = radius - px / 2f;
        float c = radius - t + px / 2f;
        if (c > a) {
            a = radius - t / 2f;
            c = a;
        }
        int cnt = circle(PA, cx, cy, a, n, from, to, closed);
        circle(PB, cx, cy, radius + px / 2f, n, from, to, closed);
        int clear = argb & 0xFFFFFF;
        stripOpen(b, PA, PB, cnt, argb, clear, closed);
        circle(PC, cx, cy, c, n, from, to, closed);
        if (c < a) {
            stripOpen(b, PC, PA, cnt, argb, argb, closed);
        }
        circle(PD, cx, cy, Math.max(0f, radius - t - px / 2f), n, from, to, closed);
        stripOpen(b, PC, PD, cnt, argb, clear, closed);
    }

    public static void line(UiBatch b, float x0, float y0, float x1, float y1, float thicknessPx, int argb) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1e-5f || thicknessPx <= 0f || (argb >>> 24) == 0) {
            return;
        }
        float px = b.px();
        float nx = -dy / len;
        float ny = dx / len;
        float half = thicknessPx * px / 2f;
        float core = Math.max(0f, half - px / 2f);
        float outer = half + px / 2f;
        int clear = argb & 0xFFFFFF;
        if (core > 0f) {
            b.tri(x0 + nx * core, y0 + ny * core, argb, x1 + nx * core, y1 + ny * core, argb,
                    x1 - nx * core, y1 - ny * core, argb);
            b.tri(x0 + nx * core, y0 + ny * core, argb, x1 - nx * core, y1 - ny * core, argb,
                    x0 - nx * core, y0 - ny * core, argb);
        }
        for (int side = -1; side <= 1; side += 2) {
            float ix = nx * core * side;
            float iy = ny * core * side;
            float ox = nx * outer * side;
            float oy = ny * outer * side;
            b.tri(x0 + ix, y0 + iy, argb, x1 + ix, y1 + iy, argb, x1 + ox, y1 + oy, clear);
            b.tri(x0 + ix, y0 + iy, argb, x1 + ox, y1 + oy, clear, x0 + ox, y0 + oy, clear);
        }
    }

    public static void dashedRoundRect(UiBatch b, float x, float y, float w, float h, float r, float thicknessPx,
                                       float dash, float gap, int argb) {
        if (MoonlitKit.on()) {
            pixelDashed(b, x, y, w, h, Math.max(1f, Math.round(dash)), Math.max(1f, Math.round(gap)), argb);
            return;
        }
        float px = b.px();
        float t = thicknessPx * px;
        float rr = Math.max(0f, Math.min(r, Math.min(w, h) / 2f));
        int n = Math.max(4, LayoutMath.cornerSegments(rr, px) * 2);
        int cnt = contour(PA, b.snap(x), b.snap(y), b.snap(x + w) - b.snap(x), b.snap(y + h) - b.snap(y), rr,
                -t / 2f, Math.min(n, 30));
        float period = Math.max(0.5f, dash + gap);
        float walked = 0f;
        for (int i = 0; i < cnt; i++) {
            int j = (i + 1) % cnt;
            float ax = PA[2 * i];
            float ay = PA[2 * i + 1];
            float bx = PA[2 * j];
            float by = PA[2 * j + 1];
            float seg = (float) Math.hypot(bx - ax, by - ay);
            float pos = 0f;
            while (pos < seg) {
                float phase = (walked + pos) % period;
                boolean on = phase < dash;
                float left = on ? dash - phase : period - phase;
                float end = Math.min(seg, pos + left);
                if (on && seg > 1e-5f) {
                    float u0 = pos / seg;
                    float u1 = end / seg;
                    line(b, ax + (bx - ax) * u0, ay + (by - ay) * u0, ax + (bx - ax) * u1, ay + (by - ay) * u1,
                            thicknessPx, argb);
                }
                pos = end + 1e-4f;
            }
            walked += seg;
        }
    }

    public static void spinner(UiBatch b, float cx, float cy, float radius, int argb) {
        float rot = 0f;
        if (!LayoutMath.reduceMotion()) {
            rot = (System.nanoTime() / 1_000_000L % 900L) / 900f * 360f;
        }
        float thick = Math.max(1f, Math.round(radius * 0.3f * b.scale()));
        arc(b, cx, cy, radius, thick, rot, rot + 270f, argb);
    }

    private static int pixelCut(float r, float w, float h) {
        if (r < 1f || Math.min(w, h) < 4f) {
            return 0;
        }
        return r >= 3f && Math.min(w, h) >= 8f ? 2 : 1;
    }

    private static void pixelGradient(UiBatch b, float x0, float y0, float w0, float h0, int cut, int top, int bottom) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float w = (float) Math.floor(x0 + w0) - x, h = (float) Math.floor(y0 + h0) - y;
        for (int j = 0; j < h; j++) {
            int in = j < cut ? cut - j : j >= h - cut ? cut - (int) (h - 1 - j) : 0;
            int col = UiTheme.lerp(top, bottom, h <= 1f ? 0f : j / (h - 1f));
            if (w - 2 * in > 0) {
                b.quad(x + in, y + j, x + w - in, y + j + 1f, col);
            }
        }
    }

    private static void pixelDashed(UiBatch b, float x0, float y0, float w0, float h0, float dash, float gap, int argb) {
        float x = (float) Math.floor(x0), y = (float) Math.floor(y0);
        float w = (float) Math.floor(x0 + w0) - x, h = (float) Math.floor(y0 + h0) - y;
        float period = dash + gap;
        for (float i = 1f; i < w - 1f; i += period) {
            float e = Math.min(w - 1f, i + dash);
            b.quad(x + i, y, x + e, y + 1f, argb);
            b.quad(x + i, y + h - 1f, x + e, y + h, argb);
        }
        for (float j = 1f; j < h - 1f; j += period) {
            float e = Math.min(h - 1f, j + dash);
            b.quad(x, y + j, x + 1f, y + e, argb);
            b.quad(x + w - 1f, y + j, x + w, y + e, argb);
        }
    }

    public static void icon(GuiGraphics g, UiIcon icon, float x, float y, float size, int argb) {
        requireNoBatch("icon");
        if (MoonlitKit.on()) {
            try (UiBatch b = UiBatch.begin(g)) {
                b.icon(icon, x, y, size, argb);
            }
            return;
        }
        int c = Opacity.apply(argb);
        if ((c >>> 24) == 0) {
            return;
        }
        g.flush();
        int s = UiCanvas.current().s();
        drawIcons(List.of(new IconOp(new Matrix4f(g.pose().last().pose()), icon, LayoutMath.snap(x, s),
                LayoutMath.snap(y, s), size, c)));
    }

    public static void spinner(GuiGraphics g, float cx, float cy, float radius, int argb) {
        requireNoBatch("spinner");
        try (UiBatch b = UiBatch.begin(g)) {
            spinner(b, cx, cy, radius, argb);
        }
    }

    public static void roundRect(GuiGraphics g, float x, float y, float w, float h, float r, int argb) {
        try (UiBatch b = UiBatch.begin(g)) {
            roundRect(b, x, y, w, h, r, argb);
        }
    }

    public static void roundRectStroke(GuiGraphics g, float x, float y, float w, float h, float r, float thicknessPx,
                                       int argb) {
        try (UiBatch b = UiBatch.begin(g)) {
            roundRectStroke(b, x, y, w, h, r, thicknessPx, argb);
        }
    }

    private static void requireNoBatch(String what) {
        if (UiBatch.isOpen()) {
            throw new IllegalStateException("UiDraw." + what + " 直接画在 GuiGraphics 上，批开着时不能调用："
                    + "批里请用 batch.icon / batch.text，或者等批关了再画");
        }
    }

    static void drawIcons(List<IconOp> icons) {
        if (icons.isEmpty()) {
            return;
        }
        if (iconBuffer == null) {
            iconBuffer = new ByteBufferBuilder(16 * 1024);
        }
        BufferBuilder buf = new BufferBuilder(iconBuffer, VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        float cell = UiIcon.CELL / (float) UiIcon.ATLAS_SIZE;
        for (IconOp op : icons) {
            Matrix4f m = op.pose();
            float u0 = op.icon().u() / (float) UiIcon.ATLAS_SIZE;
            float v0 = op.icon().v() / (float) UiIcon.ATLAS_SIZE;
            float u1 = u0 + cell;
            float v1 = v0 + cell;
            int c = op.argb();
            int r = (c >> 16) & 0xFF;
            int gr = (c >> 8) & 0xFF;
            int bl = c & 0xFF;
            int a = (c >>> 24) & 0xFF;
            float x0 = op.x();
            float y0 = op.y();
            float x1 = x0 + op.size();
            float y1 = y0 + op.size();
            buf.addVertex(m, x0, y0, 0f).setColor(r, gr, bl, a).setUv(u0, v0);
            buf.addVertex(m, x0, y1, 0f).setColor(r, gr, bl, a).setUv(u0, v1);
            buf.addVertex(m, x1, y1, 0f).setColor(r, gr, bl, a).setUv(u1, v1);
            buf.addVertex(m, x1, y0, 0f).setColor(r, gr, bl, a).setUv(u1, v0);
        }
        MeshData rb = buf.build();
        if (rb == null) {
            return;
        }
        // 双线性、不用 mipmap：图标画在 20~40 物理像素的格子里，接近 1:1，线性采样边缘最干净
        Minecraft.getInstance().getTextureManager().getTexture(ICONS).setFilter(true, false);
        RenderSystem.setShaderTexture(0, ICONS);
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

    private static int circleSegments(float radius, float px) {
        return (int) Math.max(12, Math.min(96, Math.ceil(radius / px * 1.4f)));
    }

    private static int contour(float[] out, float x, float y, float w, float h, float r, float offset, int n) {
        int k = 0;
        float rad = r + offset;
        if (r <= 0f || n <= 0) {
            float x0 = x - offset;
            float y0 = y - offset;
            float x1 = x + w + offset;
            float y1 = y + h + offset;
            out[k++] = x0;
            out[k++] = y0;
            out[k++] = x1;
            out[k++] = y0;
            out[k++] = x1;
            out[k++] = y1;
            out[k++] = x0;
            out[k++] = y1;
            return 4;
        }
        float rc = Math.max(0f, rad);
        float[] cxs = {x + r, x + w - r, x + w - r, x + r};
        float[] cys = {y + r, y + r, y + h - r, y + h - r};
        double[] starts = {Math.PI, Math.PI * 1.5, 0, Math.PI * 0.5};
        for (int c = 0; c < 4; c++) {
            for (int i = 0; i <= n; i++) {
                double a = starts[c] + (Math.PI / 2) * i / n;
                out[k++] = cxs[c] + (float) Math.cos(a) * rc;
                out[k++] = cys[c] + (float) Math.sin(a) * rc;
            }
        }
        return k / 2;
    }

    private static int circle(float[] out, float cx, float cy, float radius, int n, float fromDeg, float toDeg,
                              boolean closed) {
        int pts = closed ? n : n + 1;
        double from = Math.toRadians(fromDeg);
        double span = Math.toRadians(toDeg - fromDeg);
        for (int i = 0; i < pts; i++) {
            double a = from + span * i / n;
            out[2 * i] = cx + (float) Math.cos(a) * radius;
            out[2 * i + 1] = cy + (float) Math.sin(a) * radius;
        }
        return pts;
    }

    private static void fan(UiBatch b, float[] pts, int cnt, float cx, float cy, int argb) {
        for (int i = 0; i < cnt; i++) {
            int j = (i + 1) % cnt;
            b.tri(cx, cy, argb, pts[2 * i], pts[2 * i + 1], argb, pts[2 * j], pts[2 * j + 1], argb);
        }
    }

    private static void strip(UiBatch b, float[] in, float[] out, int cnt, int ci, int co) {
        stripOpen(b, in, out, cnt, ci, co, true);
    }

    private static void stripOpen(UiBatch b, float[] in, float[] out, int cnt, int ci, int co, boolean closed) {
        int segs = closed ? cnt : cnt - 1;
        for (int i = 0; i < segs; i++) {
            int j = (i + 1) % cnt;
            float ax = in[2 * i];
            float ay = in[2 * i + 1];
            float bx = in[2 * j];
            float by = in[2 * j + 1];
            float ox = out[2 * i];
            float oy = out[2 * i + 1];
            float qx = out[2 * j];
            float qy = out[2 * j + 1];
            b.tri(ax, ay, ci, bx, by, ci, ox, oy, co);
            b.tri(ox, oy, co, bx, by, ci, qx, qy, co);
        }
    }
}
