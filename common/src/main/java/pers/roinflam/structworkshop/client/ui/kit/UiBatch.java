package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.theme.NineSlice;
import pers.roinflam.structworkshop.client.ui.theme.NineSlice.Fill;
import pers.roinflam.structworkshop.client.ui.theme.SpriteRef;
import pers.roinflam.structworkshop.client.ui.theme.TextStyle;
import pers.roinflam.structworkshop.client.ui.theme.Tiling;
import pers.roinflam.structworkshop.client.ui.theme.Tiling.Span;

// 不用 Tesselator，同一时间只能开一批：原版 GuiGraphics.blit 也拿它 begin，批开着时谁 blit 一下就会撞上「Already building!」。
// 剪裁区在每次提交时才生效，批开着时别改剪裁：贴图前后的两段形状会按不同的剪裁区画，结果跟着画没画贴图变；要换剪裁先 close 再开一批。
// 形状和贴图按调用顺序画，换类型时先把攒着的画出去；文字、图标、物品登记后在 close 时画在它们之上。
// 形状写进 ui-kit 自己的内存，只在渲染线程用，256 KB 起，复用不释放。
public final class UiBatch implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static UiBatch open;
    private static ByteBufferBuilder shapeBytes;
    private static ByteBufferBuilder spriteBytes;
    private static BufferBuilder shapes;
    private static BufferBuilder sprites;

    private final GuiGraphics graphics;
    private final int scale;
    private final List<Object> ops = new ArrayList<>();
    private int vertices;
    private ResourceLocation spriteTex;
    private boolean closed;

    private record TextOp(Matrix4f pose, FormattedCharSequence text, float x, float y, TextRole role, int argb,
                          boolean shadow) {
    }

    private record ItemOp(Matrix4f pose, ItemStack stack, float x, float y, float alpha) {
    }

    private static final float ITEM_Z_SCALE = 0.01f;
    private boolean itemsDrawn;

    private UiBatch(GuiGraphics graphics) {
        this.graphics = graphics;
        this.scale = UiCanvas.current().s();
    }

    public static UiBatch begin(GuiGraphics g) {
        if (open != null) {
            throw new IllegalStateException("UiBatch 已经开着一批：同一时间只能开一批，"
                    + "请先关掉外面那一批，或者把文字 / 图标登记到外面的批里（batch.text / batch.icon）");
        }
        if (shapeBytes == null) {
            shapeBytes = new ByteBufferBuilder(256 * 1024);
        }
        UiBatch b = new UiBatch(g);
        shapes = new BufferBuilder(shapeBytes, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        open = b;
        return b;
    }

    public static boolean isOpen() {
        return open != null;
    }

    // 上一帧画到一半抛了异常没关的批要丢掉，免得之后每一批都报「已经开着」。
    static void abandonLeftover() {
        UiBatch b = open;
        if (b != null) {
            LOGGER.warn("上一帧有一批 UiBatch 没有关闭，已丢弃");
            b.closed = true;
            open = null;
            // 写了一半的数据要 build 出来再 close，不然会留在内存里、跟着下一批一起画出去
            if (!discard(shapes)) {
                shapeBytes.close();
                shapeBytes = null;
            }
            shapes = null;
            if (b.spriteTex != null) {
                b.spriteTex = null;
                if (!discard(sprites)) {
                    spriteBytes.close();
                    spriteBytes = null;
                }
                sprites = null;
            }
        }
    }

    // 停在半个顶点上 build 不了时返回 false，这块内存只能整个换掉
    private static boolean discard(BufferBuilder b) {
        if (b == null) {
            return true;
        }
        try {
            MeshData m = b.build();
            if (m != null) {
                m.close();
            }
            return true;
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public GuiGraphics graphics() {
        return graphics;
    }

    public float px() {
        return 1f / scale;
    }

    public int scale() {
        return scale;
    }

    public float snap(float v) {
        return Math.round(v * scale) / (float) scale;
    }

    public void tri(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        if (((c0 | c1 | c2) >>> 24) == 0 || Opacity.get() <= 0f) {
            return;
        }
        if (spriteTex != null) {
            flushSprites();
        }
        Matrix4f m = graphics.pose().last().pose();
        vertex(m, x0, y0, c0);
        vertex(m, x1, y1, c1);
        vertex(m, x2, y2, c2);
    }

    public void quad(float x0, float y0, float x1, float y1, int argb) {
        tri(x0, y0, argb, x0, y1, argb, x1, y1, argb);
        tri(x0, y0, argb, x1, y1, argb, x1, y0, argb);
    }

    private void vertex(Matrix4f m, float x, float y, int argb) {
        int c = Opacity.apply(argb);
        shapes.addVertex(m, x, y, 0f).setColor((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, (c >>> 24) & 0xFF);
        vertices++;
    }

    public void text(Component text, float x, float y, TextRole role, int argb) {
        text(text.getVisualOrderText(), x, y, role, argb);
    }

    public void text(FormattedCharSequence text, float x, float y, TextRole role, int argb) {
        pers.roinflam.structworkshop.client.ui.theme.UiSkin skin = pers.roinflam.structworkshop.client.ui.theme.Ui.skin();
        addText(text, x, y, role, skin.ink(argb), skin.shadowColorOnly(argb));
    }

    public void text(Component text, float x, float y, TextRole role, TextStyle style) {
        addText(text.getVisualOrderText(), x, y, role, style.color(), style.shadow());
    }

    public void text(FormattedCharSequence text, float x, float y, TextRole role, TextStyle style) {
        addText(text, x, y, role, style.color(), style.shadow());
    }

    private void addText(FormattedCharSequence text, float x, float y, TextRole role, int argb, boolean shadow) {
        int c = Opacity.apply(argb);
        if ((c >>> 24) < 4) {
            return;
        }
        // 控件多数只传颜色，不逐处改成传字样
        boolean sh = shadow || pers.roinflam.structworkshop.client.ui.theme.Ui.skin().shadowAllText();
        ops.add(new TextOp(new Matrix4f(graphics.pose().last().pose()), text, x, y, role, c, sh));
    }

    public float textEllipsized(Component text, float x, float y, float maxWidth, TextRole role, int argb) {
        FormattedCharSequence seq = UiText.ellipsize(text, maxWidth, role);
        text(seq, x, y, role, argb);
        return UiText.width(seq, role);
    }

    public void lines(List<FormattedCharSequence> lines, float x, float y, TextRole role, int argb) {
        float lh = UiText.lineHeight(role);
        for (int i = 0; i < lines.size(); i++) {
            text(lines.get(i), x, y + i * lh, role, argb);
        }
    }

    public void icon(UiIcon icon, float x, float y, float size, int argb) {
        argb = pers.roinflam.structworkshop.client.ui.theme.Ui.skin().ink(argb);
        int c = Opacity.apply(argb);
        if ((c >>> 24) == 0) {
            return;
        }
        if (pers.roinflam.structworkshop.client.ui.theme.Ui.skin().icon(this, icon, x, y, size, argb)) {
            return;
        }
        ops.add(new UiDraw.IconOp(new Matrix4f(graphics.pose().last().pose()), icon, snap(x), snap(y), size, c));
    }

    public void item(ItemStack stack, float x, float y) {
        if (stack.isEmpty() || Opacity.get() <= 0f) {
            return;
        }
        // 左上对齐到物理像素（物品贴图 16 像素一格，落在半像素上会糊）；整体不透明度登记时取，回放时用着色器色乘上去
        ops.add(new ItemOp(new Matrix4f(graphics.pose().last().pose()), stack.copy(), snap(x), snap(y),
                Opacity.get()));
    }

    public void sprite(SpriteRef r, float x, float y, float w, float h, int tint) {
        sprite(r, x, y, w, h, tint, false, false);
    }

    public void sprite(SpriteRef r, float x, float y, float w, float h, int tint, boolean flipU, boolean flipV) {
        float u0 = r.u();
        float u1 = r.u() + r.w();
        float v0 = r.v();
        float v1 = r.v() + r.h();
        spriteQuad(r.tex(), r.texW(), r.texH(), x, y, x + w, y + h,
                flipU ? u1 : u0, flipV ? v1 : v0, flipU ? u0 : u1, flipV ? v0 : v1, tint);
    }

    public void tile(SpriteRef r, float x, float y, float w, float h, Fill mode, float originX, float originY) {
        tile(r, x, y, w, h, mode, mode, originX, originY, r.w(), r.h(), 0xFFFFFFFF);
    }

    public void tile(SpriteRef r, float x, float y, float w, float h, Fill fx, Fill fy, float originX, float originY,
                     int cellW, int cellH, int tint) {
        region(r.tex(), r.texW(), r.texH(), r.u(), r.v(), r.w(), r.h(), cellW, cellH, x, y, w, h, fx, fy,
                originX, originY, tint);
    }

    // 目标比两角加起来还窄 / 矮时，角按比例让出，取靠外的那部分
    public void nineSlice(NineSlice n, float x, float y, float w, float h) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        int l = n.left();
        int r = n.right();
        int t = n.top();
        int bt = n.bottom();
        float lw = l;
        float rw = r;
        if (l + r > 0 && w < l + r) {
            lw = (float) Math.floor(w * l / (float) (l + r));
            rw = w - lw;
        }
        float th = t;
        float bh = bt;
        if (t + bt > 0 && h < t + bt) {
            th = (float) Math.floor(h * t / (float) (t + bt));
            bh = h - th;
        }
        float midW = Math.max(0f, w - lw - rw);
        float midH = Math.max(0f, h - th - bh);
        int su = n.u();
        int sv = n.v();
        int midSrcW = n.w() - l - r;
        int midSrcH = n.h() - t - bt;
        ResourceLocation tex = n.tex();
        int tw = n.texW();
        int tht = n.texH();
        int c = n.tint();
        float x1 = x + lw;
        float x2 = x + w - rw;
        float y1 = y + th;
        float y2 = y + h - bh;
        cell(tex, tw, tht, su, sv, lw, th, x, y, c);
        cell(tex, tw, tht, su + n.w() - rw, sv, rw, th, x2, y, c);
        cell(tex, tw, tht, su, sv + n.h() - bh, lw, bh, x, y2, c);
        cell(tex, tw, tht, su + n.w() - rw, sv + n.h() - bh, rw, bh, x2, y2, c);
        if (midW > 0f && midSrcW > 0) {
            if (th > 0f) {
                region(tex, tw, tht, su + l, sv, midSrcW, (int) th, midSrcW, (int) th, x1, y, midW, th, n.edge(), Fill.STRETCH,
                        x1, y, c);
            }
            if (bh > 0f) {
                region(tex, tw, tht, su + l, sv + n.h() - (int) bh, midSrcW, (int) bh, midSrcW, (int) bh, x1, y2, midW, bh, n.edge(),
                        Fill.STRETCH, x1, y2, c);
            }
        }
        if (midH > 0f && midSrcH > 0) {
            if (lw > 0f) {
                region(tex, tw, tht, su, sv + t, (int) lw, midSrcH, (int) lw, midSrcH, x, y1, lw, midH, Fill.STRETCH, n.edge(),
                        x, y1, c);
            }
            if (rw > 0f) {
                region(tex, tw, tht, su + n.w() - (int) rw, sv + t, (int) rw, midSrcH, (int) rw, midSrcH, x2, y1, rw, midH,
                        Fill.STRETCH, n.edge(), x2, y1, c);
            }
        }
        if (midW > 0f && midH > 0f && midSrcW > 0 && midSrcH > 0) {
            region(tex, tw, tht, su + l, sv + t, midSrcW, midSrcH, midSrcW, midSrcH, x1, y1, midW, midH, n.center(), n.center(),
                    x1, y1, c);
        }
    }

    private void cell(ResourceLocation tex, int texW, int texH, float u, float v, float w, float h, float x, float y,
                      int tint) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        spriteQuad(tex, texW, texH, x, y, x + w, y + h, u, v, u + w, v + h, tint);
    }

    // 切块在界面像素里算，再按 srcW / cellW 换回贴图像素
    private void region(ResourceLocation tex, int texW, int texH, int u, int v, int srcW, int srcH, int cellW,
                        int cellH, float x, float y, float w, float h, Fill fx, Fill fy, float originX, float originY,
                        int tint) {
        if (srcW <= 0 || srcH <= 0 || cellW <= 0 || cellH <= 0) {
            return;
        }
        List<Span> xs = Tiling.spans(x, w, cellW, originX, fx);
        List<Span> ys = Tiling.spans(y, h, cellH, originY, fy);
        float ku = srcW / (float) cellW;
        float kv = srcH / (float) cellH;
        for (Span sy : ys) {
            for (Span sx : xs) {
                spriteQuad(tex, texW, texH, sx.pos(), sy.pos(), sx.pos() + sx.len(), sy.pos() + sy.len(),
                        u + sx.t0() * ku, v + sy.t0() * kv, u + sx.t1() * ku, v + sy.t1() * kv, tint);
            }
        }
    }

    private void spriteQuad(ResourceLocation tex, int texW, int texH, float x0, float y0, float x1, float y1,
                            float u0, float v0, float u1, float v1, int tint) {
        int c = Opacity.apply(tint);
        if ((c >>> 24) == 0) {
            return;
        }
        if (vertices > 0) {
            flushShapes();
        }
        if (spriteTex != null && !spriteTex.equals(tex)) {
            flushSprites();
        }
        if (spriteTex == null) {
            if (spriteBytes == null) {
                spriteBytes = new ByteBufferBuilder(16 * 1024);
            }
            sprites = new BufferBuilder(spriteBytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            spriteTex = tex;
        }
        Matrix4f m = graphics.pose().last().pose();
        int r = (c >> 16) & 0xFF;
        int g = (c >> 8) & 0xFF;
        int bl = c & 0xFF;
        int a = (c >>> 24) & 0xFF;
        float fu0 = u0 / texW;
        float fu1 = u1 / texW;
        float fv0 = v0 / texH;
        float fv1 = v1 / texH;
        sprites.addVertex(m, x0, y0, 0f).setColor(r, g, bl, a).setUv(fu0, fv0);
        sprites.addVertex(m, x0, y1, 0f).setColor(r, g, bl, a).setUv(fu0, fv1);
        sprites.addVertex(m, x1, y1, 0f).setColor(r, g, bl, a).setUv(fu1, fv1);
        sprites.addVertex(m, x1, y0, 0f).setColor(r, g, bl, a).setUv(fu1, fv0);
    }

    private void flushShapes() {
        drawShapes(shapes.build());
        shapes = new BufferBuilder(shapeBytes, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        vertices = 0;
    }

    // 贴图采样照贴图自己的设置，原版界面贴图是 NEAREST
    private void flushSprites() {
        ResourceLocation tex = spriteTex;
        spriteTex = null;
        MeshData rb = sprites.build();
        sprites = null;
        if (rb == null) {
            return;
        }
        graphics.flush();
        RenderSystem.setShaderTexture(0, tex);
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

    private void drawShapes(@Nullable MeshData rb) {
        if (rb == null) {
            return;
        }
        // GuiGraphics 里还排着的东西（托管模式下的字之类）先画出去，保证先后顺序
        graphics.flush();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        // 扇形三角化出来的绕向不固定，关掉剔除
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferUploader.drawWithShader(rb);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (open == this) {
            open = null;
        }
        // 先把形状缓冲结束掉再画贴图：画贴图时抛了异常，形状缓冲也不会停在「正在写」，下一帧还能照常 begin
        MeshData rb = shapes.build();
        shapes = null;
        vertices = 0;
        if (spriteTex != null) {
            try {
                flushSprites();
            } catch (RuntimeException e) {
                // 没 close 的结果会让这块内存再也不归零，之后每一批都往后接着写
                if (rb != null) {
                    rb.close();
                }
                throw e;
            }
        }
        drawShapes(rb);
        if (!ops.isEmpty()) {
            replayOps();
        }
    }

    @SuppressWarnings("deprecation")
    private void replayOps() {
        List<UiDraw.IconOp> icons = new ArrayList<>();
        int i = 0;
        while (i < ops.size()) {
            Object op = ops.get(i);
            if (op instanceof UiDraw.IconOp) {
                icons.clear();
                while (i < ops.size() && ops.get(i) instanceof UiDraw.IconOp io) {
                    icons.add(io);
                    i++;
                }
                UiDraw.drawIcons(icons);
            } else if (op instanceof ItemOp io) {
                graphics.pose().pushPose();
                graphics.pose().last().pose().set(io.pose());
                graphics.pose().translate(io.x(), io.y(), 0f);
                // renderItem 在 z 150±8 画并写深度，会挡住之后登记的字和 z 50 的吸顶条：只压位置矩阵的 z（法线矩阵不动，方块物品光照不变）
                // 压到 1.42～1.58，后面的字抬到 z 2
                graphics.pose().last().pose().scale(1f, 1f, ITEM_Z_SCALE);
                if (io.alpha() < 1f) {
                    RenderSystem.setShaderColor(1f, 1f, 1f, io.alpha());
                }
                graphics.renderItem(io.stack(), 0, 0);
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
                graphics.pose().popPose();
                itemsDrawn = true;
                i++;
            } else {
                int from = i;
                while (i < ops.size() && ops.get(i) instanceof TextOp) {
                    i++;
                }
                int to = i;
                float lift = itemsDrawn ? 2f : 0f;
                graphics.drawManaged(() -> {
                    for (int k = from; k < to; k++) {
                        TextOp t = (TextOp) ops.get(k);
                        graphics.pose().pushPose();
                        graphics.pose().last().pose().set(t.pose());
                        if (lift > 0f) {
                            graphics.pose().translate(0f, 0f, lift);
                        }
                        UiText.drawRaw(graphics, t.text(), t.x(), t.y(), t.role(), t.argb(), t.shadow());
                        graphics.pose().popPose();
                    }
                });
            }
        }
    }
}
