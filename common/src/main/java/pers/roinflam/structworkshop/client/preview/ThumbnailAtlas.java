package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.template.SwTemplate;

// 一张 1024×1024 的离屏目标，10×10 格、每格 96 px（四周各留 2 px），LRU 100 个。
// draw 在列表行渲染里调，这时列表的裁剪已经开着；GL 的 scissor 是全局状态，切到离屏目标后照样生效，格子会被裁掉、生成完又没人恢复。
// 所以 draw 只画已有的格子并登记想要哪些，生成放在 generateOne（PreviewModule 在 ScreenEvent.Render.Pre 里调，这时没有裁剪），每帧最多一个。
// 只给 ≤ 50k 方块的结构生成；模板不在内存里时一次只要一个（磁盘缓存有就读磁盘，没有才向服务端要），不然新进存档时列表里全是占位条
public final class ThumbnailAtlas {
    private static final ThumbnailAtlas INSTANCE = new ThumbnailAtlas();

    static final int SIZE = 1024, CELL = 96, PAD = 2, GRID = 10, CAPACITY = GRID * GRID;
    static final long MAX_BLOCKS = 50_000;
    private static final float YAW = 225f, PITCH = 30f;

    @Nullable
    private TextureTarget target;
    private final LinkedHashMap<String, Integer> cells = new LinkedHashMap<>(16, 0.75f, true);
    // 方块数不知道时是 -1，不会为它去要模板
    private final LinkedHashMap<String, Want> wanted = new LinkedHashMap<>();
    // 成功失败都只要一次
    private final Set<String> fetched = new HashSet<>();
    @Nullable
    private volatile String fetching;

    private record Want(String entryId, int blocks) {
    }
    // 省得每帧都去试
    private final Set<String> skipped = new HashSet<>();
    @Nullable
    private PreviewMeshBuilder.Job baking;
    @Nullable
    private String bakingHash;
    // 画质中途改了也按提交时的键去取
    @Nullable
    private PreviewCache.Key bakingKey;

    private ThumbnailAtlas() {
    }

    public static ThumbnailAtlas get() {
        return INSTANCE;
    }

    // 还没有这格时返回 false，调用方自己画占位；不知道方块数时不会为它去要模板
    public boolean draw(GuiGraphics g, String entryId, String hash, float x, float y, float size) {
        return draw(g, entryId, hash, -1, x, y, size);
    }

    // blocks ≤ 50k 且模板不在缓存里时会去要一份来生成
    public boolean draw(GuiGraphics g, String entryId, String hash, int blocks, float x, float y, float size) {
        if (hash == null || hash.isEmpty()) {
            return false;
        }
        Integer cell = cells.get(hash);
        if (cell == null || target == null) {
            if (!skipped.contains(hash)) {
                wanted.putIfAbsent(hash, new Want(entryId, blocks));
            }
            return false;
        }
        g.flush();
        int col = cell % GRID, row = cell / GRID;
        float u0 = (col * CELL + PAD) / (float) SIZE, u1 = ((col + 1) * CELL - PAD) / (float) SIZE;
        // 离屏目标的纹理原点在左下：格子的上沿对应较大的 v
        float v0 = (row * CELL + PAD) / (float) SIZE, v1 = ((row + 1) * CELL - PAD) / (float) SIZE;
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        Matrix4f m = g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.vertex(m, x, y, 0).uv(u0, v1).endVertex();
        b.vertex(m, x, y + size, 0).uv(u0, v0).endVertex();
        b.vertex(m, x + size, y + size, 0).uv(u1, v0).endVertex();
        b.vertex(m, x + size, y, 0).uv(u1, v1).endVertex();
        BufferUploader.drawWithShader(b.end());
        return true;
    }

    void generateOne() {
        if (wanted.isEmpty()) {
            return;
        }
        if (bakingHash != null) {
            PreviewMesh m = bakingKey != null ? PreviewCache.get(bakingKey) : null;
            if (m != null) {
                renderCell(bakingHash, m);
                resetBaking();
            } else if (baking != null && !baking.dead() && !baking.done) {
                wanted.clear();
                return;
            } else {
                // 取消了、出错没出结果，或者烘好的网格没等到画进格子就被缓存按 60 秒没用淘汰了：放掉，下次重新挑
                resetBaking();
            }
        }
        String pick = null;
        SwTemplate pickTemplate = null;
        for (Map.Entry<String, Want> e : wanted.entrySet()) {
            String hash = e.getKey();
            if (cells.containsKey(hash) || skipped.contains(hash)) {
                continue;
            }
            SwTemplate t = ClientTemplateCache.get().getNow(hash);
            if (t == null) {
                Want w = e.getValue();
                if (fetching == null && w.blocks() >= 0 && w.blocks() <= MAX_BLOCKS && fetched.add(hash)) {
                    fetching = hash;
                    ClientTemplateCache.get().request(w.entryId(), hash).whenComplete((tt, err) -> fetching = null);
                }
                continue;
            }
            if (t.nonAirCount() > MAX_BLOCKS) {
                skipped.add(hash);
                continue;
            }
            pick = hash;
            pickTemplate = t;
            break;
        }
        wanted.clear();
        if (pick == null) {
            return;
        }
        PreviewMesh m = PreviewCache.get(key(pick));
        if (m != null) {
            renderCell(pick, m);
            return;
        }
        SwTemplate t = pickTemplate;
        String hash = pick;
        PreviewCache.Key k = key(hash);
        baking = new PreviewMeshBuilder.Job(() -> new TemplateBlockSource(t), quality(), null, MAX_BLOCKS, true,
                mesh -> {
                    PreviewCache.put(k, mesh);
                    if (mesh.detail() == PreviewMesh.Detail.BOX) {
                        skipped.add(hash);
                    }
                });
        bakingHash = hash;
        bakingKey = k;
        PreviewMeshBuilder.submit(baking);
    }

    private void resetBaking() {
        bakingHash = null;
        bakingKey = null;
        baking = null;
    }

    private static PreviewCache.Key key(String hash) {
        return new PreviewCache.Key(hash, quality().name(), "");
    }

    private static SwClientConfig.PreviewQuality quality() {
        try {
            return SwClientConfig.PREVIEW_QUALITY.get();
        } catch (RuntimeException e) {
            return SwClientConfig.PreviewQuality.HIGH;
        }
    }

    private void renderCell(String hash, PreviewMesh mesh) {
        if (mesh.closed() || mesh.detail() == PreviewMesh.Detail.BOX) {
            skipped.add(hash);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (target == null) {
            target = new TextureTarget(SIZE, SIZE, true, Minecraft.ON_OSX);
            target.setClearColor(0f, 0f, 0f, 0f);
        }
        int cell = allocate(hash);
        int col = cell % GRID, row = cell / GRID;
        int x = col * CELL + PAD, y = row * CELL + PAD, s = CELL - 2 * PAD;

        RenderSystem.disableScissor();
        target.bindWrite(false);
        RenderSystem.viewport(x, y, s, s);
        RenderSystem.enableScissor(x, y, s, s);
        RenderSystem.clearColor(0f, 0f, 0f, 0f);
        RenderSystem.clear(GlConst.GL_COLOR_BUFFER_BIT | GlConst.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

        PreviewCamera cam = new PreviewCamera();
        cam.setSize(mesh.sizeX(), mesh.sizeY(), mesh.sizeZ());
        cam.setOrtho(true);
        cam.rotate((YAW - PreviewCamera.DEFAULT_YAW) / PreviewCamera.DEG_PER_PX,
                (PITCH - PreviewCamera.DEFAULT_PITCH) / PreviewCamera.DEG_PER_PX, 0);
        Matrix4f view = cam.view(0);
        Matrix4f proj = cam.projection(1f, 0);
        PreviewRenderer.drawMesh(mesh, view, proj, new PreviewRenderer.Options(1e9f, Integer.MAX_VALUE, true, false),
                0);

        RenderSystem.disableScissor();
        mc.getMainRenderTarget().bindWrite(true);
        RenderSystem.viewport(0, 0, mc.getWindow().getWidth(), mc.getWindow().getHeight());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        cells.put(hash, cell);
    }

    private int allocate(String hash) {
        Integer existing = cells.get(hash);
        if (existing != null) {
            return existing;
        }
        if (cells.size() < CAPACITY) {
            Set<Integer> used = new LinkedHashSet<>(cells.values());
            for (int i = 0; i < CAPACITY; i++) {
                if (!used.contains(i)) {
                    return i;
                }
            }
        }
        var it = cells.entrySet().iterator();
        int freed = it.next().getValue();
        it.remove();
        return freed;
    }

    // 资源重载后图集重拼、UV 变了，所以要清空所有格子
    void clear() {
        cells.clear();
        wanted.clear();
        skipped.clear();
        fetched.clear();
        if (baking != null) {
            baking.cancel();
        }
        resetBaking();
    }

    boolean has(String hash) {
        return cells.containsKey(hash);
    }
}
