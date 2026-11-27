package pers.roinflam.structworkshop.client.preview;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.net.c2s.C2STestPlace;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 试放虚影（设计 10.3）：关掉界面后，模板半透明地跟着准星落点，滚轮转 90°、Ctrl + 滚轮换镜像，
 * 左键或 Enter 确认、Esc 取消；屏幕上方一行操作提示。落点按条目里的位置规则在客户端预估（{@link GhostMath}），
 * 估计放不下时虚影发红并写出原因。确认后经 ClientRequests 发 C2STestPlace（RULES），回包交给调用方的回调；
 * 成功与否怎么提示、要不要带 confirmNoUndo 重发，都由调用方决定。
 *
 * <p>不用 R / M 单字母键：输入法会吃字母键。所有事件处理都在客户端主线程。
 */
public final class GhostPlacement {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 预估能放时的颜色（白、半透明）；放不下时偏红。 */
    private static final float[] OK_COLOR = {1f, 1f, 1f, 0.55f};
    private static final float[] BAD_COLOR = {1f, 0.45f, 0.45f, 0.55f};

    private GhostPlacement() {
    }

    /** 确认后的结果：落点、朝向、镜像，以及服务端的放置结果。 */
    public record GhostResult(BlockPos pos, Rotation rotation, Mirror mirror, PlaceOutcome outcome) {
    }

    private static final class Session {
        final StructureEntry entry;
        @Nullable
        final String changesJson;
        final Consumer<GhostResult> onResult;
        @Nullable
        SwTemplate template;
        boolean templateFailed;
        @Nullable
        PreviewMeshBuilder.Job job;
        @Nullable
        PreviewMesh mesh;
        Rotation rotation = Rotation.NONE;
        Mirror mirror = Mirror.NONE;
        @Nullable
        BlockPos center;
        @Nullable
        GhostMath.Landing landing;
        @Nullable
        ClientLevel level;

        Session(StructureEntry entry, @Nullable String changesJson, Consumer<GhostResult> onResult) {
            this.entry = entry;
            this.changesJson = changesJson;
            this.onResult = onResult;
        }
    }

    @Nullable
    private static Session session;

    /**
     * 开始虚影放置。entry 带位置规则、嵌入层数、垂直偏移、水的要求，客户端按「按规则」的落点算法预估；
     * draftChanges 是界面里还没应用的修改（可为 null），会随试放请求一起发给服务端（template.* 开头的不发）。
     * 调用方先关掉自己的界面。已经有一个虚影在跑时先取消旧的。
     */
    public static void start(StructureEntry entry, @Nullable Map<String, JsonElement> draftChanges,
                             Consumer<GhostResult> onResult) {
        cancel();
        Session s = new Session(entry, GhostMath.changesJson(draftChanges), onResult);
        s.level = Minecraft.getInstance().level;
        session = s;
        String hash = entry.template().hash();
        ClientTemplateCache.get().request(entry.id(), hash).whenComplete((t, err) -> Minecraft.getInstance().execute(
                () -> {
                    if (session != s) {
                        return;
                    }
                    if (t != null) {
                        s.template = t;
                    } else {
                        s.templateFailed = true;
                    }
                }));
    }

    public static boolean active() {
        return session != null;
    }

    public static void cancel() {
        Session s = session;
        session = null;
        if (s != null && s.job != null) {
            s.job.cancel();
        }
    }

    // ---- 事件时机（SwClientEntry 转过来）----

    static void onClientTickEnd() {
        Session s = session;
        if (s == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level != s.level || mc.player == null) {
            // 换了维度、退出了世界
            cancel();
            return;
        }
        ensureMesh(s);
        // 不用 mc.hitResult：它只到交互距离（约 5 格），十来格宽的结构会一直罩在玩家身上。
        // 沿视线找第一个方块，距离同选区杖的远距离选点，不超过服务端允许的试放距离。
        HitResult hit = mc.player.pick(pickRange(), 1f, false);
        if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos p = bh.getBlockPos();
            s.center = p;
            s.landing = GhostMath.estimate(s.entry, s.rotation, p.getX(), p.getY(), p.getZ(), columns(mc.level));
        } else {
            s.center = null;
            s.landing = null;
        }
    }

    private static double pickRange() {
        int range = 128;
        try {
            range = SwClientConfig.SELECTION_FAR_PICK_RANGE.get();
        } catch (IllegalStateException notLoaded) {
            // 配置还没加载就用默认值
        }
        // 落点是结构中心，离玩家再远的部分要留给服务端的距离检查
        return Math.max(4, Math.min(range, ClientSession.limits().maxTestDistance() - 8));
    }

    private static void ensureMesh(Session s) {
        if (s.template == null) {
            return;
        }
        if (s.mesh != null && !s.mesh.closed() && s.mesh.generation == PreviewCache.generation()) {
            s.mesh.touch();
            return;
        }
        s.mesh = null;
        SwClientConfig.PreviewQuality q;
        long maxBlocks;
        try {
            q = SwClientConfig.PREVIEW_QUALITY.get();
            maxBlocks = SwClientConfig.PREVIEW_MAX_BLOCKS.get();
        } catch (RuntimeException ex) {
            q = SwClientConfig.PreviewQuality.HIGH;
            maxBlocks = 400_000;
        }
        PreviewCache.Key key = new PreviewCache.Key(s.template.hash(), q.name(), "");
        PreviewMesh cached = PreviewCache.get(key);
        if (cached != null) {
            s.mesh = cached;
            return;
        }
        if (s.job != null && !s.job.dead()) {
            return;
        }
        SwTemplate t = s.template;
        s.job = new PreviewMeshBuilder.Job(() -> new TemplateBlockSource(t), q, null, maxBlocks, false, m -> {
            PreviewCache.put(key, m);
            if (session == s) {
                s.mesh = m;
                s.job = null;
            }
        });
        PreviewMeshBuilder.submit(s.job);
    }

    /**
     * AFTER_LEVEL 事件给的 PoseStack 是拼投影用的（投影 + 受伤 / 视角摇晃），不带相机朝向；
     * 所以在同一帧的 AFTER_SKY 把相机姿态拷下来再用（和选区框同一个做法），没拿到就用相机的俯仰 / 偏航自己拼。
     * NeoForge 1.21.1 两个阶段都不给 PoseStack，入口直接走 {@link #onRenderLevel}。
     */
    private static final Matrix4f VIEW = new Matrix4f();
    private static boolean viewValid;

    public static void onAfterSky(Matrix4f pose) {
        if (!RemoteMod.present()) {
            return;
        }
        VIEW.set(pose);
        viewValid = true;
    }

    public static void onAfterLevel(Camera camera, Matrix4f projection) {
        if (!RemoteMod.present()) {
            return;
        }
        boolean haveView = viewValid;
        viewValid = false;
        render(camera, haveView ? VIEW : null, projection);
    }

    /** 视图矩阵由入口在同一个时机直接给，拿不到给 null。给只有一个「世界画完」时机的平台用。 */
    public static void onRenderLevel(Camera camera, @Nullable Matrix4f view, Matrix4f projection) {
        if (!RemoteMod.present()) {
            return;
        }
        render(camera, view, projection);
    }

    private static void render(Camera camera, @Nullable Matrix4f cameraView, Matrix4f projection) {
        Session s = session;
        if (s == null || s.landing == null) {
            return;
        }
        PreviewMeshBuilder.pump();
        GhostMath.Landing l = s.landing;
        Vec3 cam = camera.getPosition();
        Matrix4f view;
        if (cameraView != null) {
            view = new Matrix4f(cameraView);
        } else {
            view = new Matrix4f()
                    .rotate(com.mojang.math.Axis.XP.rotationDegrees(camera.getXRot()))
                    .rotate(com.mojang.math.Axis.YP.rotationDegrees(camera.getYRot() + 180.0F));
        }
        Matrix4f world = view.translate(
                (float) (l.origin().getX() - cam.x), (float) (l.origin().getY() - cam.y),
                (float) (l.origin().getZ() - cam.z));
        int sx = s.entry.template().size().getX(), sy = s.entry.template().size().getY();
        int sz = s.entry.template().size().getZ();
        if (s.template != null) {
            sx = s.template.sizeX();
            sy = s.template.sizeY();
            sz = s.template.sizeZ();
        }
        float[] color = l.ok() ? OK_COLOR : BAD_COLOR;
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
        PreviewMesh m = s.mesh;
        if (m != null && !m.closed()) {
            m.touch();
            Matrix4f model = new Matrix4f(world).mul(GhostMath.placementMatrix(sx, sz, s.rotation, s.mirror));
            if (GhostMath.flipsWinding(s.mirror)) {
                RenderSystem.disableCull();
            } else {
                RenderSystem.enableCull();
            }
            m.drawLayers(model, projection, color, 1e9f, true);
        }
        int[] fp = GhostMath.footprint(sx, sz, s.rotation);
        PreviewRenderer.pushMatrices(world, projection);
        int lineColor = l.ok() ? UiTheme.accent() : UiTheme.DANGER;
        PreviewRenderer.drawBoxLines(0, 0, 0, fp[0], sy, fp[1], lineColor);
        PreviewRenderer.popMatrices();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }

    /** 返回 true 表示这次滚轮归虚影，不再往下传。 */
    public static boolean onScroll(double delta) {
        Session s = session;
        if (s == null || Minecraft.getInstance().screen != null || delta == 0) {
            return false;
        }
        if (Screen.hasControlDown()) {
            s.mirror = GhostMath.cycleMirror(s.mirror, delta);
        } else {
            s.rotation = GhostMath.rotate(s.rotation, delta);
        }
        return true;
    }

    /** 返回 true 表示拦下这次鼠标键。 */
    public static boolean onMouse(int button, int action) {
        Session s = session;
        if (s == null || Minecraft.getInstance().screen != null) {
            return false;
        }
        if (action != GLFW.GLFW_PRESS) {
            return true;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            confirm(s);
        }
        // 虚影期间别挖方块、别右键用东西
        return true;
    }

    public static void onKey(int key, int action) {
        Session s = session;
        if (s == null || Minecraft.getInstance().screen != null || action != GLFW.GLFW_PRESS) {
            return;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            confirm(s);
        }
    }

    /** Esc 在世界里会打开暂停菜单：虚影期间拦下来，当成取消。返回 true 表示不开这个界面。 */
    public static boolean onScreenOpening(@Nullable Screen current, @Nullable Screen next) {
        if (session != null && next instanceof PauseScreen && current == null) {
            cancel();
            return true;
        }
        return false;
    }

    /** 提示条底板的不透明度。 */
    private static final int HINT_ALPHA = 0xD0;

    public static void onRenderGui(GuiGraphics g) {
        Session s = session;
        Minecraft mc = Minecraft.getInstance();
        if (s == null || mc.screen != null) {
            return;
        }
        UiCanvas.withGameScale(g, () -> {
            float cx = mc.getWindow().getGuiScaledWidth() / 2f;
            float y = UiTheme.S4;
            Component hint = Component.translatable("structworkshop.ghost.hint");
            Component line = statusLine(s);
            // 垫一块和选区面板同样的半透明底板，免得浅色字压在天空、雪地上看不清
            float w = UiText.width(hint, TextRole.BODY);
            float h = UiText.lineHeight(TextRole.BODY);
            if (line != null) {
                w = Math.max(w, UiText.width(line, TextRole.CAPTION));
                h += UiTheme.S2 + UiText.lineHeight(TextRole.CAPTION);
            }
            float pad = UiTheme.S2;
            UiDraw.roundRect(g, cx - w / 2f - pad * 2, y - pad, w + pad * 4, h + pad * 2, UiTheme.R_LG,
                    (HINT_ALPHA << 24) | (UiTheme.SURFACE_1 & 0xFFFFFF));
            UiText.drawCentered(g, hint, cx, y, TextRole.BODY, UiTheme.TEXT_PRIMARY);
            y += UiText.lineHeight(TextRole.BODY) + UiTheme.S2;
            if (line != null) {
                UiText.drawCentered(g, line, cx, y, TextRole.CAPTION,
                        s.landing != null && !s.landing.ok() ? UiTheme.WARNING : UiTheme.TEXT_SECONDARY);
            }
        });
    }

    @Nullable
    private static Component statusLine(Session s) {
        if (s.templateFailed) {
            return Component.translatable("structworkshop.ghost.unavailable");
        }
        if (s.template == null) {
            return Component.translatable("structworkshop.ghost.loading");
        }
        if (s.landing == null) {
            return Component.translatable("structworkshop.ghost.aim");
        }
        if (!s.landing.ok()) {
            MutableComponent reasons = Component.empty();
            List<RejectReason> ps = s.landing.problems();
            for (int i = 0; i < ps.size(); i++) {
                if (i > 0) {
                    reasons.append(Component.translatable("structworkshop.ghost.separator"));
                }
                reasons.append(Component.translatable("structworkshop.reject." + ps.get(i).getSerializedName()));
            }
            return Component.translatable("structworkshop.ghost.bad", reasons);
        }
        if (s.landing.approximate()) {
            return Component.translatable("structworkshop.ghost.approximate");
        }
        return null;
    }

    /** 确认：发 C2STestPlace（按规则、以准星为水平中心），然后结束虚影，回包交给调用方。 */
    private static void confirm(Session s) {
        if (s.landing == null || s.center == null || s.template == null) {
            return;
        }
        Rotation rot = s.rotation;
        Mirror mir = s.mirror;
        BlockPos pos = new BlockPos(s.center.getX(), s.landing.baseY(), s.center.getZ());
        Consumer<GhostResult> cb = s.onResult;
        String json = s.changesJson;
        session = null;
        if (json != null && json.getBytes(StandardCharsets.UTF_8).length > C2STestPlace.MAX_JSON_BYTES) {
            cb.accept(new GhostResult(pos, rot, mir, failed(PlaceStatus.ERROR,
                    Component.translatable("structworkshop.ghost.too_many_changes"))));
            return;
        }
        try {
            ClientRequests.send(id -> new C2STestPlace(id, s.entry.id(), s.entry.revision(), json, pos, rot, mir,
                    PlaceMode.RULES, false), reply -> {
                if (reply instanceof S2CPlaceResult r) {
                    cb.accept(new GhostResult(pos, rot, mir, r.outcome()));
                } else if (reply instanceof S2CRequestFailed f) {
                    PlaceStatus st = switch (f.error()) {
                        case BUSY -> PlaceStatus.BUSY;
                        case DENIED -> PlaceStatus.DENIED;
                        default -> PlaceStatus.ERROR;
                    };
                    cb.accept(new GhostResult(pos, rot, mir, failed(st, f.message())));
                }
            });
        } catch (RuntimeException ex) {
            cb.accept(new GhostResult(pos, rot, mir, failed(PlaceStatus.ERROR,
                    Component.translatable("structworkshop.preview.error.offline"))));
        }
    }

    /** 请求没走到判定那一步（被限流、没权限、发不出去）：只有状态，没有逐条检查结果；原因记进日志。 */
    private static PlaceOutcome failed(PlaceStatus status, Component why) {
        LOGGER.info("test place from ghost ended with {}: {}", status, why.getString());
        return new PlaceOutcome(status, List.of(), null, false);
    }

    // ---- 客户端地形取样（和服务端 LiveTerrainSampler 同一个口径）----

    /**
     * 从 WORLD_SURFACE 往下扫，跳过原木、树叶、可替换方块、花、树苗、竹子、雪层、蘑菇块、仙人掌、甘蔗和所有不 blocksMotion 的方块，
     * 取第一块地形类实心方块当地面（floorY 是它上面那一格）；水深是地面上方连着的流体格数。
     */
    static GhostMath.Columns columns(ClientLevel level) {
        return new GhostMath.Columns() {
            @Override
            public int floorY(int x, int z) {
                if (!level.hasChunk(x >> 4, z >> 4)) {
                    return UNLOADED;
                }
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top - 1, z);
                int min = level.getMinBuildHeight();
                while (p.getY() >= min) {
                    BlockState s = level.getBlockState(p);
                    if (isGround(s)) {
                        return p.getY() + 1;
                    }
                    p.move(0, -1, 0);
                }
                return min;
            }

            @Override
            public int waterDepth(int x, int z) {
                int floor = floorY(x, z);
                if (floor == UNLOADED) {
                    return 0;
                }
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, floor, z);
                int depth = 0;
                while (depth < 64 && !level.getFluidState(p).isEmpty()) {
                    depth++;
                    p.move(0, 1, 0);
                }
                return depth;
            }

            @Override
            public int minBuildHeight() {
                return level.getMinBuildHeight();
            }

            @Override
            public int seaLevel() {
                return level.getSeaLevel();
            }

            @Override
            public boolean hasCeiling() {
                return level.dimensionType().hasCeiling();
            }
        };
    }

    static boolean isGround(BlockState s) {
        if (s.isAir() || !s.blocksMotion()) {
            return false;
        }
        if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.FLOWERS)
                || s.is(BlockTags.SAPLINGS)) {
            return false;
        }
        return !(s.is(Blocks.SNOW) || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS) || s.is(Blocks.SUGAR_CANE)
                || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK) || s.is(Blocks.MUSHROOM_STEM));
    }
}
