package pers.roinflam.structworkshop.client.selection;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.math.Axis;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.data.SelectionBox;

/**
 * 世界里的选区框（设计 10.7）。
 *
 * <p>画在 AFTER_LEVEL：这时原版 Fabulous 已经把半透明合成完、绑回了主目标，Oculus 也收尾了，画的东西不会被光影包染色或吞掉；
 * 手持物品在这之后另清深度再画，选区盖不住手。AFTER_LEVEL 事件给的 PoseStack 是拼投影用的那个（投影 + 受伤 / 视角摇晃），
 * 不是相机姿态；相机姿态还乘了 ComputeCameraAngles 的 roll，而 Camera 里不存 roll。所以在 AFTER_SKY（每帧都派发、
 * 传的就是带 roll 的相机姿态栈）把视图矩阵拷下来，同一帧的 AFTER_LEVEL 直接用；万一这一帧没拿到（别的模组改了流程）
 * 才退回用相机的俯仰 / 偏航自己拼，只是少了 roll。
 * NeoForge 1.21.1 的 AFTER_SKY、AFTER_LEVEL 都不给 PoseStack，入口改成在 AFTER_LEVEL 把事件的模型视图矩阵
 * （就是世界本身用的相机旋转）传给 {@link #onRenderLevel}，上面这套拷贝只剩旧入口在用。
 *
 * <p>坐标先用 double 减掉相机位置再转 float，离原点很远时也不抖。一帧最多约 2k 个线顶点、几十个面。
 */
public final class SelectionRenderer {
    /** 面、棱往外扩一点，免得和方块表面打架。 */
    private static final double INFLATE = 0.002;
    private static final double CORNER_INFLATE = 0.01;
    /** 尺寸标签的底色。 */
    private static final int LABEL_BG = 0xCC101418;

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix3f VIEW_NORMAL = new Matrix3f();
    /** 这一帧 AFTER_SKY 拷过视图矩阵；AFTER_LEVEL 用完就清。 */
    private static boolean viewValid;

    @Nullable
    private static ByteBufferBuilder builder;
    @Nullable
    private static MultiBufferSource.BufferSource source;

    private SelectionRenderer() {
    }

    static void onAfterSky(Matrix4f pose, Matrix3f normal) {
        if (!RemoteMod.present()) {
            return;
        }
        VIEW.set(pose);
        VIEW_NORMAL.set(normal);
        viewValid = true;
    }

    static void onAfterLevel(Camera camera, Matrix4f projection) {
        if (!RemoteMod.present()) {
            return;
        }
        try {
            render(camera, viewValid ? VIEW : null, viewValid ? VIEW_NORMAL : null, projection);
        } finally {
            viewValid = false;
        }
    }

    /**
     * 视图矩阵由入口在同一个时机直接给（拿不到给 null，退回用相机的俯仰 / 偏航拼）；normal 为 null 时从 view 取。
     * 给只有一个「世界画完」时机、自己拿得到相机姿态的平台用。
     */
    static void onRenderLevel(Camera camera, @Nullable Matrix4f view, @Nullable Matrix3f normal, Matrix4f projection) {
        if (!RemoteMod.present()) {
            return;
        }
        render(camera, view, view == null ? null : normal != null ? normal : view.normal(new Matrix3f()), projection);
    }

    /** 手里拿着杖（任一只手）、或者设置了常显、或者选区 30 秒内刚改过，才画。 */
    static boolean shouldShow(LocalPlayer player) {
        if (WandInput.holdsWandAnyHand(player)) {
            return true;
        }
        try {
            if (SwClientConfig.SELECTION_ALWAYS_SHOW.get()) {
                return true;
            }
        } catch (IllegalStateException notLoaded) {
            // 配置没加载就按默认（不常显）
        }
        return SelectionMath.recentlyChanged(Util.getMillis(), ClientSelection.INSTANCE.changedAt());
    }

    private static boolean gridEnabled() {
        try {
            return SwClientConfig.SELECTION_GRID.get();
        } catch (IllegalStateException notLoaded) {
            return true;
        }
    }

    private static void render(Camera camera, @Nullable Matrix4f view, @Nullable Matrix3f normal,
                               Matrix4f projection) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null) {
            return;
        }
        SelectionBox sel = ClientSelection.INSTANCE.current();
        if (sel == null || !sel.dim().equals(level.dimension()) || !shouldShow(player)) {
            return;
        }
        PoseStack ps = new PoseStack();
        if (view != null && normal != null) {
            ps.last().pose().set(view);
            ps.last().normal().set(normal);
        } else {
            ps.mulPose(Axis.XP.rotationDegrees(camera.getXRot()));
            ps.mulPose(Axis.YP.rotationDegrees(camera.getYRot() + 180.0F));
        }

        Matrix4f oldProjection = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting oldSorting = RenderSystem.getVertexSorting();
        float oldFogStart = RenderSystem.getShaderFogStart();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        modelView.pushMatrix();
        modelView.identity();
        RenderSystem.applyModelViewMatrix();
        // 线的着色器带雾：在水里 / 岩浆里雾起点很近，选区会被雾吃掉，这一段关掉雾
        FogRenderer.setupNoFog();
        try {
            draw(mc, camera, ps, sel);
        } finally {
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderFogStart(oldFogStart);
            RenderSystem.setProjectionMatrix(oldProjection, oldSorting);
        }
    }

    private static MultiBufferSource.BufferSource source() {
        if (source == null) {
            builder = new ByteBufferBuilder(1 << 15);
            source = MultiBufferSource.immediate(builder);
        }
        return source;
    }

    private static void draw(Minecraft mc, Camera camera, PoseStack ps, SelectionBox sel) {
        Vec3 cam = camera.getPosition();
        MultiBufferSource.BufferSource src = source();
        PoseStack.Pose pose = ps.last();
        int accent = UiTheme.accent();

        BlockPos p1 = sel.p1();
        BlockPos p2 = sel.p2();
        boolean complete = sel.complete();
        BlockPos ghostFrom = complete ? null : (p1 != null ? p1 : p2);
        BlockPos ghostTo = ghostFrom == null ? null : ClientSelection.INSTANCE.ghostTarget();

        // 选区盒（相对相机），min(P1,P2) 到 max(P1,P2)+1
        double bx = 0, by = 0, bz = 0;
        int sx = 0, sy = 0, sz = 0;
        if (complete) {
            bx = Math.min(p1.getX(), p2.getX()) - cam.x;
            by = Math.min(p1.getY(), p2.getY()) - cam.y;
            bz = Math.min(p1.getZ(), p2.getZ()) - cam.z;
            sx = Math.abs(p1.getX() - p2.getX()) + 1;
            sy = Math.abs(p1.getY() - p2.getY()) + 1;
            sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
        }

        // 1. 面，不测深度：被挡住的部分也有一层淡淡的底
        VertexConsumer vc = src.getBuffer(SwRenderTypes.SEL_FACES_XRAY);
        if (complete) {
            faces(vc, pose.pose(), bx - INFLATE, by - INFLATE, bz - INFLATE,
                    bx + sx + INFLATE, by + sy + INFLATE, bz + sz + INFLATE, accent, 0.04f);
        }

        // 2. 面，测深度：露出来的部分更实一点
        vc = src.getBuffer(SwRenderTypes.SEL_FACES);
        if (complete) {
            faces(vc, pose.pose(), bx - INFLATE, by - INFLATE, bz - INFLATE,
                    bx + sx + INFLATE, by + sy + INFLATE, bz + sz + INFLATE, accent, 0.09f);
        }
        if (p1 != null) {
            cornerFaces(vc, pose.pose(), p1, cam, UiTheme.SEL_P1);
        }
        if (p2 != null) {
            cornerFaces(vc, pose.pose(), p2, cam, UiTheme.SEL_P2);
        }
        if (ghostTo != null) {
            double[] g = span(ghostFrom, ghostTo, cam);
            faces(vc, pose.pose(), g[0], g[1], g[2], g[3], g[4], g[5], accent, 0.04f);
        }

        // 3. 棱，不测深度
        vc = src.getBuffer(SwRenderTypes.SEL_LINES_XRAY);
        if (complete) {
            box(ps, vc, bx - INFLATE, by - INFLATE, bz - INFLATE,
                    bx + sx + INFLATE, by + sy + INFLATE, bz + sz + INFLATE, accent, 0.30f);
        }
        if (p1 != null) {
            cornerEdges(ps, vc, p1, cam, UiTheme.SEL_P1, 0.5f);
        }
        if (p2 != null) {
            cornerEdges(ps, vc, p2, cam, UiTheme.SEL_P2, 0.5f);
        }

        // 4. 棱，测深度：全亮；网格和虚影盒只画这一遍
        vc = src.getBuffer(SwRenderTypes.SEL_LINES);
        if (complete) {
            box(ps, vc, bx - INFLATE, by - INFLATE, bz - INFLATE,
                    bx + sx + INFLATE, by + sy + INFLATE, bz + sz + INFLATE, accent, 1.0f);
            if (gridEnabled()) {
                grid(vc, pose, bx, by, bz, sx, sy, sz, accent, 0.12f);
            }
        }
        if (p1 != null) {
            cornerEdges(ps, vc, p1, cam, UiTheme.SEL_P1, 1.0f);
        }
        if (p2 != null) {
            cornerEdges(ps, vc, p2, cam, UiTheme.SEL_P2, 1.0f);
        }
        if (ghostTo != null) {
            double[] g = span(ghostFrom, ghostTo, cam);
            box(ps, vc, g[0], g[1], g[2], g[3], g[4], g[5], accent, 0.40f);
        }

        // 5. 文字：透视模式，永远在最上面
        Font font = mc.font;
        if (complete) {
            sizeLabels(ps, font, src, camera, bx - INFLATE, by - INFLATE, bz - INFLATE,
                    bx + sx + INFLATE, by + sy + INFLATE, bz + sz + INFLATE, sx, sy, sz);
        }
        if (p1 != null) {
            label(ps, font, src, camera, p1.getX() + 0.5 - cam.x, p1.getY() + 1.6 - cam.y, p1.getZ() + 0.5 - cam.z,
                    "1", UiTheme.SEL_P1);
        }
        if (p2 != null) {
            label(ps, font, src, camera, p2.getX() + 0.5 - cam.x, p2.getY() + 1.6 - cam.y, p2.getZ() + 0.5 - cam.z,
                    "2", UiTheme.SEL_P2);
        }
        src.endBatch();
    }

    /** 两个方块围成的盒子（含两端方块），相对相机，外扩 INFLATE：{x0, y0, z0, x1, y1, z1}。 */
    private static double[] span(BlockPos a, BlockPos b, Vec3 cam) {
        return new double[] {
                Math.min(a.getX(), b.getX()) - cam.x - INFLATE,
                Math.min(a.getY(), b.getY()) - cam.y - INFLATE,
                Math.min(a.getZ(), b.getZ()) - cam.z - INFLATE,
                Math.max(a.getX(), b.getX()) + 1 - cam.x + INFLATE,
                Math.max(a.getY(), b.getY()) + 1 - cam.y + INFLATE,
                Math.max(a.getZ(), b.getZ()) + 1 - cam.z + INFLATE};
    }

    private static void cornerFaces(VertexConsumer vc, Matrix4f m, BlockPos p, Vec3 cam, int color) {
        double x = p.getX() - cam.x;
        double y = p.getY() - cam.y;
        double z = p.getZ() - cam.z;
        faces(vc, m, x - CORNER_INFLATE, y - CORNER_INFLATE, z - CORNER_INFLATE,
                x + 1 + CORNER_INFLATE, y + 1 + CORNER_INFLATE, z + 1 + CORNER_INFLATE, color, 0.15f);
    }

    private static void cornerEdges(PoseStack ps, VertexConsumer vc, BlockPos p, Vec3 cam, int color, float alpha) {
        double x = p.getX() - cam.x;
        double y = p.getY() - cam.y;
        double z = p.getZ() - cam.z;
        box(ps, vc, x - CORNER_INFLATE, y - CORNER_INFLATE, z - CORNER_INFLATE,
                x + 1 + CORNER_INFLATE, y + 1 + CORNER_INFLATE, z + 1 + CORNER_INFLATE, color, alpha);
    }

    /** 12 条棱；顶点写法（带法线）照原版的 renderLineBox。 */
    private static void box(PoseStack ps, VertexConsumer vc, double x0, double y0, double z0, double x1, double y1,
                            double z1, int rgb, float alpha) {
        LevelRenderer.renderLineBox(ps, vc, x0, y0, z0, x1, y1, z1, r(rgb), g(rgb), b(rgb), alpha);
    }

    /** 盒子的六个面，四边形。不剔除背面，所以绕向无所谓。 */
    private static void faces(VertexConsumer vc, Matrix4f m, double x0d, double y0d, double z0d, double x1d,
                              double y1d, double z1d, int rgb, float alpha) {
        float x0 = (float) x0d, y0 = (float) y0d, z0 = (float) z0d;
        float x1 = (float) x1d, y1 = (float) y1d, z1 = (float) z1d;
        float r = r(rgb), g = g(rgb), b = b(rgb);
        quad(vc, m, r, g, b, alpha, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, m, r, g, b, alpha, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(vc, m, r, g, b, alpha, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(vc, m, r, g, b, alpha, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(vc, m, r, g, b, alpha, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(vc, m, r, g, b, alpha, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float r, float g, float b, float a,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        vc.addVertex(m, ax, ay, az).setColor(r, g, b, a);
        vc.addVertex(m, bx, by, bz).setColor(r, g, b, a);
        vc.addVertex(m, cx, cy, cz).setColor(r, g, b, a);
        vc.addVertex(m, dx, dy, dz).setColor(r, g, b, a);
    }

    /**
     * 面上的网格：每个面按自己的长边定间隔（{@link SelectionMath#gridStep}），只画内部的线（外框已经有棱了）。
     * bx / by / bz 是选区最小角相对相机的位置（没外扩），sx / sy / sz 是格数。
     */
    private static void grid(VertexConsumer vc, PoseStack.Pose pose, double bx, double by, double bz,
                             int sx, int sy, int sz, int rgb, float alpha) {
        float r = r(rgb), g = g(rgb), b = b(rgb);
        double x0 = bx - INFLATE, x1 = bx + sx + INFLATE;
        double y0 = by - INFLATE, y1 = by + sy + INFLATE;
        double z0 = bz - INFLATE, z1 = bz + sz + INFLATE;

        int step = SelectionMath.gridStep(Math.max(sy, sz));
        if (step > 0) {
            for (int side = 0; side < 2; side++) {
                double x = side == 0 ? x0 : x1;
                for (int i = step; i < sy; i += step) {
                    line(vc, pose, x, by + i, z0, x, by + i, z1, 0, 0, 1, r, g, b, alpha);
                }
                for (int i = step; i < sz; i += step) {
                    line(vc, pose, x, y0, bz + i, x, y1, bz + i, 0, 1, 0, r, g, b, alpha);
                }
            }
        }
        step = SelectionMath.gridStep(Math.max(sx, sz));
        if (step > 0) {
            for (int side = 0; side < 2; side++) {
                double y = side == 0 ? y0 : y1;
                for (int i = step; i < sx; i += step) {
                    line(vc, pose, bx + i, y, z0, bx + i, y, z1, 0, 0, 1, r, g, b, alpha);
                }
                for (int i = step; i < sz; i += step) {
                    line(vc, pose, x0, y, bz + i, x1, y, bz + i, 1, 0, 0, r, g, b, alpha);
                }
            }
        }
        step = SelectionMath.gridStep(Math.max(sx, sy));
        if (step > 0) {
            for (int side = 0; side < 2; side++) {
                double z = side == 0 ? z0 : z1;
                for (int i = step; i < sx; i += step) {
                    line(vc, pose, bx + i, y0, z, bx + i, y1, z, 0, 1, 0, r, g, b, alpha);
                }
                for (int i = step; i < sy; i += step) {
                    line(vc, pose, x0, by + i, z, x1, by + i, z, 1, 0, 0, r, g, b, alpha);
                }
            }
        }
    }

    private static void line(VertexConsumer vc, PoseStack.Pose pose, double ax, double ay, double az,
                             double bx, double by, double bz, float nx, float ny, float nz,
                             float r, float g, float b, float a) {
        Matrix4f m = pose.pose();
        vc.addVertex(m, (float) ax, (float) ay, (float) az).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
        vc.addVertex(m, (float) bx, (float) by, (float) bz).setColor(r, g, b, a).setNormal(pose, nx, ny, nz);
    }

    /** 每个方向在 4 条平行棱里挑离相机最近的一条，在它的中点写「X 12」「Y 8」「Z 15」。 */
    private static void sizeLabels(PoseStack ps, Font font, MultiBufferSource src, Camera camera,
                                   double x0, double y0, double z0, double x1, double y1, double z1,
                                   int sx, int sy, int sz) {
        double xm = (x0 + x1) / 2, ym = (y0 + y1) / 2, zm = (z0 + z1) / 2;
        // X 方向：棱在 (y, z) ∈ {y0, y1} × {z0, z1}
        double ny = nearer(y0, y1), nz = nearer(z0, z1), nx = nearer(x0, x1);
        label(ps, font, src, camera, xm, ny, nz, "X " + sx, UiTheme.AXIS_X);
        label(ps, font, src, camera, nx, ym, nz, "Y " + sy, UiTheme.AXIS_Y);
        label(ps, font, src, camera, nx, ny, zm, "Z " + sz, UiTheme.AXIS_Z);
    }

    /**
     * 两个坐标里离相机（原点）近的那个。四条平行棱到相机的距离只差在另外两个分量上，
     * 两个分量各自取近的那个，合起来就是最近的那条棱。
     */
    private static double nearer(double a, double b) {
        return Math.abs(a) <= Math.abs(b) ? a : b;
    }

    /** 面向相机的文字：translate → 转到相机朝向 → scale(−k, −k, k)，k 随距离变，屏幕上大小基本不变。 */
    private static void label(PoseStack ps, Font font, MultiBufferSource src, Camera camera,
                              double x, double y, double z, String text, int argb) {
        double dist = Math.sqrt(x * x + y * y + z * z);
        float k = SelectionMath.labelScale(dist);
        ps.pushPose();
        ps.translate(x, y, z);
        ps.mulPose(camera.rotation());
        ps.scale(-k, -k, k);
        float w = font.width(text);
        float tx = -w / 2f;
        float ty = -font.lineHeight / 2f;
        // 底板自己先画：Font 自带的背景是在字之后才提交的，同一个即时缓冲里会盖在字上，字就发暗，棱线还会透过来
        Matrix4f m = ps.last().pose();
        VertexConsumer bg = src.getBuffer(SwRenderTypes.SEL_FACES_XRAY);
        float x0 = tx - 2f, y0 = ty - 1f, x1 = tx + w + 1f, y1 = ty + font.lineHeight - 1f;
        int a = (LABEL_BG >>> 24) & 0xFF, r = (LABEL_BG >> 16) & 0xFF, gg = (LABEL_BG >> 8) & 0xFF, bb = LABEL_BG & 0xFF;
        bg.addVertex(m, x0, y0, 0.01f).setColor(r, gg, bb, a);
        bg.addVertex(m, x0, y1, 0.01f).setColor(r, gg, bb, a);
        bg.addVertex(m, x1, y1, 0.01f).setColor(r, gg, bb, a);
        bg.addVertex(m, x1, y0, 0.01f).setColor(r, gg, bb, a);
        font.drawInBatch(text, tx, ty, 0xFF000000 | argb, false, m, src,
                Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        ps.popPose();
    }

    private static float r(int argb) {
        return ((argb >> 16) & 0xFF) / 255f;
    }

    private static float g(int argb) {
        return ((argb >> 8) & 0xFF) / 255f;
    }

    private static float b(int argb) {
        return (argb & 0xFF) / 255f;
    }
}
