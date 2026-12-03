package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.ConflictPolicy;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.SaveForm;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.RegionCapturer;
import pers.roinflam.structworkshop.library.SaveService;
import pers.roinflam.structworkshop.library.SwCommands;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.library.SmartAir;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 抓取（设计 6.2）与保存（6.3）：带门洞的小屋按列判断空气、命令方块和结构方块剥离、capture.remap 换方块、
 * 实体过滤四档、分 tick 读取期间改方块不崩；从选区保存出一对文件、哈希对得上，纯中文名的递增 ID 和重名。
 */
public final class LibraryCaptureTests {
    private static final String XL = "empty_xl";

    private LibraryCaptureTests() {
    }

    /** 跑一次抓取直到结束（测试里 IO 和回调都是同步的，所以回调一定在循环里发生）。 */
    static RegionCapturer.Result capture(LbKit.Env env, GameTestHelper h, BlockPos relA, BlockPos relB,
                                         RegionCapturer.Options opts, Runnable betweenTicks) {
        RegionCapturer.Result[] out = new RegionCapturer.Result[1];
        RegionCapturer.Failure[] fail = new RegionCapturer.Failure[1];
        boolean[] done = {false};
        RegionCapturer.Job job = env.lib().saves().captureBox(h.getLevel(), h.absolutePos(relA), h.absolutePos(relB),
                opts, (r, f) -> {
                    out[0] = r;
                    fail[0] = f;
                    done[0] = true;
                });
        check(job != null, "抓取没有开始");
        for (int i = 0; i < 100000 && !done[0]; i++) {
            env.lib().capturer().tick();
            betweenTicks.run();
        }
        check(done[0] && out[0] != null, "抓取没有成功：" + fail[0]);
        return out[0];
    }

    private static RegionCapturer.Options opts(CaptureAir air, EntityFilter ent, boolean stripStructure) {
        return RegionCapturer.Options.of(air, ent, List.of(), stripStructure, "Roinflam");
    }

    /** 7×7 的木地板、圆石墙（北墙中间一个两格高的门洞）、木板屋顶。 */
    private static void buildHouse(GameTestHelper h) {
        for (int x = 10; x <= 16; x++) {
            for (int z = 10; z <= 16; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.OAK_PLANKS.defaultBlockState());
                h.setBlock(new BlockPos(x, 5, z), Blocks.SPRUCE_PLANKS.defaultBlockState());
                boolean wall = x == 10 || x == 16 || z == 10 || z == 16;
                for (int y = 2; y <= 4; y++) {
                    h.setBlock(new BlockPos(x, y, z), wall ? Blocks.COBBLESTONE.defaultBlockState()
                            : Blocks.AIR.defaultBlockState());
                }
            }
        }
        h.setBlock(new BlockPos(13, 2, 10), Blocks.AIR.defaultBlockState());
        h.setBlock(new BlockPos(13, 3, 10), Blocks.AIR.defaultBlockState());
    }

    private static boolean isVoid(SwTemplate t, int x, int y, int z) {
        return t.indexAt(x, y, z) == SwTemplate.VOID;
    }

    @GameTest(template = XL)
    public static void smartAirByColumn(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            buildHouse(helper);
            LbKit.Env env = LbKit.start(helper);
            try {
                BlockPos a = new BlockPos(9, 1, 9), b = new BlockPos(17, 8, 17);
                SwTemplate t = capture(env, helper, a, b, opts(CaptureAir.SMART, EntityFilter.NONE, true), () -> {
                }).template();
                check(t.size().getX() == 9 && t.size().getY() == 8 && t.size().getZ() == 9, "尺寸不对：" + t.size());
                check(!isVoid(t, 4, 2, 4) && t.stateAt(4, 2, 4).isAir(), "屋里的空气应保存");
                check(!isVoid(t, 4, 1, 1) && t.stateAt(4, 1, 1).isAir(), "门洞的空气在屋顶下面，应保存");
                check(isVoid(t, 4, 6, 4), "屋顶以上的空气不该保存");
                check(isVoid(t, 0, 2, 0), "整列没有方块的空气不该保存");
                check(t.stateAt(1, 1, 1).is(Blocks.COBBLESTONE) && t.stateAt(4, 4, 4).is(Blocks.SPRUCE_PLANKS),
                        "方块读错了");

                SwTemplate all = capture(env, helper, a, b, opts(CaptureAir.ALL, EntityFilter.NONE, true), () -> {
                }).template();
                check(!isVoid(all, 0, 2, 0) && !isVoid(all, 4, 6, 4), "全部保存时空气都要留");
                SwTemplate none = capture(env, helper, a, b, opts(CaptureAir.NONE, EntityFilter.NONE, true), () -> {
                }).template();
                check(isVoid(none, 4, 2, 4) && !isVoid(none, 1, 1, 1), "全部不保存时空气都变空位、方块照留");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 自动嵌入层数只算以天然地形为主的底层：刷铁塔的平滑石地板、砖砌地基和实心平台不算埋在地里。 */
    @GameTest(template = XL)
    public static void groundLayerCountsOnlyTerrain(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            SwTemplate.Builder tower = SwTemplate.builder(new net.minecraft.core.Vec3i(5, 6, 5));
            SwTemplate.Builder house = SwTemplate.builder(new net.minecraft.core.Vec3i(5, 6, 5));
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    tower.set(x, 0, z, Blocks.SMOOTH_STONE.defaultBlockState());
                    house.set(x, 0, z, Blocks.STONE.defaultBlockState());
                    house.set(x, 1, z, Blocks.DIRT.defaultBlockState());
                    for (int y = 1; y < 5; y++) {
                        tower.set(x, y, z, Blocks.STONE_BRICKS.defaultBlockState());
                    }
                    // 房子的地板层：圆石地板占了一大半，泥土不到一半，不算地面以下
                    house.set(x, 2, z, x == 0 || z == 0 ? Blocks.DIRT.defaultBlockState()
                            : Blocks.COBBLESTONE.defaultBlockState());
                }
            }
            int t = SmartAir.groundLayer(tower.build());
            check(t == 0, "塔底的平滑石和石砖不该算地面以下，实际 " + t);
            int h = SmartAir.groundLayer(house.build());
            check(h == 2, "房子底下的石头、泥土两层算地面以下，地板层不算，实际 " + h);
        });
    }

    @GameTest(template = XL)
    public static void stripAndRemap(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (int x = 2; x <= 7; x++) {
                helper.setBlock(new BlockPos(x, 1, 2), Blocks.STONE.defaultBlockState());
            }
            helper.setBlock(new BlockPos(2, 2, 2), Blocks.COMMAND_BLOCK.defaultBlockState());
            helper.setBlock(new BlockPos(3, 2, 2), Blocks.CHAIN_COMMAND_BLOCK.defaultBlockState());
            helper.setBlock(new BlockPos(4, 2, 2), Blocks.STRUCTURE_BLOCK.defaultBlockState());
            helper.setBlock(new BlockPos(5, 2, 2), Blocks.JIGSAW.defaultBlockState());
            helper.setBlock(new BlockPos(6, 2, 2), Blocks.BARREL.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BarrelBlock.FACING, Direction.EAST));
            helper.setBlock(new BlockPos(7, 2, 2), Blocks.STRUCTURE_VOID.defaultBlockState());
            BlockEntity be = helper.getBlockEntity(new BlockPos(6, 2, 2));
            check(be instanceof BarrelBlockEntity, "木桶没放上");
            ((BarrelBlockEntity) be).setLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                    ResourceLocation.parse("minecraft:chests/simple_dungeon")), 42L);
            LbKit.Env env = LbKit.start(helper);
            try {
                BlockPos a = new BlockPos(2, 1, 2), b = new BlockPos(7, 2, 2);
                RegionCapturer.Options o = opts(CaptureAir.ALL, EntityFilter.NONE, true)
                        .withRemap(Map.of(Blocks.BARREL, Blocks.CHEST));
                RegionCapturer.Result r = capture(env, helper, a, b, o, () -> {
                });
                SwTemplate t = r.template();
                check(r.strippedCommandBlocks() == 2 && r.strippedStructureBlocks() == 2,
                        "应去掉 2 个命令方块、2 个结构方块，实际 " + r.strippedCommandBlocks() + " / "
                                + r.strippedStructureBlocks());
                for (int x = 0; x < 4; x++) {
                    check(t.stateAt(x, 1, 0).isAir(), "第 " + x + " 格应换成空气");
                }
                check(isVoid(t, 5, 1, 0), "结构空位应记为空位");
                BlockState chest = t.stateAt(4, 1, 0);
                check(chest.is(Blocks.CHEST) && chest.getValue(net.minecraft.world.level.block.ChestBlock.FACING)
                        == Direction.EAST, "木桶应换成朝向相同的箱子：" + chest);
                CompoundTag nbt = t.blockEntityAt(t.linear(4, 1, 0));
                check(nbt != null && nbt.getString("id").equals("minecraft:chest")
                        && nbt.getString("LootTable").equals("minecraft:chests/simple_dungeon")
                        && nbt.getLong("LootTableSeed") == 42L && nbt.getAllKeys().size() == 3,
                        "换方块后方块实体应只留 id、LootTable、LootTableSeed：" + nbt);
                check(t.blockEntityAt(t.linear(0, 1, 0)) == null, "去掉的命令方块不该留方块实体");

                RegionCapturer.Result keep = capture(env, helper, a, b, opts(CaptureAir.ALL, EntityFilter.NONE, false),
                        () -> {
                        });
                check(keep.strippedStructureBlocks() == 0 && keep.template().stateAt(2, 1, 0).is(Blocks.STRUCTURE_BLOCK),
                        "表单关掉「去掉结构方块」时应保留");
                check(keep.strippedCommandBlocks() == 2, "命令方块不管表单怎么填都要去掉");
                check(keep.template().stateAt(4, 1, 0).is(Blocks.BARREL), "默认映射里没有木桶，应原样保留");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = XL, timeoutTicks = 200)
    public static void entityFilters(GameTestHelper helper) {
        // 测试区跨好几个区块，刚开服时有的区块实体还没读完（区段不可访问），getEntities 看不到那里新放的实体；
        // 四个角都能访问了再开测
        helper.startSequence().thenWaitUntil(() -> {
            for (BlockPos p : List.of(new BlockPos(20, 2, 20), new BlockPos(28, 2, 20), new BlockPos(20, 2, 28),
                    new BlockPos(28, 2, 28))) {
                BlockPos at = helper.absolutePos(p);
                check(helper.getLevel().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at))
                        && helper.getLevel().isPositionEntityTicking(at), "实体区段还没加载");
            }
        }).thenExecute(() -> entityFiltersBody(helper));
    }

    private static void entityFiltersBody(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (int x = 20; x <= 28; x++) {
                for (int z = 20; z <= 28; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE.defaultBlockState());
                }
            }
            ArmorStand stand = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(21, 2, 21));
            Pig pig = helper.spawn(EntityType.PIG, new BlockPos(24, 2, 24));
            pig.setCustomName(Component.literal("佩奇"));
            pig.setNoAi(true);
            Cow cow = helper.spawn(EntityType.COW, new BlockPos(26, 2, 26));
            cow.setNoAi(true);
            var item = helper.spawn(EntityType.ITEM, new BlockPos(22, 2, 26));
            // GameTest 的世界会存盘、下次还用同一块地；实体是异步读回的，开测时清场清不到，
            // 上一次留下的盔甲架会混进这次的计数，所以测完自己收走
            LbKit.Env env = LbKit.start(helper);
            try {
                BlockPos a = new BlockPos(20, 1, 20), b = new BlockPos(28, 5, 28);
                int[] want = {0, 1, 2, 3};
                EntityFilter[] fs = EntityFilter.values();
                for (int i = 0; i < fs.length; i++) {
                    RegionCapturer.Result r = capture(env, helper, a, b, opts(CaptureAir.SMART, fs[i], true), () -> {
                    });
                    check(r.entities() == want[i] && r.template().entities().size() == want[i],
                            fs[i] + " 应带 " + want[i] + " 个实体，实际 " + r.entities() + " " + r.template().entities().stream()
                                    .map(e -> e.nbt().getString("id")).toList());
                    for (SwTemplate.EntityInfo e : r.template().entities()) {
                        check(!e.nbt().hasUUID("UUID") && e.pos().x >= 0 && e.pos().x < 9, "实体坐标应相对最小角、去掉 UUID");
                    }
                }
                check(stand.isAlive(), "抓取不该动世界里的实体");
            } finally {
                stand.discard();
                pig.discard();
                cow.discard();
                item.discard();
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = XL, timeoutTicks = 400)
    public static void editsDuringSlicedRead(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                Random rnd = new Random(7);
                ServerLevel level = helper.getLevel();
                int[] ticks = {0};
                RegionCapturer.Options o = opts(CaptureAir.SMART, EntityFilter.NONE, true).withBudgetNanos(1);
                RegionCapturer.Result r = capture(env, helper, new BlockPos(1, 1, 1), new BlockPos(40, 16, 40), o, () -> {
                    ticks[0]++;
                    for (int i = 0; i < 64; i++) {
                        BlockPos p = helper.absolutePos(new BlockPos(1 + rnd.nextInt(40), 1 + rnd.nextInt(16),
                                1 + rnd.nextInt(40)));
                        level.setBlock(p, rnd.nextBoolean() ? Blocks.CHEST.defaultBlockState()
                                : Blocks.AIR.defaultBlockState(), 2);
                    }
                });
                check(ticks[0] > 3, "预算这么小应该分好几 tick 读完，实际 " + ticks[0]);
                check(r.template().size().getX() == 40, "尺寸不对");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    private static SaveForm form(String id, String name, ConflictPolicy c) {
        return new SaveForm(id, name, "", "村落", List.of("木屋"), CaptureAir.SMART, EntityFilter.NONE, List.of(), true,
                -1, c, true, Rarity.NORMAL, SimplePlace.SURFACE, List.of(), List.of());
    }

    private static SaveService.Outcome saveNow(LbKit.Env env, ServerPlayer p, SaveForm f) {
        SaveService.Outcome[] out = new SaveService.Outcome[1];
        env.lib().saves().save(p, f, x -> {
        }, o -> out[0] = o);
        for (int i = 0; i < 10000 && out[0] == null; i++) {
            env.lib().capturer().tick();
        }
        check(out[0] != null, "保存没有回结果");
        return out[0];
    }

    @GameTest(template = XL)
    public static void saveFromSelection(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            buildHouse(helper);
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            try {
                SaveService.Outcome inc = saveNow(env, p, form("", "海边小屋", ConflictPolicy.ASK));
                check(inc.status() == SaveStatus.INCOMPLETE, "没有选区应回 INCOMPLETE");
                env.lib().selections().put(p.getUUID(), new SelectionBox(helper.getLevel().dimension(),
                        helper.absolutePos(new BlockPos(10, 1, 10)), helper.absolutePos(new BlockPos(16, 5, 16))));

                SaveService.Outcome first = saveNow(env, p, form("", "海边小屋", ConflictPolicy.ASK));
                check(first.status() == SaveStatus.OK && first.id().equals("structure_001"),
                        "纯中文名应得到 structure_001：" + first);
                Path swt = env.root().resolve("structures/structure_001.swt");
                Path json = env.root().resolve("structures/structure_001.json");
                check(Files.isRegularFile(swt) && Files.isRegularFile(json), "应写出一对文件");
                StructureEntry e = env.lib().store().entry("structure_001");
                check(SwTemplateIO.hashOf(Files.readAllBytes(swt)).equals(e.template().hash()),
                        "参数里的哈希应和模板文件对得上");
                check(e.enabled() && e.meta().category().equals("村落") && e.template().size().getX() == 7,
                        "表单里的设置没写进去");
                check(env.lib().store().snapshot().usable().size() == 1, "保存后应进快照");

                SaveService.Outcome dup = saveNow(env, p, form("", " 海边小屋  ", ConflictPolicy.ASK));
                check(dup.status() == SaveStatus.NAME_TAKEN && dup.suggestedId().equals("structure_002"),
                        "名称相同（首尾空白不同）应算重名并建议 structure_002：" + dup);

                SaveService.Outcome second = saveNow(env, p, form("", "海边小屋", ConflictPolicy.RENAME));
                check(second.status() == SaveStatus.OK && second.id().equals("structure_002"),
                        "另存为新的应用下一个编号：" + second);

                // 更新模板：参数保留，旧模板进 history
                env.lib().edits().patch("structure_001", e.revision(), Map.of("placement.spacing",
                        new com.google.gson.JsonPrimitive(48)), false, "T");
                helper.setBlock(new BlockPos(13, 3, 13), Blocks.GOLD_BLOCK.defaultBlockState());
                String oldHash = e.template().hash();
                SaveService.Outcome upd = saveNow(env, p, form("structure_001", "海边小屋", ConflictPolicy.OVERWRITE));
                StructureEntry after = env.lib().store().entry("structure_001");
                check(upd.status() == SaveStatus.OK && !after.template().hash().equals(oldHash)
                        && after.placement().spacing() == 48, "更新模板应换哈希、保留生成设置：" + upd);
                check(Files.isRegularFile(env.root().resolve("history/structure_001/" + oldHash + ".swt")),
                        "旧模板应进 history");

                env.lib().selections().put(p.getUUID(), new SelectionBox(helper.getLevel().dimension(),
                        helper.absolutePos(new BlockPos(0, 0, 0)), helper.absolutePos(new BlockPos(0, 0, 0))
                                .offset(9000, 0, 0)));
                check(saveNow(env, p, form("big", "big", ConflictPolicy.ASK)).status() == SaveStatus.TOO_BIG,
                        "超过每轴上限应回 TOO_BIG");
            } finally {
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }
    /**
     * 只有 ID 撞上、名称不同：不算重名，自动换新 ID，绝不去动占着这个 ID 的结构；
     * 覆盖模板只认表单点名、并且名称相同的那一个。
     */
    @GameTest(template = XL)
    public static void saveIdCollisionNeverOverwritesOther(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            buildHouse(helper);
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            try {
                env.lib().selections().put(p.getUUID(), new SelectionBox(helper.getLevel().dimension(),
                        helper.absolutePos(new BlockPos(10, 1, 10)), helper.absolutePos(new BlockPos(16, 5, 16))));
                SaveService.Outcome first = saveNow(env, p, form("", "海边小屋", ConflictPolicy.ASK));
                check(first.status() == SaveStatus.OK && first.id().equals("structure_001"), "第一个应是 structure_001");
                String houseHash = env.lib().store().entry("structure_001").template().hash();

                // 没拿到列表的客户端自己编了 structure_001，名称却是另一个
                helper.setBlock(new BlockPos(13, 3, 13), Blocks.GOLD_BLOCK.defaultBlockState());
                SaveService.Outcome tower = saveNow(env, p, form("structure_001", "山顶塔", ConflictPolicy.ASK));
                check(tower.status() == SaveStatus.OK && tower.id().equals("structure_002"),
                        "ID 撞了但名称不同应自动换成 structure_002：" + tower);
                StructureEntry house = env.lib().store().entry("structure_001");
                check(house.meta().name().equals("海边小屋") && house.template().hash().equals(houseHash),
                        "占着 ID 的那个结构不能被动");
                check(env.lib().store().entry("structure_002").meta().name().equals("山顶塔"), "新结构名称不对");
                String towerHash = env.lib().store().entry("structure_002").template().hash();

                // 编号式 ID 撞上的结构名称不同，不能当成「覆盖它」
                helper.setBlock(new BlockPos(13, 3, 13), Blocks.DIAMOND_BLOCK.defaultBlockState());
                SaveService.Outcome wrong = saveNow(env, p, form("structure_001", "山顶塔", ConflictPolicy.OVERWRITE));
                check(wrong.status() == SaveStatus.NAME_TAKEN && wrong.id().equals("structure_002"),
                        "覆盖点名的不是同名结构时应回去问同名的那个：" + wrong);
                check(env.lib().store().entry("structure_001").template().hash().equals(houseHash),
                        "名称不同的结构的模板被覆盖了");
                SaveService.Outcome none = saveNow(env, p, form("structure_001", "没有这个", ConflictPolicy.OVERWRITE));
                check(none.status() == SaveStatus.INVALID, "没有同名结构时覆盖应回 INVALID：" + none);
                check(env.lib().store().entry("structure_001").template().hash().equals(houseHash),
                        "没有同名结构时也不能覆盖点名的那个");
                check(!Files.exists(env.root().resolve("structures/structure_003.json")), "失败的覆盖不应新建结构");

                // 名称相同才算重名：回的 id 是同名的那个，建议的新 ID 没人用
                SaveService.Outcome same = saveNow(env, p, form("structure_001", " 山顶塔 ", ConflictPolicy.ASK));
                check(same.status() == SaveStatus.NAME_TAKEN && same.id().equals("structure_002")
                                && same.suggestedId().equals("structure_003"),
                        "同名应回 NAME_TAKEN、id 是同名的 structure_002、建议 structure_003：" + same);
                SaveService.Outcome sameAuto = saveNow(env, p, form("", "海边小屋", ConflictPolicy.ASK));
                check(sameAuto.status() == SaveStatus.NAME_TAKEN && sameAuto.id().equals("structure_001")
                                && !env.lib().store().usedIds().contains(sameAuto.suggestedId()),
                        "服务端分配 ID 时同名也应回 NAME_TAKEN 和一个没人用的建议：" + sameAuto);

                // 点名、名称一致的才覆盖
                SaveService.Outcome upd = saveNow(env, p, form("structure_002", "山顶塔", ConflictPolicy.OVERWRITE));
                check(upd.status() == SaveStatus.OK && upd.id().equals("structure_002")
                                && !env.lib().store().entry("structure_002").template().hash().equals(towerHash),
                        "同名的结构应被覆盖模板：" + upd);
                check(env.lib().store().entry("structure_001").template().hash().equals(houseHash),
                        "覆盖时别的结构不能被动");
                check(env.lib().store().items().size() == 2, "应该只有两个结构");
            } finally {
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** /sw save 的 entities 开关：不写不带；写了按档收，刷怪笼刷的照旧不收；不带时能数出落下了几个。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void commandSaveEntities(GameTestHelper helper) {
        helper.startSequence().thenWaitUntil(() -> {
            for (BlockPos p : List.of(new BlockPos(30, 2, 30), new BlockPos(36, 2, 36))) {
                BlockPos at = helper.absolutePos(p);
                check(helper.getLevel().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at))
                        && helper.getLevel().isPositionEntityTicking(at), "实体区段还没加载");
            }
        }).thenExecute(() -> commandSaveEntitiesBody(helper));
    }

    private static void commandSaveEntitiesBody(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (int x = 30; x <= 36; x++) {
                for (int z = 30; z <= 36; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE.defaultBlockState());
                }
            }
            Pig pig = helper.spawn(EntityType.PIG, new BlockPos(32, 2, 32));
            pig.setNoAi(true);
            Pig spawned = helper.spawn(EntityType.PIG, new BlockPos(34, 2, 34));
            spawned.setNoAi(true);
            Platform.get().markSpawnerMob(spawned, null);
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            try {
                check(SaveService.commandForm("a", "a").entities() == EntityFilter.NONE, "命令不写开关时应不带实体");
                env.lib().selections().put(p.getUUID(), new SelectionBox(helper.getLevel().dimension(),
                        helper.absolutePos(new BlockPos(30, 1, 30)), helper.absolutePos(new BlockPos(36, 4, 36))));
                check(SwCommands.leftBehindEntities(env.lib(), p) == 1,
                        "选区里能收的只有那只普通的猪，实际 " + SwCommands.leftBehindEntities(env.lib(), p));

                SaveService.Outcome none = saveNow(env, p, SaveService.commandForm("cmd_none", "cmd_none"));
                check(none.status() == SaveStatus.OK && env.lib().store().entry("cmd_none").template().entities() == 0,
                        "不写开关存出来不该带实体：" + none);
                SaveService.Outcome all = saveNow(env, p,
                        SaveService.commandForm("cmd_all", "cmd_all", EntityFilter.ALL_NON_PLAYER));
                StructureEntry e = env.lib().store().entry("cmd_all");
                check(all.status() == SaveStatus.OK && e.template().entities() == 1,
                        "entities all_non_player 应只带普通的猪（刷怪笼刷的不收），实际 " + e.template().entities());
                check(!e.enabled(), "命令保存应停用");
            } finally {
                pig.discard();
                spawned.discard();
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }
}
