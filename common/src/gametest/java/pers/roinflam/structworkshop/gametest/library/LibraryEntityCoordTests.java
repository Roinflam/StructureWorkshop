package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.EntityMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.library.RegionCapturer;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.template.EntityCoords;
import pers.roinflam.structworkshop.template.EntityTimes;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.worldgen.CreateCompat;
import pers.roinflam.structworkshop.worldgen.Placer;
import pers.roinflam.structworkshop.worldgen.Transforms;

/**
 * 实体 NBT 里的绝对坐标改记相对坐标（设计 6.2 第 5 步、5.6 第 7 步）：
 * 几种写法（前缀 XYZ、{X,Y,Z}、int[3]、列表里的 int[3]、键名含 pos 的 long、GlobalPos 带维度）抓取时变成相对、
 * 盒子外的和不像坐标的不动；放置时 12 种旋转 / 镜像都和原版方块变换落在同一格；没有标记的旧数据原样不动；
 * 真实体（海龟、蜜蜂、村民、拴绳的猪）走一遍抓取 → 旋转镜像放置，读回的家 / 蜂巢 / 记忆 / 拴绳点跟着结构走；
 * 朝向跟着旋转 / 镜像转；刷怪笼刷出来的怪和正在死的不收。
 */
public final class LibraryEntityCoordTests {
    private static final String XL = "empty_xl";
    private static final String OVERWORLD = "minecraft:overworld";
    private static final StructureEntry.TerrainRules BARE = new StructureEntry.TerrainRules(TerrainAdjustment.NONE,
            WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.NONE,
            ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 1), new StructureEntry.Clear(ClearMode.NONE, 0),
            TerrainFit.ON);
    private static final StructureEntry.BlockRules EXACT = new StructureEntry.BlockRules(PlaceAir.CLEAR,
            OverwriteMode.ALL, 1f, List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());

    private LibraryEntityCoordTests() {
    }

    /** 原版 StructureTemplate.transform（pivot = 0）后平移到放置盒最小角：相对坐标应该落到的世界格。 */
    static BlockPos vanilla(BlockPos local, Vec3i size, Rotation rot, Mirror mir, BlockPos origin) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        for (int x : new int[]{0, size.getX() - 1}) {
            for (int z : new int[]{0, size.getZ() - 1}) {
                BlockPos q = StructureTemplate.transform(new BlockPos(x, 0, z), mir, rot, BlockPos.ZERO);
                minX = Math.min(minX, q.getX());
                minZ = Math.min(minZ, q.getZ());
            }
        }
        BlockPos q = StructureTemplate.transform(local, mir, rot, BlockPos.ZERO);
        return origin.offset(q.getX() - minX, q.getY(), q.getZ() - minZ);
    }

    /** 和 Placer 第 7 步同一个映射。 */
    static EntityCoords.Mapper mapper(Vec3i size, Rotation rot, Mirror mir, BlockPos origin) {
        int[] rl = new int[2];
        return xyz -> {
            Transforms.forward(xyz[0], xyz[2], size.getX(), size.getZ(), rot, mir, rl);
            xyz[0] = origin.getX() + rl[0];
            xyz[1] = origin.getY() + xyz[1];
            xyz[2] = origin.getZ() + rl[1];
        };
    }

    private static BlockPos xyz(CompoundTag c, String pre) {
        return new BlockPos(c.getInt(pre + "X"), c.getInt(pre + "Y"), c.getInt(pre + "Z"));
    }

    @Nullable
    private static BlockPos ints(int[] a) {
        return a.length == 3 ? new BlockPos(a[0], a[1], a[2]) : null;
    }

    // 1.21.1 的 NbtUtils.writeBlockPos 写成 int 数组了，{X,Y,Z} 这种写法只剩模组自己手写的
    private static CompoundTag xyzTag(BlockPos p) {
        CompoundTag c = new CompoundTag();
        c.putInt("X", p.getX());
        c.putInt("Y", p.getY());
        c.putInt("Z", p.getZ());
        return c;
    }

    private static CompoundTag globalPos(BlockPos p, String dim) {
        CompoundTag v = new CompoundTag();
        v.put("pos", new IntArrayTag(new int[]{p.getX(), p.getY(), p.getZ()}));
        v.putString("dimension", dim);
        CompoundTag mem = new CompoundTag();
        mem.put("value", v);
        CompoundTag mems = new CompoundTag();
        mems.put("minecraft:home", mem);
        CompoundTag brain = new CompoundTag();
        brain.put("memories", mems);
        return brain;
    }

    private static CompoundTag homeOf(CompoundTag root) {
        return root.getCompound("Brain").getCompound("memories").getCompound("minecraft:home").getCompound("value");
    }

    @GameTest(template = XL)
    public static void relativeCoordShapes(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            BoundingBox box = new BoundingBox(100, 60, 200, 109, 65, 205);
            BlockPos min = new BlockPos(100, 60, 200);
            Vec3i size = new Vec3i(10, 6, 6);
            BlockPos leash = new BlockPos(102, 61, 203);
            BlockPos home = new BlockPos(101, 60, 204);
            BlockPos travel = new BlockPos(112, 60, 200);   // 盒子外 3 格，在外扩范围里
            BlockPos far = new BlockPos(500, 60, 200);
            BlockPos brainHome = new BlockPos(108, 64, 201);
            BlockPos hive = new BlockPos(100, 62, 200);
            BlockPos path0 = new BlockPos(103, 63, 202);
            BlockPos packed = new BlockPos(105, 61, 205);

            CompoundTag src = new CompoundTag();
            src.putString("id", "minecraft:zombie");
            src.putIntArray("UUID", new int[]{101, 60, 204, 7});
            src.put("leash", NbtUtils.writeBlockPos(leash));
            src.putInt("HomePosX", home.getX());
            src.putInt("HomePosY", home.getY());
            src.putInt("HomePosZ", home.getZ());
            src.putString("DimensionType", OVERWORLD);
            src.putString("Name", OVERWORLD);
            src.putInt("TravelPosX", travel.getX());
            src.putInt("TravelPosY", travel.getY());
            src.putInt("TravelPosZ", travel.getZ());
            src.putInt("FarX", far.getX());
            src.putInt("FarY", far.getY());
            src.putInt("FarZ", far.getZ());
            src.put("Brain", globalPos(brainHome, OVERWORLD));
            src.put("HivePos", xyzTag(hive));
            ListTag paths = new ListTag();
            paths.add(new IntArrayTag(new int[]{path0.getX(), path0.getY(), path0.getZ()}));
            paths.add(new IntArrayTag(new int[]{1, 2, 3}));
            src.put("Paths", paths);
            src.putLong("SomePos", packed.asLong());
            src.putLong("LastTick", packed.asLong());
            ListTag motion = new ListTag();
            motion.add(DoubleTag.valueOf(101));
            motion.add(DoubleTag.valueOf(61));
            motion.add(DoubleTag.valueOf(203));
            src.put("Motion", motion);
            CompoundTag before = src.copy();

            CompoundTag rel = src.copy();
            int n = EntityCoords.toRelative(rel, box, OVERWORLD);
            check(n == 7, "应该认出 7 处坐标，实际 " + n + "：" + rel.get(EntityCoords.MARK));
            check(leash.subtract(min).equals(ints(rel.getIntArray("leash"))), "leash 没改成相对坐标");
            check(xyz(rel, "HomePos").equals(home.subtract(min)), "HomePos 没改成相对坐标");
            check(xyz(rel, "TravelPos").equals(travel.subtract(min)), "外扩范围里的 TravelPos 没改");
            check(xyz(rel, "Far").equals(far), "盒子外的坐标不该动");
            check(ints(homeOf(rel).getIntArray("pos")).equals(brainHome.subtract(min)), "GlobalPos 没改");
            check(xyz(rel.getCompound("HivePos"), "").equals(hive.subtract(min)), "HivePos 没改");
            check(ints(rel.getList("Paths", Tag.TAG_INT_ARRAY).getIntArray(0)).equals(path0.subtract(min)),
                    "列表里的 int[3] 没改");
            check(ints(rel.getList("Paths", Tag.TAG_INT_ARRAY).getIntArray(1)).equals(new BlockPos(1, 2, 3)),
                    "列表里盒子外的 int[3] 不该动");
            check(BlockPos.of(rel.getLong("SomePos")).equals(packed.subtract(min)), "键名含 pos 的 long 没改");
            check(rel.getLong("LastTick") == packed.asLong(), "键名不像坐标的 long 不该动");
            check(rel.getIntArray("UUID").length == 4 && rel.getIntArray("UUID")[0] == 101, "UUID 不该动");
            check(rel.get("Motion").equals(before.get("Motion")), "小数列表不该动");

            for (int i = 0; i < 12; i++) {
                Rotation rot = Rotation.values()[i % 4];
                Mirror mir = Mirror.values()[i / 4];
                BlockPos origin = new BlockPos(-3000 + i * 37, 70, 5000 - i * 11);
                CompoundTag w = rel.copy();
                int m = EntityCoords.toWorld(w, mapper(size, rot, mir, origin), "minecraft:the_nether");
                String tag = rot + " " + mir;
                check(m == 7, tag + " 应该换回 7 处，实际 " + m);
                check(!w.contains(EntityCoords.MARK), "放置后标记表应该去掉");
                check(vanilla(leash.subtract(min), size, rot, mir, origin).equals(ints(w.getIntArray("leash"))),
                        tag + " leash 位置不对：" + w.get("leash"));
                check(xyz(w, "HomePos").equals(vanilla(home.subtract(min), size, rot, mir, origin)),
                        tag + " HomePos 位置不对");
                check(xyz(w, "TravelPos").equals(vanilla(travel.subtract(min), size, rot, mir, origin)),
                        tag + " 盒子外的 TravelPos 位置不对");
                check(xyz(w, "Far").equals(far), tag + " 盒子外的坐标被动了");
                check(ints(homeOf(w).getIntArray("pos")).equals(vanilla(brainHome.subtract(min), size, rot, mir,
                        origin)), tag + " GlobalPos 位置不对");
                check(xyz(w.getCompound("HivePos"), "").equals(vanilla(hive.subtract(min), size, rot, mir, origin)),
                        tag + " HivePos 位置不对");
                check(ints(w.getList("Paths", Tag.TAG_INT_ARRAY).getIntArray(0)).equals(vanilla(path0.subtract(min),
                        size, rot, mir, origin)), tag + " 列表里的 int[3] 位置不对");
                check(BlockPos.of(w.getLong("SomePos")).equals(vanilla(packed.subtract(min), size, rot, mir, origin)),
                        tag + " long 位置不对");
                check("minecraft:the_nether".equals(w.getString("DimensionType"))
                        && "minecraft:the_nether".equals(homeOf(w).getString("dimension")), tag + " 维度没换");
                check(OVERWORLD.equals(w.getString("Name")), tag + " 键名不含 dim 的字符串不该动");
            }

            CompoundTag old = before.copy();
            check(EntityCoords.toWorld(old, mapper(size, Rotation.CLOCKWISE_90, Mirror.NONE, BlockPos.ZERO),
                    "minecraft:the_nether") == 0 && old.equals(before), "没有标记表的旧数据不该动");
            CompoundTag none = new CompoundTag();
            none.putInt("FarX", 1);
            check(EntityCoords.toRelative(none, box, OVERWORLD) == 0 && !none.contains(EntityCoords.MARK),
                    "没有坐标就不该挂标记表");
        });
    }

    /** 每种实体抓取前的朝向（度），放置后检查朝向跟着结构转。 */
    private static float yawOf(String id) {
        return switch (id) {
            case "minecraft:turtle" -> 30f;
            case "minecraft:bee" -> 120f;
            case "minecraft:villager" -> -60f;
            case "minecraft:pig" -> 200f;
            default -> 0f;
        };
    }

    /** yaw 对应的水平朝向（原版：0 = +Z，90 = −X）。 */
    private static Vec3 facing(float yaw) {
        double r = Math.toRadians(yaw);
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }

    private static Entity spawn(ServerLevel level, CompoundTag nbt, BlockPos at) {
        ListTag pos = new ListTag();
        pos.add(DoubleTag.valueOf(at.getX() + 0.5));
        pos.add(DoubleTag.valueOf(at.getY()));
        pos.add(DoubleTag.valueOf(at.getZ() + 0.5));
        nbt.put("Pos", pos);
        nbt.putBoolean("NoAI", true);
        ListTag rot = new ListTag();
        rot.add(net.minecraft.nbt.FloatTag.valueOf(yawOf(nbt.getString("id"))));
        rot.add(net.minecraft.nbt.FloatTag.valueOf(0f));
        nbt.put("Rotation", rot);
        Entity e = EntityType.create(nbt, level).orElseThrow();
        level.addFreshEntity(e);
        return e;
    }

    @GameTest(template = XL, timeoutTicks = 200)
    public static void captureAndPlaceKeepsHomes(GameTestHelper helper) {
        // 抓取靠 getEntities：等抓取范围的区块实体读完、区段可访问再开测（同 entityFilters）
        helper.startSequence().thenWaitUntil(() -> {
            for (BlockPos p : List.of(new BlockPos(2, 2, 2), new BlockPos(12, 2, 2), new BlockPos(2, 2, 12),
                    new BlockPos(12, 2, 12))) {
                BlockPos at = helper.absolutePos(p);
                check(helper.getLevel().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at))
                        && helper.getLevel().isPositionEntityTicking(at), "实体区段还没加载");
            }
        }).thenExecute(() -> captureAndPlaceBody(helper));
    }

    private static void captureAndPlaceBody(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            for (int x = 2; x <= 12; x++) {
                for (int z = 2; z <= 12; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE.defaultBlockState());
                }
            }
            BlockPos fence = helper.absolutePos(new BlockPos(4, 2, 4));
            BlockPos turtleHome = helper.absolutePos(new BlockPos(6, 2, 6));
            BlockPos turtleTravel = helper.absolutePos(new BlockPos(7, 2, 7));
            BlockPos hive = helper.absolutePos(new BlockPos(9, 2, 9));
            BlockPos flower = helper.absolutePos(new BlockPos(3, 2, 3));
            BlockPos villagerHome = helper.absolutePos(new BlockPos(10, 2, 10));
            List<Entity> mine = new ArrayList<>();

            CompoundTag turtle = new CompoundTag();
            turtle.putString("id", "minecraft:turtle");
            turtle.putInt("HomePosX", turtleHome.getX());
            turtle.putInt("HomePosY", turtleHome.getY());
            turtle.putInt("HomePosZ", turtleHome.getZ());
            turtle.putInt("TravelPosX", turtleTravel.getX());
            turtle.putInt("TravelPosY", turtleTravel.getY());
            turtle.putInt("TravelPosZ", turtleTravel.getZ());
            mine.add(spawn(level, turtle, helper.absolutePos(new BlockPos(5, 2, 5))));
            CompoundTag bee = new CompoundTag();
            bee.putString("id", "minecraft:bee");
            bee.put("hive_pos", NbtUtils.writeBlockPos(hive));
            bee.put("flower_pos", NbtUtils.writeBlockPos(flower));
            mine.add(spawn(level, bee, helper.absolutePos(new BlockPos(8, 2, 8))));
            CompoundTag villager = new CompoundTag();
            villager.putString("id", "minecraft:villager");
            villager.put("Brain", globalPos(villagerHome, level.dimension().location().toString()));
            mine.add(spawn(level, villager, helper.absolutePos(new BlockPos(10, 2, 4))));
            CompoundTag pig = new CompoundTag();
            pig.putString("id", "minecraft:pig");
            pig.put("leash", NbtUtils.writeBlockPos(fence));
            mine.add(spawn(level, pig, helper.absolutePos(new BlockPos(4, 2, 6))));
            // 刷怪笼刷出来的、正在死的：都不该收
            CompoundTag minion = new CompoundTag();
            minion.putString("id", "minecraft:zombie");
            minion.putString("neoforge:spawn_type", "SPAWNER");
            Entity minionEntity = spawn(level, minion, helper.absolutePos(new BlockPos(11, 2, 11)));
            mine.add(minionEntity);
            CompoundTag marked = new CompoundTag();
            marked.putString("id", "minecraft:skeleton");
            CompoundTag forge = new CompoundTag();
            forge.putBoolean(RegionCapturer.FROM_SPAWNER, true);
            marked.put("NeoForgeData", forge);
            Entity markedEntity = spawn(level, marked, helper.absolutePos(new BlockPos(3, 2, 11)));
            mine.add(markedEntity);
            // 上面两种写法都是 NeoForge 的存盘格式，别的加载器不认，改用平台自己的标记
            if (!Platform.get().name().endsWith("forge")) {
                Platform.get().markSpawnerMob(minionEntity, null);
                Platform.get().markSpawnerMob(markedEntity, null);
            }
            CompoundTag dying = new CompoundTag();
            dying.putString("id", "minecraft:cow");
            dying.putFloat("Health", 0f);
            mine.add(spawn(level, dying, helper.absolutePos(new BlockPos(11, 2, 3))));

            LbKit.Env env = LbKit.start(helper);
            List<Entity> placed = new ArrayList<>();
            try {
                BlockPos a = new BlockPos(2, 1, 2);
                RegionCapturer.Result r = LibraryCaptureTests.capture(env, helper, a, new BlockPos(12, 4, 12),
                        RegionCapturer.Options.of(CaptureAir.SMART, EntityFilter.ALL_NON_PLAYER, List.of(), true,
                                "Roinflam"), () -> {
                        });
                SwTemplate t = r.template();
                BlockPos min = helper.absolutePos(a);
                check(t.entities().size() == 4, "应该抓到 4 个实体（不含刷怪笼刷的和正在死的），实际 "
                        + t.entities().size());
                for (SwTemplate.EntityInfo e : t.entities()) {
                    check(e.nbt().contains(EntityCoords.MARK), e.nbt().getString("id") + " 没挂相对坐标标记");
                }
                Rotation[] rots = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.COUNTERCLOCKWISE_90,
                        Rotation.CLOCKWISE_180};
                Mirror[] mirs = {Mirror.NONE, Mirror.NONE, Mirror.LEFT_RIGHT, Mirror.FRONT_BACK};
                for (int i = 0; i < 4; i++) {
                    Rotation rot = rots[i];
                    Mirror mir = mirs[i];
                    BlockPos origin = helper.absolutePos(new BlockPos(20 + (i % 2) * 13, 2, 2 + (i / 2) * 13));
                    PieceData pd = new PieceData(SwIds.PIECE_VERSION, "test", t.hash(), t.size(), origin, rot, mir,
                            5L, 0, BARE, EXACT, new StructureEntry.EntityRules(EntityMode.KEEP, true),
                            StructureEntry.LootRules.DEFAULT);
                    List<Entity> got = new ArrayList<>();
                    Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, got::add);
                    placed.addAll(got);
                    String tag = rot + " " + mir;
                    check(got.size() == 4, tag + " 应该放出 4 个实体，实际 " + got.size());
                    for (Entity e : got) {
                        CompoundTag s = e.saveWithoutId(new CompoundTag());
                        check(!s.contains(EntityCoords.MARK), "放出来的实体不该带标记表");
                        // 朝向：原朝向向量按原版同一套镜像 / 旋转变换后，应该和放出来的实体朝向一致
                        Vec3 f0 = facing(yawOf(EntityType.getKey(e.getType()).toString()));
                        Vec3 want = StructureTemplate.transform(f0, mir, rot, BlockPos.ZERO)
                                .subtract(StructureTemplate.transform(Vec3.ZERO, mir, rot, BlockPos.ZERO));
                        check(facing(e.getYRot()).dot(want) > 0.999, tag + " " + e.getType() + " 朝向没跟着转：yaw "
                                + e.getYRot());
                        if (e.getType() == EntityType.TURTLE) {
                            check(xyz(s, "HomePos").equals(vanilla(turtleHome.subtract(min), t.size(), rot, mir,
                                    origin)), tag + " 海龟的家不对：" + xyz(s, "HomePos"));
                            check(xyz(s, "TravelPos").equals(vanilla(turtleTravel.subtract(min), t.size(), rot, mir,
                                    origin)), tag + " 海龟的目的地不对");
                        } else if (e.getType() == EntityType.BEE) {
                            check(vanilla(hive.subtract(min), t.size(), rot, mir, origin)
                                    .equals(ints(s.getIntArray("hive_pos"))), tag + " 蜜蜂的蜂巢不对：" + s.get("hive_pos"));
                            check(vanilla(flower.subtract(min), t.size(), rot, mir, origin)
                                    .equals(ints(s.getIntArray("flower_pos"))), tag + " 蜜蜂的花不对");
                        } else if (e.getType() == EntityType.VILLAGER) {
                            CompoundTag h = homeOf(s);
                            check(h.contains("pos") && ints(h.getIntArray("pos")).equals(vanilla(
                                    villagerHome.subtract(min), t.size(), rot, mir, origin)),
                                    tag + " 村民记忆里的家不对：" + s.get("Brain"));
                        } else if (e.getType() == EntityType.PIG) {
                            check(vanilla(fence.subtract(min), t.size(), rot, mir, origin)
                                    .equals(ints(s.getIntArray("leash"))), tag + " 猪的拴绳点不对：" + s.get("leash"));
                        } else {
                            check(false, tag + " 多放了一个 " + e.getType());
                        }
                    }
                }
            } finally {
                placed.forEach(Entity::discard);
                mine.forEach(Entity::discard);
                LbKit.cleanup(env);
            }
        });
    }

    /** 骑在鸡上的僵尸、坐船的村民这类：抓取后放出来乘客还骑着，手上的东西也在，不会多放一份。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void ridersComeAlong(GameTestHelper helper) {
        helper.startSequence().thenWaitUntil(() -> {
            BlockPos at = helper.absolutePos(new BlockPos(4, 2, 4));
            check(helper.getLevel().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at))
                    && helper.getLevel().isPositionEntityTicking(at), "实体区段还没加载");
        }).thenExecute(() -> ridersBody(helper));
    }

    private static void ridersBody(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            for (int x = 2; x <= 6; x++) {
                for (int z = 2; z <= 6; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE.defaultBlockState());
                }
            }
            BlockPos at = helper.absolutePos(new BlockPos(4, 2, 4));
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
            ListTag riders = new ListTag();
            riders.add(zombie);
            CompoundTag chicken = new CompoundTag();
            chicken.putString("id", "minecraft:chicken");
            chicken.putBoolean("NoAI", true);
            chicken.put("Passengers", riders);
            Entity root = EntityType.loadEntityRecursive(chicken, level, e -> {
                e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0f, 0f);
                return e;
            });
            check(root != null && root.getPassengers().size() == 1, "测试用的鸡没骑上僵尸");
            level.addFreshEntityWithPassengers(root);
            List<Entity> mine = root.getSelfAndPassengers().toList();

            LbKit.Env env = LbKit.start(helper);
            List<Entity> placed = new ArrayList<>();
            try {
                BlockPos a = new BlockPos(2, 1, 2);
                RegionCapturer.Result r = LibraryCaptureTests.capture(env, helper, a, new BlockPos(6, 4, 6),
                        RegionCapturer.Options.of(CaptureAir.SMART, EntityFilter.ALL_NON_PLAYER, List.of(), true,
                                "Roinflam"), () -> {
                        });
                SwTemplate t = r.template();
                BlockPos origin = helper.absolutePos(new BlockPos(20, 2, 2));
                PieceData pd = new PieceData(SwIds.PIECE_VERSION, "test", t.hash(), t.size(), origin,
                        Rotation.CLOCKWISE_90, Mirror.NONE, 5L, 0, BARE, EXACT,
                        new StructureEntry.EntityRules(EntityMode.KEEP, true), StructureEntry.LootRules.DEFAULT);
                Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, e -> placed.addAll(e.getSelfAndPassengers().toList()));
                net.minecraft.world.phys.AABB box = net.minecraft.world.phys.AABB.of(pd.box()).inflate(2);
                List<net.minecraft.world.entity.monster.Zombie> zombies = level.getEntitiesOfClass(
                        net.minecraft.world.entity.monster.Zombie.class, box);
                List<net.minecraft.world.entity.animal.Chicken> chickens = level.getEntitiesOfClass(
                        net.minecraft.world.entity.animal.Chicken.class, box);
                check(zombies.size() == 1 && chickens.size() == 1, "应该放出一只鸡一只僵尸，实际鸡 " + chickens.size()
                        + "、僵尸 " + zombies.size());
                net.minecraft.world.entity.monster.Zombie z = zombies.get(0);
                check(z.getVehicle() == chickens.get(0), "僵尸没骑在放出来的鸡上");
                check(z.getMainHandItem().is(net.minecraft.world.item.Items.IRON_SWORD), "僵尸手上的剑丢了");
                check(!z.getUUID().equals(mine.get(1).getUUID()), "乘客沿用了原来的 UUID");
            } finally {
                placed.forEach(Entity::discard);
                mine.forEach(Entity::discard);
                LbKit.cleanup(env);
            }
        });
    }

    /** 村民睡觉、补货这类时间按抓取时刻记成差值：放进游戏时间更小的世界，不会被当成刚睡过。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void villagerTimesFollowWorldClock(GameTestHelper helper) {
        BlockPos rel = new BlockPos(20, 2, 14);
        waitEntities(helper, rel, () -> LbKit.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            long captured = level.getGameTime() + 1_000_000L;
            CompoundTag villager = mob("minecraft:villager");
            CompoundTag slept = new CompoundTag();
            slept.putLong("value", captured - 30_000L);
            CompoundTag memories = new CompoundTag();
            memories.put("minecraft:last_slept", slept);
            CompoundTag brain = new CompoundTag();
            brain.put("memories", memories);
            villager.put("Brain", brain);
            villager.putLong("LastRestock", captured - 5_000L);
            CompoundTag cart = riding(mob("minecraft:minecart"), villager);

            CompoundTag legacy = cart.copy();
            check(EntityTimes.toWorld(legacy, 123L) == 0 && legacy.equals(cart), "没有标记的旧模板不该改");
            check(EntityTimes.toRelative(cart, captured) == 2, "乘客的两处时间应改成相对值");
            CompoundTag rider = cart.getList("Passengers", Tag.TAG_COMPOUND).getCompound(0);
            check(rider.getCompound("Brain").getCompound("memories").getCompound("minecraft:last_slept")
                    .getLong("value") == -30_000L, "上次睡觉应记成抓取前 30000 刻");

            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 2, 1));
            for (int x = 0; x < 3; x++) {
                b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
            }
            b.entity(new SwTemplate.EntityInfo(new Vec3(1.5, 1, 0.5), new BlockPos(1, 1, 0), cart));
            SwTemplate t = b.build().withHash("vtime000");
            PieceData pd = pieceAt(t, helper.absolutePos(rel), EntityMode.KEEP);
            List<Entity> placed = new ArrayList<>();
            try {
                Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, placed::add);
                long now = level.getGameTime();
                net.minecraft.world.entity.npc.Villager v = placed.stream()
                        .filter(e -> e instanceof net.minecraft.world.entity.npc.Villager)
                        .map(e -> (net.minecraft.world.entity.npc.Villager) e).findFirst().orElse(null);
                check(v != null && v.isPassenger(), "村民应该坐在矿车里放出来");
                long last = v.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.LAST_SLEPT)
                        .orElse(Long.MIN_VALUE);
                check(last == now - 30_000L, "上次睡觉应为放置时刻前 30000 刻，实际差 " + (now - last));
                CompoundTag out = new CompoundTag();
                v.saveWithoutId(out);
                check(out.getLong("LastRestock") == now - 5_000L, "上次补货应为放置时刻前 5000 刻");
                check(!out.contains(EntityTimes.MARK), "放下后不该留着标记");
            } finally {
                placed.forEach(Entity::discard);
            }
        }));
    }

    private static CompoundTag mob(String id) {
        CompoundTag c = new CompoundTag();
        c.putString("id", id);
        c.putBoolean("NoAI", true);
        c.putBoolean("NoGravity", true);
        return c;
    }

    private static CompoundTag riding(CompoundTag vehicle, CompoundTag rider) {
        ListTag l = new ListTag();
        l.add(rider);
        vehicle.put("Passengers", l);
        return vehicle;
    }

    private static PieceData pieceAt(SwTemplate t, BlockPos origin, EntityMode mode) {
        return new PieceData(SwIds.PIECE_VERSION, "test", t.hash(), t.size(), origin, Rotation.NONE, Mirror.NONE, 5L,
                0, BARE, EXACT, new StructureEntry.EntityRules(mode, true), StructureEntry.LootRules.DEFAULT);
    }

    private static void waitEntities(GameTestHelper helper, BlockPos rel, Runnable body) {
        helper.startSequence().thenWaitUntil(() -> {
            BlockPos at = helper.absolutePos(rel);
            check(helper.getLevel().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.asLong(at))
                    && helper.getLevel().isPositionEntityTicking(at), "实体区段还没加载");
        }).thenExecute(body);
    }

    /**
     * 模板里骑着的掉落物、刷怪笼刷出的怪放置时剔掉（抓取只筛根实体）；叠骑超过 {@link Placer#MAX_RIDER_DEPTH} 层的
     * 整个不放，放出来的每层都换了新 UUID。
     */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void ridersFilteredAndCapped(GameTestHelper helper) {
        BlockPos rel = new BlockPos(20, 2, 2);
        waitEntities(helper, rel, () -> LbKit.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            CompoundTag stack = new CompoundTag();
            stack.putString("id", "minecraft:stone");
            stack.putInt("count", 1);
            CompoundTag item = new CompoundTag();
            item.putString("id", "minecraft:item");
            item.put("Item", stack);
            net.minecraft.world.entity.monster.Zombie spawned = EntityType.ZOMBIE.create(level);
            check(spawned != null, "测试用僵尸没造出来");
            Platform.get().markSpawnerMob(spawned, null);
            CompoundTag fromSpawner = new CompoundTag();
            check(spawned.save(fromSpawner), "测试用僵尸存不下来");
            fromSpawner.putBoolean("NoAI", true);

            List<java.util.UUID> ids = new ArrayList<>();
            CompoundTag chain = null;
            for (int i = 0; i < Placer.MAX_RIDER_DEPTH + 3; i++) {
                CompoundTag c = mob("minecraft:chicken");
                java.util.UUID id = java.util.UUID.randomUUID();
                c.putUUID("UUID", id);
                ids.add(id);
                chain = chain == null ? c : riding(c, chain);
            }
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(9, 2, 1));
            for (int x = 0; x < 9; x++) {
                b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
            }
            b.entity(new SwTemplate.EntityInfo(new Vec3(1.5, 1, 0.5), new BlockPos(1, 1, 0),
                    riding(mob("minecraft:chicken"), item)));
            b.entity(new SwTemplate.EntityInfo(new Vec3(4.5, 1, 0.5), new BlockPos(4, 1, 0),
                    riding(mob("minecraft:chicken"), fromSpawner)));
            b.entity(new SwTemplate.EntityInfo(new Vec3(7.5, 1, 0.5), new BlockPos(7, 1, 0), chain));
            SwTemplate t = b.build().withHash("ridcap00");
            PieceData pd = pieceAt(t, helper.absolutePos(rel), EntityMode.KEEP);
            net.minecraft.world.phys.AABB box = net.minecraft.world.phys.AABB.of(pd.box()).inflate(2);
            List<Entity> placed = new ArrayList<>();
            try {
                Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, placed::add);
                check(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).isEmpty(),
                        "骑着的掉落物不该放出来");
                check(level.getEntitiesOfClass(net.minecraft.world.entity.monster.Zombie.class, box).isEmpty(),
                        "骑着的刷怪笼僵尸不该放出来");
                List<Entity> roots = placed.stream().filter(e -> !e.isPassenger()).toList();
                check(roots.size() == 3, "应该放出三个根实体：" + roots.size());
                Entity top = roots.stream().filter(e -> !e.getPassengers().isEmpty()).findFirst().orElse(null);
                check(top != null, "叠骑的鸡没放出来");
                int depth = (int) top.getSelfAndPassengers().count();
                check(depth == Placer.MAX_RIDER_DEPTH + 1, "叠骑的层数不对：" + depth);
                check(placed.size() == 2 + depth, "放出来的实体数不对：" + placed.size());
                check(placed.stream().noneMatch(e -> ids.contains(e.getUUID())), "有乘客沿用了模板里的 UUID");
            } finally {
                placed.forEach(Entity::discard);
                level.getEntitiesOfClass(Entity.class, box,
                        e -> !(e instanceof net.minecraft.world.entity.player.Player)).forEach(Entity::discard);
            }
        }));
    }

    /** 重新初始化实体时只有根实体跑 finalizeSpawn，乘客照模板原样（不另找坐骑、不改装备）。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void refreshFinalizesRootOnly(GameTestHelper helper) {
        BlockPos rel = new BlockPos(20, 2, 8);
        waitEntities(helper, rel, () -> LbKit.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 2, 1));
            for (int x = 0; x < 3; x++) {
                b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
            }
            b.entity(new SwTemplate.EntityInfo(new Vec3(1.5, 1, 0.5), new BlockPos(1, 1, 0),
                    riding(mob("minecraft:chicken"), mob("minecraft:zombie"))));
            SwTemplate t = b.build().withHash("ridref00");
            PieceData pd = pieceAt(t, helper.absolutePos(rel), EntityMode.REFRESH);
            List<Entity> placed = new ArrayList<>();
            try {
                Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, placed::add);
                net.minecraft.world.entity.animal.Chicken chicken = null;
                net.minecraft.world.entity.monster.Zombie zombie = null;
                for (Entity e : placed) {
                    if (e instanceof net.minecraft.world.entity.animal.Chicken c) {
                        chicken = c;
                    } else if (e instanceof net.minecraft.world.entity.monster.Zombie z) {
                        zombie = z;
                    }
                }
                check(chicken != null && zombie != null && zombie.getVehicle() == chicken, "僵尸应该骑在鸡上放出来");
                var range = net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE;
                check(!chicken.getAttribute(range).getModifiers().isEmpty(), "根实体应该跑过 finalizeSpawn");
                check(zombie.getAttribute(range).getModifiers().isEmpty(), "乘客不该跑 finalizeSpawn");
            } finally {
                placed.forEach(Entity::discard);
            }
        }));
    }

    /** 还挂着战利品表的箱子清空后再换掉方块，不能把表抽出来的东西掉一地（1.21 起 clearContent 不再先抽表）。 */
    @GameTest(template = XL)
    public static void lootChestClearsWithoutDrops(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            BlockPos rel = new BlockPos(3, 2, 3);
            helper.setBlock(rel, Blocks.CHEST.defaultBlockState());
            var be = (net.minecraft.world.level.block.entity.ChestBlockEntity) helper.getBlockEntity(rel);
            be.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.SIMPLE_DUNGEON, 5L);
            Placer.emptyContainer(be);
            helper.setBlock(rel, Blocks.AIR.defaultBlockState());
            net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(helper.absolutePos(rel)).inflate(3);
            check(helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).isEmpty(),
                    "清空战利品箱后换掉方块掉出了东西");
        });
    }

    /**
     * 机械动力的装置实体（轴承上的木板之类）在格子角上，按格子换算：所在格、ControllerRelative 指的控制方块、
     * Contraption.Anchor 三者都和原版方块变换落在同一格。没有 ControllerRelative 的实体不认。
     */
    @GameTest(template = XL)
    public static void createContraptionFollowsRotation(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Vec3i size = new Vec3i(9, 5, 7);
            BlockPos origin = new BlockPos(1000, 70, -300);
            BlockPos cell = new BlockPos(6, 2, 1);
            BlockPos oldWorld = new BlockPos(30, -59, 12);
            check(!CreateCompat.isControlledContraption(new CompoundTag()), "普通实体被当成了装置实体");
            for (BlockPos rel : List.of(new BlockPos(0, -1, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, -2))) {
                for (Rotation rot : Rotation.values()) {
                    for (Mirror mir : Mirror.values()) {
                        CompoundTag nbt = new CompoundTag();
                        nbt.putString("id", "create:stationary_contraption");
                        ListTag pos = new ListTag();
                        pos.add(DoubleTag.valueOf(oldWorld.getX()));
                        pos.add(DoubleTag.valueOf(oldWorld.getY()));
                        pos.add(DoubleTag.valueOf(oldWorld.getZ()));
                        nbt.put("Pos", pos);
                        nbt.put("ControllerRelative", NbtUtils.writeBlockPos(rel));
                        CompoundTag contraption = new CompoundTag();
                        contraption.put("Anchor", NbtUtils.writeBlockPos(oldWorld.above()));
                        nbt.put("Contraption", contraption);
                        check(CreateCompat.isControlledContraption(nbt), "没认出装置实体");
                        Vec3 at = CreateCompat.reanchorContraption(nbt, cell, Vec3.atLowerCornerOf(cell),
                                mapper(size, rot, mir, origin));
                        BlockPos want = vanilla(cell, size, rot, mir, origin);
                        BlockPos wantCtrl = vanilla(cell.offset(rel), size, rot, mir, origin);
                        BlockPos wantAnchor = vanilla(cell.above(), size, rot, mir, origin);
                        String tag = rel + " " + rot + " " + mir;
                        check(BlockPos.containing(at).equals(want), "装置实体所在格不对 " + tag + "：" + at + " 应在 " + want);
                        BlockPos gotRel = NbtUtils.readBlockPos(nbt, "ControllerRelative").orElseThrow();
                        check(BlockPos.containing(at).offset(gotRel).equals(wantCtrl),
                                "ControllerRelative 没跟着转 " + tag + "：" + gotRel);
                        BlockPos gotAnchor = NbtUtils.readBlockPos(nbt.getCompound("Contraption"), "Anchor").orElseThrow();
                        check(gotAnchor.equals(wantAnchor), "Anchor 不对 " + tag + "：" + gotAnchor + " 应为 " + wantAnchor);
                    }
                }
            }
        });
    }
}
