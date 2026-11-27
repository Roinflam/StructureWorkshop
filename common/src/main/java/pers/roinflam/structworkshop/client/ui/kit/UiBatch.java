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

/**
 * 一批形状（设计 10.5 的规矩）：不用 Tesselator；同一时间只能开一批；批里只放形状和贴图，
 * 文字、图标、物品用 {@link #text} / {@link #icon} / {@link #item} 登记，close 时画在形状和贴图之上。
 *
 * <p>形状和贴图（{@link #sprite} / {@link #nineSlice} / {@link #tile}）按调用顺序画：调贴图时先把攒着的形状画出去，
 * 再攒贴图；接着画形状时先把攒着的贴图画出去。同一张贴图的连续调用合成一次提交。只画形状的批和以前一样，close 时一次提交。
 * 剪裁区在每次提交时才生效，批开着的时候别改剪裁：贴图前后的两段形状会按不同的剪裁区画，没有贴图时又是同一个，
 * 结果跟着画没画贴图变。要换剪裁先 close 这批再开一批。
 *
 * <p>形状写进 ui-kit 自己的一块内存（只在渲染线程用，256 KB 起，复用不释放），close 时一次
 * {@code BufferUploader.drawWithShader} 提交。不借 Tesselator 是因为原版 {@code GuiGraphics.blit} 也拿它 begin，
 * 批开着时谁 blit 一下就会撞上「Already building!」。顶点按登记那一刻的 pose 变换，批里可以自己 push / pop pose。
 */
public final class UiBatch implements AutoCloseable {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 当前开着的批；只在渲染线程用。 */
    private static UiBatch open;
    /** 形状用的内存（POSITION_COLOR / TRIANGLES），第一次用时建。 */
    private static ByteBufferBuilder shapeBytes;
    /** 贴图用的内存（POSITION_TEX_COLOR / QUADS），第一次用时建。 */
    private static ByteBufferBuilder spriteBytes;
    /** 正在写的形状；批开着时一直有。BufferBuilder 是一次性的，每画出去一段就换一个新的。 */
    private static BufferBuilder shapes;
    /** 正在写的贴图；spriteTex 不为 null 时才有。 */
    private static BufferBuilder sprites;

    private final GuiGraphics graphics;
    private final int scale;
    private final List<Object> ops = new ArrayList<>();
    /** 形状缓冲里还没画出去的顶点数。 */
    private int vertices;
    /** 贴图缓冲里攒着的是哪张图；null = 没有攒着的贴图。 */
    private ResourceLocation spriteTex;
    private boolean closed;

    /** 登记的一行字：pose 拷一份，close 时按它画。 */
    private record TextOp(Matrix4f pose, FormattedCharSequence text, float x, float y, TextRole role, int argb,
                          boolean shadow) {
    }

    /** 登记的一个物品图标（16 × 16 界面像素）。 */
    private record ItemOp(Matrix4f pose, ItemStack stack, float x, float y, float alpha) {
    }

    private static final float ITEM_Z_SCALE = 0.01f;
    /** 这批回放时已经画过物品图标：之后的字要抬到物品前面。 */
    private boolean itemsDrawn;

    private UiBatch(GuiGraphics graphics) {
        this.graphics = graphics;
        this.scale = UiCanvas.current().s();
    }

    /** 已有批开着时抛 IllegalStateException。 */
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

    /**
     * 上一帧有批没关（画到一半抛了异常）时丢掉它，免得之后每一批都报「已经开着」。SwScreen 每帧开头调一次。
     */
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

    /** build 掉丢弃；停在半个顶点上 build 不了时返回 false，这块内存只能整个换掉。 */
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

    /** 这批所在的 GuiGraphics。 */
    public GuiGraphics graphics() {
        return graphics;
    }

    /** 一个物理像素合多少界面像素。 */
    public float px() {
        return 1f / scale;
    }

    /** 当前界面倍数。 */
    public int scale() {
        return scale;
    }

    /** 把界面像素坐标对齐到物理像素。 */
    public float snap(float v) {
        return Math.round(v * scale) / (float) scale;
    }

    public void tri(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2) {
        if (((c0 | c1 | c2) >>> 24) == 0 || Opacity.get() <= 0f) {
            // 三个顶点都全透明，画了也看不见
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

    /** 轴对齐矩形，(x0, y0) 到 (x1, y1)，不做对齐。 */
    public void quad(float x0, float y0, float x1, float y1, int argb) {
        tri(x0, y0, argb, x0, y1, argb, x1, y1, argb);
        tri(x0, y0, argb, x1, y1, argb, x1, y0, argb);
    }

    private void vertex(Matrix4f m, float x, float y, int argb) {
        int c = Opacity.apply(argb);
        shapes.addVertex(m, x, y, 0f).setColor((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, (c >>> 24) & 0xFF);
        vertices++;
    }

    /** 只登记，close 时画在形状之上。 */
    public void text(Component text, float x, float y, TextRole role, int argb) {
        text(text.getVisualOrderText(), x, y, role, argb);
    }

    /** 同上，收已经排好版的一行（{@link UiText#wrap}、{@link UiText#ellipsize} 的结果）。 */
    public void text(FormattedCharSequence text, float x, float y, TextRole role, int argb) {
        addText(text, x, y, role, argb, pers.roinflam.structworkshop.client.ui.theme.Ui.skin().shadowColorOnly(argb));
    }

    /** 按主题给的字样登记（颜色 + 阴影开关）。 */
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

    /** 登记一行超宽时带省略号的字，返回实际宽度。 */
    public float textEllipsized(Component text, float x, float y, float maxWidth, TextRole role, int argb) {
        FormattedCharSequence seq = UiText.ellipsize(text, maxWidth, role);
        text(seq, x, y, role, argb);
        return UiText.width(seq, role);
    }

    /** 登记几行字，行距按字级。 */
    public void lines(List<FormattedCharSequence> lines, float x, float y, TextRole role, int argb) {
        float lh = UiText.lineHeight(role);
        for (int i = 0; i < lines.size(); i++) {
            text(lines.get(i), x, y + i * lh, role, argb);
        }
    }

    /** 只登记，close 时画在形状之上。 */
    public void icon(UiIcon icon, float x, float y, float size, int argb) {
        int c = Opacity.apply(argb);
        if ((c >>> 24) == 0) {
            return;
        }
        if (pers.roinflam.structworkshop.client.ui.theme.Ui.skin().icon(this, icon, x, y, size, argb)) {
            return;
        }
        ops.add(new UiDraw.IconOp(new Matrix4f(graphics.pose().last().pose()), icon, snap(x), snap(y), size, c));
    }

    /** 只登记，close 时和字、图标按登记顺序画在形状之上。物品图标 16 × 16 界面像素，乘整体不透明度。 */
    public void item(ItemStack stack, float x, float y) {
        if (stack.isEmpty() || Opacity.get() <= 0f) {
            return;
        }
        // 左上对齐到物理像素（物品贴图 16 像素一格，落在半像素上会糊）；整体不透明度登记时取，回放时用着色器色乘上去
        ops.add(new ItemOp(new Matrix4f(graphics.pose().last().pose()), stack.copy(), snap(x), snap(y),
                Opacity.get()));
    }

    // ================================================================ 贴图

    /** 整块贴图拉伸到 (x, y, w, h)。tint 是顶点色（0xFFFFFFFF = 原色），会乘上整体不透明度。 */
    public void sprite(SpriteRef r, float x, float y, float w, float h, int tint) {
        sprite(r, x, y, w, h, tint, false, false);
    }

    /** 同上，可以左右 / 上下翻转。 */
    public void sprite(SpriteRef r, float x, float y, float w, float h, int tint, boolean flipU, boolean flipV) {
        float u0 = r.u();
        float u1 = r.u() + r.w();
        float v0 = r.v();
        float v1 = r.v() + r.h();
        spriteQuad(r.tex(), r.texW(), r.texH(), x, y, x + w, y + h,
                flipU ? u1 : u0, flipV ? v1 : v0, flipU ? u0 : u1, flipV ? v0 : v1, tint);
    }

    /**
     * 平铺：从 (originX, originY) 起按贴图块大小一块块铺满 (x, y, w, h)，落在区域边上的块按剩余截掉。
     * TILE_MIRROR 相邻块交替翻转；STRETCH 等于 {@link #sprite}。
     */
    public void tile(SpriteRef r, float x, float y, float w, float h, Fill mode, float originX, float originY) {
        tile(r, x, y, w, h, mode, mode, originX, originY, r.w(), r.h(), 0xFFFFFFFF);
    }

    /**
     * 平铺的完整版：横向按 fx、纵向按 fy 填（书页边条「横向镜像平铺、纵向拉伸」），一块在界面上铺 cellW × cellH
     * （经典菜单 16 像素的泥土铺成 32 一格），tint 是顶点色（泥土的 0x404040 / 0x202020），会乘上整体不透明度。
     * 起点 (originX, originY) 给屏幕左上 (0, 0) 就是「对齐屏幕」的铺法。
     */
    public void tile(SpriteRef r, float x, float y, float w, float h, Fill fx, Fill fy, float originX, float originY,
                     int cellW, int cellH, int tint) {
        region(r.tex(), r.texW(), r.texH(), r.u(), r.v(), r.w(), r.h(), cellW, cellH, x, y, w, h, fx, fy,
                originX, originY, tint);
    }

    /**
     * 九宫格：四个角原样，四条边沿长边按 edge 方式填，中间按 center 方式填；目标比两角加起来还窄 / 矮时，
     * 角按比例让出（取靠外的那部分）。平铺从各块自己的左上角起算。
     */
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
        // 四个角：取贴图角上靠外的 lw / rw / th / bh 像素
        cell(tex, tw, tht, su, sv, lw, th, x, y, c);
        cell(tex, tw, tht, su + n.w() - rw, sv, rw, th, x2, y, c);
        cell(tex, tw, tht, su, sv + n.h() - bh, lw, bh, x, y2, c);
        cell(tex, tw, tht, su + n.w() - rw, sv + n.h() - bh, rw, bh, x2, y2, c);
        // 上下两条边横向按 edge 填，左右两条纵向按 edge 填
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

    /** 贴图上 (u, v) 起 w × h 的一块原样画到 (x, y)。 */
    private void cell(ResourceLocation tex, int texW, int texH, float u, float v, float w, float h, float x, float y,
                      int tint) {
        if (w <= 0f || h <= 0f) {
            return;
        }
        spriteQuad(tex, texW, texH, x, y, x + w, y + h, u, v, u + w, v + h, tint);
    }

    /**
     * 贴图上 (u, v) 起 srcW × srcH 的一块，在界面上按 cellW × cellH 一块、横纵各按 fx / fy 的方式铺满 (x, y, w, h)。
     * 切块在界面像素里算，再按 srcW / cellW 换回贴图像素。
     */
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

    /** 一个贴图四边形；u / v 是贴图像素，u0 &gt; u1 就是左右翻转。 */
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

    /** 把攒着的形状画出去，再开一段新的。 */
    private void flushShapes() {
        drawShapes(shapes.build());
        shapes = new BufferBuilder(shapeBytes, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        vertices = 0;
    }

    /** 把攒着的贴图画出去。贴图采样照贴图自己的设置（原版界面贴图是 NEAREST）。 */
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
        // 先把形状缓冲结束掉，再画贴图：画贴图时抛了异常，形状缓冲也不会停在「正在写」，下一帧还能照常 begin。
        // 贴图和形状同一时间只有一边攒着东西（画一边之前先把另一边画出去），所以先后不影响画面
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

    /** 按登记顺序画字、图标和物品：相邻的图标合成一次提交，相邻的字在托管模式下一起 flush。 */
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
                // renderItem 在 z 150±8 画并写深度，会挡住之后登记的字和 z 50 的吸顶条：只压位置矩阵的 z（法线矩阵不动，
                // 方块物品的光照不变），压到 1.42～1.58，后面的字抬到 z 2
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
