package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.service.WorldgenService;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

/**
 * 世界生成服务的实现：起点判定、放置，以及试放、撤销、定位、估算、排查这些主线程入口。
 * <p>
 * 生成线程上的三个入口（isPlacementChunk / findGenerationPoint / postProcess）只读不可变快照和线程内缓存，
 * 不加锁；其余入口都在服务端主线程上调，返回的 future 也在主线程完成。
 */
public final class WorldgenServiceImpl implements WorldgenService {
    public static final WorldgenServiceImpl INSTANCE = new WorldgenServiceImpl();
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ThreadLocal<DecisionCache> DECISIONS = ThreadLocal.withInitial(DecisionCache::new);
    /** 开服时 spacing.rings 开着就记下当时的全局倍率，本次运行环形只认这份；关着是 null。 */
    @Nullable
    private static volatile OverridesSnapshot.Global ringsGlobal;

    @Nullable
    private volatile MinecraftServer server;
    @Nullable
    private volatile FixedResolver fixed;
    @Nullable
    private volatile UndoStore undo;
    /** 本模组的 AboutToStart 处理器跑过了没有；没跑之前库变更只记下快照，等它统一建。 */
    private volatile boolean started;
    @Nullable
    private volatile LibrarySnapshot latestLibrary;
    private final AtomicBoolean warnedNotReady = new AtomicBoolean();
    private final AtomicLong notReadyAsks = new AtomicLong();
    private final Set<String> missingWarned = ConcurrentHashMap.newKeySet();
    private final AtomicLong missingTemplates = new AtomicLong();
    private final AtomicBoolean overridesHooked = new AtomicBoolean();

    private WorldgenServiceImpl() {
    }

    @Nullable
    public static OverridesSnapshot.Global ringsGlobal() {
        return ringsGlobal;
    }

    /** 改动表换了快照（主线程）：全局倍率或 spacing.own 变了才重建，单个结构集的改动和这里无关。 */
    public void onOverridesChanged(OverridesSnapshot snap) {
        if (!started) {
            return;
        }
        GenSnapshot cur = GenSnapshot.current();
        OverridesSnapshot.Global g = snap.global();
        if (Float.compare(g.scale(), cur.scale()) != 0 || g.own() != cur.own()) {
            rebuild();
        }
    }

    @Nullable
    public FixedResolver fixedResolver() {
        return fixed;
    }

    @Nullable
    public MinecraftServer server() {
        return server;
    }

    @Nullable
    public UndoStore undoStore() {
        return undo;
    }

    /** 生成用的结构库快照：和建生成快照用的是同一份。 */
    LibrarySnapshot library() {
        LibrarySnapshot lib = latestLibrary;
        return lib != null ? lib : SwServices.library().snapshot();
    }

    /** 放置时找不到模板的次数（排查用）。 */
    public long missingTemplates() {
        return missingTemplates.get();
    }

    /** 快照没就绪时被问到的次数（测试看开服时机用）。 */
    public long notReadyAsks() {
        return notReadyAsks.get();
    }

    /**
     * 「重新选址」（RELOCATE_FIXED、/sw relocate）：清掉这个条目在本世界解出来的固定 / 环形点，下次问到时按当前参数重算。
     * 已经生成过的那一个不会消失，可能多出一个（调用方先确认）。主线程调。
     */
    @Override
    public void relocateFixed(String id) {
        FixedResolver f = fixed;
        if (f != null) {
            f.relocate(id);
            // 换个快照版本号，各线程里按版本缓存的旧候选就都作废了
            rebuild();
        }
    }

    /** 这个条目有没有按旧参数（别的 revision）选好的固定点（列表挂黄点「固定点是按旧参数选的址」）。 */
    @Override
    public boolean fixedStale(String id, int revision) {
        FixedResolver f = fixed;
        return f != null && f.staleFor(id, revision);
    }

    /**
     * 这个世界可能出现的结构集换过了：按新列表重新登记。各处的线程内缓存都拿 LevelInfo 的身份当键，
     * 换了对象旧候选就都作废了。
     */
    @Override
    public void refreshLevel(ServerLevel level) {
        LevelRegistry.register(LevelInfo.of(level, fixed));
    }

    @Override
    public void configReloaded() {
        if (started) {
            rebuild();
        }
    }

    // ------------------------------------------------------------------
    // 生命周期（都在主线程）
    // ------------------------------------------------------------------

    /**
     * ServerAboutToStartEvent（NORMAL，晚于结构库的 HIGH）：读回 fixed.json，建第一份生成快照。
     * 出生区域在 loadLevel 里就开始生成，所以必须在这里建好，等到 Starting / Started 就晚了。
     */
    public void onAboutToStart(MinecraftServer s) {
        this.server = s;
        Path root = s.getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID);
        this.fixed = new FixedResolver(root.resolve("fixed.json"));
        this.undo = new UndoStore(root.resolve("undo"));
        this.undo.dropStaleClaims();
        this.missingWarned.clear();
        this.warnedNotReady.set(false);
        LevelRegistry.clear();
        LevelRegistry.installSweep();
        SubstituteResolver.clear();
        if (overridesHooked.compareAndSet(false, true)) {
            SwServices.overrides().addListener(this::onOverridesChanged);
        }
        // overrides.json 得在这之前读好，不然这一轮运行环形按没开算
        ringsGlobal = SwServices.overrides().ringsScaled() ? SwServices.overrides().snapshot().global() : null;
        this.started = true;
        rebuild();
    }

    /** 结构库变更（主线程）。开服那一次本模组的处理器还没跑，只记下快照。 */
    public void onLibraryChanged(LibrarySnapshot snapshot) {
        this.latestLibrary = snapshot;
        if (started && server != null) {
            rebuild();
        }
    }

    /** 按当前库快照和注册表重建生成快照。 */
    public void rebuild() {
        MinecraftServer s = server;
        if (s == null) {
            return;
        }
        LibrarySnapshot lib = latestLibrary != null ? latestLibrary : SwServices.library().snapshot();
        GenSnapshot snap = GenSnapshotBuilder.forServer(s, lib.usable());
        GenSnapshot.set(snap);
        for (String w : snap.warnings()) {
            LOGGER.warn("structworkshop: {}", w);
        }
        LOGGER.debug("structworkshop: generation snapshot {} built, {} entries", snap.version(), snap.byId().size());
    }

    public void onLevelLoad(ServerLevel level) {
        LevelRegistry.register(LevelInfo.of(level, fixed));
        GenSnapshot snap = GenSnapshot.current();
        // 运行中新加的维度（动态维度）不在开服时的维度表里，补建一次
        if (started && snap.ready() && snap.dim(level.dimension()) == null) {
            rebuild();
        }
    }

    public void onLevelUnload(ServerLevel level) {
        LevelRegistry.unregister(level.getChunkSource().getGeneratorState(), level.getChunkSource().randomState());
    }

    /** 数据包 /reload：标签可能变了，按服务端注册表重新展开群系条件。 */
    public void onTagsUpdated() {
        if (started) {
            rebuild();
        }
    }

    public void onStopping() {
        PlaceJob.cancelAll();
    }

    /** 清掉当前线程的判定缓存（见 {@link WgExecutors}）。 */
    static void dropThreadCache() {
        DECISIONS.remove();
    }

    /** ServerStoppedEvent：清空。单人连开两个世界时，上一个世界的 Holder 留着就全部对不上。 */
    public void onStopped() {
        PlaceJob.cancelAll();
        FixedResolver f = fixed;
        if (f != null) {
            f.saveNow();
        }
        // 关服时取消的试放会把撤销快照排进 io 线程，等它落盘
        WgExecutors.drainIo(10_000L);
        GenSnapshot.set(GenSnapshot.EMPTY);
        LevelRegistry.clear();
        SubstituteResolver.clear();
        fixed = null;
        undo = null;
        server = null;
        started = false;
        latestLibrary = null;
        ringsGlobal = null;
    }

    // ------------------------------------------------------------------
    // 生成线程
    // ------------------------------------------------------------------

    @Override
    public boolean isPlacementChunk(ChunkGeneratorStructureState state, int chunkX, int chunkZ) {
        GenSnapshot snap = GenSnapshot.current();
        if (!snap.ready()) {
            notReadyAsks.incrementAndGet();
            if (warnedNotReady.compareAndSet(false, true)) {
                LOGGER.warn("structworkshop: generation snapshot is not ready yet, chunk [{}, {}] gets no structure",
                        chunkX, chunkZ);
            }
            return false;
        }
        LevelInfo li = LevelRegistry.forState(state);
        if (li == null) {
            return false;
        }
        return !CandidateResolver.candidates(li, snap, chunkX, chunkZ).isEmpty()
                || RelayResolver.any(li, snap, chunkX, chunkZ);
    }

    @Override
    public Optional<Structure.GenerationStub> findGenerationPoint(WorkshopStage stage, Structure.GenerationContext ctx) {
        GenSnapshot snap = GenSnapshot.current();
        if (!snap.ready()) {
            return Optional.empty();
        }
        LevelInfo li = LevelRegistry.forRandomState(ctx.randomState());
        if (li == null) {
            return Optional.empty();
        }
        ChunkPos cp = ctx.chunkPos();
        List<RelayResolver.Slice> slices = slices(li, snap, cp.x, cp.z, ctx.chunkGenerator(), ctx.randomState(),
                ctx.heightAccessor());
        // 一个区块只能有一个承载结构的起点：有 late 的块就都放进 late，普通结构晚一步放不影响结果，反过来树会长进去
        if (slices.isEmpty() || RelayResolver.hostStage(slices) != stage) {
            return Optional.empty();
        }
        return Optional.of(new Structure.GenerationStub(slices.get(0).pos(), builder -> {
            // 这个回调只在真正生成起点时才跑（locate 一类的调用不会），在这里才把模板钉进世界缓存
            MinecraftServer s = server(li);
            for (RelayResolver.Slice slice : slices) {
                PieceData data = slice.decision().pieceData();
                if (s != null) {
                    SwServices.library().pinTemplate(s, data.hash());
                }
                if (WgSettings.logPlacements()) {
                    LOGGER.info("structworkshop: start {} at chunk [{}, {}] in {}, origin {}, {} {}, box {}", data.sid(),
                            cp.x, cp.z, li.dim().location(), data.origin(), data.rotation(), data.mirror(),
                            slice.box());
                }
                builder.addPiece(PlatformWorldgen.get().newPiece(data, slice.box()));
            }
        }));
    }

    /** 这个区块上要放的块：本区块自己的判定结果，加上路过这里的大结构的接力块。线程内缓存，两个承载结构各问一次。 */
    private List<RelayResolver.Slice> slices(LevelInfo li, GenSnapshot snap, int cx, int cz, ChunkGenerator gen,
                                             RandomState rs, LevelHeightAccessor heights) {
        SliceCache cache = SLICES.get();
        if (cache.li == li && cache.version == snap.version() && cache.cx == cx && cache.cz == cz
                && cache.value != null) {
            return cache.value;
        }
        List<RelayResolver.Slice> out = new java.util.ArrayList<>(1);
        Decision own = decide(li, snap, cx, cz, gen, rs, heights);
        if (own != null) {
            out.add(RelayResolver.slice(own, cx, cz));
        }
        for (CandidateResolver.Cand c : RelayResolver.near(li, snap, cx, cz, true)) {
            // 起点区块上的判定是纯计算，在这里重算一遍和起点那边的结论一样，每一块都落在同一个位置上
            Decision d = decide(li, snap, c.cx(), c.cz(), gen, rs, heights);
            if (d != null && d.entry() == c.entry()) {
                RelayResolver.Slice slice = RelayResolver.slice(d, cx, cz);
                if (slice != null) {
                    out.add(slice);
                }
            }
        }
        cache.li = li;
        cache.version = snap.version();
        cache.cx = cx;
        cache.cz = cz;
        cache.value = out;
        return out;
    }

    private static final ThreadLocal<SliceCache> SLICES = ThreadLocal.withInitial(SliceCache::new);

    private static final class SliceCache {
        LevelInfo li;
        long version;
        int cx;
        int cz;
        List<RelayResolver.Slice> value;
    }

    /**
     * 本区块最终放哪个：按排序逐个跑地形判定，第一个通过的就是。线程内缓存，两个承载结构紧挨着各问一次，只算一遍。
     */
    @Nullable
    public Decision decide(LevelInfo li, GenSnapshot snap, int cx, int cz, ChunkGenerator gen, RandomState rs,
                           LevelHeightAccessor heights) {
        DecisionCache cache = DECISIONS.get();
        if (cache.li == li && cache.version == snap.version() && cache.cx == cx && cache.cz == cz && cache.valid) {
            return cache.decision;
        }
        Decision out = null;
        List<CandidateResolver.Cand> cands = CandidateResolver.candidates(li, snap, cx, cz);
        if (!cands.isEmpty()) {
            GenSnapshot.DimIndex dim = snap.dim(li.dim());
            NoiseTerrainSampler ts = new NoiseTerrainSampler(gen, rs, heights);
            for (CandidateResolver.Cand c : cands) {
                Evaluator.Result r = Evaluator.evaluate(c.entry(), li.seed(), dim.info(), ts, cx, cz, null, null, null,
                        false);
                if (r.passed()) {
                    out = r.decision;
                    break;
                }
            }
        }
        cache.li = li;
        cache.version = snap.version();
        cache.cx = cx;
        cache.cz = cz;
        cache.decision = out;
        cache.valid = true;
        return out;
    }

    @Override
    public void postProcess(WorkshopPiece piece, WorldGenLevel level, StructureManager structureManager,
                            ChunkGenerator generator, RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos,
                            BlockPos pivot) {
        PieceData d = piece.data();
        if (!d.valid()) {
            return;
        }
        MinecraftServer s = level.getServer();
        if (s != null && SwServices.library().isRevoked(s, d.hash(), d.sid())) {
            return;
        }
        SwTemplate t = SwServices.library().resolveTemplate(d.hash(), d.sid(), s);
        if (t == null) {
            missingTemplates.incrementAndGet();
            if (missingWarned.add(d.hash())) {
                LOGGER.warn("structworkshop: template {} ({}) is missing, its pieces are skipped", d.hash(), d.sid());
            }
            return;
        }
        try {
            Placer.place(t, d, level, chunkBox, Placer.FLAGS_WORLDGEN, null, null, Placer.decorated(level));
        } catch (RuntimeException e) {
            // 放置出错只丢这一块，不把整个区块生成带崩
            LOGGER.error("structworkshop: placing {} in chunk {} failed", d.sid(), chunkPos, e);
        }
    }

    @Nullable
    private MinecraftServer server(LevelInfo li) {
        if (li.level() != null) {
            return li.level().getServer();
        }
        MinecraftServer s = server;
        return s != null ? s : SwServer.get();
    }

    // ------------------------------------------------------------------
    // 试放 / 撤销（主线程）
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<PlaceOutcome> place(ServerLevel level, @Nullable ServerPlayer actor, StructureEntry entry,
                                                 BlockPos target, @Nullable Rotation rotation,
                                                 @Nullable Mirror mirror, PlaceMode mode, boolean confirmNoUndo) {
        try {
            return doPlace(level, actor, entry, target, rotation, mirror, mode, confirmNoUndo);
        } catch (RuntimeException e) {
            LOGGER.error("structworkshop: test placement of {} failed", entry.id(), e);
            return done(PlaceStatus.ERROR, List.of(), null, false);
        }
    }

    private CompletableFuture<PlaceOutcome> doPlace(ServerLevel level, @Nullable ServerPlayer actor,
                                                    StructureEntry entry, BlockPos target, @Nullable Rotation rotIn,
                                                    @Nullable Mirror mirIn, PlaceMode mode, boolean confirmNoUndo) {
        if (actor != null && PlaceJob.busy(actor.getUUID())) {
            return done(PlaceStatus.BUSY, List.of(), null, false);
        }
        int maxDist = WgSettings.maxTestDistance();
        if (actor != null && (actor.level() != level
                || actor.position().distanceToSqr(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5)
                > (double) maxDist * maxDist)) {
            return done(PlaceStatus.TOO_FAR, List.of(new CheckLine(RejectReason.UNLOADED, false,
                    Component.translatable("structworkshop.wg.detail.too_far", String.valueOf(maxDist)))), null, false);
        }
        if (entry.template().hash().isEmpty()) {
            return done(PlaceStatus.NOT_FOUND, List.of(templateMissing()), null, false);
        }
        GenEntry g = GenSnapshotBuilder.compile(entry, level.registryAccess(), new ArrayList<>());
        List<CheckLine> lines = new ArrayList<>();
        long seed = level.getSeed();
        int cx = target.getX() >> 4;
        int cz = target.getZ() >> 4;
        PieceData pd;
        if (mode == PlaceMode.RAW) {
            Rotation rot = rotIn != null ? rotIn : Rotation.NONE;
            Mirror mir = mirIn != null ? mirIn : Mirror.NONE;
            StructureEntry.TerrainRules tr = entry.terrain();
            // 原样摆出不补地基、不清头顶，撤销范围也就只有盒子外扩一格
            StructureEntry.TerrainRules bare = new StructureEntry.TerrainRules(tr.adapt(), tr.stage(),
                    new StructureEntry.Foundation(FoundationMode.NONE, tr.foundation().block(), 0),
                    new StructureEntry.Clear(ClearMode.NONE, 0), tr.fit());
            pd = new PieceData(SwIds.PIECE_VERSION, g.id, g.hash, g.size, target, rot, mir, 0L, 0, bare,
                    entry.blocks(), entry.entities(), entry.loot());
        } else if (mode == PlaceMode.FORCE) {
            Rotation rot = rotIn != null ? rotIn : Rotation.NONE;
            Mirror mir = mirIn != null ? mirIn : Mirror.NONE;
            long placementSeed = Mix.mix(seed, cx, cz, g.salt, Mix.C_PLACE);
            pd = new PieceData(SwIds.PIECE_VERSION, g.id, g.hash, g.size, target, rot, mir, placementSeed,
                    entry.groundDelta(), entry.terrain(), entry.blocks(), entry.entities(), entry.loot());
        } else {
            boolean dimOk = GenSnapshotBuilder.allowedIn(entry, level.dimension());
            lines.add(new CheckLine(RejectReason.DIMENSION, dimOk, Component.translatable(
                    "structworkshop.wg.detail.dimension", level.dimension().location().toString())));
            Evaluator.Result res;
            try {
                res = Evaluator.evaluate(g, seed, dimInfo(level), new LiveTerrainSampler(level), cx, cz, target,
                        rotIn, mirIn, true);
            } catch (TerrainSampler.Unloaded u) {
                return done(PlaceStatus.UNLOADED, List.of(unloaded(u.chunkX, u.chunkZ)), null, false);
            }
            lines.addAll(res.lines);
            lines.add(new CheckLine(RejectReason.NO_FLOOR, true,
                    Component.translatable("structworkshop.wg.detail.live_ground")));
            boolean passed = dimOk && res.passed();
            BoundingBox box = res.decision != null ? res.decision.box() : null;
            if (mode == PlaceMode.CHECK) {
                return done(passed ? PlaceStatus.CHECK_PASSED : PlaceStatus.CHECK_FAILED, lines, box, false);
            }
            if (!passed) {
                return done(PlaceStatus.CHECK_FAILED, lines, box, false);
            }
            pd = res.decision.pieceData();
        }
        SwTemplate t = SwServices.library().resolveTemplate(entry.template().hash(), entry.id(), level.getServer());
        if (t == null) {
            lines.add(templateMissing());
            return done(PlaceStatus.NOT_FOUND, lines, pd.box(), false);
        }
        boolean raw = mode == PlaceMode.RAW;
        pd = raw ? new PieceData(pd.version(), pd.sid(), pd.hash(), t.size(), pd.origin(), pd.rotation(),
                pd.mirror(), pd.seed(), pd.groundDelta(), pd.terrain(), pd.blocks(), pd.entities(), pd.loot())
                : forLive(pd, t, lines);
        PlaceJob.Region region = PlaceJob.Region.of(pd, level);
        UndoStore store = undo;
        boolean canUndo = actor != null && store != null && WgSettings.undoPerPlayer() > 0
                && region.volume() <= WgSettings.maxUndoVolume();
        if (actor != null && !canUndo && !confirmNoUndo) {
            return done(PlaceStatus.NEED_CONFIRM_NO_UNDO, lines, pd.box(), false);
        }
        PlaceJob job = PlaceJob.place(level, actor != null ? actor.getUUID() : null, t, pd, region,
                canUndo ? store : null, lines, raw);
        PlaceJob.submit(job);
        if (raw && actor != null) {
            BoundingBox placed = pd.box();
            job.future().thenAccept(o -> {
                if (o.status() == PlaceStatus.PLACED) {
                    selectBox(actor, level, placed);
                }
            });
        }
        return job.future();
    }

    /** 原样摆出之后把选区设成这个盒子，改完直接「用当前选区更新模板」。 */
    private static void selectBox(ServerPlayer player, ServerLevel level, BoundingBox box) {
        Library lib = LibraryModule.current();
        if (lib == null || player.hasDisconnected()) {
            return;
        }
        lib.selections().put(player.getUUID(), new SelectionBox(level.dimension(),
                new BlockPos(box.minX(), box.minY(), box.minZ()), new BlockPos(box.maxX(), box.maxY(), box.maxZ())));
        lib.selections().sync(player);
    }

    /**
     * 试放落在已有地形上，做不出 Beardifier 的融合：融合方式不是 none 又没开地基时，临时按地形材料补地基。
     * 模板实际尺寸以读出来的为准（草稿可能还挂着旧的尺寸信息）。
     */
    private static PieceData forLive(PieceData pd, SwTemplate t, List<CheckLine> lines) {
        StructureEntry.TerrainRules terrain = pd.terrain();
        if (terrain.adapt() != TerrainAdjustment.NONE && terrain.foundation().mode() == FoundationMode.NONE) {
            terrain = new StructureEntry.TerrainRules(terrain.adapt(), terrain.stage(),
                    new StructureEntry.Foundation(FoundationMode.TERRAIN, terrain.foundation().block(),
                            terrain.foundation().maxDepth()), terrain.clear(), terrain.fit());
            lines.add(new CheckLine(RejectReason.NO_FLOOR, true,
                    Component.translatable("structworkshop.wg.detail.live_foundation")));
        }
        return new PieceData(pd.version(), pd.sid(), pd.hash(), t.size(), pd.origin(), pd.rotation(), pd.mirror(),
                pd.seed(), pd.groundDelta(), terrain, pd.blocks(), pd.entities(), pd.loot());
    }

    @Override
    public CompletableFuture<PlaceOutcome> undo(ServerPlayer actor) {
        UndoStore store = undo;
        MinecraftServer s = actor.getServer();
        if (store == null || s == null) {
            return done(PlaceStatus.ERROR, List.of(), null, false);
        }
        UUID who = actor.getUUID();
        if (!PlaceJob.reserve(who)) {
            return done(PlaceStatus.BUSY, List.of(), null, false);
        }
        CompletableFuture<PlaceOutcome> out = new CompletableFuture<>();
        store.claimLatest(who).whenComplete((loaded, err) -> s.execute(() -> {
            boolean submitted = false;
            try {
                if (err != null) {
                    LOGGER.error("structworkshop: reading undo snapshot failed", err);
                    out.complete(new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false));
                    return;
                }
                if (loaded == null) {
                    out.complete(new PlaceOutcome(PlaceStatus.NOT_FOUND, List.of(), null, false));
                    return;
                }
                ServerLevel level = s.getLevel(loaded.record().dim());
                if (level == null) {
                    out.complete(new PlaceOutcome(PlaceStatus.NOT_FOUND, List.of(), null, false));
                    return;
                }
                BoundingBox region = loaded.record().region();
                for (int x = region.minX() >> 4; x <= region.maxX() >> 4; x++) {
                    for (int z = region.minZ() >> 4; z <= region.maxZ() >> 4; z++) {
                        if (level.getChunkSource().getChunkNow(x, z) == null) {
                            out.complete(new PlaceOutcome(PlaceStatus.UNLOADED, List.of(unloaded(x, z)),
                                    loaded.record().placed(), true));
                            return;
                        }
                    }
                }
                PlaceJob job = PlaceJob.restore(level, who, loaded, store);
                PlaceJob.submit(job);
                submitted = true;
                job.future().whenComplete((o, e) -> out.complete(e != null
                        ? new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false) : o));
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: undo failed", e);
                out.complete(new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false));
            } finally {
                // 没交给还原任务的快照一格都没写过，放回去
                if (!submitted && loaded != null) {
                    store.unclaim(who, loaded.record().n());
                }
                PlaceJob.unreserve(who);
            }
        }));
        return out;
    }

    // ------------------------------------------------------------------
    // 定位 / 估算 / 排查
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<List<LocateHit>> locate(ServerLevel level, StructureEntry entry, BlockPos from,
                                                     int radiusBlocks, boolean verify, CancelToken cancel) {
        return Locator.locate(level, entry, from, radiusBlocks, verify, cancel);
    }

    @Override
    public CompletableFuture<EstimateResult> estimate(ServerLevel level, StructureEntry entry, BlockPos center,
                                                      int windowBlocks, Consumer<EstimateResult> progress,
                                                      CancelToken cancel) {
        return Estimator.estimate(level, entry, center, windowBlocks, progress, cancel);
    }

    @Override
    public List<CheckLine> debugChunk(ServerLevel level, ChunkPos chunk) {
        return DebugGen.debugChunk(level, chunk);
    }

    @Override
    public CompletableFuture<List<Component>> debugGenerate(ServerLevel level, StructureEntry entry, BlockPos from,
                                                            int count) {
        return DebugGen.generate(level, entry, from, count);
    }

    // ------------------------------------------------------------------
    // 草稿上下文：定位、估算拿「已存条目 + 未应用补丁」算
    // ------------------------------------------------------------------

    /** 一次定位 / 估算用的上下文：快照里已经换进了这个条目（草稿替换同 ID 的已存条目）。 */
    record DraftContext(LevelInfo li, GenSnapshot snap, GenSnapshot.DimIndex dim, GenEntry entry) {
    }

    static DraftContext draftContext(ServerLevel level, StructureEntry entry) {
        LevelInfo base = LevelRegistry.forLevel(level);
        GenSnapshot cur = GenSnapshot.current();
        ResourceKey<Level> dimKey = level.dimension();
        GenSnapshot.DimIndex curDim = cur.dim(dimKey);
        GenEntry stored = cur.byId().get(entry.id());
        if (stored != null && stored.src.equals(entry) && curDim != null && contains(curDim, stored)) {
            return new DraftContext(base, cur, curDim, stored);
        }
        GenEntry draft = GenSnapshotBuilder.compile(entry, level.registryAccess(), new ArrayList<>());
        GenSnapshot snap = GenSnapshotBuilder.withDraft(cur, draft, dimKey, dimInfo(level));
        LevelInfo li = base;
        if (!draft.grid() && base.fixed() != null) {
            // 草稿的固定点只在内存里求，不能落进这个世界的 fixed.json
            li = base.withFixed(base.fixed().overlay());
        }
        return new DraftContext(li, snap, snap.dim(dimKey), draft);
    }

    private static boolean contains(GenSnapshot.DimIndex dim, GenEntry e) {
        for (GenEntry g : dim.grid()) {
            if (g == e) {
                return true;
            }
        }
        for (GenEntry g : dim.fixedOrRings()) {
            if (g == e) {
                return true;
            }
        }
        return false;
    }

    static DimInfo dimInfo(ServerLevel level) {
        GenSnapshot.DimIndex idx = GenSnapshot.current().dim(level.dimension());
        if (idx != null) {
            return idx.info();
        }
        return DimInfo.of(level.dimensionType(), level.getChunkSource().getGenerator().getSeaLevel());
    }

    // ------------------------------------------------------------------

    static CheckLine templateMissing() {
        return new CheckLine(RejectReason.TEMPLATE_MISSING, false,
                Component.translatable("structworkshop.wg.detail.template_missing"));
    }

    static CheckLine unloaded(int cx, int cz) {
        return new CheckLine(RejectReason.UNLOADED, false, Component.translatable(
                "structworkshop.wg.detail.unloaded", String.valueOf(cx), String.valueOf(cz)));
    }

    static CompletableFuture<PlaceOutcome> done(PlaceStatus status, List<CheckLine> lines, @Nullable BoundingBox box,
                                                boolean undoable) {
        List<CheckLine> l = lines.size() > PlaceOutcome.MAX_CHECKS ? lines.subList(0, PlaceOutcome.MAX_CHECKS) : lines;
        return CompletableFuture.completedFuture(new PlaceOutcome(status, List.copyOf(l), box, undoable));
    }

    private static final class DecisionCache {
        @Nullable
        LevelInfo li;
        long version;
        int cx;
        int cz;
        boolean valid;
        @Nullable
        Decision decision;
    }
}
