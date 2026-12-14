package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

// VertexBuffer 只能在渲染线程建、画、关；PreviewCache 负责到时候关掉，关掉后 closed() 为真，
// 拿着它的控件下一帧会重新要一份
public final class PreviewMesh {
    public enum Detail { FULL, LOD, BOX }

    // 半透明四边形超过这么多就不重排：重排是 CPU 排序，太多会卡
    static final int RESORT_MAX_QUADS = 20000;
    static final long RESORT_MIN_INTERVAL_MS = 200;
    static final double RESORT_ANGLE_DEG = 12;

    private final Detail detail;
    private final int sx, sy, sz;
    private final Map<RenderType, VertexBuffer> layers;
    @Nullable
    private final VertexBuffer lodBuffer;
    private final int lodK;
    private final long quads;
    private final int translucentQuads;
    @Nullable
    private BufferBuilder.SortState sortState;
    private final List<AnimatedBlocks.Entry> animated;
    private final List<AnimatedBlocks.Entry> blockEntities;
    @Nullable
    private final BlockGrid grid;
    private final PreviewStats stats;
    private final Set<TextureAtlasSprite> animatedSprites;
    @Nullable
    private final String failure;

    private boolean closed;
    long lastUsed = System.currentTimeMillis();
    final int generation;

    private final Vector3f lastSortEye = new Vector3f(Float.NaN, Float.NaN, Float.NaN);
    private long lastSortTime;

    PreviewMesh(Detail detail, int sx, int sy, int sz, Map<RenderType, VertexBuffer> layers,
                @Nullable VertexBuffer lodBuffer, int lodK, long quads, int translucentQuads,
                @Nullable BufferBuilder.SortState sortState, @Nullable Vector3f sortEye,
                List<AnimatedBlocks.Entry> animated, List<AnimatedBlocks.Entry> blockEntities,
                @Nullable BlockGrid grid, PreviewStats stats, Set<TextureAtlasSprite> animatedSprites,
                @Nullable String failure, int generation) {
        this.detail = detail;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.layers = layers;
        this.lodBuffer = lodBuffer;
        this.lodK = lodK;
        this.quads = quads;
        this.translucentQuads = translucentQuads;
        this.sortState = sortState;
        if (sortEye != null) {
            lastSortEye.set(sortEye);
        }
        this.animated = animated;
        this.blockEntities = blockEntities;
        this.grid = grid;
        this.stats = stats;
        this.animatedSprites = animatedSprites;
        this.failure = failure;
        this.generation = generation;
    }

    static PreviewMesh box(int sx, int sy, int sz, PreviewStats stats, @Nullable String failure, int generation) {
        return new PreviewMesh(Detail.BOX, sx, sy, sz, new IdentityHashMap<>(), null, 0, 0, 0, null, null, List.of(),
                List.of(), null, stats, Set.of(), failure, generation);
    }

    public Detail detail() {
        return detail;
    }

    public int sizeX() {
        return sx;
    }

    public int sizeY() {
        return sy;
    }

    public int sizeZ() {
        return sz;
    }

    public int lodK() {
        return lodK;
    }

    public long quads() {
        return quads;
    }

    public PreviewStats stats() {
        return stats;
    }

    @Nullable
    public BlockGrid grid() {
        return grid;
    }

    List<AnimatedBlocks.Entry> animated() {
        return animated;
    }

    List<AnimatedBlocks.Entry> blockEntities() {
        return blockEntities;
    }

    Set<TextureAtlasSprite> animatedSprites() {
        return animatedSprites;
    }

    @Nullable
    public String failure() {
        return failure;
    }

    public boolean closed() {
        return closed;
    }

    void touch() {
        lastUsed = System.currentTimeMillis();
    }

    void close() {
        RenderSystem.assertOnRenderThread();
        if (closed) {
            return;
        }
        closed = true;
        layers.values().forEach(VertexBuffer::close);
        layers.clear();
        if (lodBuffer != null) {
            lodBuffer.close();
        }
    }

    // 调用方已经设好 viewport、深度测试和剔除；这里管纹理过滤和每层的混合
    void drawLayers(Matrix4f modelView, Matrix4f proj, float[] color, float clipY, boolean translucentAll) {
        if (closed) {
            return;
        }
        if (detail == Detail.LOD && lodBuffer != null) {
            ShaderInstance sh = PreviewShaders.lod();
            if (sh != null) {
                drawBuffer(lodBuffer, sh, modelView, proj, color, clipY, 0.1f, translucentAll, null);
            }
            return;
        }
        if (detail != Detail.FULL) {
            return;
        }
        ShaderInstance sh = PreviewShaders.block();
        if (sh == null) {
            return;
        }
        AbstractTexture atlas = Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        for (RenderType rt : BufferPool.layers()) {
            VertexBuffer vb = layers.get(rt);
            if (vb == null) {
                continue;
            }
            boolean translucent = rt == RenderType.translucent() || rt == RenderType.tripwire();
            // cutout 不要 mipmap（远处的草、花会糊成一团），其余照原版用 mipmap
            atlas.setFilter(false, rt != RenderType.cutout());
            drawBuffer(vb, sh, modelView, proj, color, clipY, translucent ? 0.004f : 0.1f,
                    translucent || translucentAll, atlas);
        }
        atlas.setFilter(false, true);
    }

    private static void drawBuffer(VertexBuffer vb, ShaderInstance sh, Matrix4f modelView, Matrix4f proj,
                                   float[] color, float clipY, float cutout, boolean blend,
                                   @Nullable AbstractTexture texture) {
        if (texture != null) {
            sh.setSampler("Sampler0", texture);
        }
        if (sh.MODEL_VIEW_MATRIX != null) {
            sh.MODEL_VIEW_MATRIX.set(modelView);
        }
        if (sh.PROJECTION_MATRIX != null) {
            sh.PROJECTION_MATRIX.set(proj);
        }
        if (sh.COLOR_MODULATOR != null) {
            sh.COLOR_MODULATOR.set(color);
        }
        PreviewShaders.setClip(sh, clipY, cutout);
        vb.bind();
        sh.apply();
        // 着色器 apply 会按它自己的混合设置（没写就是不混合）改状态；我们按层自己定，所以放在 apply 之后
        if (blend) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE,
                    GL11.GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.depthMask(false);
        } else {
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
        }
        vb.draw();
        sh.clear();
        VertexBuffer.unbind();
        RenderSystem.depthMask(true);
    }

    void maybeResort(Matrix4f view, boolean ortho, long now) {
        if (closed || sortState == null || translucentQuads <= 0 || translucentQuads > RESORT_MAX_QUADS) {
            return;
        }
        VertexBuffer vb = layers.get(RenderType.translucent());
        if (vb == null || now - lastSortTime < RESORT_MIN_INTERVAL_MS) {
            return;
        }
        Vector3f eye = PreviewCamera.eye(view);
        Vector3f center = new Vector3f(sx / 2f, sy / 2f, sz / 2f);
        float radius = 0.5f * (float) Math.sqrt((double) sx * sx + (double) sy * sy + (double) sz * sz);
        if (!Float.isNaN(lastSortEye.x)) {
            Vector3f a = new Vector3f(eye).sub(center);
            Vector3f b = new Vector3f(lastSortEye).sub(center);
            double angle = Math.toDegrees(a.angle(b));
            if (angle <= RESORT_ANGLE_DEG && Math.abs(a.length() - b.length()) <= radius / 8f) {
                return;
            }
        }
        VertexSorting sorting = sortingFor(eye, ortho ? PreviewCamera.forward(view) : null);
        BufferBuilder b = BufferPool.sortBuilder();
        if (b.building()) {
            return;
        }
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
        b.restoreSortState(sortState);
        b.setQuadSorting(sorting);
        sortState = b.getSortState();
        vb.bind();
        vb.upload(b.end());
        VertexBuffer.unbind();
        lastSortEye.set(eye);
        lastSortTime = now;
    }

    static VertexSorting sortingFor(Vector3f eye, @Nullable Vector3f forward) {
        if (forward == null) {
            return VertexSorting.byDistance(eye);
        }
        Vector3f e = new Vector3f(eye);
        Vector3f f = new Vector3f(forward);
        return VertexSorting.byDistance(p -> (p.x() - e.x) * f.x + (p.y() - e.y) * f.y + (p.z() - e.z) * f.z);
    }
}
