package pers.roinflam.structworkshop.gametest.worldgen;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.MinecartChest;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.worldgen.PlaceJob;
import pers.roinflam.structworkshop.worldgen.UndoStore;

/** 撤销试放：分多 tick 放置时的记录、自己会变的方块实体、跳过的格另存。 */
public final class TestUndo {
    private static final String XL = "empty_xl";
    private static final StructureEntry.TerrainRules BARE = new StructureEntry.TerrainRules(TerrainAdjustment.NONE,
            WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.NONE,
            ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 1), new StructureEntry.Clear(ClearMode.NONE, 0),
            TerrainFit.ON);
    private static final StructureEntry.BlockRules EXACT = new StructureEntry.BlockRules(PlaceAir.CLEAR,
            OverwriteMode.ALL, 1f, List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());

    private TestUndo() {
    }

    private static void check(boolean ok, String msg) {
        TestWorldgen.check(ok, msg);
    }

    /** rel 附近、x 和 z 都落在区块第 14 格的绝对坐标：4 格宽的东西正好横跨 2×2 个区块。 */
    static BlockPos aligned(GameTestHelper helper, BlockPos rel) {
        BlockPos a = helper.absolutePos(rel);
        int dx = Math.floorMod(14 - a.getX(), 16);
        int dz = Math.floorMod(14 - a.getZ(), 16);
        return a.offset(dx, 0, dz);
    }

    static CompoundTag items(String id, int count) {
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) 0);
        item.putString("id", id);
        item.putInt("count", count);
        ListTag list = new ListTag();
        list.add(item);
        CompoundTag nbt = new CompoundTag();
        nbt.put("Items", list);
        return nbt;
    }

    static int countIn(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return -1;
        }
        ListTag list = be.saveWithoutMetadata(level.registryAccess()).getList("Items", 10);
        int n = 0;
        for (int i = 0; i < list.size(); i++) {
            n += list.getCompound(i).getInt("count");
        }
        return n;
    }

    /** 掉在 pos 附近的某种物品一共多少个，数完收走。 */
    static int collectDrops(ServerLevel level, BlockPos pos, Item item) {
        int n = 0;
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3))) {
            if (e.getItem().is(item)) {
                n += e.getItem().getCount();
            }
            e.discard();
        }
        return n;
    }

    static Path storeDir(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID)
                .resolve("test-undo-" + System.nanoTime());
    }

    static void deleteTree(Path dir) throws java.io.IOException {
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.walk(dir)) {
                s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    /**
     * 每 tick 只放一片：放置途中有人从还没放到的别人箱子里拿走 2 个、往已经放下的模板箱子里放进 1 个、外圈箱子被漏斗加了 4 个。
     * 撤销后别人的箱子是写到它那一刻的样子（拿走的不会变回来），放下后被动过的箱子和外圈箱子都不碰；
     * 跳过的格另存一份，再撤销时把那只箱子打掉、东西掉在原地，再还原。
     */
    @GameTest(template = XL, timeoutTicks = 300)
    public static void undoAcrossTicksKeepsItemCounts(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = aligned(helper, new BlockPos(6, 2, 6));
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(4, 2, 4));
            b.set(0, 0, 0, Blocks.CHEST.defaultBlockState());
            b.blockEntity(0, 0, 0, items("minecraft:diamond", 4));
            b.set(3, 0, 3, Blocks.AIR.defaultBlockState());
            b.set(1, 1, 1, Blocks.STONE.defaultBlockState());
            b.set(2, 1, 2, Blocks.STONE.defaultBlockState());
            SwTemplate t = b.build().withHash("ticks000");
            PieceData pd = TestPlacement.piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            PlaceJob.Region region = PlaceJob.Region.of(pd, level);
            BlockPos placedChest = origin;
            BlockPos theirs = origin.offset(3, 0, 3);
            BlockPos ring = origin.offset(-1, 0, 2);
            check(region.box().isInside(ring) && !pd.box().isInside(ring), "外圈那一格应该在记录范围里、结构外");
            level.setBlock(theirs, Blocks.CHEST.defaultBlockState(), 3);
            level.getBlockEntity(theirs).loadWithComponents(items("minecraft:diamond", 5), level.registryAccess());
            level.setBlock(ring, Blocks.CHEST.defaultBlockState(), 3);
            level.getBlockEntity(ring).loadWithComponents(items("minecraft:diamond", 2), level.registryAccess());
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceJob job = PlaceJob.place(level, owner, t, pd, region, store, List.of());
                PlaceJob.runSlices(job, 1);
                check(!job.future().isDone(), "应该还没放完");
                check(countIn(level, placedChest) == 4, "第一片应该放下了模板的箱子：" + countIn(level, placedChest));
                check(countIn(level, theirs) == 5, "别人的箱子在最后一片，还没放到");

                level.getBlockEntity(theirs).loadWithComponents(items("minecraft:diamond", 3), level.registryAccess());
                level.getBlockEntity(placedChest).loadWithComponents(items("minecraft:diamond", 5), level.registryAccess());
                level.getBlockEntity(ring).loadWithComponents(items("minecraft:diamond", 6), level.registryAccess());

                int ticks = PlaceJob.runTicked(job, 1L);
                PlaceOutcome out = job.future().getNow(null);
                check(out != null && out.status() == PlaceStatus.PLACED && out.undoable(), "放置应该成功：" + out);
                check(ticks >= 3, "剩下三片应该分三个 tick：" + ticks);
                check(level.getBlockState(theirs).isAir(), "别人的箱子应该被模板的空气盖掉");

                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                check(u.status() == PlaceStatus.PLACED, "撤销应该成功：" + u);
                check(countIn(level, theirs) == 3, "别人的箱子应该还原成被盖掉那一刻的 3 个：" + countIn(level, theirs));
                check(level.getBlockState(placedChest).is(Blocks.CHEST) && countIn(level, placedChest) == 5,
                        "放下后被存取过的箱子不该被撤销动：" + countIn(level, placedChest));
                check(countIn(level, ring) == 6, "放置没碰过的外圈箱子不该被撤销动：" + countIn(level, ring));
                check(u.checks().stream().anyMatch(l -> !l.ok()), "回复里应该写明跳过了格子：" + u.checks());
                check(u.undoable(), "跳过的格应该另存成一份撤销记录");

                check(store.count(owner).get(20, TimeUnit.SECONDS) == 1, "应该只剩跳过的那一份");
                UndoStore.Loaded rest = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(rest != null && rest.record().residual(), "剩下的应该是跳过的格");
                PlaceOutcome u2 = PlaceJob.runNow(PlaceJob.restore(level, owner, rest, store));
                check(u2.status() == PlaceStatus.PLACED, "再撤销应该成功：" + u2);
                check(level.getBlockState(placedChest).isAir(), "再撤销后应该还原成放置前的空气");
                int dropped = collectDrops(level, placedChest, Items.DIAMOND);
                check(dropped == 5, "被打掉的箱子里的 5 个应该掉在原地：" + dropped);
                check(store.count(owner).get(20, TimeUnit.SECONDS) == 0, "都还原了就不该再剩快照");
            } finally {
                deleteTree(dir);
            }
        });
    }

    /**
     * 熔炉烧着时计时自己会变，不算被人动过，撤销照常还原它盖掉的箱子；物品被换过的熔炉跳过，
     * 它盖掉的箱子进剩余快照，再撤销时熔炉连同里面的东西掉在原地，箱子原样回来。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoIgnoresSelfChangingData(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = helper.absolutePos(new BlockPos(8, 2, 8));
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 1, 1));
            b.set(0, 0, 0, Blocks.FURNACE.defaultBlockState());
            b.blockEntity(0, 0, 0, items("minecraft:raw_iron", 8));
            b.set(2, 0, 0, Blocks.FURNACE.defaultBlockState());
            b.blockEntity(2, 0, 0, items("minecraft:raw_iron", 8));
            SwTemplate t = b.build().withHash("furnace0");
            PieceData pd = TestPlacement.piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            BlockPos burning = origin;
            BlockPos emptied = origin.offset(2, 0, 0);
            level.setBlock(burning, Blocks.CHEST.defaultBlockState(), 3);
            level.getBlockEntity(burning).loadWithComponents(items("minecraft:diamond", 2), level.registryAccess());
            level.setBlock(emptied, Blocks.CHEST.defaultBlockState(), 3);
            level.getBlockEntity(emptied).loadWithComponents(items("minecraft:diamond", 7), level.registryAccess());
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level),
                        store, List.of()));
                check(out.undoable(), "放置应该能撤销：" + out);
                CompoundTag lit = level.getBlockEntity(burning).saveWithoutMetadata(level.registryAccess());
                lit.putShort("BurnTime", (short) 120);
                lit.putShort("CookTime", (short) 40);
                level.getBlockEntity(burning).loadWithComponents(lit, level.registryAccess());
                level.getBlockEntity(emptied).loadWithComponents(items("minecraft:raw_iron", 3), level.registryAccess());

                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                check(level.getBlockState(burning).is(Blocks.CHEST) && countIn(level, burning) == 2,
                        "只是计时变了的熔炉应该照常撤销，箱子还原：" + level.getBlockState(burning));
                check(level.getBlockState(emptied).is(Blocks.FURNACE) && countIn(level, emptied) == 3,
                        "物品被动过的熔炉不该被撤销盖掉");
                check(u.checks().stream().filter(l -> !l.ok()).count() == 2, "应该报跳过 1 格并另存：" + u.checks());

                UndoStore.Loaded rest = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(rest != null && rest.record().residual(), "被跳过的格应该另存成一份");
                PlaceJob.runNow(PlaceJob.restore(level, owner, rest, store));
                check(level.getBlockState(emptied).is(Blocks.CHEST) && countIn(level, emptied) == 7,
                        "再撤销后被盖掉的箱子应该原样回来：" + countIn(level, emptied));
                check(collectDrops(level, emptied, Items.RAW_IRON) == 3, "熔炉里现有的 3 个应该掉在原地");
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 试炼刷怪笼被玩家激活过（记了玩家、刷过怪、进了冷却），撤销照常拆掉它，不另存剩余快照。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoIgnoresTrialSpawnerProgress(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = helper.absolutePos(new BlockPos(8, 2, 8));
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 1));
            b.set(0, 0, 0, Blocks.TRIAL_SPAWNER.defaultBlockState());
            b.blockEntity(0, 0, 0, new CompoundTag());
            SwTemplate t = b.build().withHash("trial0");
            PieceData pd = TestPlacement.piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            level.setBlock(origin, Blocks.AIR.defaultBlockState(), 3);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level),
                        store, List.of()));
                check(out.undoable(), "放置应该能撤销：" + out);
                check(level.getBlockState(origin).is(Blocks.TRIAL_SPAWNER), "应该放下试炼刷怪笼");
                CompoundTag used = level.getBlockEntity(origin).saveWithoutMetadata(level.registryAccess());
                ListTag players = new ListTag();
                players.add(NbtUtils.createUUID(UUID.randomUUID()));
                used.put("registered_players", players);
                used.putLong("cooldown_ends_at", level.getGameTime() + 36000L);
                used.putInt("total_mobs_spawned", 6);
                level.getBlockEntity(origin).loadWithComponents(used, level.registryAccess());

                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                check(level.getBlockState(origin).isAir(), "激活过的试炼刷怪笼应该照常撤掉：" + level.getBlockState(origin));
                check(u.checks().stream().allMatch(l -> l.ok()), "不该报跳过：" + u.checks());
                check(store.claimLatest(owner).get(20, TimeUnit.SECONDS) == null, "不该另存剩余快照");
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 撤销一次；还剩快照（跳过的格另存的那份）就再撤一次。返回第二次是否真的撤了。 */
    private static boolean undoTwice(ServerLevel level, UUID owner, UndoStore store) throws Exception {
        UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
        check(loaded != null, "应该有一份撤销记录");
        PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
        UndoStore.Loaded rest = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
        if (rest == null) {
            return false;
        }
        PlaceJob.runNow(PlaceJob.restore(level, owner, rest, store));
        return true;
    }

    /** 掉在 pos 附近的物品按种类数个数，数完收走。 */
    private static java.util.Map<Item, Integer> drops(ServerLevel level, BlockPos pos) {
        java.util.Map<Item, Integer> out = new java.util.HashMap<>();
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4))) {
            out.merge(e.getItem().getItem(), e.getItem().getCount(), Integer::sum);
            e.discard();
        }
        return out;
    }

    /**
     * 大箱子一半在结构里、另一半在结构外一格：放置把外面那半改成单箱（东西还在里面），之后有人从里面拿走 4 个。
     * 撤销两次后，两半箱子里的、掉在地上的、被拿走的加起来还是原来的 13 个，箱子也还是两只。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoTwiceKeepsNeighbourChestCount(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos inside = helper.absolutePos(new BlockPos(8, 2, 8));
            BlockPos outside = inside.west();
            // 朝北的大箱子：RIGHT 那半连西边，LEFT 那半连东边
            level.setBlock(outside, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
                    .setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
            level.setBlock(inside, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
                    .setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
            level.getBlockEntity(outside).loadWithComponents(items("minecraft:diamond", 10), level.registryAccess());
            level.getBlockEntity(inside).loadWithComponents(items("minecraft:diamond", 3), level.registryAccess());
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 1));
            b.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            SwTemplate t = b.build().withHash("dblchst0");
            PieceData pd = TestPlacement.piece(t, inside, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level),
                        store, List.of()));
                check(out.undoable(), "放置应该能撤销：" + out);
                check(level.getBlockState(outside).getValue(ChestBlock.TYPE) == ChestType.SINGLE,
                        "结构外那半应该被形状更新改成单箱：" + level.getBlockState(outside));
                check(countIn(level, outside) == 10, "单箱里的东西应该还在：" + countIn(level, outside));
                level.getBlockEntity(outside).loadWithComponents(items("minecraft:diamond", 6), level.registryAccess());
                int taken = 4;

                boolean second = undoTwice(level, owner, store);
                java.util.Map<Item, Integer> d = drops(level, inside);
                int diamonds = Math.max(0, countIn(level, inside)) + Math.max(0, countIn(level, outside))
                        + d.getOrDefault(Items.DIAMOND, 0) + taken;
                int chests = (level.getBlockState(inside).is(Blocks.CHEST) ? 1 : 0)
                        + (level.getBlockState(outside).is(Blocks.CHEST) ? 1 : 0) + d.getOrDefault(Items.CHEST, 0);
                check(diamonds == 13, "钻石总数应该还是 13：" + diamonds + "，掉落 " + d);
                check(chests == 2, "箱子应该还是两只：" + chests);
                check(!second, "只改了形状的那半不该另存成剩余快照");
                check(countIn(level, inside) == 3, "结构里那半应该还原出原来的 3 个：" + countIn(level, inside));
                check(level.getBlockState(outside).getValue(ChestBlock.TYPE) == ChestType.LEFT,
                        "结构外那半应该改回大箱子：" + level.getBlockState(outside));
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 铁栏杆、栅栏挨着被放置挖空的格：形状被改后有人拆掉，撤销两次不该多出一个。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoTwiceKeepsShapeUpdatedNeighbours(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos inside = helper.absolutePos(new BlockPos(8, 2, 8));
            BlockPos bars = inside.west();
            BlockPos fence = inside.north();
            level.setBlock(inside, Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(bars, Block.updateFromNeighbourShapes(Blocks.IRON_BARS.defaultBlockState(), level, bars), 3);
            level.setBlock(fence, Block.updateFromNeighbourShapes(Blocks.OAK_FENCE.defaultBlockState(), level, fence),
                    3);
            check(level.getBlockState(bars).getValue(IronBarsBlock.EAST), "铁栏杆一开始应该连着石头");
            check(level.getBlockState(fence).getValue(FenceBlock.SOUTH), "栅栏一开始应该连着石头");
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 1));
            b.set(0, 0, 0, Blocks.AIR.defaultBlockState());
            SwTemplate t = b.build().withHash("edgeblk0");
            PieceData pd = TestPlacement.piece(t, inside, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level),
                        store, List.of()));
                check(out.undoable(), "放置应该能撤销：" + out);
                check(level.getBlockState(inside).isAir(), "结构那一格应该被挖空");
                check(!level.getBlockState(bars).getValue(IronBarsBlock.EAST)
                        && !level.getBlockState(fence).getValue(FenceBlock.SOUTH), "两个邻格应该被形状更新断开");
                level.destroyBlock(bars, true);
                level.destroyBlock(fence, true);

                boolean second = undoTwice(level, owner, store);
                java.util.Map<Item, Integer> d = drops(level, inside);
                int barsTotal = (level.getBlockState(bars).is(Blocks.IRON_BARS) ? 1 : 0)
                        + d.getOrDefault(Items.IRON_BARS, 0);
                int fenceTotal = (level.getBlockState(fence).is(Blocks.OAK_FENCE) ? 1 : 0)
                        + d.getOrDefault(Items.OAK_FENCE, 0);
                check(barsTotal == 1, "铁栏杆应该还是一个：" + barsTotal + "，掉落 " + d);
                check(fenceTotal == 1, "栅栏应该还是一个：" + fenceTotal + "，掉落 " + d);
                check(!second, "只改了形状的邻格不该另存成剩余快照");
                check(level.getBlockState(inside).is(Blocks.STONE), "挖空的那一格应该还原成石头");
            } finally {
                deleteTree(dir);
            }
        });
    }

    private static SwTemplate cartTemplate(String hash) {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(5, 2, 1));
        for (int x = 0; x < 5; x++) {
            b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
        }
        for (int x : new int[]{0, 2}) {
            CompoundTag cart = items("minecraft:diamond", 4);
            cart.putString("id", "minecraft:chest_minecart");
            cart.putBoolean("NoGravity", true);
            b.entity(new SwTemplate.EntityInfo(new Vec3(x + 0.5, 1, 0.5), new BlockPos(x, 1, 0), cart));
        }
        CompoundTag stand = new CompoundTag();
        stand.putString("id", "minecraft:armor_stand");
        stand.putBoolean("NoGravity", true);
        b.entity(new SwTemplate.EntityInfo(new Vec3(4.5, 1, 0.5), new BlockPos(4, 1, 0), stand));
        return b.build().withHash(hash);
    }

    private static List<MinecartChest> carts(ServerLevel level, BlockPos origin) {
        List<MinecartChest> l = new java.util.ArrayList<>(level.getEntitiesOfClass(MinecartChest.class,
                new AABB(origin).inflate(6)));
        l.sort(Comparator.comparingDouble(MinecartChest::getX));
        return l;
    }

    private static boolean hasLine(PlaceOutcome u, String key) {
        return u.checks().stream().anyMatch(l -> !l.ok() && l.label().getContents() instanceof TranslatableContents tc
                && tc.getKey().equals(key));
    }

    /**
     * 撤销收实体：没人动过的运输矿车清空再收、东西不掉出来；里面东西被换过的留着、计数写进回复；
     * 没有物品的盔甲架照常收走。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoEntitiesKeepChangedContainers(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 6));
            SwTemplate t = cartTemplate("carts000");
            PieceData pd = TestPlacement.piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level),
                        store, List.of()));
                check(out.undoable(), "放置应该能撤销：" + out);
                List<MinecartChest> cs = carts(level, origin);
                check(cs.size() == 2, "应该放下两辆运输矿车：" + cs.size());
                List<ArmorStand> stands = level.getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(6));
                check(stands.size() == 1, "应该放下一个盔甲架");
                MinecartChest untouched = cs.get(0);
                MinecartChest touched = cs.get(1);
                touched.setItem(0, new ItemStack(Items.DIAMOND, 2));

                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(loaded.record().fingerprints() != null
                        && loaded.record().fingerprints().size() == loaded.record().entities().size(),
                        "新记录应给每个实体记一份指纹：" + loaded.record().fingerprints());
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                check(untouched.isRemoved(), "没人动过的矿车应该收走");
                check(stands.get(0).isRemoved(), "盔甲架应该收走");
                check(!touched.isRemoved() && touched.getItem(0).getCount() == 2, "东西被换过的矿车应该留着、东西不动");
                check(hasLine(u, "structworkshop.wg.undo.entities_kept"), "回复应写明留下了实体：" + u.checks());
                int dropped = collectDrops(level, origin, Items.DIAMOND);
                check(dropped == 0, "收矿车不该掉出东西：" + dropped);
                touched.clearContent();
                touched.discard();
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 没有指纹的旧记录：装着东西的运输矿车一律留着（判断不了是谁的东西），盔甲架照旧收走。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoLegacyRecordKeepsContainerEntities(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 6));
            SwTemplate t = cartTemplate("carts001");
            PieceData pd = TestPlacement.piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level), store, List.of()));
                List<MinecartChest> cs = carts(level, origin);
                List<ArmorStand> stands = level.getEntitiesOfClass(ArmorStand.class, new AABB(origin).inflate(6));
                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                UndoStore.Record r = loaded.record();
                UndoStore.Loaded legacy = new UndoStore.Loaded(new UndoStore.Record(r.n(), r.dim(), r.region(),
                        r.placed(), r.entities()), loaded.snapshot(), loaded.after());
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, legacy, store));
                check(cs.size() == 2 && cs.stream().noneMatch(MinecartChest::isRemoved), "旧记录里装着东西的矿车应该留着");
                check(stands.size() == 1 && stands.get(0).isRemoved(), "旧记录里的盔甲架照旧收走");
                check(hasLine(u, "structworkshop.wg.undo.entities_holding"), "回复应写明留下了装着东西的实体：" + u.checks());
                check(collectDrops(level, origin, Items.DIAMOND) == 0, "不该掉出东西");
                cs.forEach(c -> {
                    c.clearContent();
                    c.discard();
                });
            } finally {
                deleteTree(dir);
            }
        });
    }

    private static SwTemplate riderTemplate(String hash) {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 2, 1));
        for (int x = 0; x < 3; x++) {
            b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
        }
        CompoundTag sword = new CompoundTag();
        sword.putString("id", "minecraft:iron_sword");
        sword.putInt("count", 1);
        ListTag hands = new ListTag();
        hands.add(sword);
        hands.add(new CompoundTag());
        CompoundTag zombie = new CompoundTag();
        zombie.putString("id", "minecraft:zombie");
        zombie.putBoolean("NoAI", true);
        zombie.put("HandItems", hands);
        zombie.putUUID("UUID", UUID.randomUUID());
        ListTag riders = new ListTag();
        riders.add(zombie);
        CompoundTag chicken = new CompoundTag();
        chicken.putString("id", "minecraft:chicken");
        chicken.putBoolean("NoAI", true);
        chicken.putBoolean("NoGravity", true);
        chicken.put("Passengers", riders);
        b.entity(new SwTemplate.EntityInfo(new Vec3(1.5, 1, 0.5), new BlockPos(1, 1, 0), chicken));
        return b.build().withHash(hash);
    }

    /**
     * 骑着的乘客记进撤销记录、跟载具一起收走，剑不掉出来；同一结构放两次不撞 UUID。
     * 乘客的东西被换过就只留乘客，载具照收。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoTakesRidersWithVehicle(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos o1 = helper.absolutePos(new BlockPos(4, 2, 4));
            BlockPos o2 = helper.absolutePos(new BlockPos(4, 2, 12));
            SwTemplate t = riderTemplate("riders00");
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                for (BlockPos o : List.of(o1, o2)) {
                    PieceData pd = TestPlacement.piece(t, o, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                            StructureEntry.LootRules.DEFAULT);
                    PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level), store,
                            List.of()));
                }
                AABB all = AABB.encapsulatingFullBlocks(o1, o2).inflate(4);
                List<net.minecraft.world.entity.monster.Zombie> zombies = level.getEntitiesOfClass(
                        net.minecraft.world.entity.monster.Zombie.class, all);
                List<net.minecraft.world.entity.animal.Chicken> chickens = level.getEntitiesOfClass(
                        net.minecraft.world.entity.animal.Chicken.class, all);
                check(zombies.size() == 2 && chickens.size() == 2, "两次应各放一只鸡一只僵尸：鸡 " + chickens.size()
                        + "，僵尸 " + zombies.size());
                check(zombies.stream().allMatch(z -> z.getVehicle() instanceof net.minecraft.world.entity.animal.Chicken),
                        "僵尸应该骑在鸡上");
                check(zombies.get(0).getUUID() != null && !zombies.get(0).getUUID().equals(zombies.get(1).getUUID()),
                        "两只僵尸撞了 UUID");

                UndoStore.Loaded second = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(second.record().entities().size() == 2, "撤销记录应记到载具和乘客：" + second.record().entities());
                PlaceJob.runNow(PlaceJob.restore(level, owner, second, store));
                long left = level.getEntitiesOfClass(net.minecraft.world.entity.monster.Zombie.class,
                        new AABB(o2).inflate(4)).size() + level.getEntitiesOfClass(
                        net.minecraft.world.entity.animal.Chicken.class, new AABB(o2).inflate(4)).size();
                check(left == 0, "撤销后鸡和僵尸都该收走，还剩 " + left);
                check(collectDrops(level, o2, Items.IRON_SWORD) == 0, "收僵尸不该掉剑");

                net.minecraft.world.entity.monster.Zombie rider = level.getEntitiesOfClass(
                        net.minecraft.world.entity.monster.Zombie.class, new AABB(o1).inflate(4)).get(0);
                rider.getMainHandItem().set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                        net.minecraft.network.chat.Component.literal("x"));
                UndoStore.Loaded first = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, first, store));
                check(!rider.isRemoved() && rider.getMainHandItem().is(Items.IRON_SWORD), "剑被改过的僵尸应该留着、剑不动");
                check(level.getEntitiesOfClass(net.minecraft.world.entity.animal.Chicken.class,
                        new AABB(o1).inflate(4)).isEmpty(), "没人动过的鸡照收");
                check(hasLine(u, "structworkshop.wg.undo.entities_kept"), "回复应写明留下了实体：" + u.checks());
                check(collectDrops(level, o1, Items.IRON_SWORD) == 0, "不该掉剑");
                rider.discard();
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 自己放出来的乘客死了或下来了，载具照收；换成外来的乘客骑上去，载具才算被动过、留着。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoVehicleIgnoresOwnRiderLeaving(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            List<BlockPos> os = List.of(helper.absolutePos(new BlockPos(4, 2, 4)),
                    helper.absolutePos(new BlockPos(4, 2, 12)), helper.absolutePos(new BlockPos(12, 2, 4)));
            SwTemplate t = riderTemplate("riders01");
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            List<net.minecraft.world.entity.animal.Chicken> chickens = new java.util.ArrayList<>();
            List<net.minecraft.world.entity.monster.Zombie> zombies = new java.util.ArrayList<>();
            net.minecraft.world.entity.monster.Zombie stranger = null;
            try {
                for (BlockPos o : os) {
                    PieceData pd = TestPlacement.piece(t, o, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                            StructureEntry.LootRules.DEFAULT);
                    PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level), store,
                            List.of()));
                    AABB near = new AABB(o).inflate(3);
                    List<net.minecraft.world.entity.animal.Chicken> c = level.getEntitiesOfClass(
                            net.minecraft.world.entity.animal.Chicken.class, near);
                    List<net.minecraft.world.entity.monster.Zombie> z = level.getEntitiesOfClass(
                            net.minecraft.world.entity.monster.Zombie.class, near);
                    check(c.size() == 1 && z.size() == 1 && z.get(0).getVehicle() == c.get(0),
                            "每处应放下一只骑着僵尸的鸡：鸡 " + c.size() + "，僵尸 " + z.size());
                    chickens.add(c.get(0));
                    zombies.add(z.get(0));
                }
                zombies.get(0).discard();
                stranger = net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
                check(stranger != null, "外来僵尸没造出来");
                stranger.setNoAi(true);
                stranger.moveTo(chickens.get(0).position());
                level.addFreshEntity(stranger);
                check(stranger.startRiding(chickens.get(0), true), "外来僵尸没骑上鸡");
                zombies.get(1).discard();
                zombies.get(2).stopRiding();
                check(zombies.get(2).getVehicle() == null, "僵尸应该下来了");

                PlaceJob.runNow(PlaceJob.restore(level, owner, store.claimLatest(owner).get(20, TimeUnit.SECONDS),
                        store));
                check(chickens.get(2).isRemoved() && zombies.get(2).isRemoved(), "乘客下来后鸡和僵尸都该收走");
                PlaceJob.runNow(PlaceJob.restore(level, owner, store.claimLatest(owner).get(20, TimeUnit.SECONDS),
                        store));
                check(chickens.get(1).isRemoved(), "乘客没了的鸡该收走");
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner,
                        store.claimLatest(owner).get(20, TimeUnit.SECONDS), store));
                check(!chickens.get(0).isRemoved() && !stranger.isRemoved(), "外来乘客骑着的鸡应该留着");
                check(hasLine(u, "structworkshop.wg.undo.entities_kept"), "回复应写明留下了实体：" + u.checks());
                for (BlockPos o : os) {
                    check(collectDrops(level, o, Items.IRON_SWORD) == 0, "收僵尸不该掉剑");
                }
            } finally {
                chickens.forEach(e -> e.discard());
                zombies.forEach(e -> e.discard());
                if (stranger != null) {
                    stranger.discard();
                }
                deleteTree(dir);
            }
        });
    }

    private static final BlockState CHEST_N = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,
            Direction.NORTH);

    /** 沿 x 排开的一行模板，null 是空位。 */
    private static SwTemplate row(String hash, BlockState... states) {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(states.length, 1, 1));
        for (int x = 0; x < states.length; x++) {
            if (states[x] != null) {
                b.set(x, 0, 0, states[x]);
            }
        }
        return b.build().withHash(hash);
    }

    private static PlaceOutcome placeWithUndo(ServerLevel level, UUID owner, SwTemplate t, BlockPos origin,
                                              UndoStore store) {
        PieceData pd = TestPlacement.piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                StructureEntry.LootRules.DEFAULT);
        return PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level), store, List.of()));
    }

    private static int chestAt(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.CHEST) ? 1 : 0;
    }

    /**
     * 模组容器的一种常见写法：连接状态也存进 NBT，形状更新改状态时数据跟着变。
     * failOnce 时下一次改状态抛出（状态已经改了），模拟模组代码在形状更新里出错。
     */
    static final class LinkChest extends ChestBlockEntity {
        final boolean link;
        boolean failOnce;

        LinkChest(BlockPos pos, BlockState state, boolean link) {
            super(pos, state);
            this.link = link;
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
            super.saveAdditional(tag, registries);
            if (link) {
                tag.putString("link", getBlockState().getValue(ChestBlock.TYPE).getSerializedName());
            }
        }

        @Override
        @SuppressWarnings("deprecation")
        public void setBlockState(BlockState state) {
            super.setBlockState(state);
            if (failOnce) {
                failOnce = false;
                throw new IllegalStateException("shape update failed");
            }
        }
    }

    private static LinkChest linkChest(ServerLevel level, BlockPos pos, int diamonds, boolean link) {
        LinkChest be = new LinkChest(pos, level.getBlockState(pos), link);
        level.setBlockEntity(be);
        be.loadWithComponents(items("minecraft:diamond", diamonds), level.registryAccess());
        check(level.getBlockEntity(pos) == be, "测试用方块实体应该放上了");
        return be;
    }

    /** 结构外那半大箱子被整个拆走（箱子和里面的东西都进了玩家手里）：撤销两次，箱子和钻石都不会多出来。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoTwiceAfterNeighbourChestBroken(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos inside = helper.absolutePos(new BlockPos(8, 2, 8));
            BlockPos outside = inside.west();
            level.setBlock(outside, CHEST_N.setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
            level.setBlock(inside, CHEST_N.setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
            level.getBlockEntity(outside).loadWithComponents(items("minecraft:diamond", 10), level.registryAccess());
            level.getBlockEntity(inside).loadWithComponents(items("minecraft:diamond", 3), level.registryAccess());
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = placeWithUndo(level, owner, row("brkchst0", Blocks.STONE.defaultBlockState()),
                        inside, store);
                check(out.undoable(), "放置应该能撤销：" + out);
                level.destroyBlock(outside, true);
                java.util.Map<Item, Integer> taken = drops(level, inside);
                check(taken.getOrDefault(Items.DIAMOND, 0) == 10 && taken.getOrDefault(Items.CHEST, 0) == 1,
                        "拆掉的那半应该掉出箱子和 10 个钻石：" + taken);

                undoTwice(level, owner, store);
                java.util.Map<Item, Integer> d = drops(level, inside);
                int diamonds = Math.max(0, countIn(level, inside)) + Math.max(0, countIn(level, outside))
                        + d.getOrDefault(Items.DIAMOND, 0) + 10;
                int chests = chestAt(level, inside) + chestAt(level, outside) + d.getOrDefault(Items.CHEST, 0) + 1;
                check(diamonds == 13, "钻石总数应该还是 13：" + diamonds + "，掉落 " + d);
                check(chests == 2, "箱子应该还是两只：" + chests + "，掉落 " + d);
                check(countIn(level, inside) == 3, "结构里那半应该还原出原来的 3 个：" + countIn(level, inside));
            } finally {
                deleteTree(dir);
            }
        });
    }

    /**
     * 模板在原物上写了同种方块：内容不同的箱子没人动过时原物照常还原；双台阶被换成单台阶、单台阶又被拆掉，
     * 两次撤销后双台阶回来；被盖掉的箱子位置有人自己补了一只同样内容的箱子，第二次撤销把补的那只连东西掉在原地，再还原原物。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoRestoresOriginalsUnderSameBlock(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 8));
            BlockPos chest = origin;
            BlockPos slab = origin.offset(2, 0, 0);
            BlockPos refilled = origin.offset(4, 0, 0);
            level.setBlock(chest, CHEST_N, 3);
            level.getBlockEntity(chest).loadWithComponents(items("minecraft:diamond", 5), level.registryAccess());
            level.setBlock(slab, Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE), 3);
            level.setBlock(refilled, CHEST_N, 3);
            level.getBlockEntity(refilled).loadWithComponents(items("minecraft:diamond", 4), level.registryAccess());
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(5, 1, 1));
            b.set(0, 0, 0, CHEST_N);
            b.blockEntity(0, 0, 0, items("minecraft:emerald", 2));
            b.set(2, 0, 0, Blocks.OAK_SLAB.defaultBlockState());
            b.set(4, 0, 0, Blocks.STONE.defaultBlockState());
            SwTemplate t = b.build().withHash("sameblk0");
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                check(placeWithUndo(level, owner, t, origin, store).undoable(), "放置应该能撤销");
                check(countIn(level, chest) == 2, "模板的箱子应该放下了：" + countIn(level, chest));
                check(level.getBlockState(slab).getValue(SlabBlock.TYPE) == SlabType.BOTTOM, "双台阶应该被换成单台阶");
                level.setBlock(slab, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(refilled, CHEST_N, 3);
                level.getBlockEntity(refilled).loadWithComponents(items("minecraft:diamond", 4), level.registryAccess());

                undoTwice(level, owner, store);
                check(level.getBlockState(chest).is(Blocks.CHEST) && countIn(level, chest) == 5
                        && level.getBlockEntity(chest).saveWithoutMetadata(level.registryAccess()).toString().contains("diamond"),
                        "没人动过的模板箱子应该还原成原来的 5 个钻石：" + countIn(level, chest));
                check(level.getBlockState(slab).is(Blocks.OAK_SLAB)
                        && level.getBlockState(slab).getValue(SlabBlock.TYPE) == SlabType.DOUBLE,
                        "双台阶应该还原：" + level.getBlockState(slab));
                java.util.Map<Item, Integer> d = drops(level, refilled);
                check(countIn(level, refilled) == 4, "被盖掉的箱子应该还原：" + countIn(level, refilled));
                check(d.getOrDefault(Items.DIAMOND, 0) == 4 && d.getOrDefault(Items.CHEST, 0) == 1,
                        "自己补上的箱子应该连东西掉在原地：" + d);
            } finally {
                deleteTree(dir);
            }
        });
    }

    /**
     * 结构外的混凝土粉末被模板的水变成混凝土：没人动的那块撤销时换回粉末；被挖走的那块撤销两次也不会凭空再还原一块粉末。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoConcretePowderNotDuplicated(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos inside = helper.absolutePos(new BlockPos(8, 2, 8));
            BlockPos mined = inside.west();
            BlockPos kept = inside.north();
            level.setBlock(mined, Blocks.WHITE_CONCRETE_POWDER.defaultBlockState(), 2);
            level.setBlock(kept, Blocks.WHITE_CONCRETE_POWDER.defaultBlockState(), 2);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                check(placeWithUndo(level, owner, row("powder00", Blocks.WATER.defaultBlockState()), inside, store)
                        .undoable(), "放置应该能撤销");
                check(level.getBlockState(mined).is(Blocks.WHITE_CONCRETE)
                        && level.getBlockState(kept).is(Blocks.WHITE_CONCRETE), "两块粉末应该被水变成混凝土");
                level.setBlock(mined, Blocks.AIR.defaultBlockState(), 2);
                int taken = 1;

                undoTwice(level, owner, store);
                int total = taken;
                for (BlockPos p : List.of(mined, kept)) {
                    BlockState s = level.getBlockState(p);
                    total += s.is(Blocks.WHITE_CONCRETE_POWDER) || s.is(Blocks.WHITE_CONCRETE) ? 1 : 0;
                }
                check(total == 2, "粉末 / 混凝土加起来应该还是两块：" + total + "，挖走的那格 "
                        + level.getBlockState(mined));
                check(level.getBlockState(kept).is(Blocks.WHITE_CONCRETE_POWDER), "没人动的那块应该换回粉末："
                        + level.getBlockState(kept));
                check(!level.getBlockState(inside).is(Blocks.WATER), "模板的水应该撤掉");
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 旧版本写的撤销记录（json 里没有格式版本、或者没有放置后的样子）：拒绝撤销并提示，文件留着、世界不动。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoRefusesLegacyRecords(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos at = helper.absolutePos(new BlockPos(8, 2, 8));
            level.setBlock(at, CHEST_N, 3);
            level.getBlockEntity(at).loadWithComponents(items("minecraft:diamond", 5), level.registryAccess());
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                check(placeWithUndo(level, owner, row("legacy00", Blocks.STONE.defaultBlockState()), at, store)
                        .undoable(), "放置应该能撤销");
                check(store.count(owner).get(20, TimeUnit.SECONDS) == 1, "应该存下一份");
                Path d = dir.resolve(owner.toString());
                Path json = d.resolve("1.json");
                com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(
                        Files.readString(json, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                o.remove("format");
                Files.writeString(json, o.toString(), java.nio.charset.StandardCharsets.UTF_8);
                for (int round = 0; round < 2; round++) {
                    UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                    check(loaded != null, "旧记录应该读得出来");
                    PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                    check(u.status() != PlaceStatus.PLACED && hasLine(u, "structworkshop.wg.undo.legacy"),
                            "旧记录应该拒绝撤销并说明：" + u);
                    check(level.getBlockState(at).is(Blocks.STONE), "旧记录不该动世界：" + level.getBlockState(at));
                    check(store.count(owner).get(20, TimeUnit.SECONDS) == 1, "旧记录的文件应该留着");
                    // 第二轮：有格式版本、但没有放置后的样子
                    o.addProperty("format", 2);
                    Files.writeString(json, o.toString(), java.nio.charset.StandardCharsets.UTF_8);
                    Files.deleteIfExists(d.resolve("1.after.swt"));
                }
                check(collectDrops(level, at, Items.DIAMOND) == 0, "不该掉出东西");
            } finally {
                deleteTree(dir);
            }
        });
    }

    /**
     * 分片放置：大箱子两半分在两个区块、都在结构里，两片之间有人从另一半里拿走 4 个，第二片再把它换成模板的石头。
     * 这只箱子按模组容器的写法把连接状态存进 NBT。撤销两次后钻石、箱子都不多不少。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoAcrossSlicesKeepsModdedChestCount(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos a = aligned(helper, new BlockPos(6, 2, 6)).east();
            BlockPos b = a.east();
            check((a.getX() & 15) == 15 && (b.getX() & 15) == 0, "两半箱子应该分在两个区块");
            level.setBlock(a, CHEST_N.setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
            level.setBlock(b, CHEST_N.setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
            level.getBlockEntity(a).loadWithComponents(items("minecraft:diamond", 3), level.registryAccess());
            linkChest(level, b, 10, true);
            SwTemplate t = row("slicechs", Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState());
            PieceData pd = TestPlacement.piece(t, a, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceJob job = PlaceJob.place(level, owner, t, pd, PlaceJob.Region.of(pd, level), store, List.of());
                PlaceJob.runSlices(job, 1);
                check(!job.future().isDone(), "应该还没放完");
                // 另一半在结构里、之后会被模板盖掉，第一片不按它现在的样子更新形状
                check(level.getBlockState(b).is(Blocks.CHEST)
                        && level.getBlockState(b).getValue(ChestBlock.TYPE) == ChestType.RIGHT,
                        "第一片不该动结构里另一区块的那半箱子：" + level.getBlockState(b));
                level.getBlockEntity(b).loadWithComponents(items("minecraft:diamond", 6), level.registryAccess());
                int taken = 4;
                PlaceOutcome out = PlaceJob.runNow(job);
                check(out.status() == PlaceStatus.PLACED && out.undoable(), "放置应该成功：" + out);
                check(level.getBlockState(b).is(Blocks.STONE), "第二片应该放下石头");

                undoTwice(level, owner, store);
                java.util.Map<Item, Integer> d = drops(level, a);
                int diamonds = Math.max(0, countIn(level, a)) + Math.max(0, countIn(level, b))
                        + d.getOrDefault(Items.DIAMOND, 0) + taken;
                int chests = chestAt(level, a) + chestAt(level, b) + d.getOrDefault(Items.CHEST, 0);
                check(diamonds == 13, "钻石总数应该还是 13：" + diamonds + "，掉落 " + d);
                check(chests == 2, "箱子应该还是两只：" + chests + "，掉落 " + d);
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 边缘形状更新改结构外那半箱子时模组代码抛出：放置以出错结束，之后从箱子里拿东西、撤销两次，不会多出来。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoAfterShapeUpdateThrows(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos inside = helper.absolutePos(new BlockPos(8, 2, 8));
            BlockPos outside = inside.west();
            level.setBlock(outside, CHEST_N.setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
            level.setBlock(inside, CHEST_N.setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
            level.getBlockEntity(inside).loadWithComponents(items("minecraft:diamond", 3), level.registryAccess());
            linkChest(level, outside, 10, false).failOnce = true;
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = placeWithUndo(level, owner, row("shapeerr", Blocks.STONE.defaultBlockState()),
                        inside, store);
                check(out.status() == PlaceStatus.ERROR && out.undoable(), "放置应该出错结束、但能撤销：" + out);
                check(level.getBlockState(outside).getValue(ChestBlock.TYPE) == ChestType.SINGLE
                        && countIn(level, outside) == 10, "抛出前那半已经改成单箱、东西还在");
                level.getBlockEntity(outside).loadWithComponents(items("minecraft:diamond", 6), level.registryAccess());
                int taken = 4;

                undoTwice(level, owner, store);
                java.util.Map<Item, Integer> d = drops(level, inside);
                int diamonds = Math.max(0, countIn(level, inside)) + Math.max(0, countIn(level, outside))
                        + d.getOrDefault(Items.DIAMOND, 0) + taken;
                int chests = chestAt(level, inside) + chestAt(level, outside) + d.getOrDefault(Items.CHEST, 0);
                check(diamonds == 13, "钻石总数应该还是 13：" + diamonds + "，掉落 " + d);
                check(chests == 2, "箱子应该还是两只：" + chests + "，掉落 " + d);
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 模组容器把连接状态存进 NBT：结构外那半被形状更新改成单箱后有人拿走 4 个，撤销两次不会多出来，也不另存剩余快照。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoTwiceKeepsModdedNeighbourCount(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos inside = helper.absolutePos(new BlockPos(8, 2, 8));
            BlockPos outside = inside.west();
            level.setBlock(outside, CHEST_N.setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
            level.setBlock(inside, CHEST_N.setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
            level.getBlockEntity(inside).loadWithComponents(items("minecraft:diamond", 3), level.registryAccess());
            linkChest(level, outside, 10, true);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                check(placeWithUndo(level, owner, row("modchst0", Blocks.STONE.defaultBlockState()), inside, store)
                        .undoable(), "放置应该能撤销");
                check(level.getBlockState(outside).getValue(ChestBlock.TYPE) == ChestType.SINGLE,
                        "结构外那半应该被改成单箱");
                level.getBlockEntity(outside).loadWithComponents(items("minecraft:diamond", 6), level.registryAccess());
                int taken = 4;

                boolean second = undoTwice(level, owner, store);
                java.util.Map<Item, Integer> d = drops(level, inside);
                int diamonds = Math.max(0, countIn(level, inside)) + Math.max(0, countIn(level, outside))
                        + d.getOrDefault(Items.DIAMOND, 0) + taken;
                int chests = chestAt(level, inside) + chestAt(level, outside) + d.getOrDefault(Items.CHEST, 0);
                check(diamonds == 13, "钻石总数应该还是 13：" + diamonds + "，掉落 " + d);
                check(chests == 2, "箱子应该还是两只：" + chests + "，掉落 " + d);
                check(!second, "只改了形状的那半不该另存成剩余快照");
                check(level.getBlockState(outside).getValue(ChestBlock.TYPE) == ChestType.LEFT,
                        "结构外那半应该改回大箱子：" + level.getBlockState(outside));
            } finally {
                deleteTree(dir);
            }
        });
    }

    /**
     * 撤销写完第一个区块就停了：关服、出错时还没写的区块另存一份接着撤；崩服时开服按进度记录另存。
     * 已经写过的区块不再重放：还原后又被人拿走的东西不会再还原一次。
     */
    @GameTest(template = XL, timeoutTicks = 300)
    public static void interruptedUndoKeepsTheRest(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockPos origin = aligned(helper, new BlockPos(6, 2, 6));
            BlockPos first = origin;
            BlockPos last = origin.offset(3, 0, 0);
            check((first.getX() >> 4) != (last.getX() >> 4), "两只箱子应该分在两个区块");
            level.setBlock(first, CHEST_N, 3);
            level.getBlockEntity(first).loadWithComponents(items("minecraft:diamond", 2), level.registryAccess());
            level.setBlock(last, CHEST_N, 3);
            level.getBlockEntity(last).loadWithComponents(items("minecraft:diamond", 5), level.registryAccess());
            BlockState stone = Blocks.STONE.defaultBlockState();
            SwTemplate t = row("halfundo", stone, stone, stone, stone);
            Path dir = storeDir(level);
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                check(placeWithUndo(level, owner, t, origin, store).undoable(), "放置应该能撤销");
                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                PlaceJob r = PlaceJob.restore(level, owner, loaded, store);
                PlaceJob.runSlices(r, 2);
                PlaceJob.cancel(r);
                check(countIn(level, first) == 2 && level.getBlockState(last).is(Blocks.STONE),
                        "应该只还原了第一个区块");
                level.getBlockEntity(first).loadWithComponents(items("minecraft:diamond", 1), level.registryAccess());

                UndoStore.Loaded rest = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(rest != null && !rest.record().residual(), "还没写的区块应该另存成一份接着撤");
                PlaceJob.runNow(PlaceJob.restore(level, owner, rest, store));
                check(countIn(level, last) == 5, "后一个区块应该接着还原：" + countIn(level, last));
                check(countIn(level, first) == 1 && collectDrops(level, first, Items.DIAMOND) == 0,
                        "已经写过的区块不该重放：" + countIn(level, first));
                check(store.count(owner).get(20, TimeUnit.SECONDS) == 0, "都还原了就不该再剩快照");

                // 崩服：写完第一个区块进程就没了（这个活不收尾），开服时收拾
                check(placeWithUndo(level, owner, t, origin, store).undoable(), "再放一次应该能撤销");
                UndoStore.Loaded again = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                PlaceJob.runSlices(PlaceJob.restore(level, owner, again, store), 2);
                check(countIn(level, first) == 1 && level.getBlockState(last).is(Blocks.STONE),
                        "应该只还原了第一个区块");
                level.getBlockEntity(first).loadWithComponents(new CompoundTag(), level.registryAccess());
                store.dropStaleClaims();
                UndoStore.Loaded recovered = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(recovered != null, "开服时应该把还没写的区块另存成一份");
                PlaceJob.runNow(PlaceJob.restore(level, owner, recovered, store));
                check(countIn(level, last) == 5, "后一个区块应该接着还原：" + countIn(level, last));
                check(countIn(level, first) == 0 && collectDrops(level, first, Items.DIAMOND) == 0,
                        "已经写过的区块不该重放：" + countIn(level, first));
            } finally {
                deleteTree(dir);
            }
        });
    }
}
