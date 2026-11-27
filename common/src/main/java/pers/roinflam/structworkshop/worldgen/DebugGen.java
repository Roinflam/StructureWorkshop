package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.RejectReason;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 管理员排查（设计 6.5）：
 * <ul>
 *   <li>{@code /sw debug chunk}：脚下区块落在哪些结构的网格上、选中了谁、其余的为什么被拒——回答「为什么没生成」；</li>
 *   <li>{@code /sw debug generate <id> [个数]}：找最近 N 个预测点，加票让它们生成到 FULL，再核实每个点有没有 start、
 *       抽查方块和模板对不对（完整度 &lt; 1 时只比方块实体和受保护的方块），输出通过 / 失败清单。验收用。</li>
 * </ul>
 */
final class DebugGen {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_LINES = 64;

    private DebugGen() {
    }

    // ------------------------------------------------------------------
    // debug chunk
    // ------------------------------------------------------------------

    static List<CheckLine> debugChunk(ServerLevel level, ChunkPos chunk) {
        List<CheckLine> out = new ArrayList<>();
        GenSnapshot snap = GenSnapshot.current();
        if (!snap.ready()) {
            out.add(line(RejectReason.DIMENSION, false, "structworkshop.wg.debug.not_ready"));
            return out;
        }
        GenSnapshot.DimIndex dim = snap.dim(level.dimension());
        if (dim == null || dim.isEmpty()) {
            out.add(line(RejectReason.DIMENSION, false, "structworkshop.wg.debug.no_entries",
                    level.dimension().location().toString()));
            return out;
        }
        LevelRegistry.LevelInfo li = LevelRegistry.forLevel(level);
        long seed = li.seed();
        int cx = chunk.x;
        int cz = chunk.z;
        int hits = 0;
        for (GenEntry e : dim.grid()) {
            int cellX = Math.floorDiv(cx, e.spacing);
            int cellZ = Math.floorDiv(cz, e.spacing);
            if (CandidateResolver.cellChunk(e, seed, cellX, cellZ) != CandidateResolver.pack(cx, cz)) {
                continue;
            }
            hits++;
            Judge.Verdict v = Judge.judge(li, snap, dim, e, -1, cx, cz);
            add(out, verdictLine(e.id, v));
        }
        if (li.fixed() != null) {
            for (FixedResolver.Solution s : li.fixed().solutionsNear(li, snap, dim, cx, cz, 0, true)) {
                if (s.cx() != cx || s.cz() != cz) {
                    continue;
                }
                hits++;
                Judge.Verdict v = Judge.judge(li, snap, dim, s.entry(), s.point(), cx, cz);
                add(out, verdictLine(s.entry().id + " #" + s.point(), v));
            }
        }
        if (hits == 0) {
            add(out, line(RejectReason.GRID, false, "structworkshop.wg.debug.no_grid",
                    String.valueOf(dim.grid().length + dim.fixedOrRings().length)));
        }
        Decision d = WorldgenServiceImpl.INSTANCE.decide(li, snap, cx, cz, li.generator(), li.rs(), li.heights());
        if (d != null) {
            add(out, line(RejectReason.GRID, true, "structworkshop.wg.debug.selected", d.entry().id,
                    d.origin().toShortString()));
        } else {
            add(out, line(RejectReason.GRID, false, "structworkshop.wg.debug.none_selected"));
        }
        return out;
    }

    private static CheckLine verdictLine(String id, Judge.Verdict v) {
        if (v.passed()) {
            return line(RejectReason.GRID, true, "structworkshop.wg.debug.entry_pass", id);
        }
        RejectReason r = v.reject() != null ? v.reject() : RejectReason.GRID;
        return new CheckLine(r, false, Component.translatable("structworkshop.wg.debug.entry_fail", id,
                Component.translatable(r.langKey())));
    }

    private static void add(List<CheckLine> out, CheckLine l) {
        if (out.size() < MAX_LINES) {
            out.add(l);
        }
    }

    private static CheckLine line(RejectReason r, boolean ok, String key, Object... args) {
        return new CheckLine(r, ok, Component.translatable(key, args));
    }

    // ------------------------------------------------------------------
    // debug generate
    // ------------------------------------------------------------------

    static CompletableFuture<List<Component>> generate(ServerLevel level, StructureEntry entry, BlockPos from,
                                                       int count) {
        int n = Mth.clamp(count <= 0 ? 20 : count, 1, 64);
        if (!GenSnapshotBuilder.allowedIn(entry, level.dimension())) {
            return CompletableFuture.completedFuture(List.of(Component.translatable(
                    "structworkshop.wg.debug.gen_no_dim", level.dimension().location().toString())));
        }
        if (!entry.naturalAllowed() || entry.template().hash().isEmpty()) {
            return CompletableFuture.completedFuture(List.of(Component.translatable(
                    RejectReason.TOO_BIG.langKey())));
        }
        MinecraftServer server = level.getServer();
        WorldgenServiceImpl.DraftContext ctx = WorldgenServiceImpl.draftContext(level, entry);
        List<Component> head = new ArrayList<>();
        GenEntry stored = GenSnapshot.current().byId().get(entry.id());
        if (stored == null || stored != ctx.entry()) {
            // 世界生成按已应用的参数走；拿草稿或停用的条目核实，结果多半对不上
            head.add(Component.translatable("structworkshop.wg.debug.gen_not_live", entry.id()));
        }
        CompletableFuture<List<Component>> out = new CompletableFuture<>();
        WgExecutors.search().execute(() -> {
            List<Locator.Found> found;
            try {
                found = Locator.search(level, ctx, from.getX(), from.getZ(), Locator.MAX_RADIUS, n, false,
                        new CancelToken());
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: debug generate search failed", e);
                found = List.of();
            }
            List<Locator.Found> points = found;
            server.execute(() -> verify(level, entry, points, head, out));
        });
        return out;
    }

    private static void verify(ServerLevel level, StructureEntry entry, List<Locator.Found> points,
                               List<Component> head, CompletableFuture<List<Component>> out) {
        if (points.isEmpty()) {
            List<Component> l = new ArrayList<>(head);
            l.add(Component.translatable("structworkshop.wg.debug.gen_none", entry.id()));
            out.complete(l);
            return;
        }
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        for (Locator.Found f : points) {
            chunks.add(new ChunkPos(f.cx(), f.cz()));
            BoundingBox b = f.box();
            if (b != null) {
                for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) {
                    for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) {
                        chunks.add(new ChunkPos(x, z));
                    }
                }
            }
        }
        List<Component> lines = new ArrayList<>(head);
        int[] ok = {0};
        Structure[] carriers = Locator.carriers(level);
        PlaceJob job = PlaceJob.custom(level, new ArrayList<>(chunks), Math.max(120, chunks.size()), () -> {
            List<Runnable> slices = new ArrayList<>();
            for (Locator.Found f : points) {
                slices.add(() -> {
                    Component c = check(level, entry, carriers, f);
                    if (c == null) {
                        ok[0]++;
                    } else {
                        lines.add(c);
                    }
                });
            }
            return slices;
        }, () -> new PlaceOutcome(PlaceStatus.PLACED, List.of(), null, false));
        PlaceJob.submit(job);
        job.future().whenComplete((o, e) -> {
            if (o != null && o.status() != PlaceStatus.PLACED) {
                lines.add(Component.translatable("structworkshop.wg.debug.gen_timeout"));
            }
            lines.add(Component.translatable("structworkshop.wg.debug.gen_summary", String.valueOf(ok[0]),
                    String.valueOf(points.size())));
            out.complete(lines);
        });
    }

    /** 核实一个点；通过返回 null，否则返回一行原因。 */
    private static Component check(ServerLevel level, StructureEntry entry, Structure[] carriers, Locator.Found f) {
        String at = (f.cx() * 16 + 8) + ", " + (f.cz() * 16 + 8);
        LevelChunk chunk = level.getChunkSource().getChunkNow(f.cx(), f.cz());
        if (chunk == null) {
            return Component.translatable("structworkshop.wg.debug.gen_unloaded", at);
        }
        WorkshopPiece piece = Locator.pieceIn(chunk, carriers, entry.id());
        if (piece == null) {
            return Component.translatable("structworkshop.wg.debug.gen_missing", at, f.verified()
                    ? Component.translatable("structworkshop.wg.locate.verified")
                    : Component.translatable("structworkshop.wg.locate.predicted"));
        }
        PieceData d = piece.data();
        SwTemplate t = SwServices.library().resolveTemplate(d.hash(), d.sid(), level.getServer());
        if (t == null) {
            return Component.translatable("structworkshop.wg.debug.gen_template", at, d.hash());
        }
        int[] r = compare(level, t, d);
        int compared = r[0];
        int bad = r[1];
        if (bad > Math.max(4, compared / 50)) {
            return Component.translatable("structworkshop.wg.debug.gen_blocks", d.origin().toShortString(),
                    String.valueOf(bad), String.valueOf(compared));
        }
        return null;
    }

    /**
     * 按 5.6 的变换比对模板和世界里的方块（只比方块种类，不比属性：连接状态、含水会变）。
     * 跳过空位、空气（之后可能积雪）、放置时跳过的方块、受老化 / 替换影响的方块；完整度 &lt; 1 时只比方块实体和受保护的方块；
     * soft 覆盖不比（本来就可能没写进去）。返回 {比了多少, 不一样的}。
     */
    static int[] compare(ServerLevel level, SwTemplate t, PieceData d) {
        StructureEntry.BlockRules rules = d.blocks();
        if (rules.overwrite() == OverwriteMode.SOFT) {
            return new int[]{0, 0};
        }
        BlockState[] pal = t.palette(d.rotation(), d.mirror());
        List<Predicate<BlockState>> skip = new ArrayList<>();
        for (String s : rules.ignore()) {
            skip.add(Placer.matcher(s));
        }
        for (StructureEntry.Replace rp : rules.replace()) {
            skip.add(Placer.matcher(rp.from()));
        }
        boolean partial = rules.integrity() < 1f;
        int sx = t.sizeX();
        int sy = t.sizeY();
        int sz = t.sizeZ();
        int[] loc = new int[2];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int compared = 0;
        int bad = 0;
        BlockPos o = d.origin();
        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    int lin = t.linear(x, y, z);
                    int idx = t.indexAt(lin);
                    if (idx == SwTemplate.VOID || t.missing(idx)) {
                        continue;
                    }
                    BlockState raw = t.state(idx);
                    if (raw.isAir() || anyMatch(skip, raw)) {
                        continue;
                    }
                    if (rules.aging() > 0f && AgingTable.ages(pal[idx])) {
                        continue;
                    }
                    if (partial && !(rules.protectBlockEntities() && t.blockEntityAt(lin) != null)) {
                        continue;
                    }
                    Transforms.forward(x, z, sx, sz, d.rotation(), d.mirror(), loc);
                    pos.set(o.getX() + loc[0], o.getY() + y, o.getZ() + loc[1]);
                    if (pos.getY() <= level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() - 1) {
                        continue;
                    }
                    Block want = pal[idx].getBlock();
                    compared++;
                    if (level.getBlockState(pos).getBlock() != want) {
                        bad++;
                    }
                }
            }
        }
        return new int[]{compared, bad};
    }

    private static boolean anyMatch(List<Predicate<BlockState>> list, BlockState s) {
        for (Predicate<BlockState> p : list) {
            if (p.test(s)) {
                return true;
            }
        }
        return false;
    }
}
