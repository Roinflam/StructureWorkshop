package pers.roinflam.structworkshop.client.preview;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Vector3f;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 后台烘焙（设计 10.6「烘焙」）：照抄 ChunkRenderDispatcher...RebuildTask.compile，在 Util.backgroundExecutor() 上跑，
 * 全局同时只跑一个（{@link BufferPool} 只有一套），新请求排队；被取消的（控件换了来源、关了）在下一个 4096 格检查点停下。
 *
 * <p>挑档：非空方块 ≤ preview.maxBlocks 且四边形 ≤ 200k 走完整模型；否则体积 ≤ 64M 走简化体素；再不行或出错只画外框。
 * 画质 LOW 直接走简化；MEDIUM 不做 AO；HIGH 的 AO 跟随客户端「平滑光照」（renderBatched 里自己判断）。
 *
 * <p>只在渲染线程调 {@link #submit} / {@link #pump}；烘焙线程只碰 BufferPool 里的 builder，结果交回渲染线程上传。
 */
final class PreviewMeshBuilder {
    private static final Logger LOGGER = LogUtils.getLogger();

    static final long MAX_QUADS = 200_000;
    static final long LOD_MAX_VOLUME = 64L << 20;
    static final long LOD_MAX_QUADS = 1_500_000;

    /** 一次烘焙请求。cancel 后烘焙线程在下一个检查点停下，回调不会再被调用。 */
    static final class Job {
        final Supplier<BlockSource> source;
        final SwClientConfig.PreviewQuality quality;
        @Nullable
        final Biome biome;
        final long maxBlocks;
        final boolean lowPriority;
        final Consumer<PreviewMesh> onDone;
        final int generation;
        volatile boolean cancelled;
        volatile float progress;
        volatile boolean started;
        /** 跑完了（不管有没有结果、有没有被丢弃）；onDone 只在有结果时调。 */
        volatile boolean done;

        Job(Supplier<BlockSource> source, SwClientConfig.PreviewQuality quality, @Nullable Biome biome,
            long maxBlocks, boolean lowPriority, Consumer<PreviewMesh> onDone) {
            this.source = source;
            this.quality = quality;
            this.biome = biome;
            this.maxBlocks = maxBlocks;
            this.lowPriority = lowPriority;
            this.onDone = onDone;
            this.generation = PreviewCache.generation();
        }

        void cancel() {
            cancelled = true;
        }

        boolean dead() {
            return cancelled || generation != PreviewCache.generation();
        }
    }

    /** 烘焙线程算出来、等渲染线程上传的东西。 */
    private record Baked(PreviewMesh.Detail detail, int sx, int sy, int sz,
                         Map<RenderType, BufferBuilder.RenderedBuffer> layers,
                         @Nullable BufferBuilder.RenderedBuffer lod, int lodK, long quads, int translucentQuads,
                         @Nullable BufferBuilder.SortState sortState, @Nullable Vector3f sortEye,
                         List<AnimatedBlocks.Entry> animated, List<AnimatedBlocks.Entry> blockEntities,
                         @Nullable BlockGrid grid, PreviewStats stats, Set<TextureAtlasSprite> sprites,
                         @Nullable String failure) {
    }

    private static final Deque<Job> QUEUE = new ArrayDeque<>();
    @Nullable
    private static Job running;

    private PreviewMeshBuilder() {
    }

    /** 渲染线程：排队。低优先级（缩略图）排在最后。 */
    static void submit(Job job) {
        if (job.lowPriority) {
            QUEUE.addLast(job);
        } else {
            // 界面上正在看的那个优先：插到所有低优先级前面
            Deque<Job> low = new ArrayDeque<>();
            while (!QUEUE.isEmpty() && QUEUE.peekLast().lowPriority) {
                low.addFirst(QUEUE.pollLast());
            }
            QUEUE.addLast(job);
            QUEUE.addAll(low);
        }
        pump();
    }

    /** 渲染线程：池空着就开下一个活。每帧调一次。 */
    static void pump() {
        if (running != null) {
            return;
        }
        Iterator<Job> it = QUEUE.iterator();
        while (it.hasNext()) {
            Job j = it.next();
            if (j.dead()) {
                it.remove();
            }
        }
        if (QUEUE.isEmpty() || !BufferPool.tryAcquire()) {
            return;
        }
        Job job = QUEUE.pollFirst();
        running = job;
        job.started = true;
        Util.backgroundExecutor().execute(() -> {
            Baked baked = null;
            try {
                baked = bake(job);
            } catch (BlockGrid.Cancelled e) {
                baked = null;
            } catch (Throwable t) {
                LOGGER.warn("structure preview bake failed", t);
                baked = null;
                // 出错时只画外框，界面上照样有尺寸
                try {
                    BlockSource s = job.source.get();
                    baked = new Baked(PreviewMesh.Detail.BOX, s.sizeX(), s.sizeY(), s.sizeZ(), Map.of(), null, 0, 0,
                            0, null, null, List.of(), List.of(), null, emptyStats(s), Set.of(), t.toString());
                } catch (Throwable ignored) {
                    // 连来源都拿不到，就当取消
                }
            }
            Baked result = baked;
            Minecraft.getInstance().execute(() -> finish(job, result));
        });
    }

    /** 当前排队 + 正在跑的数目（调试用）。 */
    static int pending() {
        return QUEUE.size() + (running != null ? 1 : 0);
    }

    /** 资源重载、登出：排队的全扔掉，正在跑的标记取消（它完成后结果会被丢弃）。 */
    static void cancelAll() {
        QUEUE.forEach(Job::cancel);
        QUEUE.clear();
        if (running != null) {
            running.cancel();
        }
    }

    private static void finish(Job job, @Nullable Baked baked) {
        try {
            if (baked == null || job.dead()) {
                if (baked != null) {
                    releaseAll(baked);
                }
                return;
            }
            PreviewMesh mesh = upload(baked, job.generation);
            PreviewCache.track(mesh);
            job.onDone.accept(mesh);
        } finally {
            job.done = true;
            BufferPool.release();
            if (running == job) {
                running = null;
            }
            pump();
        }
    }

    private static void releaseAll(Baked b) {
        b.layers().values().forEach(BufferBuilder.RenderedBuffer::release);
        if (b.lod() != null) {
            b.lod().release();
        }
    }

    private static PreviewMesh upload(Baked b, int generation) {
        Map<RenderType, VertexBuffer> vbs = new IdentityHashMap<>();
        for (Map.Entry<RenderType, BufferBuilder.RenderedBuffer> e : b.layers().entrySet()) {
            VertexBuffer vb = new VertexBuffer(VertexBuffer.Usage.STATIC);
            vb.bind();
            vb.upload(e.getValue());
            vbs.put(e.getKey(), vb);
        }
        VertexBuffer lod = null;
        if (b.lod() != null) {
            lod = new VertexBuffer(VertexBuffer.Usage.STATIC);
            lod.bind();
            lod.upload(b.lod());
        }
        VertexBuffer.unbind();
        return new PreviewMesh(b.detail(), b.sx(), b.sy(), b.sz(), vbs, lod, b.lodK(), b.quads(),
                b.translucentQuads(), b.sortState(), b.sortEye(), b.animated(), b.blockEntities(), b.grid(),
                b.stats(), b.sprites(), b.failure(), generation);
    }

    // ---- 烘焙线程 ----

    private static Baked bake(Job job) {
        BlockSource src = job.source.get();
        int sx = src.sizeX(), sy = src.sizeY(), sz = src.sizeZ();
        boolean lowQuality = job.quality == SwClientConfig.PreviewQuality.LOW;
        if (!lowQuality && src.nonEmptyEstimate() <= job.maxBlocks) {
            BlockGrid grid = BlockGrid.build(src, job.maxBlocks, () -> job.dead(), p -> job.progress = 0.3f * p);
            if (grid != null) {
                Baked full = bakeFull(job, src, grid);
                if (full != null) {
                    return full;
                }
            }
        }
        if (src.volume() <= LOD_MAX_VOLUME) {
            return bakeLod(job, src);
        }
        return new Baked(PreviewMesh.Detail.BOX, sx, sy, sz, Map.of(), null, 0, 0, 0, null, null, List.of(),
                List.of(), null, BlockGrid.countOnly(src, () -> job.dead()), Set.of(), null);
    }

    /** 完整模型；四边形超预算返回 null（调用方改走简化）。 */
    @Nullable
    private static Baked bakeFull(Job job, BlockSource src, BlockGrid grid) {
        Minecraft mc = Minecraft.getInstance();
        BlockRenderDispatcher brd = mc.getBlockRenderer();
        ClientPlatform client = ClientPlatform.get();
        PreviewBlockGetter getter = new PreviewBlockGetter(grid, job.biome);
        boolean ao = job.quality == SwClientConfig.PreviewQuality.HIGH;
        List<RenderType> layerList = BufferPool.layers();
        Map<RenderType, BufferBuilder> builders = new IdentityHashMap<>();
        for (RenderType rt : layerList) {
            BufferBuilder b = BufferPool.layer(rt);
            if (b.building()) {
                // 上一次烘焙中途出了意外没收尾，丢掉重来
                b.end().release();
            }
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            builders.put(rt, b);
        }
        OffsetConsumer consumer = new OffsetConsumer();
        consumer.budget(MAX_QUADS);
        Function<RenderType, VertexConsumer> toLayer = rt -> consumer
                .target(builders.get(layerOrCutout(rt, builders))).offset(0, 0, 0);
        PoseStack pose = new PoseStack();
        RandomSource rand = RandomSource.create();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        List<AnimatedBlocks.Entry> animated = new ArrayList<>();
        List<AnimatedBlocks.Entry> blockEntities = new ArrayList<>();
        Set<BlockState> distinct = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean ok = false;
        int[] filled = grid.filled();
        ModelBlockRenderer.enableCaching();
        try {
            for (int i = 0; i < filled.length; i++) {
                if ((i & 4095) == 0) {
                    if (job.dead()) {
                        throw new BlockGrid.Cancelled();
                    }
                    job.progress = 0.3f + 0.7f * i / Math.max(1, filled.length);
                }
                int lin = filled[i];
                int x = grid.xOf(lin), y = grid.yOf(lin), z = grid.zOf(lin);
                BlockState state = grid.getLinear(lin);
                pos.set(x, y, z);
                distinct.add(state);
                FluidState fluid = state.getFluidState();
                if (!fluid.isEmpty()) {
                    RenderType rt = layerOrCutout(ItemBlockRenderTypes.getRenderLayer(fluid), builders);
                    // 液体按 pos & 15 写顶点，把区块内偏移以外的那截补回去
                    consumer.target(builders.get(rt)).offset(x - (x & 15), y - (y & 15), z - (z & 15));
                    brd.renderLiquid(pos, getter, consumer, state, fluid);
                }
                RenderShape shape = state.getRenderShape();
                // 旗帜和头颅的渲染形状是 INVISIBLE（只靠方块实体渲染器画），只认 ENTITYBLOCK_ANIMATED 会把它们漏掉
                if (shape == RenderShape.ENTITYBLOCK_ANIMATED || AnimatedBlocks.handledSeparately(state)) {
                    animated.add(new AnimatedBlocks.Entry(pos.immutable(), state, src.blockEntityAt(x, y, z)));
                } else if (shape == RenderShape.MODEL) {
                    BakedModel model = brd.getBlockModel(state);
                    pose.pushPose();
                    pose.translate(x, y, z);
                    client.tesselateBlock(state, pos, getter, model, pose, rand, ao, toLayer);
                    pose.popPose();
                }
                if (state.hasBlockEntity() && !AnimatedBlocks.handledSeparately(state)) {
                    var nbt = src.blockEntityAt(x, y, z);
                    if (nbt != null && blockEntities.size() < AnimatedBlocks.MAX_BLOCK_ENTITIES) {
                        blockEntities.add(new AnimatedBlocks.Entry(pos.immutable(), state, nbt));
                    }
                }
            }
            ok = true;
        } catch (OffsetConsumer.BudgetExceeded e) {
            ok = false;
        } finally {
            ModelBlockRenderer.clearCache();
            if (!ok) {
                for (BufferBuilder b : builders.values()) {
                    if (b.building()) {
                        b.end().release();
                    }
                }
            }
        }
        if (!ok) {
            return null;
        }

        // 半透明层按默认视角先排一次，记下排序状态，之后由渲染线程按相机重排
        BufferBuilder.SortState sortState = null;
        Vector3f eye = null;
        int translucentQuads = 0;
        BufferBuilder tb = builders.get(RenderType.translucent());
        if (tb != null && !tb.isCurrentBatchEmpty()) {
            PreviewCamera cam = new PreviewCamera();
            cam.setSize(grid.sizeX(), grid.sizeY(), grid.sizeZ());
            eye = PreviewCamera.eye(cam.view(0));
            tb.setQuadSorting(PreviewMesh.sortingFor(eye, null));
            sortState = tb.getSortState();
        }
        Map<RenderType, BufferBuilder.RenderedBuffer> out = new IdentityHashMap<>();
        for (RenderType rt : layerList) {
            BufferBuilder.RenderedBuffer rb = builders.get(rt).endOrDiscardIfEmpty();
            if (rb != null) {
                out.put(rt, rb);
                if (rt == RenderType.translucent()) {
                    translucentQuads = rb.drawState().vertexCount() / 4;
                }
            }
        }
        if (translucentQuads == 0) {
            sortState = null;
        }
        Set<TextureAtlasSprite> sprites = ClientPlatform.get().sodiumPresent() ? collectSprites(brd, distinct, getter)
                : Set.of();
        return new Baked(PreviewMesh.Detail.FULL, grid.sizeX(), grid.sizeY(), grid.sizeZ(), out, null, 0,
                consumer.quads(), translucentQuads, sortState, eye, List.copyOf(animated), List.copyOf(blockEntities),
                grid, grid.stats(), sprites, null);
    }

    /** 模型给出的层不在五个区块层里（个别模组）时并进 cutout。 */
    private static RenderType layerOrCutout(RenderType rt, Map<RenderType, BufferBuilder> builders) {
        return builders.containsKey(rt) ? rt : RenderType.cutout();
    }

    private static Baked bakeLod(Job job, BlockSource src) {
        int sx = src.sizeX(), sy = src.sizeY(), sz = src.sizeZ();
        int k = Math.max(2, LodBuilder.pickK(src.nonEmptyEstimate()));
        BufferBuilder b = BufferPool.lod();
        while (true) {
            if (b.building()) {
                b.end().release();
            }
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            LodBuilder.QuadSink sink = (v, argb) -> {
                int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, bl = argb & 0xFF;
                for (int i = 0; i < 4; i++) {
                    b.vertex(v[i * 3], v[i * 3 + 1], v[i * 3 + 2]).color(r, g, bl, 255).endVertex();
                }
            };
            long quads;
            try {
                quads = LodBuilder.build(src, k, sink, LOD_MAX_QUADS, () -> job.dead(),
                        p -> job.progress = 0.1f + 0.9f * p);
            } catch (RuntimeException e) {
                b.end().release();
                throw e;
            }
            if (quads < 0 && k < 32) {
                k *= 2;
                continue;
            }
            if (quads < 0) {
                b.end().release();
                return new Baked(PreviewMesh.Detail.BOX, sx, sy, sz, Map.of(), null, 0, 0, 0, null, null, List.of(),
                        List.of(), null, emptyStats(src), Set.of(), "too many simplified faces");
            }
            // 计数在结束缓冲之前做：计数时被取消抛出来，已经结束出来的结果就没人释放了
            PreviewStats stats;
            try {
                stats = src instanceof TemplateBlockSource t ? templateStats(t)
                        : BlockGrid.countOnly(src, () -> job.dead());
            } catch (RuntimeException e) {
                b.end().release();
                throw e;
            }
            BufferBuilder.RenderedBuffer rb = b.endOrDiscardIfEmpty();
            if (rb == null) {
                return new Baked(PreviewMesh.Detail.BOX, sx, sy, sz, Map.of(), null, 0, 0, 0, null, null, List.of(),
                        List.of(), null, stats, Set.of(), null);
            }
            return new Baked(PreviewMesh.Detail.LOD, sx, sy, sz, Map.of(), rb, k, quads, 0, null, null, List.of(),
                    List.of(), null, stats, Set.of(), null);
        }
    }

    /** 模板自带计数，简化档不用再扫一遍。 */
    static PreviewStats templateStats(TemplateBlockSource t) {
        var tpl = t.template();
        return new PreviewStats(tpl.nonAirCount(), tpl.blockEntities().size(), 0, 0, 0, tpl.entities().size(),
                t.missingKinds(), false);
    }

    static PreviewStats emptyStats(BlockSource s) {
        return new PreviewStats(0, 0, 0, 0, 0, s.entityCount(), s.missingKinds(), s.partiallyUnloaded());
    }

    /** 装了 Embeddium 时收集网格里用到的精灵，每帧标记成「可见」，不然「只动画可见贴图」开着时水、岩浆、火不动。 */
    private static Set<TextureAtlasSprite> collectSprites(BlockRenderDispatcher brd, Set<BlockState> states,
                                                          PreviewBlockGetter getter) {
        Set<TextureAtlasSprite> out = Collections.newSetFromMap(new IdentityHashMap<>());
        ClientPlatform client = ClientPlatform.get();
        RandomSource rand = RandomSource.create(42);
        for (BlockState s : states) {
            try {
                if (!s.getFluidState().isEmpty()) {
                    Collections.addAll(out, client.fluidSprites(getter, BlockPos.ZERO, s.getFluidState()));
                }
                if (s.getRenderShape() != RenderShape.MODEL) {
                    continue;
                }
                BakedModel model = brd.getBlockModel(s);
                for (Direction d : Direction.values()) {
                    for (BakedQuad q : client.modelQuads(model, s, d, rand)) {
                        out.add(q.getSprite());
                    }
                }
                for (BakedQuad q : client.modelQuads(model, s, null, rand)) {
                    out.add(q.getSprite());
                }
            } catch (RuntimeException e) {
                // 个别模型在没有世界时取不出面，跳过
            }
        }
        out.remove(null);
        return out;
    }
}
