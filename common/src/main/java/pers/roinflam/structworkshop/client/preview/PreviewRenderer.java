package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 把一个 {@link PreviewMesh} 画进当前绑定的目标（GUI 里的预览、缩略图离屏目标共用）。调用方先设好 viewport、
 * 清好深度；这里设深度测试、剔除，依次画方块层、动画方块、方块实体，最后把动过的全局状态还原（设计 10.6「每帧绘制」）。
 *
 * <p>GUI 里不能用 RenderType.translucent() / lines() 的 setupRenderState：Fabulous 画质下它们会绑到 levelRenderer 的离屏目标，
 * 画了看不见。所以方块层用自己的着色器、半透明状态手动设；线框用 Tesselator 立即提交 DEBUG_LINES + position_color。
 */
final class PreviewRenderer {
    private static final float[] WHITE = {1f, 1f, 1f, 1f};

    private PreviewRenderer() {
    }

    /** 一次绘制的选项。 */
    record Options(float clipY, int clipLayer, boolean ortho, boolean blockEntities) {
    }

    static void drawMesh(PreviewMesh mesh, Matrix4f view, Matrix4f proj, Options opt, long now) {
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        mesh.touch();
        mesh.maybeResort(view, opt.ortho(), now);
        mesh.drawLayers(view, proj, WHITE, opt.clipY(), false);
        if (mesh.detail() == PreviewMesh.Detail.FULL
                && (!mesh.animated().isEmpty() || (opt.blockEntities() && !mesh.blockEntities().isEmpty()))) {
            drawEntities(mesh, view, proj, opt);
        }
        markSprites(mesh);
        RenderSystem.depthMask(true);
    }

    /** 动画方块和（可选的）方块实体：走原版的实体渲染类型，所以要把投影、视图、光照都换成预览的。 */
    private static void drawEntities(PreviewMesh mesh, Matrix4f view, Matrix4f proj, Options opt) {
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.mulPoseMatrix(view);
        RenderSystem.applyModelViewMatrix();
        Lighting.setupLevel(new Matrix4f(view).setTranslation(0, 0, 0));
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        List<AnimatedBlocks.Entry> list = filterClip(mesh.animated(), opt.clipLayer());
        List<AnimatedBlocks.Entry> overflow = AnimatedBlocks.render(list, pose, buffers);
        if (opt.blockEntities()) {
            AnimatedBlocks.renderBlockEntities(filterClip(mesh.blockEntities(), opt.clipLayer()), pose, buffers);
        }
        buffers.endBatch();
        if (!overflow.isEmpty()) {
            drawGrayBoxes(overflow);
        }
        mv.popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
        Lighting.setupFor3DItems();
    }

    private static List<AnimatedBlocks.Entry> filterClip(List<AnimatedBlocks.Entry> in, int clipLayer) {
        if (clipLayer == Integer.MAX_VALUE) {
            return in;
        }
        List<AnimatedBlocks.Entry> out = new ArrayList<>(in.size());
        for (AnimatedBlocks.Entry e : in) {
            if (e.pos().getY() <= clipLayer) {
                out.add(e);
            }
        }
        return out;
    }

    /** 超出 512 个的动画方块画成半透明灰块（RenderSystem 的投影 / 视图已经是预览的）。 */
    private static void drawGrayBoxes(List<AnimatedBlocks.Entry> list) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float[] v = new float[12];
        for (AnimatedBlocks.Entry e : list) {
            float x = e.pos().getX(), y = e.pos().getY(), z = e.pos().getZ();
            for (int dir = 0; dir < 6; dir++) {
                LodBuilder.face(v, x + 0.1f, y + 0.1f, z + 0.1f, x + 0.9f, y + 0.9f, z + 0.9f, dir);
                for (int i = 0; i < 4; i++) {
                    b.vertex(v[i * 3], v[i * 3 + 1], v[i * 3 + 2]).color(150, 150, 150, 110).endVertex();
                }
            }
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.depthMask(true);
    }

    /**
     * 线框盒：RenderSystem 的投影和视图要由调用方设成预览的。DEBUG_LINES 在任何 UiBatch 之外立即提交。
     */
    static void drawBoxLines(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        int a = argb >>> 24, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, bl = argb & 0xFF;
        float[][] c = {
                {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1},
                {x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6},
                {3, 7}};
        for (int[] e : edges) {
            b.vertex(c[e[0]][0], c[e[0]][1], c[e[0]][2]).color(r, g, bl, a).endVertex();
            b.vertex(c[e[1]][0], c[e[1]][1], c[e[1]][2]).color(r, g, bl, a).endVertex();
        }
        BufferUploader.drawWithShader(b.end());
    }

    /** 地面层：在 y 处画一块半透明平面加网格线。 */
    static void drawGround(int sx, int sz, float y, int planeArgb, int lineArgb) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int a = planeArgb >>> 24, r = (planeArgb >> 16) & 0xFF, g = (planeArgb >> 8) & 0xFF, bl = planeArgb & 0xFF;
        float m = 0.5f;
        b.vertex(-m, y, -m).color(r, g, bl, a).endVertex();
        b.vertex(-m, y, sz + m).color(r, g, bl, a).endVertex();
        b.vertex(sx + m, y, sz + m).color(r, g, bl, a).endVertex();
        b.vertex(sx + m, y, -m).color(r, g, bl, a).endVertex();
        BufferUploader.drawWithShader(b.end());

        b.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        int la = lineArgb >>> 24, lr = (lineArgb >> 16) & 0xFF, lg = (lineArgb >> 8) & 0xFF, lb = lineArgb & 0xFF;
        // 网格线最多画 64 条一个方向，大结构按间隔抽稀
        int stepX = Math.max(1, (sx + 63) / 64), stepZ = Math.max(1, (sz + 63) / 64);
        float yy = y + 0.002f;
        for (int x = 0; x <= sx; x += stepX) {
            b.vertex(x, yy, 0).color(lr, lg, lb, la).endVertex();
            b.vertex(x, yy, sz).color(lr, lg, lb, la).endVertex();
        }
        for (int z = 0; z <= sz; z += stepZ) {
            b.vertex(0, yy, z).color(lr, lg, lb, la).endVertex();
            b.vertex(sx, yy, z).color(lr, lg, lb, la).endVertex();
        }
        BufferUploader.drawWithShader(b.end());
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
    }

    /** 让 RenderSystem 的投影和视图临时换成预览的（画线框、地面用），返回时调用 {@link #popMatrices}。 */
    static void pushMatrices(Matrix4f view, Matrix4f proj) {
        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(proj, VertexSorting.DISTANCE_TO_ORIGIN);
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.setIdentity();
        mv.mulPoseMatrix(view);
        RenderSystem.applyModelViewMatrix();
    }

    static void popMatrices() {
        RenderSystem.getModelViewStack().popPose();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.restoreProjectionMatrix();
    }

    /**
     * 装了 Embeddium 且开着「只动画可见贴图」时，预览里的水、岩浆、火不在它眼里「可见」，不会动。
     * 每帧把网格用到的精灵标成可见。
     */
    private static void markSprites(PreviewMesh mesh) {
        if (mesh.animatedSprites().isEmpty()) {
            return;
        }
        ClientPlatform client = ClientPlatform.get();
        for (TextureAtlasSprite s : mesh.animatedSprites()) {
            client.markSpriteActive(s);
        }
    }
}
