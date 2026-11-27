package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 试放、撤销这类实时改方块的活：按区块切片，在 ServerTickEvent 的 END 阶段每 tick 跑到预算（placement.tickBudgetMs）为止。
 * <p>
 * 开工前给要动的每个区块加一张不超时的票（和抓取同一种做法），全部加载好再开始，结束、失败、取消、关服时撤票。
 * 带撤销的试放只记真正写过的格，每格在写的那一刻当场记前后两个样子（见 {@link Recording}），
 * 不提前整片记：放置要分好多 tick，提前记下的样子到真正写的时候可能已经被人改过。
 * 只在主线程上用。
 */
public final class PlaceJob {
    /** 撤销时在放置盒外多远以内找刷怪笼刷出来的怪（刷怪笼刷怪范围默认 4 格，怪还会走开一些）。 */
    private static final double SPAWNER_REACH = 32.0;
    private static final Logger LOGGER = LogUtils.getLogger();
    static final TicketType<ChunkPos> TICKET = TicketType.create("structworkshop_place",
            Comparator.comparingLong(ChunkPos::toLong));
    private static final List<PlaceJob> JOBS = new ArrayList<>();
    private static final Set<UUID> PENDING = new HashSet<>();

    private final ServerLevel level;
    @Nullable
    private final UUID owner;
    private final List<ChunkPos> chunks;
    private final Supplier<List<Runnable>> plan;
    private final Supplier<PlaceOutcome> finish;
    /** 中途失败 / 取消时的善后：返回 true 表示已经留下了撤销快照。 */
    @Nullable
    private BooleanSupplier salvage;
    private final CompletableFuture<PlaceOutcome> future = new CompletableFuture<>();
    private final Deque<Runnable> slices = new ArrayDeque<>();
    private boolean ticketed;
    private boolean ready;
    private boolean finished;
    private long waitDeadline;
    private int slicesRun;
    private int ticksRun;
    private int waitSeconds = -1;

    private PlaceJob(ServerLevel level, @Nullable UUID owner, List<ChunkPos> chunks, Supplier<List<Runnable>> plan,
                     Supplier<PlaceOutcome> finish) {
        this.level = level;
        this.owner = owner;
        this.chunks = chunks;
        this.plan = plan;
        this.finish = finish;
    }

    /**
     * 别的按区块分片的活（/sw debug generate 的核实）也走这套票据和预算。
     * waitSeconds 是等区块的上限，生成远处的新区块要比读已有区块久。
     */
    static PlaceJob custom(ServerLevel level, List<ChunkPos> chunks, int waitSeconds, Supplier<List<Runnable>> plan,
                           Supplier<PlaceOutcome> finish) {
        PlaceJob j = new PlaceJob(level, null, chunks, plan, finish);
        j.waitSeconds = waitSeconds;
        return j;
    }

    /** 一次放置要动、要记下来的范围。 */
    public record Region(BoundingBox box) {
        public long volume() {
            return (long) box.getXSpan() * box.getYSpan() * box.getZSpan();
        }

        /** 包围盒外扩一格（边缘形状更新会碰到），向下到地基最深、向上到清理高度，夹在世界高度里。 */
        public static Region of(PieceData pd, ServerLevel level) {
            BoundingBox b = pd.box();
            int down = pd.terrain().foundation().mode() != FoundationMode.NONE
                    ? Math.max(0, pd.terrain().foundation().maxDepth()) : 0;
            int up = pd.terrain().clear().mode() != ClearMode.NONE ? Math.max(0, pd.terrain().clear().height()) : 0;
            int lo = level.getMinBuildHeight();
            int hi = level.getMaxBuildHeight() - 1;
            int minY = Math.max(lo, Math.min(hi, b.minY() - down - 1));
            int maxY = Math.min(hi, Math.max(lo, b.maxY() + up + 1));
            return new Region(new BoundingBox(b.minX() - 1, minY, b.minZ() - 1, b.maxX() + 1, Math.max(minY, maxY),
                    b.maxZ() + 1));
        }

        List<ChunkPos> chunks() {
            List<ChunkPos> out = new ArrayList<>();
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
                for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                    out.add(new ChunkPos(x, z));
                }
            }
            return out;
        }
    }

    public CompletableFuture<PlaceOutcome> future() {
        return future;
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    /** 已经跑过的切片数（测试看是不是按区块分开做的）。 */
    public int slicesRun() {
        return slicesRun;
    }

    public int ticksRun() {
        return ticksRun;
    }

    // ------------------------------------------------------------------
    // 两种活
    // ------------------------------------------------------------------

    /**
     * 试放：store 不为空时先记撤销快照。lines 是判定时的各项结果，原样带进结果。
     */
    public static PlaceJob place(ServerLevel level, @Nullable UUID owner, SwTemplate t, PieceData pd, Region region,
                          @Nullable UndoStore store, List<CheckLine> lines) {
        return place(level, owner, t, pd, region, store, lines, false);
    }

    /** raw 为真时按「原样摆出」放（{@link Placer#placeRaw}）。 */
    public static PlaceJob place(ServerLevel level, @Nullable UUID owner, SwTemplate t, PieceData pd, Region region,
                          @Nullable UndoStore store, List<CheckLine> lines, boolean raw) {
        BoundingBox r = region.box();
        List<ChunkPos> chunks = region.chunks();
        List<UUID> spawned = new ArrayList<>();
        Map<UUID, String> prints = new HashMap<>();
        Recording rec = store != null && owner != null ? new Recording(level, r) : null;
        Supplier<List<Runnable>> plan = () -> {
            List<Runnable> out = new ArrayList<>();
            BoundingBox box = pd.box();
            for (ChunkPos c : chunks) {
                if (c.getMaxBlockX() < box.minX() || c.getMinBlockX() > box.maxX()
                        || c.getMaxBlockZ() < box.minZ() || c.getMinBlockZ() > box.maxZ()) {
                    continue;
                }
                BoundingBox area = new BoundingBox(c.getMinBlockX(), level.getMinBuildHeight(), c.getMinBlockZ(),
                        c.getMaxBlockX(), level.getMaxBuildHeight() - 1, c.getMaxBlockZ());
                Consumer<Entity> onSpawn = e -> {
                    spawned.add(e.getUUID());
                    if (rec != null) {
                        prints.put(e.getUUID(), UndoEntities.fingerprint(e));
                    }
                };
                out.add(raw ? () -> Placer.placeRaw(t, pd, level, area, Placer.FLAGS_LIVE, onSpawn, rec)
                        : () -> Placer.place(t, pd, level, area, Placer.FLAGS_LIVE, onSpawn, rec));
            }
            return out;
        };
        Supplier<PlaceOutcome> finish = () -> {
            if (rec != null) {
                rec.dropUnchanged();
                store.save(owner, rec.before, rec.after, rec.kept, new UndoStore.Record(0, level.dimension(), r,
                        pd.box(), List.copyOf(spawned), false, Map.copyOf(prints)));
            }
            List<CheckLine> l = lines.size() > PlaceOutcome.MAX_CHECKS ? lines.subList(0, PlaceOutcome.MAX_CHECKS)
                    : lines;
            return new PlaceOutcome(PlaceStatus.PLACED, List.copyOf(l), pd.box(), rec != null);
        };
        PlaceJob job = new PlaceJob(level, owner, chunks, plan, finish);
        // 放到一半出错或关服取消：已经写过的格都当场记着，照样存下，撤销能把放了一半的地方还原
        job.salvage = () -> {
            if (rec == null || rec.touched.isEmpty() && spawned.isEmpty()) {
                return false;
            }
            rec.dropUnchanged();
            store.save(owner, rec.before, rec.after, rec.kept, new UndoStore.Record(0, level.dimension(), r,
                    pd.box(), List.copyOf(spawned), false, Map.copyOf(prints)));
            return true;
        };
        return job;
    }

    /**
     * 带撤销的放置每写一格当场记下前后两个样子（{@link Placer.Recorder}）：before 是这一格第一次被写之前的样子，
     * after 是最后一次写完的样子。放置要分好多 tick，两次写之间这一格可能被人动过：
     * 前面那次只是改了形状（边缘形状更新），就把被人动过之后的样子当成 before；前面那次已经把原来的东西换掉了，
     * 这格就不再记 after，撤销时一定跳过、原来的东西进剩余快照，两边的东西都不丢。
     * <p>
     * kept：这格只被边缘形状更新改过，而且前后是同一个方块实体对象（或者都没有方块实体、也没变成空气），
     * 也就是原物一直在原地，只是样子变了。撤销时这种格只改回状态，不按快照写回。必须在写的当场判定：
     * 事后拿前后数据比猜不准，模组容器改连接状态时数据也会跟着变。
     */
    private static final class Recording implements Placer.Recorder {
        private final ServerLevel level;
        private final BoundingBox r;
        private final int sx;
        private final int sz;
        final SwTemplate.Builder before;
        final SwTemplate.Builder after;
        final BitSet touched = new BitSet();
        final BitSet kept = new BitSet();
        private final BitSet replaced = new BitSet();
        private final BitSet conflicted = new BitSet();
        private final BlockPos.MutableBlockPos tmp = new BlockPos.MutableBlockPos();
        private int pending = -1;
        private boolean shapeNext;
        private boolean pendingShape;
        private boolean pendingFirst;
        private BlockState pendingState;
        private CompoundTag pendingNbt;
        @Nullable
        private BlockEntity pendingBe;

        Recording(ServerLevel level, BoundingBox r) {
            this.level = level;
            this.r = r;
            this.sx = r.getXSpan();
            this.sz = r.getZSpan();
            Vec3i size = new Vec3i(sx, r.getYSpan(), sz);
            this.before = SwTemplate.builder(size);
            this.after = SwTemplate.builder(size);
        }

        private int index(BlockPos p) {
            if (!r.isInside(p)) {
                return -1;
            }
            return ((p.getY() - r.minY()) * sz + (p.getZ() - r.minZ())) * sx + (p.getX() - r.minX());
        }

        @Override
        public void beforeShape(BlockPos p) {
            shapeNext = true;
            before(p);
        }

        @Override
        public void before(BlockPos p) {
            int i = index(p);
            pending = i;
            pendingShape = shapeNext;
            shapeNext = false;
            if (i < 0) {
                return;
            }
            BlockState cur = level.getBlockState(p);
            BlockEntity be = cur.hasBlockEntity() ? level.getBlockEntity(p) : null;
            CompoundTag nbt = be != null ? be.saveWithoutMetadata(level.registryAccess()) : null;
            pendingState = cur;
            pendingNbt = nbt;
            pendingBe = be;
            pendingFirst = !touched.get(i);
            if (pendingFirst) {
                touched.set(i);
                put(before, i, cur, nbt);
                return;
            }
            if (conflicted.get(i) || matchesAfter(i, cur, be)) {
                return;
            }
            if (!replaced.get(i)) {
                put(before, i, cur, nbt);
                return;
            }
            conflicted.set(i);
            kept.clear(i);
            at(i);
            after.clear(tmp.getX(), tmp.getY(), tmp.getZ());
        }

        @Override
        public void after(BlockPos p) {
            int i = index(p);
            if (i < 0 || i != pending) {
                pending = -1;
                return;
            }
            pending = -1;
            if (conflicted.get(i)) {
                return;
            }
            BlockState cur = level.getBlockState(p);
            BlockEntity be = cur.hasBlockEntity() ? level.getBlockEntity(p) : null;
            CompoundTag nbt = be != null ? be.saveWithoutMetadata(level.registryAccess()) : null;
            boolean shapeOnly = pendingShape && be == pendingBe && !cur.isAir();
            kept.set(i, shapeOnly && (pendingFirst || kept.get(i)));
            if (!shapeOnly && (cur.getBlock() != pendingState.getBlock() || !Objects.equals(nbt, pendingNbt))) {
                replaced.set(i);
            }
            put(after, i, cur, be != null ? UndoCompare.record(be) : null);
        }

        private boolean matchesAfter(int i, BlockState cur, @Nullable BlockEntity be) {
            at(i);
            BlockState was = after.stateAt(tmp.getX(), tmp.getY(), tmp.getZ());
            return !was.is(Blocks.STRUCTURE_VOID) && was.getBlock() == cur.getBlock()
                    && UndoCompare.same(after.blockEntityAt(tmp.getX(), tmp.getY(), tmp.getZ()), be);
        }

        private void put(SwTemplate.Builder b, int i, BlockState s, @Nullable CompoundTag nbt) {
            at(i);
            b.clear(tmp.getX(), tmp.getY(), tmp.getZ());
            b.set(tmp.getX(), tmp.getY(), tmp.getZ(), s.is(Blocks.STRUCTURE_VOID) ? Blocks.AIR.defaultBlockState() : s);
            if (nbt != null) {
                b.blockEntity(tmp.getX(), tmp.getY(), tmp.getZ(), nbt);
            }
        }

        /** 本地坐标放进 tmp。 */
        private void at(int i) {
            int x = i % sx;
            int z = (i / sx) % sz;
            int y = i / (sx * sz);
            tmp.set(x, y, z);
        }

        /** 写了但前后一样的格（模板和世界里本来就一样）从快照里去掉，撤销不碰。 */
        void dropUnchanged() {
            for (int i = touched.nextSetBit(0); i >= 0; i = touched.nextSetBit(i + 1)) {
                if (conflicted.get(i)) {
                    continue;
                }
                at(i);
                int x = tmp.getX();
                int y = tmp.getY();
                int z = tmp.getZ();
                if (before.stateAt(x, y, z) == after.stateAt(x, y, z)
                        && Objects.equals(before.blockEntityAt(x, y, z), withoutInv(after.blockEntityAt(x, y, z)))) {
                    before.clear(x, y, z);
                    after.clear(x, y, z);
                    kept.clear(i);
                }
            }
        }

        @Nullable
        private static CompoundTag withoutInv(@Nullable CompoundTag t) {
            if (t == null || !t.contains(UndoCompare.INV)) {
                return t;
            }
            CompoundTag c = t.copy();
            c.remove(UndoCompare.INV);
            return c;
        }
    }

    /**
     * 放置之后这一格还是不是放置刚做完的样子：方块换了，或者方块实体被人动过（箱子被存取过）就不是，撤销不碰它，
     * 免得把别人后来的改动盖掉、把拿走的东西还原出来。方块实体自己会变的那些数据不算，见 {@link UndoCompare}。
     */
    private static boolean untouched(ServerLevel level, BlockPos pos, BlockState cur, SwTemplate after, int lin) {
        int idx = after.indexAt(lin);
        if (idx == SwTemplate.VOID) {
            return false;
        }
        if (!UndoCompare.sameBlock(after.state(idx).getBlock(), cur.getBlock())) {
            return false;
        }
        return UndoCompare.same(after.blockEntityAt(lin), cur.hasBlockEntity() ? level.getBlockEntity(pos) : null);
    }

    /**
     * 撤销时被跳过的格：放置前的样子和跳过时的样子另存一份（剩余快照），原来的东西不跟着这份快照一起删掉。
     * dropped 是跳过了、但原物一直在原地（kept）不用另存的格。
     */
    private static final class Skipped {
        private final BoundingBox r;
        SwTemplate.Builder before;
        SwTemplate.Builder after;
        int count;
        int dropped;
        final List<BlockPos> withData = new ArrayList<>();

        Skipped(BoundingBox r) {
            this.r = r;
        }

        void add(BlockPos pos, BlockState want, @Nullable CompoundTag nbt, BlockState cur, @Nullable BlockEntity be) {
            if (before == null) {
                Vec3i size = new Vec3i(r.getXSpan(), r.getYSpan(), r.getZSpan());
                before = SwTemplate.builder(size);
                after = SwTemplate.builder(size);
            }
            int x = pos.getX() - r.minX();
            int y = pos.getY() - r.minY();
            int z = pos.getZ() - r.minZ();
            before.set(x, y, z, want);
            if (nbt != null) {
                before.blockEntity(x, y, z, nbt);
                if (withData.size() < 32) {
                    withData.add(pos.immutable());
                }
            }
            after.set(x, y, z, cur.is(Blocks.STRUCTURE_VOID) ? Blocks.AIR.defaultBlockState() : cur);
            if (be != null) {
                after.blockEntity(x, y, z, UndoCompare.record(be));
            }
            count++;
        }
    }

    /** 撤销：按区块把快照写回去，移除当时放下的实体，做完删掉这份快照；跳过的格另存成一份剩余快照。 */
    public static PlaceJob restore(ServerLevel level, UUID owner, UndoStore.Loaded loaded, UndoStore store) {
        UndoStore.Record rec = loaded.record();
        if (loaded.legacy()) {
            LOGGER.warn("structworkshop: undo record {} of {} was written by an older version and cannot be undone; "
                    + "its files were left in place", rec.n(), owner);
            return new PlaceJob(level, owner, List.of(), List::of, () -> new PlaceOutcome(PlaceStatus.ERROR,
                    List.of(new CheckLine(RejectReason.OVERLAP, false,
                            Component.translatable("structworkshop.wg.undo.legacy"))), rec.placed(), false));
        }
        SwTemplate after = Objects.requireNonNull(loaded.after());
        BoundingBox r = rec.region();
        Region region = new Region(r);
        List<ChunkPos> chunks = region.chunks();
        boolean[] wrote = new boolean[1];
        int[] started = new int[1];
        int[] restored = new int[1];
        int[] keptEntities = new int[2];
        Skipped skipped = new Skipped(r);
        Supplier<List<Runnable>> plan = () -> {
            List<Runnable> out = new ArrayList<>();
            out.add(() -> {
                Map<UUID, String> prints = rec.fingerprints();
                Set<UUID> own = new HashSet<>(rec.entities());
                List<Entity> take = new ArrayList<>();
                for (UUID id : rec.entities()) {
                    Entity e = level.getEntity(id);
                    switch (UndoEntities.check(e, prints == null ? null : prints.get(id), prints == null, own)) {
                        case OK -> take.add(e);
                        case CHANGED -> keptEntities[0]++;
                        case HOLDS_ITEMS -> keptEntities[1]++;
                        default -> {
                        }
                    }
                }
                for (Entity e : take) {
                    if (!UndoEntities.take(e)) {
                        keptEntities[1]++;
                    }
                }
                // 放下的刷怪笼后来刷出的怪也收走（刷出时记了刷怪笼坐标，见 LibraryModule.onSpawnerSpawned）
                BoundingBox placed = rec.placed();
                AABB near = AABB.of(placed).inflate(SPAWNER_REACH);
                for (Entity e : level.getEntities((Entity) null, near, e -> {
                    BlockPos spawner = Platform.get().spawnerPosOf(e);
                    return spawner != null && placed.isInside(spawner);
                })) {
                    e.discard();
                }
            });
            for (ChunkPos c : chunks) {
                out.add(() -> {
                    started[0]++;
                    store.markStarted(owner, rec.n(), started[0]);
                    wrote[0] = true;
                    writeBack(level, r, c, loaded.snapshot(), after, loaded.kept(), rec.residual(), skipped,
                            restored);
                });
            }
            return out;
        };
        Supplier<PlaceOutcome> finish = () -> {
            boolean residual = keepSkipped(store, owner, rec, skipped);
            store.dropClaim(owner, rec.n());
            if (keptEntities[0] + keptEntities[1] > 0) {
                LOGGER.warn("structworkshop: undo by {} left {} changed and {} item-holding entities in place", owner,
                        keptEntities[0], keptEntities[1]);
            }
            return new PlaceOutcome(PlaceStatus.PLACED, summary(restored[0], skipped.count + skipped.dropped,
                    residual, keptEntities), rec.placed(), residual);
        };
        PlaceJob job = new PlaceJob(level, owner, chunks, plan, finish);
        // 快照已经领走了（claimLatest）：一格都还没写就失败的放回去下次再撤；写过的，已经开始写的区块作废、不再重放，
        // 后面还没轮到的区块另存一份接着撤
        job.salvage = () -> {
            if (wrote[0]) {
                boolean kept = keepSkipped(store, owner, rec, skipped);
                boolean more = started[0] < chunks.size();
                if (more) {
                    store.keepRest(owner, loaded, started[0]);
                }
                store.dropClaim(owner, rec.n());
                return kept || more;
            }
            store.unclaim(owner, rec.n());
            return true;
        };
        return job;
    }

    private static boolean keepSkipped(UndoStore store, UUID owner, UndoStore.Record rec, Skipped skipped) {
        if (skipped.count == 0) {
            return false;
        }
        store.save(owner, skipped.before, skipped.after, new BitSet(), new UndoStore.Record(0, rec.dim(),
                rec.region(), rec.placed(), List.of(), true, Map.of()));
        LOGGER.warn("structworkshop: undo by {} skipped {} block(s) changed since the placement; kept as a new undo "
                + "record. Positions with block entity data: {}", owner, skipped.count, skipped.withData);
        return true;
    }

    private static List<CheckLine> summary(int restored, int skipped, boolean kept, int[] entitiesKept) {
        List<CheckLine> out = new ArrayList<>();
        out.add(new CheckLine(RejectReason.OVERLAP, true,
                Component.translatable("structworkshop.wg.undo.restored", String.valueOf(restored))));
        if (skipped > 0) {
            out.add(new CheckLine(RejectReason.OVERLAP, false,
                    Component.translatable("structworkshop.wg.undo.skipped", String.valueOf(skipped))));
        }
        if (kept) {
            out.add(new CheckLine(RejectReason.OVERLAP, false,
                    Component.translatable("structworkshop.wg.undo.residual")));
        }
        if (entitiesKept[0] > 0) {
            out.add(new CheckLine(RejectReason.OVERLAP, false,
                    Component.translatable("structworkshop.wg.undo.entities_kept", String.valueOf(entitiesKept[0]))));
        }
        if (entitiesKept[1] > 0) {
            out.add(new CheckLine(RejectReason.OVERLAP, false, Component.translatable(
                    "structworkshop.wg.undo.entities_holding", String.valueOf(entitiesKept[1]))));
        }
        return out;
    }

    /**
     * 判断「有没有人动过」和写回在同一格、同一次调用里做完，中间插不进别的改动。
     * residual 时（上一次撤销跳过的格）先把现有方块打掉、东西掉在原地，再还原，两边的东西都不丢。
     */
    private static void writeBack(ServerLevel level, BoundingBox r, ChunkPos c, SwTemplate t, SwTemplate after,
                                  BitSet kept, boolean residual, Skipped skipped, int[] restored) {
        int x0 = Math.max(r.minX(), c.getMinBlockX());
        int x1 = Math.min(r.maxX(), c.getMaxBlockX());
        int z0 = Math.max(r.minZ(), c.getMinBlockZ());
        int z1 = Math.min(r.maxZ(), c.getMaxBlockZ());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = r.minY(); y <= r.maxY(); y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    int lin = t.linear(x - r.minX(), y - r.minY(), z - r.minZ());
                    int idx = t.indexAt(lin);
                    if (idx == SwTemplate.VOID || t.missing(idx)) {
                        continue;
                    }
                    BlockState want = t.state(idx);
                    CompoundTag nbt = t.blockEntityAt(lin);
                    pos.set(x, y, z);
                    BlockState cur = level.getBlockState(pos);
                    if (cur == want && nbt == null && !cur.hasBlockEntity()) {
                        restored[0]++;
                        continue;
                    }
                    if (kept.get(lin)) {
                        // 原物一直在原地，只被边缘形状更新改了样子：同种方块只改回状态、不写方块实体；
                        // 换成别的方块的（粉末成了混凝土）没人动过才换回去。对不上就不管，也不进剩余快照，
                        // 不然被拿走、拆掉的东西会再还原出一份
                        if (cur.is(want.getBlock())) {
                            if (cur != want) {
                                level.setBlock(pos.immutable(), want, Placer.FLAGS_LIVE);
                            }
                            restored[0]++;
                        } else if (nbt == null && !cur.hasBlockEntity() && untouched(level, pos, cur, after, lin)) {
                            level.setBlock(pos.immutable(), want, Placer.FLAGS_LIVE);
                            restored[0]++;
                        } else {
                            skipped.dropped++;
                        }
                        continue;
                    }
                    if (!untouched(level, pos, cur, after, lin)) {
                        skipped.add(pos, want, nbt, cur, cur.hasBlockEntity() ? level.getBlockEntity(pos) : null);
                        continue;
                    }
                    BlockPos at = pos.immutable();
                    if (residual) {
                        if (!cur.isAir()) {
                            level.destroyBlock(at, true);
                        }
                    } else if (nbt != null) {
                        Placer.clearForReplace(level, at, cur, Blocks.BARRIER.defaultBlockState());
                        level.setBlock(at, Blocks.BARRIER.defaultBlockState(), 20);
                    } else {
                        Placer.clearForReplace(level, at, cur, want);
                    }
                    level.setBlock(at, want, Placer.FLAGS_LIVE);
                    if (nbt != null) {
                        BlockEntity be = level.getBlockEntity(at);
                        if (be != null) {
                            be.loadWithComponents(nbt.copy(), level.registryAccess());
                            be.setChanged();
                        }
                    }
                    restored[0]++;
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 调度
    // ------------------------------------------------------------------

    public static void submit(PlaceJob job) {
        JOBS.add(job);
    }

    /**
     * 撤销读快照是异步的，读的这段时间里人还没有活在队列里：先占上，免得同一 tick 来的第二次撤销也读到同一份。
     * 占上之后到提交活（或放弃）都在主线程上，提交完再 {@link #unreserve}。
     */
    public static boolean reserve(UUID owner) {
        if (busy(owner)) {
            return false;
        }
        PENDING.add(owner);
        return true;
    }

    public static void unreserve(UUID owner) {
        PENDING.remove(owner);
    }

    public static boolean busy(UUID owner) {
        if (PENDING.contains(owner)) {
            return true;
        }
        for (PlaceJob j : JOBS) {
            if (Objects.equals(j.owner, owner)) {
                return true;
            }
        }
        return false;
    }

    /** ServerTickEvent END：按预算推进队列里的活，排在前面的先用预算；每 tick 至少推进一片。 */
    public static void tickAll() {
        if (JOBS.isEmpty()) {
            return;
        }
        long deadline = System.nanoTime() + WgSettings.tickBudgetMs() * 1_000_000L;
        Iterator<PlaceJob> it = JOBS.iterator();
        boolean first = true;
        while (it.hasNext()) {
            PlaceJob j = it.next();
            if (!first && System.nanoTime() > deadline) {
                // 预算用完了，后面的活只做「等区块」这种不花时间的检查
                if (!j.ready && j.waitStep()) {
                    it.remove();
                }
                continue;
            }
            first = false;
            if (j.step(deadline)) {
                it.remove();
            }
        }
    }

    /** 关服：撤票，没做完的一律以出错结束。 */
    public static void cancelAll() {
        for (PlaceJob j : new ArrayList<>(JOBS)) {
            j.fail(PlaceStatus.ERROR, List.of());
        }
        JOBS.clear();
        PENDING.clear();
    }

    /** 测试用：不进全局队列，当场一口气做完（要求区块都已加载）。 */
    public static PlaceOutcome runNow(PlaceJob job) {
        for (int i = 0; i < 10000 && !job.finished; i++) {
            job.step(Long.MAX_VALUE);
        }
        return job.future.getNow(new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false));
    }

    /** 测试用：一片一片地跑，跑满 slices 片（或做完）为止。 */
    public static void runSlices(PlaceJob job, int slices) {
        for (int i = 0; i < 100000 && !job.finished && job.slicesRun < slices; i++) {
            job.step(System.nanoTime());
        }
    }

    /** 取消一个活（和关服时一样以出错结束），测试用。 */
    public static void cancel(PlaceJob job) {
        JOBS.remove(job);
        if (!job.finished) {
            job.fail(PlaceStatus.ERROR, List.of());
        }
    }

    /** 测试用：每次只给 budgetNanos 的预算，模拟一 tick 一 tick 地跑，返回用了几个 tick。 */
    public static int runTicked(PlaceJob job, long budgetNanos) {
        int ticks = 0;
        while (!job.finished && ticks < 100000) {
            job.step(System.nanoTime() + budgetNanos);
            ticks++;
        }
        return ticks;
    }

    /** 等区块；返回 true 表示这个活已经结束（等超时失败了）。 */
    private boolean waitStep() {
        if (!ticketed) {
            for (ChunkPos c : chunks) {
                level.getChunkSource().addRegionTicket(TICKET, c, 0, c);
            }
            ticketed = true;
            int secs = waitSeconds > 0 ? waitSeconds : WgSettings.chunkWaitSeconds();
            waitDeadline = System.nanoTime() + secs * 1_000_000_000L;
        }
        for (ChunkPos c : chunks) {
            if (level.getChunkSource().getChunkNow(c.x, c.z) == null) {
                if (System.nanoTime() > waitDeadline) {
                    fail(PlaceStatus.UNLOADED, List.of(WorldgenServiceImpl.unloaded(c.x, c.z)));
                    return true;
                }
                return false;
            }
        }
        ready = true;
        slices.addAll(plan.get());
        return false;
    }

    /** 推进到 deadline；返回 true 表示做完了（成功或失败）。 */
    private boolean step(long deadline) {
        if (finished) {
            return true;
        }
        ticksRun++;
        try {
            if (!ready) {
                if (waitStep()) {
                    return true;
                }
                if (!ready) {
                    return false;
                }
            }
            while (!slices.isEmpty()) {
                slices.poll().run();
                slicesRun++;
                if (System.nanoTime() > deadline) {
                    return false;
                }
            }
            PlaceOutcome out = finish.get();
            finished = true;
            releaseTickets();
            future.complete(out);
            return true;
        } catch (RuntimeException e) {
            LOGGER.error("structworkshop: placement job failed", e);
            fail(PlaceStatus.ERROR, List.of());
            return true;
        }
    }

    private void fail(PlaceStatus status, List<CheckLine> lines) {
        finished = true;
        releaseTickets();
        boolean undoable = false;
        if (salvage != null) {
            try {
                undoable = salvage.getAsBoolean();
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: could not keep the undo snapshot of a failed placement", e);
            }
        }
        future.complete(new PlaceOutcome(status, lines, null, undoable));
    }

    private void releaseTickets() {
        if (ticketed) {
            for (ChunkPos c : chunks) {
                level.getChunkSource().removeRegionTicket(TICKET, c, 0, c);
            }
            ticketed = false;
        }
    }
}
