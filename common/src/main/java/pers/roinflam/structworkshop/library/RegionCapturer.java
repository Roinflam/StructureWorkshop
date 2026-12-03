package pers.roinflam.structworkshop.library;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.DoubleConsumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.template.EntityCoords;
import pers.roinflam.structworkshop.template.EntityTimes;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.TemplateMeta;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 从世界里读出一块选区（设计 6.2）。原版 fillFromWorld 一口气同步读完、碰到没加载的区块当场加载，实体也不挑，
 * 所以自己写：先给每个区块挂一张不过期的票，等全部就绪；再在 tick 末尾按预算一片一片读（Y → Z → X）；
 * 读完收实体；最后在 IO 线程上做空气处理、数嵌入层数、拼模板。票在任何结束方式下都撤掉。
 *
 * <p>读取跨很多 tick，期间别人改了方块以读到时为准，不做原子快照。
 */
public final class RegionCapturer {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 不带超时的票：带超时的票过了寿命会被清掉，大选区永远凑不齐（设计 6.2 第 2 步）。 */
    public static final TicketType<ChunkPos> TICKET = TicketType.create("structworkshop",
            Comparator.comparingLong(ChunkPos::toLong));
    /** 全服同时进行的抓取上限；每人另限 1 个。 */
    public static final int MAX_GLOBAL = 2;
    private static final int CHECK_EVERY = 4096;

    /** 一次抓取的选项。ignore 是方块 ID 或 #标签；remap 是「源方块 → 目标方块」。 */
    public record Options(CaptureAir air, EntityFilter entities, List<String> ignore, boolean stripStructureBlocks,
                          boolean stripCommandBlocks, Map<Block, Block> remap, int maxEntities, long budgetNanos,
                          int chunkWaitTicks, String author) {
        /** 表单给的几项 + 配置里的其余项。 */
        public static Options of(CaptureAir air, EntityFilter entities, List<String> ignore, boolean stripStructure,
                                 String author) {
            return new Options(air, entities, ignore, stripStructure, SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get(),
                    parseRemap(SwConfig.CAPTURE_REMAP.get()), SwConfig.CAPTURE_MAX_ENTITIES.get(),
                    SwConfig.CAPTURE_TICK_BUDGET_MS.get() * 1_000_000L, SwConfig.CAPTURE_CHUNK_WAIT_SECONDS.get() * 20,
                    author);
        }

        public Options withRemap(Map<Block, Block> v) {
            return new Options(air, entities, ignore, stripStructureBlocks, stripCommandBlocks, v, maxEntities,
                    budgetNanos, chunkWaitTicks, author);
        }

        public Options withBudgetNanos(long v) {
            return new Options(air, entities, ignore, stripStructureBlocks, stripCommandBlocks, remap, maxEntities,
                    v, chunkWaitTicks, author);
        }
    }

    /** "源=目标" 列表解析成方块映射；两边有一个不认识的那条跳过（Lootr 没装时整组都不生效）。 */
    public static Map<Block, Block> parseRemap(List<? extends String> lines) {
        Map<Block, Block> out = new HashMap<>();
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            ResourceLocation from = ResourceLocation.tryParse(line.substring(0, eq).trim());
            ResourceLocation to = ResourceLocation.tryParse(line.substring(eq + 1).trim());
            if (from == null || to == null || !BuiltInRegistries.BLOCK.containsKey(from)
                    || !BuiltInRegistries.BLOCK.containsKey(to)) {
                continue;
            }
            out.put(BuiltInRegistries.BLOCK.get(from), BuiltInRegistries.BLOCK.get(to));
        }
        return out;
    }

    /** 抓取结果。 */
    public record Result(SwTemplate template, int strippedCommandBlocks, int strippedStructureBlocks, int groundLayer,
                         int entities) {
    }

    public enum Failure { UNLOADED, CANCELLED, ERROR }

    /** 抓取结束的回调：成功时 r 非空；失败时 f 非空，ERROR 时 cause 是抛出来的异常。 */
    @FunctionalInterface
    public interface Done {
        void accept(@Nullable Result r, @Nullable Failure f, @Nullable Throwable cause);
    }

    private enum Stage { WAIT, READ, DONE }

    /** 一个进行中的抓取。 */
    public final class Job {
        final @Nullable UUID owner;
        final ServerLevel level;
        final BoundingBox box;
        final Options opts;
        final DoubleConsumer progress;
        final Done done;
        final List<ChunkPos> chunks = new ArrayList<>();
        final int sx, sy, sz;
        // 区块齐了、开始读的时候才分配：排队等区块的、等超时失败的不占这块内存
        int[] idx;
        final Reference2IntOpenHashMap<BlockState> pal = new Reference2IntOpenHashMap<>();
        final List<BlockState> states = new ArrayList<>();
        final Int2ObjectMap<CompoundTag> blockEntities = new Int2ObjectOpenHashMap<>();
        final Set<Block> ignoreBlocks = new HashSet<>();
        final List<TagKey<Block>> ignoreTags = new ArrayList<>();
        final Map<Block, ResourceLocation> remapBeIds = new HashMap<>();
        Stage stage = Stage.WAIT;
        int waited;
        int cursor;
        int strippedCmd;
        int strippedStructure;
        int lastReported = -1;
        boolean ticketsHeld;

        Job(@Nullable UUID owner, ServerLevel level, BoundingBox box, Options opts, DoubleConsumer progress,
            Done done) {
            this.owner = owner;
            this.level = level;
            this.box = box;
            this.opts = opts;
            this.progress = progress;
            this.done = done;
            this.sx = box.getXSpan();
            this.sy = box.getYSpan();
            this.sz = box.getZSpan();
            pal.defaultReturnValue(-1);
            states.add(Blocks.STRUCTURE_VOID.defaultBlockState());
            for (String s : opts.ignore()) {
                boolean tag = s.startsWith("#");
                ResourceLocation rl = ResourceLocation.tryParse(tag ? s.substring(1) : s);
                if (rl == null) {
                    continue;
                }
                if (tag) {
                    ignoreTags.add(TagKey.create(Registries.BLOCK, rl));
                } else if (BuiltInRegistries.BLOCK.containsKey(rl)) {
                    ignoreBlocks.add(BuiltInRegistries.BLOCK.get(rl));
                }
            }
            for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
                for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                    chunks.add(new ChunkPos(cx, cz));
                }
            }
        }

        public @Nullable UUID owner() {
            return owner;
        }

        /** 已读的比例：等区块占前 10%，读方块占后 90%。 */
        public double fraction() {
            return stage == Stage.WAIT ? 0.0 : 0.1 + 0.9 * cursor / (double) Math.max(1L, (long) sx * sy * sz);
        }
    }

    /** 盒子横跨多少个区块（抓取时要挂票的个数）。 */
    public static int chunkCount(BoundingBox box) {
        long n = (long) ((box.maxX() >> 4) - (box.minX() >> 4) + 1) * ((box.maxZ() >> 4) - (box.minZ() >> 4) + 1);
        return (int) Math.min(Integer.MAX_VALUE, n);
    }

    private final Executor io;
    private final Executor main;
    private final List<Job> jobs = new ArrayList<>();

    /** io：拼模板的线程；main：回调回到的线程（服务端主线程）。 */
    public RegionCapturer(Executor io, Executor main) {
        this.io = io;
        this.main = main;
    }

    public int running() {
        return jobs.size();
    }

    public boolean busyFor(@Nullable UUID owner) {
        if (jobs.size() >= MAX_GLOBAL) {
            return true;
        }
        if (owner != null) {
            for (Job j : jobs) {
                if (owner.equals(j.owner)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 开始抓取；全服已有 2 个或这个人已有 1 个时返回 null（调用方回 BUSY）。主线程调用。
     * done 在主线程回调，结果和失败原因二选一非空。
     */
    public @Nullable Job start(@Nullable UUID owner, ServerLevel level, BoundingBox box, Options opts,
                               DoubleConsumer progress, Done done) {
        if (busyFor(owner)) {
            return null;
        }
        Job j = new Job(owner, level, box, opts, progress, done);
        ServerChunkCache cache = level.getChunkSource();
        for (ChunkPos p : j.chunks) {
            cache.addRegionTicket(TICKET, p, 0, p);
        }
        j.ticketsHeld = true;
        jobs.add(j);
        return j;
    }

    /** 取消某人的抓取（退出、失去权限、点了取消）。 */
    public void cancel(UUID owner) {
        for (Job j : new ArrayList<>(jobs)) {
            if (owner.equals(j.owner)) {
                finish(j, null, Failure.CANCELLED);
            }
        }
    }

    /** 关服：全部取消、撤票。 */
    public void cancelAll() {
        for (Job j : new ArrayList<>(jobs)) {
            finish(j, null, Failure.CANCELLED);
        }
    }

    /** 服务端 tick 末尾调用。等区块的任务各自查一遍；读方块的只做队首那个，整个队列共享一份预算。 */
    public void tick() {
        if (jobs.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        Iterator<Job> it = new ArrayList<>(jobs).iterator();
        boolean readDone = false;
        while (it.hasNext()) {
            Job j = it.next();
            if (j.stage == Stage.DONE) {
                continue;
            }
            try {
                if (j.stage == Stage.WAIT) {
                    waitChunks(j);
                }
                if (j.stage == Stage.READ && !readDone) {
                    readDone = true;
                    read(j, start);
                }
                report(j);
            } catch (RuntimeException e) {
                LOGGER.error("structworkshop: capture failed", e);
                finish(j, null, Failure.ERROR, e);
            }
        }
    }

    private void waitChunks(Job j) {
        ServerChunkCache cache = j.level.getChunkSource();
        for (ChunkPos p : j.chunks) {
            if (cache.getChunkNow(p.x, p.z) == null) {
                if (++j.waited > j.opts.chunkWaitTicks()) {
                    finish(j, null, Failure.UNLOADED);
                }
                return;
            }
        }
        j.idx = new int[j.sx * j.sy * j.sz];
        j.stage = Stage.READ;
    }

    private void report(Job j) {
        if (j.stage == Stage.DONE) {
            return;
        }
        int pct = (int) (j.fraction() * 100);
        if (pct != j.lastReported) {
            j.lastReported = pct;
            j.progress.accept(j.fraction());
        }
    }

    private void read(Job j, long start) {
        ServerChunkCache cache = j.level.getChunkSource();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int minX = j.box.minX(), minY = j.box.minY(), minZ = j.box.minZ();
        int total = j.idx.length;
        LevelChunk chunk = null;
        int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
        int since = 0;
        while (j.cursor < total) {
            int i = j.cursor;
            int x = i % j.sx;
            int z = (i / j.sx) % j.sz;
            int y = i / (j.sx * j.sz);
            int wx = minX + x, wy = minY + y, wz = minZ + z;
            if (chunk == null || (wx >> 4) != chunkX || (wz >> 4) != chunkZ) {
                chunkX = wx >> 4;
                chunkZ = wz >> 4;
                chunk = cache.getChunkNow(chunkX, chunkZ);
                if (chunk == null) {
                    finish(j, null, Failure.UNLOADED);
                    return;
                }
            }
            m.set(wx, wy, wz);
            j.idx[i] = classify(j, chunk, m, chunk.getBlockState(m), i);
            j.cursor++;
            if (++since >= CHECK_EVERY) {
                since = 0;
                if (System.nanoTime() - start >= j.opts.budgetNanos()) {
                    return;
                }
            }
        }
        captureEntities(j);
    }

    /** 一格方块按 6.2 第 3 步分类，返回调色板下标（0 = 空位）。 */
    private int classify(Job j, LevelChunk chunk, BlockPos pos, BlockState state, int linear) {
        if (state.is(Blocks.STRUCTURE_VOID) || j.ignoreBlocks.contains(state.getBlock())) {
            return SwTemplate.VOID;
        }
        for (TagKey<Block> t : j.ignoreTags) {
            if (state.is(t)) {
                return SwTemplate.VOID;
            }
        }
        if (j.opts.stripCommandBlocks() && isCommandBlock(state)) {
            j.strippedCmd++;
            return paletteIndex(j, Blocks.AIR.defaultBlockState());
        }
        if (j.opts.stripStructureBlocks() && (state.is(Blocks.STRUCTURE_BLOCK) || state.is(Blocks.JIGSAW))) {
            j.strippedStructure++;
            return paletteIndex(j, Blocks.AIR.defaultBlockState());
        }
        BlockState stored = state;
        Block target = j.opts.remap().get(state.getBlock());
        if (target != null) {
            stored = copyProperties(state, target.defaultBlockState());
        }
        if (state.hasBlockEntity()) {
            BlockEntity be = chunk.getBlockEntity(pos);
            if (be != null) {
                CompoundTag tag = be.saveWithId(chunk.getLevel().registryAccess());
                tag.remove("x");
                tag.remove("y");
                tag.remove("z");
                if (target != null) {
                    tag = remappedTag(j, tag, stored);
                }
                if (tag != null && j.opts.stripCommandBlocks()) {
                    CommandStrip.cleanBlockEntity(tag);
                }
                if (tag != null) {
                    j.blockEntities.put(linear, tag);
                }
            }
        }
        return paletteIndex(j, stored);
    }

    static boolean isCommandBlock(BlockState s) {
        return s.is(Blocks.COMMAND_BLOCK) || s.is(Blocks.CHAIN_COMMAND_BLOCK) || s.is(Blocks.REPEATING_COMMAND_BLOCK);
    }

    private static int paletteIndex(Job j, BlockState s) {
        int p = j.pal.getInt(s);
        if (p < 0) {
            p = j.states.size();
            j.states.add(s);
            j.pal.put(s, p);
        }
        return p;
    }

    /** 换了方块的方块实体：id 换成目标方块的，只留战利品表和种子（Lootr 自己的那套数据原版不认）。 */
    private static @Nullable CompoundTag remappedTag(Job j, CompoundTag src, BlockState target) {
        ResourceLocation id = j.remapBeIds.computeIfAbsent(target.getBlock(), b -> {
            if (b instanceof EntityBlock eb) {
                BlockEntity be = eb.newBlockEntity(BlockPos.ZERO, target);
                if (be != null) {
                    return BlockEntityType.getKey(be.getType());
                }
            }
            return null;
        });
        if (id == null) {
            return null;
        }
        CompoundTag out = new CompoundTag();
        out.putString("id", id.toString());
        if (src.contains("LootTable", Tag.TAG_STRING)) {
            out.putString("LootTable", src.getString("LootTable"));
        }
        if (src.contains("LootTableSeed", Tag.TAG_LONG)) {
            out.putLong("LootTableSeed", src.getLong("LootTableSeed"));
        }
        return out;
    }

    /** 同名、取值合法的属性照抄过去（朝向、半边、含水这些），其余用目标方块的默认值。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState copyProperties(BlockState from, BlockState to) {
        BlockState out = to;
        for (Property<?> p : from.getProperties()) {
            Property tp = to.getBlock().getStateDefinition().getProperty(p.getName());
            if (tp != null) {
                Comparable v = from.getValue(p);
                if (tp.getPossibleValues().contains(v)) {
                    out = out.setValue(tp, v);
                }
            }
        }
        return out;
    }

    private void captureEntities(Job j) {
        List<SwTemplate.EntityInfo> list = new ArrayList<>();
        if (j.opts.entities() != EntityFilter.NONE && j.opts.maxEntities() > 0) {
            AABB aabb = new AABB(j.box.minX(), j.box.minY(), j.box.minZ(), j.box.maxX() + 1, j.box.maxY() + 1,
                    j.box.maxZ() + 1);
            Vec3 origin = new Vec3(j.box.minX(), j.box.minY(), j.box.minZ());
            BlockPos min = new BlockPos(j.box.minX(), j.box.minY(), j.box.minZ());
            String dimId = j.level.dimension().location().toString();
            for (Entity e : j.level.getEntities((Entity) null, aabb, e -> accept(e, j.opts.entities()))) {
                if (list.size() >= j.opts.maxEntities()) {
                    break;
                }
                if (!aabb.contains(e.position())) {
                    continue;
                }
                CompoundTag tag = new CompoundTag();
                if (!e.save(tag)) {
                    continue;
                }
                if (j.opts.stripCommandBlocks()) {
                    if (CommandStrip.isCommandEntity(tag)) {
                        j.strippedCmd++;
                        continue;
                    }
                    CommandStrip.cleanEntity(tag);
                }
                tag.remove("UUID");
                // 家、蜂巢、拴绳桩这类绝对坐标改记成相对坐标，放置时跟着结构走
                EntityCoords.toRelative(tag, j.box, dimId);
                EntityTimes.toRelative(tag, j.level.getGameTime());
                list.add(new SwTemplate.EntityInfo(e.position().subtract(origin), e.blockPosition().subtract(min),
                        tag));
            }
        }
        j.stage = Stage.DONE;
        jobs.remove(j);
        releaseTickets(j);
        j.progress.accept(1.0);
        Snapshot snap = new Snapshot(j.idx, List.copyOf(j.states), new Int2ObjectOpenHashMap<>(j.blockEntities), list,
                j.sx, j.sy, j.sz, j.opts, j.level.dimension().location(),
                new BlockPos(j.box.minX(), j.box.minY(), j.box.minZ()), j.strippedCmd, j.strippedStructure);
        io.execute(() -> {
            Result r;
            try {
                r = assemble(snap);
            } catch (RuntimeException | OutOfMemoryError e) {
                LOGGER.error("structworkshop: cannot assemble captured template", e);
                main.execute(() -> j.done.accept(null, Failure.ERROR, e));
                return;
            }
            main.execute(() -> j.done.accept(r, null, null));
        });
    }

    /** Forge 上实体持久数据里这个键为 true = 刷怪笼刷出来的（{@link LibraryModule} 在刷出时记）。 */
    public static final String FROM_SPAWNER = SwIds.FROM_SPAWNER;
    /** 同上，刷出它的刷怪笼方块坐标（BlockPos.asLong）；刷怪笼是实体（刷怪笼矿车）时没有。 */
    public static final String SPAWNER_POS = SwIds.SPAWNER_POS;

    /**
     * 实体过滤（6.2 第 5 步）：玩家、掉落物、经验球、投射物、乘客永远不收；正在死的不收（/kill 之后还要躺 20 tick）；
     * 刷怪笼刷出来的怪不收（加载器记的刷出方式，或刷出时自己记的标记，见 Platform.isSpawnerMob），
     * 刷怪笼生成后自己会再刷，收进去就多一份。
     */
    public static boolean accept(Entity e, EntityFilter f) {
        if (e.isPassenger() || !acceptRider(e)) {
            return false;
        }
        boolean decor = e instanceof HangingEntity || e instanceof ArmorStand;
        return switch (f) {
            case NONE -> false;
            case DECOR -> decor;
            case NAMED_OR_LEASHED -> decor || (e instanceof Mob mob && (mob.hasCustomName() || mob.isLeashed()));
            case ALL_NON_PLAYER -> true;
        };
    }

    /** 骑着的乘客跟载具走、不看过滤档，其余规则和 {@link #accept} 一样。 */
    public static boolean acceptRider(Entity e) {
        if (e instanceof Player || e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof Projectile
                || e.isRemoved()) {
            return false;
        }
        if (e instanceof LivingEntity le && le.isDeadOrDying()) {
            return false;
        }
        return !(e instanceof Mob m && Platform.get().isSpawnerMob(m));
    }

    private record Snapshot(int[] idx, List<BlockState> states, Int2ObjectMap<CompoundTag> blockEntities,
                            List<SwTemplate.EntityInfo> entities, int sx, int sy, int sz, Options opts,
                            ResourceLocation dim, BlockPos min, int strippedCmd, int strippedStructure) {
    }

    /** IO 线程：空气处理、嵌入层数、拼模板。 */
    private static Result assemble(Snapshot s) {
        int n = s.states().size();
        boolean[] air = new boolean[n];
        boolean[] solid = new boolean[n];
        boolean[] terrain = new boolean[n];
        for (int i = 1; i < n; i++) {
            BlockState st = s.states().get(i);
            air[i] = st.isAir();
            solid[i] = SmartAir.solid(st);
            terrain[i] = solid[i] && SmartAir.terrain(st);
        }
        SmartAir.apply(s.idx(), s.sx(), s.sy(), s.sz(), air, s.opts().air());
        int ground = SmartAir.groundLayer(s.idx(), s.sx(), s.sy(), s.sz(), solid, terrain);
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(s.sx(), s.sy(), s.sz()));
        int[] idx = s.idx();
        for (int i = 0; i < idx.length; i++) {
            if (idx[i] != SwTemplate.VOID) {
                int x = i % s.sx();
                int z = (i / s.sx()) % s.sz();
                int y = i / (s.sx() * s.sz());
                b.set(x, y, z, s.states().get(idx[i]));
            }
        }
        for (Int2ObjectMap.Entry<CompoundTag> e : s.blockEntities().int2ObjectEntrySet()) {
            int i = e.getIntKey();
            if (idx[i] == SwTemplate.VOID || air[idx[i]]) {
                continue;
            }
            b.blockEntity(i % s.sx(), i / (s.sx() * s.sz()), (i / s.sx()) % s.sz(), e.getValue());
        }
        for (SwTemplate.EntityInfo e : s.entities()) {
            b.entity(e);
        }
        b.meta(new TemplateMeta(s.opts().author(), Instant.now(), s.dim(), s.min(), List.of()));
        SwTemplate t = b.build();
        return new Result(t, s.strippedCmd(), s.strippedStructure(), ground, s.entities().size());
    }

    private void finish(Job j, @Nullable Result r, @Nullable Failure f) {
        finish(j, r, f, null);
    }

    private void finish(Job j, @Nullable Result r, @Nullable Failure f, @Nullable Throwable cause) {
        if (j.stage == Stage.DONE && !jobs.contains(j)) {
            return;
        }
        j.stage = Stage.DONE;
        jobs.remove(j);
        releaseTickets(j);
        j.done.accept(r, f, cause);
    }

    private static void releaseTickets(Job j) {
        if (!j.ticketsHeld) {
            return;
        }
        j.ticketsHeld = false;
        ServerChunkCache cache = j.level.getChunkSource();
        for (ChunkPos p : j.chunks) {
            cache.removeRegionTicket(TICKET, p, 0, p);
        }
    }
}
