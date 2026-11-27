package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import pers.roinflam.structworkshop.client.ui.kit.Cursor;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.SwWidget;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiCanvas;
import pers.roinflam.structworkshop.client.ui.kit.UiDraw;
import pers.roinflam.structworkshop.client.ui.kit.UiIcon;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 3D 预览控件（设计 10.6）：可旋转、缩放、平移、剖切；载入中转圈 + 百分比；太大的只画外框；
 * 专业模式下悬停提示方块、点容器回调。数据来源见 {@link PreviewSource}，网格由 {@link PreviewMeshBuilder} 后台烘焙，
 * 按模板哈希缓存在 {@link PreviewCache} 里，同一个结构再次打开不用重烘。
 *
 * <p>每帧绘制：先把排队的界面绘制画出去，开自己的裁剪，只清这块深度，viewport 设成控件矩形，画网格、动画方块、叠加层，
 * 恢复全屏 viewport 后再清一次这块深度（免得后面的界面元素被预览的深度挡住），最后还原混合、剔除、深度状态。
 */
public class StructurePreview extends SwWidget {
    public enum State { EMPTY, LOADING, READY, OUTLINE_ONLY, ERROR }

    private enum Tool { AUTO_ROTATE, ORTHO, SLICE, GROUND, BOUNDS, BLOCK_ENTITIES, RESET, FULLSCREEN }

    private static final long DOUBLE_CLICK_MS = 300;
    private static final float TOOL = UiTheme.H_SM;
    private static final float TOOL_GAP = UiTheme.S1;
    /** 宽度到这个数（界面像素）就算大尺寸，工具条常显。 */
    private static final float LARGE_WIDTH = 400f;

    @Nullable
    private PreviewSource source;
    @Nullable
    private Component emptyText;
    private int groundLayer;
    private boolean highlightGround;
    @Nullable
    private ResourceLocation tintBiome;
    private boolean toolbar = true;
    private boolean toolbarPinned;
    private boolean plain;
    private boolean proMode;
    @Nullable
    private Consumer<BlockPos> blockPicked;

    private final PreviewCamera camera = new PreviewCamera();
    /** 「在预览里定位」标出的那一格（容器页用）。 */
    private final PreviewFocus focus = new PreviewFocus();
    private boolean autoRotate = true;
    private boolean slice;
    private int sliceLayer = Integer.MAX_VALUE;
    private boolean showGround = true;
    private boolean showBounds;
    private boolean showBlockEntities;

    /** 换来源时 +1，迟到的异步结果按它丢弃。 */
    private int sourceVersion;
    @Nullable
    private BlockSource blockSource;
    @Nullable
    private PreviewCache.Key meshKey;
    @Nullable
    private PreviewMesh mesh;
    @Nullable
    private PreviewMeshBuilder.Job job;
    @Nullable
    private CompletableFuture<SwTemplate> templateFuture;
    @Nullable
    private Vec3i outlineSize;
    @Nullable
    private Component error;
    /** 出错文字按空状态的灰字画：游戏内结构算不出预览不是故障。 */
    private boolean quietError;
    @Nullable
    private Component note;
    @Nullable
    private Component noteAction;
    @Nullable
    private Runnable onNoteAction;
    /** 上一帧画出来的动作链接位置 x, y, w, h；没画为 null。 */
    @Nullable
    private float[] noteActionBox;

    private long lastFrame;
    private boolean dragRotate, dragPan, dragSlice, rightPan;
    private double lastMouseX, lastMouseY;
    private double pressX, pressY;
    private boolean movedSincePress;
    private long lastClickTime;
    @Nullable
    private BlockPos hovered;
    private boolean hoverInside;

    private static final Map<Block, Boolean> CONTAINER_CACHE = new IdentityHashMap<>();

    /** 重建界面时从旧预览带过来的视角和剖切，接上同一个来源、尺寸到了之后换上；换了别的来源就作废。 */
    @Nullable
    private PreviewSource carriedSource;
    @Nullable
    private PreviewCamera.View carriedView;
    @Nullable
    private BlockPos pendingLocate;
    private boolean carriedSlice;
    private int carriedSliceLayer;

    public StructurePreview() {
        super(Component.empty());
        try {
            autoRotate = SwClientConfig.PREVIEW_AUTO_ROTATE.get();
            showBlockEntities = SwClientConfig.PREVIEW_BLOCK_ENTITIES.get();
        } catch (RuntimeException e) {
            // 配置还没加载（不太可能），用默认值
        }
    }

    // ---- 公开 API（设计 12.5）----

    /** 没有来源时中间那行字；null 用默认的。 */
    public void setEmptyText(@Nullable Component text) {
        this.emptyText = text;
    }

    /**
     * 预览左下角的一行说明，后面可以跟一个能点的动作（「换一种」）。说明只在画出了结构或外框时显示，
     * 动作在载入完以后都显示；传 null 去掉。
     */
    public void setNote(@Nullable Component note, @Nullable Component action, @Nullable Runnable onAction) {
        this.note = note;
        this.noteAction = action;
        this.onNoteAction = onAction;
        if (action == null) {
            noteActionBox = null;
        }
    }

    public void setSource(@Nullable PreviewSource source) {
        if (sameSource(this.source, source)) {
            return;
        }
        this.source = source;
        if (carriedSource != null && !sameSource(carriedSource, source)) {
            carriedSource = null;
            carriedView = null;
        }
        sourceVersion++;
        if (job != null) {
            job.cancel();
            job = null;
        }
        mesh = null;
        blockSource = null;
        meshKey = null;
        templateFuture = null;
        outlineSize = null;
        error = null;
        quietError = false;
        hovered = null;
        focus.clear();
        pendingLocate = null;
        slice = false;
        sliceLayer = Integer.MAX_VALUE;
        if (source == null) {
            return;
        }
        switch (source.kind()) {
            case TEMPLATE -> {
                if (source.template() != null) {
                    templateReady(source.template());
                }
            }
            case CLIENT_LEVEL -> {
                ClientLevelSnapshot snap = source.snapshot();
                if (snap == null && source.box() != null && source.box().complete()) {
                    snap = ClientLevelSnapshot.capture(source.box());
                }
                if (snap == null) {
                    error = Component.translatable("structworkshop.preview.error.generic");
                    return;
                }
                sourceReady(snap, null);
            }
            case ENTRY -> requestEntry(source);
            case NATIVE -> requestNative(source);
        }
    }

    private static boolean sameSource(@Nullable PreviewSource a, @Nullable PreviewSource b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        // 世界快照每次都是新拷的，只认同一个对象
        if (a.kind() == PreviewSource.Kind.CLIENT_LEVEL || b.kind() == PreviewSource.Kind.CLIENT_LEVEL) {
            return false;
        }
        if (a.kind() == PreviewSource.Kind.TEMPLATE) {
            return b.kind() == PreviewSource.Kind.TEMPLATE && a.template() == b.template();
        }
        return a.equals(b);
    }

    public State state() {
        if (source == null) {
            return State.EMPTY;
        }
        if (error != null) {
            return State.ERROR;
        }
        if (outlineSize != null) {
            return State.OUTLINE_ONLY;
        }
        if (mesh == null || mesh.closed()) {
            return State.LOADING;
        }
        return mesh.detail() == PreviewMesh.Detail.BOX ? State.OUTLINE_ONLY : State.READY;
    }

    /** 加载 / 烘焙进度 0..1：传输占前一半，烘焙占后一半；本地来源只算烘焙。 */
    public float progress() {
        State s = state();
        if (s == State.READY || s == State.OUTLINE_ONLY) {
            return 1f;
        }
        if (s != State.LOADING) {
            return 0f;
        }
        float bake = job != null ? job.progress : 0f;
        if (source != null && (source.kind() == PreviewSource.Kind.ENTRY
                || source.kind() == PreviewSource.Kind.NATIVE)) {
            if (blockSource == null) {
                return 0.5f * ClientTemplateCache.get().progress(source.hash());
            }
            return 0.5f + 0.5f * bake;
        }
        return bake;
    }

    /** 地面线所在的模板局部 y 层（US 传 entry.groundDelta()）。 */
    public void setGroundLayer(int localY) {
        this.groundLayer = localY;
    }

    public void highlightGround(boolean on) {
        this.highlightGround = on;
    }

    /** 草、树叶、水按这个群系染色；null 用平原的默认色。换了会重烘。 */
    public void setTintBiome(@Nullable ResourceLocation biome) {
        if (java.util.Objects.equals(this.tintBiome, biome)) {
            return;
        }
        this.tintBiome = biome;
        if (blockSource != null) {
            if (job != null) {
                job.cancel();
                job = null;
            }
            mesh = null;
            if (meshKey != null) {
                meshKey = key(meshKey.hash());
            }
        }
    }

    public void setToolbar(boolean visible) {
        this.toolbar = visible;
    }

    /** 不画自己的深色底和左上角的尺寸胶囊，底由外面画（图册的方格图版），尺寸也写在外面。 */
    public void setPlain(boolean plain) {
        this.plain = plain;
    }

    /** 窄高的视口（图册的竖条图版）按宽装下模型；默认按高装，宽视口两种一样。 */
    public void setFitWidth(boolean v) {
        camera.fitWidth(v);
    }

    /** 工具条由外面另画时（经典菜单预览下面那排按钮）用：当前这几样工具的键，顺序和自带工具条一样。 */
    public List<String> toolKeys() {
        List<String> out = new ArrayList<>();
        for (Tool t : tools()) {
            out.add(toolKey(t));
        }
        return out;
    }

    public boolean toolOn(String key) {
        Tool t = toolOf(key);
        return t != null && toolOn(t);
    }

    public void clickTool(String key) {
        Tool t = toolOf(key);
        if (t != null && state() != State.EMPTY) {
            clickTool(t);
        }
    }

    @Nullable
    private static Tool toolOf(String key) {
        for (Tool t : Tool.values()) {
            if (toolKey(t).equals(key)) {
                return t;
            }
        }
        return null;
    }

    /** 工具条常显（结构库的 LG 版式预览单独占一栏，不等悬停）；不设时按宽度判断。 */
    public void setToolbarPinned(boolean pinned) {
        this.toolbarPinned = pinned;
    }

    public void setProMode(boolean pro) {
        this.proMode = pro;
        if (!pro) {
            hovered = null;
        }
    }

    /** 点模板里的容器时回调，参数是模板局部坐标（加战利品单独指定用）。 */
    public void onBlockPicked(@Nullable Consumer<BlockPos> listener) {
        this.blockPicked = listener;
    }

    /**
     * 在预览里定位（设计 15.3）：镜头转到模板坐标 local 那一格，并在那一格画线框；传 null 取消标记。
     * 只有轮廓的大模板也能定位。模板尺寸还没到（没加载完、没进轮廓模式）时先记下，尺寸一到再定位。
     */
    public void locate(@Nullable BlockPos local) {
        if (local != null && blockSource == null && outlineSize == null) {
            // 模板还在加载（刚展开、刚重建）：尺寸没到，先记下，到了再定位
            pendingLocate = local.immutable();
            focus.clear();
            return;
        }
        pendingLocate = null;
        focus.locate(local, camera, Util.getMillis());
    }

    /** 现在标出的那一格（含等模板加载完再标的）；没有返回 null。 */
    public @Nullable BlockPos located() {
        BlockPos m = focus.marked();
        return m != null ? m : pendingLocate;
    }

    private void applyPendingLocate() {
        if (pendingLocate != null) {
            BlockPos p = pendingLocate;
            pendingLocate = null;
            focus.locate(p, camera, Util.getMillis());
        }
    }

    public void resetView() {
        camera.resetAnimated(Util.getMillis());
    }

    // ---- 公开 API 之外的补充（保存框要计数）----

    /** 烘焙时数出来的计数（方块数、方块实体、容器、命令方块、建议嵌入层数…）；还没烘好返回 null。 */
    @Nullable
    public PreviewStats stats() {
        return mesh != null ? mesh.stats() : null;
    }

    /** 当前网格的详细程度；还没有返回 null。 */
    @Nullable
    public PreviewMesh.Detail detail() {
        return mesh != null && !mesh.closed() ? mesh.detail() : null;
    }

    @Nullable
    public PreviewSource source() {
        return source;
    }

    // ---- 来源准备 ----

    private void requestEntry(PreviewSource src) {
        String hash = src.hash() == null ? "" : src.hash();
        ClientTemplateCache cache = ClientTemplateCache.get();
        SwTemplate now = cache.getNow(hash);
        if (now != null) {
            templateReady(now);
            return;
        }
        if (cache.outlineOnly(hash)) {
            outlineReady(cache.outlineSize(hash));
            return;
        }
        int version = sourceVersion;
        templateFuture = cache.request(src.entryId() == null ? "" : src.entryId(), hash);
        templateFuture.whenComplete((t, err) -> Minecraft.getInstance().execute(() -> {
            if (version != sourceVersion) {
                return;
            }
            if (t != null) {
                templateReady(t);
                return;
            }
            Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
            if (cause instanceof ClientTemplateCache.OutlineOnlyException) {
                outlineReady(cache.outlineSize(hash));
            } else if (cause instanceof ClientTemplateCache.TemplateUnavailableException u) {
                error = u.reason();
            } else {
                error = Component.translatable("structworkshop.preview.error.generic");
            }
        }));
    }

    private void requestNative(PreviewSource src) {
        String key = src.hash() == null ? "" : src.hash();
        ClientTemplateCache cache = ClientTemplateCache.get();
        SwTemplate now = cache.getNow(key);
        if (now != null) {
            templateReady(now);
            return;
        }
        if (cache.outlineOnly(key)) {
            outlineReady(cache.outlineSize(key));
            return;
        }
        int version = sourceVersion;
        templateFuture = cache.requestNative(src);
        templateFuture.whenComplete((t, err) -> Minecraft.getInstance().execute(() -> {
            if (version != sourceVersion) {
                return;
            }
            if (t != null) {
                templateReady(t);
                return;
            }
            Throwable cause = err instanceof CompletionException && err.getCause() != null ? err.getCause() : err;
            if (cause instanceof ClientTemplateCache.OutlineOnlyException) {
                outlineReady(cache.outlineSize(key));
            } else if (cause instanceof ClientTemplateCache.TemplateUnavailableException u) {
                error = u.reason();
                quietError = true;
            } else {
                error = Component.translatable("structworkshop.preview.error.generic");
            }
        }));
    }

    private void templateReady(SwTemplate t) {
        String hash = t.hash();
        sourceReady(new TemplateBlockSource(t), hash.isEmpty() ? null : key(hash));
    }

    private void outlineReady(@Nullable Vec3i size) {
        outlineSize = size != null ? size : new Vec3i(1, 1, 1);
        camera.setSize(outlineSize.getX(), outlineSize.getY(), outlineSize.getZ());
        applyCarried();
        applyPendingLocate();
    }

    private void sourceReady(BlockSource src, @Nullable PreviewCache.Key key) {
        blockSource = src;
        meshKey = key;
        camera.setSize(src.sizeX(), src.sizeY(), src.sizeZ());
        applyCarried();
        applyPendingLocate();
        ensureMesh();
    }

    private PreviewCache.Key key(String hash) {
        return new PreviewCache.Key(hash, quality().name(), tintBiome == null ? "" : tintBiome.toString());
    }

    private static SwClientConfig.PreviewQuality quality() {
        try {
            return SwClientConfig.PREVIEW_QUALITY.get();
        } catch (RuntimeException e) {
            return SwClientConfig.PreviewQuality.HIGH;
        }
    }

    private static long maxBlocks() {
        try {
            return SwClientConfig.PREVIEW_MAX_BLOCKS.get();
        } catch (RuntimeException e) {
            return 400_000;
        }
    }

    /** 没有可用的网格就去缓存拿，再没有就排一个烘焙。 */
    private void ensureMesh() {
        BlockSource src = blockSource;
        if (src == null) {
            return;
        }
        if (mesh != null && !mesh.closed() && mesh.generation == PreviewCache.generation()) {
            return;
        }
        mesh = null;
        if (meshKey != null) {
            PreviewMesh cached = PreviewCache.get(meshKey);
            if (cached != null) {
                mesh = cached;
                return;
            }
        }
        if (job != null && !job.dead()) {
            return;
        }
        int version = sourceVersion;
        PreviewCache.Key key = meshKey;
        PreviewMeshBuilder.Job[] holder = new PreviewMeshBuilder.Job[1];
        holder[0] = new PreviewMeshBuilder.Job(() -> src, quality(), resolveBiome(tintBiome), maxBlocks(), false,
                m -> {
                    if (key != null) {
                        PreviewCache.put(key, m);
                    }
                    if (version == sourceVersion && job == holder[0]) {
                        mesh = m;
                        job = null;
                    }
                });
        job = holder[0];
        PreviewMeshBuilder.submit(job);
    }

    @Nullable
    static Biome resolveBiome(@Nullable ResourceLocation id) {
        if (id == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) {
            return null;
        }
        return mc.getConnection().registryAccess().registry(Registries.BIOME).map(r -> r.get(id)).orElse(null);
    }

    // ---- 绘制 ----

    @Override
    protected void draw(GuiGraphics g, float mx, float my, float pt) {
        long now = Util.getMillis();
        long dt = lastFrame == 0 ? 16 : Math.min(250, now - lastFrame);
        lastFrame = now;
        PreviewMeshBuilder.pump();
        ensureMesh();
        pollRightDrag(mx, my, now);

        float x = fx(), y = fy(), w = fw(), h = fh();
        if (w < 2 || h < 2) {
            return;
        }
        if (!plain) {
            UiDraw.roundRect(g, x, y, w, h, UiTheme.R_MD, UiTheme.SURFACE_WELL);
        }

        boolean focused = Minecraft.getInstance().isWindowActive();
        camera.tick(now, dt, autoRotate && focused && !reduceMotion() && !dragRotate && !dragPan && !rightPan);

        State st = state();
        hoverInside = isMouseOver(mx, my);
        if (st == State.READY || st == State.OUTLINE_ONLY) {
            render3d(g, mx, my, now);
        }
        drawOverlay(g, mx, my, st);
    }

    private static boolean reduceMotion() {
        try {
            return SwClientConfig.UI_REDUCE_MOTION.get();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void render3d(GuiGraphics g, float mx, float my, long now) {
        UiCanvas canvas = UiCanvas.current();
        float x = fx(), y = fy(), w = fw(), h = fh();
        canvas.pushScissor(g, x, y, w, h);
        UiCanvas.PxRect r = canvas.toPhysical(g, x, y, w, h);
        if (r.w() <= 0 || r.h() <= 0) {
            canvas.popScissor(g);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int fbW = mc.getWindow().getWidth(), fbH = mc.getWindow().getHeight();
        boolean blendWas = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depthWas = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cullWas = GL11.glIsEnabled(GL11.GL_CULL_FACE);

        RenderSystem.clear(GlConst.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.viewport(r.x(), fbH - r.y() - r.h(), r.w(), r.h());
        float aspect = r.w() / (float) r.h();
        Matrix4f view = camera.view(now);
        Matrix4f proj = camera.projection(aspect, now);
        int sy = (int) camera.sizeY();
        int clipLayer = slice ? Math.min(sliceLayer, sy - 1) : Integer.MAX_VALUE;
        float clipY = slice ? clipLayer + 1.001f : 1e9f;

        PreviewMesh m = mesh;
        if (m != null && !m.closed() && m.detail() != PreviewMesh.Detail.BOX) {
            PreviewRenderer.drawMesh(m, view, proj,
                    new PreviewRenderer.Options(clipY, clipLayer, camera.ortho(), showBlockEntities && proMode), now);
        } else if (m != null) {
            m.touch();
        }

        // 叠加层：地面线、包围盒、悬停高亮
        PreviewRenderer.pushMatrices(view, proj);
        RenderSystem.enableDepthTest();
        float sx = camera.sizeX(), szz = camera.sizeZ();
        boolean boxOnly = m == null || m.detail() == PreviewMesh.Detail.BOX;
        if (showGround && !boxOnly) {
            int accent = UiTheme.accent() & 0xFFFFFF;
            int planeA = highlightGround ? 0x55 : 0x2E;
            PreviewRenderer.drawGround((int) sx, (int) szz, groundLayer, (planeA << 24) | accent,
                    (highlightGround ? 0xC0 : 0x70) << 24 | accent);
        }
        if (showBounds || boxOnly) {
            PreviewRenderer.drawBoxLines(0, 0, 0, sx, camera.sizeY(), szz, UiTheme.accent());
        }
        updateHover(mx, my, view, proj, clipLayer);
        BlockPos mark = focus.marked();
        if (mark != null) {
            float e = 0.02f;
            // 容器多在屋里，被墙挡住时线框整个看不见：先关深度测试画一遍淡的透出来，再正常画一遍实线
            int accent = UiTheme.accent() & 0xFFFFFF;
            RenderSystem.disableDepthTest();
            PreviewRenderer.drawBoxLines(mark.getX() - e, mark.getY() - e, mark.getZ() - e,
                    mark.getX() + 1 + e, mark.getY() + 1 + e, mark.getZ() + 1 + e, 0x80 << 24 | accent);
            RenderSystem.enableDepthTest();
            PreviewRenderer.drawBoxLines(mark.getX() - e, mark.getY() - e, mark.getZ() - e,
                    mark.getX() + 1 + e, mark.getY() + 1 + e, mark.getZ() + 1 + e, 0xFF << 24 | accent);
        }
        if (hovered != null) {
            float e = 0.002f;
            PreviewRenderer.drawBoxLines(hovered.getX() - e, hovered.getY() - e, hovered.getZ() - e,
                    hovered.getX() + 1 + e, hovered.getY() + 1 + e, hovered.getZ() + 1 + e, 0xFFFFFFFF);
        }
        PreviewRenderer.popMatrices();

        RenderSystem.viewport(0, 0, fbW, fbH);
        // 再清一次这块深度：后面的界面元素别被预览留下的深度挡住
        RenderSystem.clear(GlConst.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.defaultBlendFunc();
        if (blendWas) {
            RenderSystem.enableBlend();
        } else {
            RenderSystem.disableBlend();
        }
        if (depthWas) {
            RenderSystem.enableDepthTest();
        } else {
            RenderSystem.disableDepthTest();
        }
        if (cullWas) {
            RenderSystem.enableCull();
        } else {
            RenderSystem.disableCull();
        }
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        canvas.popScissor(g);
    }

    private void updateHover(float mx, float my, Matrix4f view, Matrix4f proj, int clipLayer) {
        hovered = null;
        PreviewMesh m = mesh;
        if (!proMode || !hoverInside || dragRotate || dragPan || rightPan || dragSlice || m == null
                || m.grid() == null || overToolbar(mx, my)) {
            return;
        }
        BlockGrid grid = m.grid();
        float nx = (mx - fx()) / fw() * 2f - 1f;
        float ny = 1f - (my - fy()) / fh() * 2f;
        Matrix4f inv = new Matrix4f(proj).mul(view).invert();
        Vector3f near = inv.transformProject(new Vector3f(nx, ny, -1f));
        Vector3f far = inv.transformProject(new Vector3f(nx, ny, 1f));
        Vector3f dir = far.sub(near, new Vector3f());
        hovered = VoxelRay.cast(near, dir, grid.sizeX(), grid.sizeY(), grid.sizeZ(), clipLayer,
                (bx, by, bz) -> !grid.get(bx, by, bz).isAir());
    }

    private void drawOverlay(GuiGraphics g, float mx, float my, State st) {
        float x = fx(), y = fy(), w = fw(), h = fh();
        float pad = UiTheme.S3;
        // 左上：尺寸胶囊
        Vec3i size = plain ? null : currentSize();
        boolean adv = pers.roinflam.structworkshop.client.ui.theme.Ui.skin().sectionBars();
        if (size != null && adv) {
            // 进度主题：左下角一行灰字，离预览框左 6、字顶离框底 14
            Component text = Component.translatable("structworkshop.preview.size_compact", size.getX(), size.getY(),
                    size.getZ());
            UiText.draw(g, text, x + 6f, y + h - 14f, TextRole.CAPTION,
                    pers.roinflam.structworkshop.client.ui.theme.TextStyle.shadowed(0xFFAAAAAA));
        } else if (size != null) {
            Component text = Component.translatable("structworkshop.preview.size", size.getX(), size.getY(),
                    size.getZ());
            float tw = UiText.width(text, TextRole.CAPTION) + 2 * UiTheme.S3;
            float th = UiText.lineHeight(TextRole.CAPTION) + 2 * UiTheme.S1;
            UiDraw.roundRect(g, x + pad, y + pad, tw, th, th / 2f, UiTheme.SURFACE_2);
            UiText.draw(g, text, x + pad + UiTheme.S3, y + pad + UiTheme.S1, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
        }

        // 中间：载入中 / 出错 / 只有外框
        float cx = x + w / 2f, cy = y + h / 2f;
        switch (st) {
            case LOADING -> {
                UiDraw.spinner(g, cx, cy - 6, 8, UiTheme.accent());
                Component pct = Component.translatable("structworkshop.preview.loading", Math.round(progress() * 100));
                UiText.drawCentered(g, pct, cx, cy + 6, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
            }
            case ERROR -> {
                Component text = error != null ? error : Component.translatable("structworkshop.preview.error.generic");
                if (quietError) {
                    List<FormattedCharSequence> lines = UiText.wrap(text, Math.max(20f, w - 4 * pad), TextRole.BODY);
                    float blh = UiText.lineHeight(TextRole.BODY);
                    float ly = Math.round(cy - lines.size() * blh / 2f);
                    for (FormattedCharSequence line : lines) {
                        UiText.draw(g, line, Math.round(cx - UiText.width(line, TextRole.BODY) / 2f), ly,
                                TextRole.BODY, UiTheme.TEXT_TERTIARY);
                        ly += blh;
                    }
                } else {
                    UiText.drawCentered(g, text, cx, cy - 4, TextRole.BODY, UiTheme.DANGER);
                }
            }
            case EMPTY -> UiText.drawCentered(g, emptyText != null ? emptyText
                            : Component.translatable("structworkshop.preview.empty"), cx, cy - 4,
                    TextRole.BODY, UiTheme.TEXT_TERTIARY);
            default -> {
            }
        }

        // 左下：状态行
        List<Component> status = new ArrayList<>();
        if (st == State.OUTLINE_ONLY) {
            status.add(Component.translatable("structworkshop.preview.outline"));
        }
        PreviewMesh m = mesh;
        if (m != null && m.detail() == PreviewMesh.Detail.LOD) {
            status.add(Component.translatable("structworkshop.preview.simplified", m.lodK()));
        }
        int missing = blockSource != null ? blockSource.missingKinds() : 0;
        if (missing > 0) {
            status.add(Component.translatable("structworkshop.preview.missing", missing));
        }
        if (blockSource != null && blockSource.partiallyUnloaded()) {
            status.add(Component.translatable("structworkshop.preview.unloaded"));
        }
        float lh = UiText.lineHeight(TextRole.CAPTION);
        boolean showNote = note != null && (st == State.READY || st == State.OUTLINE_ONLY);
        boolean showAction = noteAction != null && st != State.LOADING && st != State.EMPTY;
        float bottom = y + h - pad - (adv && size != null ? 14f : 0f);
        noteActionBox = null;
        if (showNote || showAction) {
            bottom -= lh;
            float aw = showAction ? UiText.width(noteAction, TextRole.CAPTION) : 0f;
            float nx = x + pad;
            if (showNote) {
                float room = w - 2 * pad - (showAction ? aw + UiTheme.S3 : 0f);
                nx += UiText.drawEllipsized(g, note, nx, bottom, Math.max(0f, room), TextRole.CAPTION,
                        UiTheme.TEXT_SECONDARY) + UiTheme.S3;
            }
            if (showAction) {
                boolean over = mx >= nx && mx < nx + aw && my >= bottom - 1f && my < bottom + lh + 1f;
                UiText.draw(g, over ? noteAction.copy().withStyle(net.minecraft.ChatFormatting.UNDERLINE) : noteAction,
                        nx, bottom, TextRole.CAPTION, UiTheme.accent());
                noteActionBox = new float[]{nx, bottom - 1f, aw, lh + 2f};
            }
        }
        float sy = bottom - lh * status.size();
        for (Component c : status) {
            UiText.drawEllipsized(g, c, x + pad, sy, w - 2 * pad, TextRole.CAPTION, UiTheme.WARNING);
            sy += lh;
        }

        // 右上：工具条
        boolean showTools = toolbar && st != State.EMPTY && (hoverInside || toolbarPinned || w >= LARGE_WIDTH || dragSlice);
        SwScreen screen = screen();
        Tool hoverTool = null;
        if (showTools) {
            List<Tool> tools = tools();
            for (int i = 0; i < tools.size(); i++) {
                Tool t = tools.get(i);
                float bx = toolX(i, tools.size()), by = y + pad;
                boolean on = toolOn(t);
                boolean over = mx >= bx && mx < bx + TOOL && my >= by && my < by + TOOL;
                if (over) {
                    hoverTool = t;
                }
                int bg = on ? UiTheme.accentSoft() : UiTheme.SURFACE_2;
                UiDraw.roundRect(g, bx, by, TOOL, TOOL, UiTheme.R_SM, bg);
                if (over) {
                    UiDraw.roundRect(g, bx, by, TOOL, TOOL, UiTheme.R_SM, UiTheme.HOVER_OVERLAY);
                }
                float pad2 = (TOOL - UiTheme.ICON) / 2f;
                UiDraw.icon(g, icon(t), bx + pad2, by + pad2, UiTheme.ICON,
                        on ? UiTheme.accent() : UiTheme.TEXT_SECONDARY);
            }
            if (hoverTool != null) {
                Component tip = Component.translatable("structworkshop.preview.tool." + toolKey(hoverTool));
                float tw = UiText.width(tip, TextRole.CAPTION) + 2 * UiTheme.S3;
                float tx = Math.max(x, Math.min(mx - tw / 2f, x + w - tw));
                float ty = y + pad + TOOL + UiTheme.S2;
                UiDraw.roundRect(g, tx, ty, tw, lh + 2 * UiTheme.S1, UiTheme.R_SM, UiTheme.TOOLTIP_BG);
                UiText.draw(g, tip, tx + UiTheme.S3, ty + UiTheme.S1, TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
            }
        }

        // 右侧：剖切滑条
        if (slice && size != null) {
            float[] tr = sliceTrack();
            UiDraw.roundRect(g, tr[0] - 1.5f, tr[1], 3f, tr[2] - tr[1], 1.5f, UiTheme.SURFACE_3);
            int layers = Math.max(1, size.getY());
            int layer = Math.min(sliceLayer, layers - 1);
            float ky = tr[2] - (tr[2] - tr[1]) * (layer + 0.5f) / layers;
            UiDraw.roundRect(g, tr[0] - 5f, ky - 3f, 10f, 6f, 3f, UiTheme.accent());
            Component label = Component.translatable("structworkshop.preview.layer", layer + 1, layers);
            float lw = UiText.width(label, TextRole.CAPTION);
            UiText.draw(g, label, tr[0] - 8f - lw, ky - lh / 2f, TextRole.CAPTION, UiTheme.TEXT_SECONDARY);
        }

        // 悬停的方块
        if (hovered != null && mesh != null && mesh.grid() != null) {
            BlockState s = mesh.grid().get(hovered.getX(), hovered.getY(), hovered.getZ());
            Component tip = Component.translatable("structworkshop.preview.hover", s.getBlock().getName(),
                    hovered.getX(), hovered.getY(), hovered.getZ());
            float tw = UiText.width(tip, TextRole.CAPTION) + 2 * UiTheme.S3;
            float tx = Math.min(mx + 10, x + w - tw);
            float ty = Math.min(my + 10, y + h - lh - 2 * UiTheme.S1);
            UiDraw.roundRect(g, tx, ty, tw, lh + 2 * UiTheme.S1, UiTheme.R_SM, UiTheme.TOOLTIP_BG);
            UiText.draw(g, tip, tx + UiTheme.S3, ty + UiTheme.S1, TextRole.CAPTION, UiTheme.TEXT_PRIMARY);
        }

        if (screen != null && hoverInside) {
            boolean pickable = hovered != null && blockPicked != null && isContainerAt(hovered);
            float[] ab = noteActionBox;
            boolean overAction = ab != null && mx >= ab[0] && mx < ab[0] + ab[2] && my >= ab[1] && my < ab[1] + ab[3];
            screen.setCursor(hoverTool != null || pickable || overAction ? Cursor.HAND : Cursor.DEFAULT);
        }
    }

    @Nullable
    private Vec3i currentSize() {
        if (outlineSize != null) {
            return outlineSize;
        }
        if (blockSource != null) {
            return new Vec3i(blockSource.sizeX(), blockSource.sizeY(), blockSource.sizeZ());
        }
        return null;
    }

    private List<Tool> tools() {
        List<Tool> out = new ArrayList<>();
        out.add(Tool.AUTO_ROTATE);
        out.add(Tool.ORTHO);
        out.add(Tool.SLICE);
        out.add(Tool.GROUND);
        out.add(Tool.BOUNDS);
        if (proMode) {
            out.add(Tool.BLOCK_ENTITIES);
        }
        out.add(Tool.RESET);
        out.add(Tool.FULLSCREEN);
        return out;
    }

    private float toolX(int i, int n) {
        float right = fx() + fw() - UiTheme.S3;
        return right - (n - i) * (TOOL + TOOL_GAP) + TOOL_GAP;
    }

    private boolean toolOn(Tool t) {
        return switch (t) {
            case AUTO_ROTATE -> autoRotate;
            case ORTHO -> camera.ortho();
            case SLICE -> slice;
            case GROUND -> showGround;
            case BOUNDS -> showBounds;
            case BLOCK_ENTITIES -> showBlockEntities;
            default -> false;
        };
    }

    private static UiIcon icon(Tool t) {
        return switch (t) {
            case AUTO_ROTATE -> UiIcon.ROTATE;
            case ORTHO -> UiIcon.ORTHO;
            case SLICE -> UiIcon.SLICE;
            case GROUND -> UiIcon.GROUND;
            case BOUNDS -> UiIcon.GRID;
            case BLOCK_ENTITIES -> UiIcon.CHEST;
            case RESET -> UiIcon.RESET_VIEW;
            case FULLSCREEN -> UiIcon.EXPAND;
        };
    }

    private static String toolKey(Tool t) {
        return switch (t) {
            case AUTO_ROTATE -> "auto_rotate";
            case ORTHO -> "ortho";
            case SLICE -> "slice";
            case GROUND -> "ground";
            case BOUNDS -> "bounds";
            case BLOCK_ENTITIES -> "block_entities";
            case RESET -> "reset";
            case FULLSCREEN -> "fullscreen";
        };
    }

    /** 剖切滑条的 {x, 顶, 底}。 */
    private float[] sliceTrack() {
        float x = fx() + fw() - UiTheme.S5;
        float top = fy() + UiTheme.S3 + TOOL + UiTheme.S5;
        float bottom = fy() + fh() - UiTheme.S6;
        return new float[] {x, top, Math.max(top + 10, bottom)};
    }

    @Nullable
    private Tool toolAt(double mx, double my) {
        if (!toolbar || state() == State.EMPTY) {
            return null;
        }
        List<Tool> tools = tools();
        float by = fy() + UiTheme.S3;
        if (my < by || my >= by + TOOL) {
            return null;
        }
        for (int i = 0; i < tools.size(); i++) {
            float bx = toolX(i, tools.size());
            if (mx >= bx && mx < bx + TOOL) {
                return tools.get(i);
            }
        }
        return null;
    }

    private boolean overToolbar(double mx, double my) {
        return toolAt(mx, my) != null;
    }

    private void clickTool(Tool t) {
        long now = Util.getMillis();
        switch (t) {
            case AUTO_ROTATE -> autoRotate = !autoRotate;
            case ORTHO -> camera.setOrtho(!camera.ortho());
            case SLICE -> {
                slice = !slice;
                if (slice && sliceLayer == Integer.MAX_VALUE) {
                    sliceLayer = Math.max(0, (int) camera.sizeY() - 1);
                }
            }
            case GROUND -> showGround = !showGround;
            case BOUNDS -> showBounds = !showBounds;
            case BLOCK_ENTITIES -> showBlockEntities = !showBlockEntities;
            case RESET -> camera.resetAnimated(now);
            case FULLSCREEN -> openFullscreen();
        }
        camera.touch(now);
    }

    private void openFullscreen() {
        Minecraft mc = Minecraft.getInstance();
        Screen parent = mc.screen;
        if (parent instanceof PreviewFullScreen || source == null) {
            return;
        }
        StructurePreview copy = new StructurePreview();
        copy.copySettingsFrom(this);
        mc.setScreen(new PreviewFullScreen(parent, copy));
    }

    /**
     * 换主题、改窗口大小时界面整个重建：把旧预览的开关、视角和剖切带过来（规格 6.4 第 4 步「不丢」）。
     * 视角要等新预览接上同一个来源、算出尺寸后才换上（{@link PreviewCamera#setSize} 会回到默认视角），换了结构就不带。
     * 来源、地面层、群系染色、专业模式由详情面板照常设。
     */
    public void carryViewFrom(StructurePreview o) {
        this.autoRotate = o.autoRotate;
        this.showGround = o.showGround;
        this.showBounds = o.showBounds;
        this.showBlockEntities = o.showBlockEntities;
        this.camera.setOrtho(o.camera.ortho());
        if (o.carriedView != null && o.blockSource == null && o.outlineSize == null) {
            // 旧预览自己还没接上来源（单栏列表页上详情不显示）：把它带着的那份接着往下带
            carriedSource = o.carriedSource;
            carriedView = o.carriedView;
            carriedSlice = o.carriedSlice;
            carriedSliceLayer = o.carriedSliceLayer;
        } else if (o.source != null) {
            carriedSource = o.source;
            carriedView = o.camera.view();
            carriedSlice = o.slice;
            carriedSliceLayer = o.sliceLayer;
        }
    }

    private void applyCarried() {
        if (carriedView != null && sameSource(carriedSource, source)) {
            camera.restore(carriedView);
            slice = carriedSlice;
            sliceLayer = carriedSliceLayer;
        }
    }

    /** 全屏时把当前的来源和开关带过去。 */
    void copySettingsFrom(StructurePreview o) {
        this.groundLayer = o.groundLayer;
        this.highlightGround = o.highlightGround;
        this.tintBiome = o.tintBiome;
        this.proMode = o.proMode;
        this.blockPicked = o.blockPicked;
        this.autoRotate = o.autoRotate;
        this.showGround = o.showGround;
        this.showBounds = o.showBounds;
        this.showBlockEntities = o.showBlockEntities;
        this.camera.setOrtho(o.camera.ortho());
        setSource(o.source);
    }

    private boolean isContainerAt(BlockPos p) {
        PreviewMesh m = mesh;
        if (m == null || m.grid() == null) {
            return false;
        }
        BlockState s = m.grid().get(p.getX(), p.getY(), p.getZ());
        if (!s.hasBlockEntity()) {
            return false;
        }
        return CONTAINER_CACHE.computeIfAbsent(s.getBlock(), b -> {
            if (b instanceof EntityBlock eb) {
                try {
                    BlockEntity be = eb.newBlockEntity(BlockPos.ZERO, s);
                    return be instanceof Container;
                } catch (RuntimeException e) {
                    return false;
                }
            }
            return false;
        });
    }

    // ---- 输入 ----

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!active || !visible || !isMouseOver(mx, my)) {
            return false;
        }
        long now = Util.getMillis();
        camera.touch(now);
        lastMouseX = mx;
        lastMouseY = my;
        pressX = mx;
        pressY = my;
        movedSincePress = false;
        float[] ab = noteActionBox;
        if (button == 0 && ab != null && onNoteAction != null && mx >= ab[0] && mx < ab[0] + ab[2] && my >= ab[1]
                && my < ab[1] + ab[3]) {
            onNoteAction.run();
            return true;
        }
        if (button == 0) {
            Tool t = toolAt(mx, my);
            if (t != null) {
                clickTool(t);
                return true;
            }
            if (slice && nearSliceTrack(mx, my)) {
                dragSlice = true;
                setSliceFromMouse(my);
                return true;
            }
            if (now - lastClickTime < DOUBLE_CLICK_MS) {
                camera.resetAnimated(now);
                lastClickTime = 0;
                return true;
            }
            lastClickTime = now;
            if (Screen.hasShiftDown()) {
                dragPan = true;
            } else {
                dragRotate = true;
            }
            return true;
        }
        if (button == 1) {
            // 右键拖动不会经 mouseDragged 送到控件（原版只转发左键拖动），在 draw 里按鼠标状态自己跟
            rightPan = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        long now = Util.getMillis();
        if (dragSlice) {
            setSliceFromMouse(my);
            return true;
        }
        if (Math.abs(mx - pressX) + Math.abs(my - pressY) > 2) {
            movedSincePress = true;
        }
        if (dragRotate) {
            camera.rotate((float) dx, (float) dy, now);
            return true;
        }
        if (dragPan) {
            camera.pan((float) dx, (float) dy, fh(), now);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean was = dragRotate || dragPan || dragSlice;
        boolean click = dragRotate && !movedSincePress;
        dragRotate = false;
        dragPan = false;
        dragSlice = false;
        if (button == 1) {
            rightPan = false;
        }
        if (click && proMode && blockPicked != null && hovered != null && isContainerAt(hovered)) {
            blockPicked.accept(hovered.immutable());
        }
        return was;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (!active || !visible || !isMouseOver(mx, my) || state() == State.EMPTY) {
            return false;
        }
        if (slice && nearSliceTrack(mx, my)) {
            int layers = Math.max(1, (int) camera.sizeY());
            sliceLayer = Math.max(0, Math.min(layers - 1, Math.min(sliceLayer, layers - 1) + (delta > 0 ? 1 : -1)));
            return true;
        }
        camera.scroll(delta, Util.getMillis());
        return true;
    }

    private void pollRightDrag(float mx, float my, long now) {
        if (!rightPan) {
            return;
        }
        long window = Minecraft.getInstance().getWindow().getWindow();
        if (GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) != GLFW.GLFW_PRESS) {
            rightPan = false;
            return;
        }
        double dx = mx - lastMouseX, dy = my - lastMouseY;
        if (dx != 0 || dy != 0) {
            camera.pan((float) dx, (float) dy, fh(), now);
        }
        lastMouseX = mx;
        lastMouseY = my;
    }

    private boolean nearSliceTrack(double mx, double my) {
        float[] tr = sliceTrack();
        return Math.abs(mx - tr[0]) <= 8 && my >= tr[1] - 4 && my <= tr[2] + 4;
    }

    private void setSliceFromMouse(double my) {
        float[] tr = sliceTrack();
        int layers = Math.max(1, (int) camera.sizeY());
        double t = (tr[2] - my) / Math.max(1, tr[2] - tr[1]);
        sliceLayer = Math.max(0, Math.min(layers - 1, (int) Math.floor(t * layers)));
    }

    @Override
    public float preferredHeight(float width) {
        return Math.max(UiTheme.H_LG * 4, width * 0.75f);
    }
}
