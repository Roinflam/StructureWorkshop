package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.service.CancelToken;

/**
 * 找最近的几个（设计 6.5）：在独立的低优先级线程上跑，可以取消。
 * <ul>
 *   <li>网格：只枚举这个条目自己的网格，一圈一圈往外（步长 = spacing，写法同原版 getNearestGeneratedStructure），
 *       凑够个数、且下一圈不可能更近时停；固定 / 环形直接拿解出来的区块；</li>
 *   <li>每个候选：区块已加载就读它的 start（在主线程上成批读）；verify 时再查磁盘上的存档（最多 64 个），
 *       写法同原版 StructureCheck；都没有就按完整候选判定 + 噪声地形预测。</li>
 * </ul>
 * 已经生成过、却没有这个结构的区块直接跳过（那里不会再有了）。
 */
final class Locator {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int DEFAULT_RADIUS = 6400;
    static final int MAX_RADIUS = 30000;
    static final int MAX_VERIFY = 64;
    /**
     * 读一个区块存档最多等多久。正常几毫秒就回；世界正在关时 IOWorker 可能再也不回，
     * 等太久会让 64 个读盘名额把搜索线程占住好几分钟。超时一次就不再读盘，剩下的按预测。
     */
    static final long DISK_WAIT_MS = 2_000L;
    /** 等主线程读已加载区块：每段等多久、一共最多等多久。段与段之间看取消和关服。 */
    static final long MAIN_WAIT_SLICE_MS = 250L;
    static final long MAIN_WAIT_TOTAL_MS = 30_000L;

    private Locator() {
    }

    /** 找到的一个：pos 是结构中心（地面高度），verified 表示已经生成出来了。 */
    record Found(BlockPos pos, long dist2, boolean verified, int cx, int cz, int fixedPoint, @Nullable BoundingBox box) {
    }

    static CompletableFuture<List<LocateHit>> locate(ServerLevel level, StructureEntry entry, BlockPos from,
                                                     int radiusBlocks, boolean verify, CancelToken cancel) {
        MinecraftServer server = level.getServer();
        if (!GenSnapshotBuilder.allowedIn(entry, level.dimension()) || entry.template().hash().isEmpty()
                || !entry.naturalAllowed()) {
            return CompletableFuture.completedFuture(List.of());
        }
        int radius = Mth.clamp(radiusBlocks <= 0 ? DEFAULT_RADIUS : radiusBlocks, 16, MAX_RADIUS);
        WorldgenServiceImpl.DraftContext ctx = WorldgenServiceImpl.draftContext(level, entry);
        CompletableFuture<List<LocateHit>> out = new CompletableFuture<>();
        WgExecutors.search().execute(() -> {
            List<LocateHit> hits = new ArrayList<>();
            Throwable[] failed = {null};
            try {
                for (Found f : search(level, ctx, from.getX(), from.getZ(), radius, 3, verify, cancel)) {
                    hits.add(new LocateHit(f.pos(), (int) Math.round(Math.sqrt(f.dist2())), f.verified()));
                }
            } catch (CancellationException e) {
                // 取消了或服务端在关：找到多少算多少，不算出错
            } catch (RuntimeException e) {
                // 照旧当作找到多少算多少
                LOGGER.error("structworkshop: locating {} failed", entry.id(), e);
            } catch (Error e) {
                LOGGER.error("structworkshop: locating {} failed", entry.id(), e);
                failed[0] = e;
                throw e;
            } finally {
                // 不管怎么结束都安排完成：等着它的命令（原版 /locate 的占位）靠这一下才放开。
                // 完成本身排到主线程上做；服务端已经停了时 execute 当场在这条线程上跑
                // （MinecraftServer.scheduleExecutables），所以关服后也不会漏掉
                List<LocateHit> done = List.copyOf(hits);
                Throwable err = failed[0];
                server.execute(() -> {
                    if (err == null) {
                        out.complete(done);
                    } else {
                        out.completeExceptionally(err);
                    }
                });
            }
        });
        return out;
    }

    /**
     * 在当前线程上找最近的 want 个，按距离排好。可以在主线程上调（测试、debug），这时读已加载区块不用切线程。
     */
    static List<Found> search(ServerLevel level, WorldgenServiceImpl.DraftContext ctx, int fx, int fz, int radius,
                              int want, boolean verify, CancelToken cancel) {
        GenEntry e = ctx.entry();
        List<Found> found = new ArrayList<>();
        int[] scans = {verify ? MAX_VERIFY : 0};
        Structure[] carriers = carriers(level);
        long r2 = (long) radius * radius;
        if (!e.grid()) {
            if (ctx.li().fixed() == null) {
                return found;
            }
            List<long[]> batch = new ArrayList<>();
            for (FixedResolver.Solution s : ctx.li().fixed().allSolutions(ctx.li(), ctx.snap(), ctx.dim(), e)) {
                batch.add(new long[]{s.cx(), s.cz(), s.point()});
            }
            resolve(level, ctx, carriers, batch, fx, fz, r2, scans, found, cancel);
            found.sort(Comparator.comparingLong(Found::dist2));
            return found.size() > want ? new ArrayList<>(found.subList(0, want)) : found;
        }
        long seed = ctx.li().seed();
        int sp = e.spacing;
        int cell0X = Math.floorDiv(fx >> 4, sp);
        int cell0Z = Math.floorDiv(fz >> 4, sp);
        int maxRing = (radius >> 4) / sp + 2;
        for (int ring = 0; ring <= maxRing; ring++) {
            if (cancel.cancelled()) {
                break;
            }
            if (found.size() >= want) {
                found.sort(Comparator.comparingLong(Found::dist2));
                long lb = (long) ring * sp * 16 - sp * 16L;
                if (lb > 0 && lb * lb > found.get(want - 1).dist2()) {
                    break;
                }
            }
            List<long[]> batch = new ArrayList<>();
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    int gx = cell0X + dx;
                    int gz = cell0Z + dz;
                    long p = CandidateResolver.cellChunk(e, seed, gx, gz);
                    int cx = CandidateResolver.unpackX(p);
                    int cz = CandidateResolver.unpackZ(p);
                    long ddx = (cx << 4) + 8 - fx;
                    long ddz = (cz << 4) + 8 - fz;
                    if (ddx * ddx + ddz * ddz > r2) {
                        continue;
                    }
                    // 概率、出生点都没过的格子不可能有，不用再读区块
                    if (!CandidateResolver.chanceOk(e, seed, gx, gz) || !CandidateResolver.spawnOk(e, ctx.li(), cx, cz)) {
                        continue;
                    }
                    batch.add(new long[]{cx, cz, -1});
                }
            }
            resolve(level, ctx, carriers, batch, fx, fz, r2, scans, found, cancel);
        }
        found.sort(Comparator.comparingLong(Found::dist2));
        return found.size() > want ? new ArrayList<>(found.subList(0, want)) : found;
    }

    /** 一批候选区块：先在主线程上一次读完哪些已加载、里面有没有这个结构，其余的查盘或预测。 */
    private static void resolve(ServerLevel level, WorldgenServiceImpl.DraftContext ctx, Structure[] carriers,
                                List<long[]> batch, int fx, int fz, long r2, int[] scans, List<Found> found,
                                CancelToken cancel) {
        if (batch.isEmpty() || cancel.cancelled()) {
            return;
        }
        String id = ctx.entry().id;
        Map<Long, Optional<WorkshopPiece>> loaded = onMain(level.getServer(), cancel, () -> {
            Map<Long, Optional<WorkshopPiece>> m = new HashMap<>();
            for (long[] c : batch) {
                LevelChunk chunk = level.getChunkSource().getChunkNow((int) c[0], (int) c[1]);
                if (chunk != null) {
                    m.put(ChunkPos.asLong((int) c[0], (int) c[1]), Optional.ofNullable(pieceIn(chunk, carriers, id)));
                }
            }
            return m;
        });
        for (long[] c : batch) {
            if (cancel.cancelled()) {
                return;
            }
            int cx = (int) c[0];
            int cz = (int) c[1];
            int point = (int) c[2];
            Optional<WorkshopPiece> live = loaded.get(ChunkPos.asLong(cx, cz));
            BlockPos pos = null;
            BoundingBox box = null;
            boolean verified = false;
            if (live != null) {
                if (live.isEmpty()) {
                    continue;
                }
                box = live.get().getBoundingBox();
                pos = centerOf(live.get().data(), box);
                verified = true;
            } else if (scans[0] > 0) {
                scans[0]--;
                Disk d = scan(level, cx, cz, id, cancel);
                if (d.stuck) {
                    scans[0] = 0;
                }
                if (d.generated) {
                    if (d.pos == null) {
                        continue;
                    }
                    pos = d.pos;
                    box = d.box;
                    verified = true;
                }
            }
            if (pos == null) {
                Judge.Verdict v = Judge.judge(ctx.li(), ctx.snap(), ctx.dim(), ctx.entry(), point, cx, cz);
                if (!v.passed()) {
                    continue;
                }
                pos = v.decision().locatePos();
                box = v.decision().box();
            }
            long dx = pos.getX() - fx;
            long dz = pos.getZ() - fz;
            long d2 = dx * dx + dz * dz;
            if (d2 <= r2) {
                found.add(new Found(pos, d2, verified, cx, cz, point, box));
            }
        }
    }

    static Structure[] carriers(ServerLevel level) {
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<Structure> out = new ArrayList<>(2);
        for (String n : new String[]{"normal", "late"}) {
            Structure s = reg.get(SwIds.id(n));
            if (s != null) {
                out.add(s);
            }
        }
        return out.toArray(new Structure[0]);
    }

    /** 已加载区块里这个结构的 piece；没有返回 null。只在主线程调。 */
    @Nullable
    static WorkshopPiece pieceIn(LevelChunk chunk, Structure[] carriers, String id) {
        for (Structure s : carriers) {
            StructureStart st = chunk.getStartForStructure(s);
            if (st == null || !st.isValid()) {
                continue;
            }
            for (StructurePiece piece : st.getPieces()) {
                if (piece instanceof WorkshopPiece wp && wp.data().valid() && wp.data().sid().equals(id)) {
                    return wp;
                }
            }
        }
        return null;
    }

    static BlockPos centerOf(PieceData d, BoundingBox b) {
        return new BlockPos((b.minX() + b.maxX() + 1) / 2, b.minY() + d.groundDelta(), (b.minZ() + b.maxZ() + 1) / 2);
    }

    /**
     * 磁盘上的区块：generated 表示已经过了起点判定（结论定了），pos 是这个结构的位置（没有为 null）；
     * stuck 表示读盘超时了（后面不再读）。
     */
    private record Disk(boolean generated, @Nullable BlockPos pos, @Nullable BoundingBox box, boolean stuck) {
        static final Disk UNKNOWN = new Disk(false, null, null, false);
        static final Disk STUCK = new Disk(false, null, null, true);
    }

    /** 服务端在关或已经停了（tick 里崩了不走 halt，只会是 stopped）。 */
    static boolean down(MinecraftServer server) {
        return !server.isRunning() || server.isStopped();
    }

    private static Disk scan(ServerLevel level, int cx, int cz, String id, CancelToken cancel) {
        // 关服时 IOWorker 跟着关，这时再排读盘多半等不到回音
        if (cancel.cancelled() || down(level.getServer())) {
            return Disk.UNKNOWN;
        }
        CollectFields cf = new CollectFields(new FieldSelector(StringTag.TYPE, "Status"),
                new FieldSelector("structures", CompoundTag.TYPE, "starts"));
        try {
            level.getChunkSource().chunkScanner().scanChunk(new ChunkPos(cx, cz), cf)
                    .get(DISK_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return Disk.STUCK;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Disk.UNKNOWN;
        } catch (Exception e) {
            return Disk.UNKNOWN;
        }
        Tag t = cf.getResult();
        if (!(t instanceof CompoundTag root) || !root.contains("Status", Tag.TAG_STRING)) {
            return Disk.UNKNOWN;
        }
        ChunkStatus status = ChunkStatus.byName(root.getString("Status"));
        if (!status.isOrAfter(ChunkStatus.STRUCTURE_STARTS)) {
            return Disk.UNKNOWN;
        }
        CompoundTag starts = root.getCompound("structures").getCompound("starts");
        for (String key : new String[]{SwIds.id("normal").toString(), SwIds.id("late").toString()}) {
            if (!starts.contains(key, Tag.TAG_COMPOUND)) {
                continue;
            }
            ListTag children = starts.getCompound(key).getList("Children", Tag.TAG_COMPOUND);
            for (int i = 0; i < children.size(); i++) {
                CompoundTag piece = children.getCompound(i);
                PieceData d = PieceData.load(piece.getCompound("SW"));
                if (!d.valid() || !d.sid().equals(id)) {
                    continue;
                }
                int[] bb = piece.getIntArray("BB");
                BoundingBox box = bb.length == 6 ? new BoundingBox(bb[0], bb[1], bb[2], bb[3], bb[4], bb[5]) : d.box();
                return new Disk(true, centerOf(d, box), box, false);
            }
        }
        return new Disk(true, null, null, false);
    }

    /**
     * 在主线程上跑一段，等它的结果；本来就在主线程上就直接跑。分段等：取消了或服务端在关就不等了，
     * 撤掉还没跑的那段、抛 {@link CancellationException}（{@link #locate} 当作正常收工）。
     * 关服窗口期主线程可能不再处理排进去的任务，一口气等 30 秒会把搜索线程白白占住。
     */
    static <T> T onMain(MinecraftServer server, CancelToken cancel, Supplier<T> task) {
        if (server.isSameThread()) {
            return task.get();
        }
        if (cancel.cancelled() || down(server)) {
            // 已经停了的服务端 submit 会当场在这条线程上跑，那就成了在搜索线程上读区块
            throw new CancellationException("locate cancelled");
        }
        CompletableFuture<T> f = server.submit(task);
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(MAIN_WAIT_TOTAL_MS);
        while (true) {
            try {
                return f.get(MAIN_WAIT_SLICE_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                if (cancel.cancelled() || down(server)) {
                    f.cancel(false);
                    throw new CancellationException("locate cancelled while waiting for the main thread");
                }
                if (System.nanoTime() - deadline > 0) {
                    f.cancel(false);
                    throw new IllegalStateException("main thread did not answer in " + MAIN_WAIT_TOTAL_MS + " ms");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                f.cancel(false);
                throw new CancellationException("locate interrupted");
            } catch (ExecutionException e) {
                throw new IllegalStateException("reading loaded chunks failed", e.getCause());
            }
        }
    }
}
