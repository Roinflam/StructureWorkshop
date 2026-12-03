package pers.roinflam.structworkshop.gametest.worldgen;

import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EntityMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.ValidationContext;
import pers.roinflam.structworkshop.library.CommandStrip;
import pers.roinflam.structworkshop.library.ServerValidationContext;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.worldgen.DimInfo;
import pers.roinflam.structworkshop.worldgen.Evaluator;
import pers.roinflam.structworkshop.worldgen.GenEntry;
import pers.roinflam.structworkshop.worldgen.GenSnapshotBuilder;
import pers.roinflam.structworkshop.worldgen.LiveTerrainSampler;
import pers.roinflam.structworkshop.worldgen.PlaceJob;
import pers.roinflam.structworkshop.worldgen.Placer;
import pers.roinflam.structworkshop.worldgen.UndoStore;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;
import pers.roinflam.structworkshop.worldgen.WorldgenServiceImpl;

/**
 * 放置相关的测试（设计 12.3 WG）：四个旋转 × 三个镜像逐格和原版变换比对、完整度确定性、战利品表、含水、
 * 跨区块分两次放、地基只补贴地的列、piece 存读与坏数据、撤销按区块分片还原、试放取地面跳过树。
 * 都在 empty_xl（48×24×48）里摆，测试之间互不重叠。
 */
public final class TestPlacement {
    private static final String XL = "empty_xl";
    private static final StructureEntry.TerrainRules BARE = new StructureEntry.TerrainRules(TerrainAdjustment.NONE,
            WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.NONE,
            ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 1), new StructureEntry.Clear(ClearMode.NONE, 0),
            TerrainFit.ON);
    private static final StructureEntry.BlockRules EXACT = new StructureEntry.BlockRules(PlaceAir.CLEAR,
            OverwriteMode.ALL, 1f, List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());

    private TestPlacement() {
    }

    private static void check(boolean ok, String msg) {
        TestWorldgen.check(ok, msg);
    }

    /** 5×4×7 的不对称模板：几块不同的角块、朝北的楼梯、朝东的箱子（带物品）、含水台阶、一排木板、一个盔甲架。 */
    static SwTemplate asymmetric() {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(5, 4, 7));
        b.set(0, 0, 0, Blocks.DIAMOND_BLOCK.defaultBlockState());
        b.set(4, 0, 0, Blocks.GOLD_BLOCK.defaultBlockState());
        b.set(0, 0, 6, Blocks.IRON_BLOCK.defaultBlockState());
        b.set(2, 0, 3, Blocks.STONE.defaultBlockState());
        b.set(1, 1, 2, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
        b.set(3, 1, 5, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST));
        b.blockEntity(3, 1, 5, chestNbt());
        // 台阶不含水：含水的方块放下后会安排流体 tick，水会流出测试区
        b.set(2, 2, 3, Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,
                net.minecraft.world.level.block.state.properties.SlabType.TOP));
        for (int x = 0; x < 5; x++) {
            b.set(x, 3, 0, Blocks.OAK_PLANKS.defaultBlockState());
        }
        b.set(4, 2, 6, Blocks.AIR.defaultBlockState());
        CompoundTag stand = new CompoundTag();
        stand.putString("id", "minecraft:armor_stand");
        ListTag rot = new ListTag();
        rot.add(FloatTag.valueOf(30f));
        rot.add(FloatTag.valueOf(0f));
        stand.put("Rotation", rot);
        b.entity(new SwTemplate.EntityInfo(new Vec3(1.5, 1.0, 4.25), new BlockPos(1, 1, 4), stand));
        return b.build().withHash("asym0000");
    }

    static CompoundTag chestNbt() {
        CompoundTag item = new CompoundTag();
        item.putByte("Slot", (byte) 0);
        item.putString("id", "minecraft:diamond");
        item.putInt("count", 3);
        ListTag items = new ListTag();
        items.add(item);
        CompoundTag nbt = new CompoundTag();
        nbt.put("Items", items);
        return nbt;
    }

    static PieceData piece(SwTemplate t, BlockPos origin, Rotation rot, Mirror mir, long seed,
                           StructureEntry.TerrainRules terrain, StructureEntry.BlockRules blocks,
                           StructureEntry.LootRules loot) {
        return new PieceData(SwIds.PIECE_VERSION, "test", t.hash(), t.size(), origin, rot, mir, seed, 0, terrain,
                blocks, new StructureEntry.EntityRules(EntityMode.KEEP, true), loot);
    }

    /** 原版 StructureTemplate.transform（pivot = 0）变换后再平移到盒子最小角：期望的世界坐标。 */
    static BlockPos vanilla(BlockPos local, Vec3i size, Rotation rot, Mirror mir, BlockPos origin) {
        BlockPos min = vanillaMin(size, rot, mir);
        BlockPos q = StructureTemplate.transform(local, mir, rot, BlockPos.ZERO);
        return origin.offset(q.getX() - min.getX(), q.getY(), q.getZ() - min.getZ());
    }

    static BlockPos vanillaMin(Vec3i size, Rotation rot, Mirror mir) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        for (int x : new int[]{0, size.getX() - 1}) {
            for (int z : new int[]{0, size.getZ() - 1}) {
                BlockPos q = StructureTemplate.transform(new BlockPos(x, 0, z), mir, rot, BlockPos.ZERO);
                minX = Math.min(minX, q.getX());
                minZ = Math.min(minZ, q.getZ());
            }
        }
        return new BlockPos(minX, 0, minZ);
    }

    // ------------------------------------------------------------------

    @GameTest(template = XL)
    public static void placementMatchesVanillaTransform(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = asymmetric();
            List<Entity> spawned = new ArrayList<>();
            try {
                for (int i = 0; i < 12; i++) {
                    Rotation rot = Rotation.values()[i % 4];
                    Mirror mir = Mirror.values()[i / 4];
                    BlockPos origin = helper.absolutePos(new BlockPos(1 + (i % 4) * 11, 2, 1 + (i / 4) * 11));
                    PieceData pd = piece(t, origin, rot, mir, 42L, BARE, EXACT, StructureEntry.LootRules.DEFAULT);
                    List<Entity> mine = new ArrayList<>();
                    Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, mine::add);
                    spawned.addAll(mine);
                    BlockState[] pal = t.palette(rot, mir);
                    for (int y = 0; y < 4; y++) {
                        for (int z = 0; z < 7; z++) {
                            for (int x = 0; x < 5; x++) {
                                int idx = t.indexAt(x, y, z);
                                if (idx == SwTemplate.VOID) {
                                    continue;
                                }
                                BlockPos at = vanilla(new BlockPos(x, y, z), t.size(), rot, mir, origin);
                                check(pd.box().isInside(at), "变换后的位置跑出了包围盒：" + rot + " " + mir);
                                BlockState want = t.state(idx).mirror(mir).rotate(rot);
                                check(pal[idx] == want, "调色板变换和原版顺序不一致：" + rot + " " + mir);
                                BlockState got = level.getBlockState(at);
                                check(got == want, rot + " " + mir + " 在模板 (" + x + "," + y + "," + z + ") 期望 "
                                        + want + " 实际 " + got);
                            }
                        }
                    }
                    BlockEntity be = level.getBlockEntity(vanilla(new BlockPos(3, 1, 5), t.size(), rot, mir, origin));
                    check(be != null && be.saveWithoutMetadata(level.registryAccess()).getList("Items", 10).size() == 1,
                            "箱子里的东西应该原样放进去：" + rot + " " + mir);
                    check(mine.size() == 1, "盔甲架应该放一个：" + mine.size());
                    BlockPos min = vanillaMin(t.size(), rot, mir);
                    Vec3 want = StructureTemplate.transform(new Vec3(1.5, 1.0, 4.25), mir, rot, BlockPos.ZERO)
                            .add(origin.getX() - min.getX(), origin.getY(), origin.getZ() - min.getZ());
                    check(mine.get(0).position().distanceTo(want) < 1e-6, "盔甲架位置和原版变换不一致：" + rot + " "
                            + mir + " " + mine.get(0).position() + " / " + want);
                }
            } finally {
                spawned.forEach(Entity::discard);
            }
        });
    }

    @GameTest(template = XL)
    public static void placementRules(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            // 完整度：同一个种子放两遍，留下哪些方块完全一样
            SwTemplate.Builder sb = SwTemplate.builder(new Vec3i(6, 3, 6));
            for (int x = 0; x < 6; x++) {
                for (int y = 0; y < 3; y++) {
                    for (int z = 0; z < 6; z++) {
                        sb.set(x, y, z, Blocks.STONE_BRICKS.defaultBlockState());
                    }
                }
            }
            SwTemplate solid = sb.build().withHash("solid000");
            StructureEntry.BlockRules half = new StructureEntry.BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 0.5f,
                    List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());
            BlockPos a = helper.absolutePos(new BlockPos(1, 2, 1));
            BlockPos b = helper.absolutePos(new BlockPos(10, 2, 1));
            Placer.place(solid, piece(solid, a, Rotation.NONE, Mirror.NONE, 99L, BARE, half,
                    StructureEntry.LootRules.DEFAULT), level, new BoundingBox(a).inflatedBy(64), Placer.FLAGS_LIVE, null);
            Placer.place(solid, piece(solid, b, Rotation.NONE, Mirror.NONE, 99L, BARE, half,
                    StructureEntry.LootRules.DEFAULT), level, new BoundingBox(b).inflatedBy(64), Placer.FLAGS_LIVE, null);
            int kept = 0;
            for (int x = 0; x < 6; x++) {
                for (int y = 0; y < 3; y++) {
                    for (int z = 0; z < 6; z++) {
                        BlockState sa = level.getBlockState(a.offset(x, y, z));
                        BlockState sbb = level.getBlockState(b.offset(x, y, z));
                        check(sa == sbb, "同种子两次完整度结果不同：" + x + "," + y + "," + z);
                        kept += sa.is(Blocks.STONE_BRICKS) ? 1 : 0;
                    }
                }
            }
            check(kept > 108 * 0.25 && kept < 108 * 0.75, "完整度 0.5 留下的方块数不对：" + kept);

            // 战利品：table 模式写进 LootTable、去掉原来的物品；keep 模式保留原表
            SwTemplate.Builder cb = SwTemplate.builder(new Vec3i(1, 1, 1));
            cb.set(0, 0, 0, Blocks.CHEST.defaultBlockState());
            cb.blockEntity(0, 0, 0, chestNbt());
            SwTemplate chest = cb.build().withHash("chest000");
            BlockPos c1 = helper.absolutePos(new BlockPos(20, 2, 1));
            ResourceLocation table = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon");
            Placer.place(chest, piece(chest, c1, Rotation.NONE, Mirror.NONE, 7L, BARE, EXACT,
                    new StructureEntry.LootRules(LootMode.TABLE, table, List.of())), level, new BoundingBox(c1),
                    Placer.FLAGS_LIVE, null);
            CompoundTag n1 = level.getBlockEntity(c1).saveWithoutMetadata(level.registryAccess());
            check(table.toString().equals(n1.getString("LootTable")), "table 模式应该写进战利品表：" + n1);
            check(!n1.contains("Items") || n1.getList("Items", 10).isEmpty(), "table 模式应该去掉原来的物品");
            BlockPos c2 = helper.absolutePos(new BlockPos(22, 2, 1));
            Placer.place(chest, piece(chest, c2, Rotation.NONE, Mirror.NONE, 7L, BARE, EXACT,
                    new StructureEntry.LootRules(LootMode.EMPTY, table, List.of())), level, new BoundingBox(c2),
                    Placer.FLAGS_LIVE, null);
            CompoundTag n2 = level.getBlockEntity(c2).saveWithoutMetadata(level.registryAccess());
            check(!n2.contains("LootTable") && n2.getList("Items", 10).isEmpty(), "empty 模式应该清空：" + n2);

            // 含水 auto：原地是水源就含水（水装在玻璃池子里，不让它流出测试区）
            for (int x = 29; x <= 33; x++) {
                for (int y = 1; y <= 4; y++) {
                    for (int z = 0; z <= 4; z++) {
                        boolean wall = y == 1 || x == 29 || x == 33 || z == 0 || z == 4;
                        helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS.defaultBlockState()
                                : Blocks.WATER.defaultBlockState());
                    }
                }
            }
            SwTemplate.Builder wb = SwTemplate.builder(new Vec3i(1, 1, 1));
            wb.set(0, 0, 0, Blocks.STONE_BRICK_SLAB.defaultBlockState());
            SwTemplate slab = wb.build().withHash("slab0000");
            StructureEntry.BlockRules auto = new StructureEntry.BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 1f,
                    List.of(), true, 0f, WaterlogMode.AUTO, List.of(), List.of());
            BlockPos w = helper.absolutePos(new BlockPos(31, 3, 2));
            Placer.place(slab, piece(slab, w, Rotation.NONE, Mirror.NONE, 1L, BARE, auto,
                    StructureEntry.LootRules.DEFAULT), level, new BoundingBox(w), Placer.FLAGS_LIVE, null);
            check(level.getBlockState(w).getValue(BlockStateProperties.WATERLOGGED), "水里的台阶应该含水");

            // 跨区块：分两次（两块区域）放和一次放完结果一样
            SwTemplate.Builder mb = SwTemplate.builder(new Vec3i(12, 3, 5));
            BlockState[] mats = {Blocks.STONE_BRICKS.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(),
                    Blocks.DIRT.defaultBlockState(), Blocks.OAK_PLANKS.defaultBlockState(),
                    Blocks.AIR.defaultBlockState()};
            for (int x = 0; x < 12; x++) {
                for (int y = 0; y < 3; y++) {
                    for (int z = 0; z < 5; z++) {
                        mb.set(x, y, z, mats[(x * 7 + y * 3 + z) % mats.length]);
                    }
                }
            }
            SwTemplate mixed = mb.build().withHash("mixed000");
            StructureEntry.BlockRules worn = new StructureEntry.BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 0.7f,
                    List.of(), true, 0.5f, WaterlogMode.TEMPLATE, List.of(),
                    List.of(new StructureEntry.Replace("minecraft:dirt", ResourceLocation.fromNamespaceAndPath("minecraft", "gravel"),
                            0.5f)));
            BlockPos m1 = helper.absolutePos(new BlockPos(1, 10, 20));
            BlockPos m2 = helper.absolutePos(new BlockPos(20, 10, 20));
            PieceData p1 = piece(mixed, m1, Rotation.CLOCKWISE_90, Mirror.FRONT_BACK, 1234L, BARE, worn,
                    StructureEntry.LootRules.DEFAULT);
            PieceData p2 = piece(mixed, m2, Rotation.CLOCKWISE_90, Mirror.FRONT_BACK, 1234L, BARE, worn,
                    StructureEntry.LootRules.DEFAULT);
            Placer.place(mixed, p1, level, p1.box(), Placer.FLAGS_LIVE, null);
            BoundingBox box2 = p2.box();
            int split = box2.minZ() + 4;
            Placer.place(mixed, p2, level, new BoundingBox(box2.minX(), box2.minY(), box2.minZ(), box2.maxX(),
                    box2.maxY(), split), Placer.FLAGS_LIVE, null);
            Placer.place(mixed, p2, level, new BoundingBox(box2.minX(), box2.minY(), split + 1, box2.maxX(),
                    box2.maxY(), box2.maxZ()), Placer.FLAGS_LIVE, null);
            boolean aged = false;
            for (int x = 0; x < p1.box().getXSpan(); x++) {
                for (int y = 0; y < p1.box().getYSpan(); y++) {
                    for (int z = 0; z < p1.box().getZSpan(); z++) {
                        BlockState s1 = level.getBlockState(m1.offset(x, y, z));
                        BlockState s2 = level.getBlockState(m2.offset(x, y, z));
                        check(s1 == s2, "分两次放和一次放结果不同：" + x + "," + y + "," + z);
                        aged |= s1.is(Blocks.MOSSY_STONE_BRICKS) || s1.is(Blocks.CRACKED_STONE_BRICKS)
                                || s1.is(Blocks.MOSSY_COBBLESTONE);
                    }
                }
            }
            check(aged, "老化 0.5 应该换掉一些石砖 / 圆石");
        });
    }

    @GameTest(template = XL)
    public static void groundDeltaFoundation(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            StructureEntry e = WgTestWorld.entry("gd", 3, 3, 1);
            StructureEntry.PositionRules p = e.position();
            e = e.withPosition(new StructureEntry.PositionRules(p.heightMode(), p.sample(), 0, 0, true, false, 3, 2,
                    p.water(), 1, 0, 8, 4, 0.6f, true));
            check(e.groundDelta() == 1, "sink 3、yOffset 2 的嵌入深度应该是 1：" + e.groundDelta());
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 3, 1));
            b.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            b.set(1, 1, 0, Blocks.STONE.defaultBlockState());
            b.set(2, 2, 0, Blocks.STONE.defaultBlockState());
            SwTemplate t = b.build().withHash("gd000000");
            for (int x = 36; x <= 38; x++) {
                helper.setBlock(new BlockPos(x, 2, 2), Blocks.STONE.defaultBlockState());
            }
            BlockPos origin = helper.absolutePos(new BlockPos(36, 6, 2));
            StructureEntry.TerrainRules terrain = new StructureEntry.TerrainRules(TerrainAdjustment.BEARD_THIN,
                    WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.BLOCK,
                    ResourceLocation.fromNamespaceAndPath("minecraft", "gold_block"), 10), new StructureEntry.Clear(ClearMode.NONE, 0),
                    TerrainFit.ON);
            PieceData pd = new PieceData(SwIds.PIECE_VERSION, "gd", t.hash(), t.size(), origin, Rotation.NONE,
                    Mirror.NONE, 5L, e.groundDelta(), terrain, EXACT, StructureEntry.EntityRules.DEFAULT,
                    StructureEntry.LootRules.DEFAULT);
            check(new WorkshopPiece(pd).getGroundLevelDelta() == 1, "piece 的地面层应该是实际嵌入深度 1");
            Placer.place(t, pd, level, pd.box().inflatedBy(16), Placer.FLAGS_LIVE, null);
            for (int y = 3; y <= 5; y++) {
                check(helper.getBlockState(new BlockPos(36, y, 2)).is(Blocks.GOLD_BLOCK), "第 0 列 y=" + y + " 应补地基");
            }
            for (int y = 3; y <= 6; y++) {
                check(helper.getBlockState(new BlockPos(37, y, 2)).is(Blocks.GOLD_BLOCK), "第 1 列 y=" + y + " 应补地基");
            }
            for (int y = 3; y <= 7; y++) {
                check(helper.getBlockState(new BlockPos(38, y, 2)).isAir(), "第 2 列离地太高（colMin > 1），不该补地基");
            }
        });
    }

    @GameTest(template = XL)
    public static void pieceDataAndBadPiece(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = asymmetric();
            BlockPos origin = helper.absolutePos(new BlockPos(30, 2, 30));
            PieceData pd = piece(t, origin, Rotation.COUNTERCLOCKWISE_90, Mirror.LEFT_RIGHT, -77L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            check(PieceData.load(pd.save()).equals(pd), "PieceData 存读不一致");
            StructurePieceSerializationContext ctx = StructurePieceSerializationContext.fromLevel(level);
            CompoundTag saved = new WorkshopPiece(pd).createTag(ctx);
            WorkshopPiece back = new WorkshopPiece(ctx, saved);
            check(back.data().equals(pd), "piece 存档读回来不一致");
            check(back.getBoundingBox().equals(pd.box()), "piece 包围盒读回来不一致");

            CompoundTag bad = saved.copy();
            CompoundTag sw = bad.getCompound("SW");
            sw.putInt("Ver", 99);
            sw.putString("Rot", "sideways");
            bad.put("BB", new ListTag());
            WorkshopPiece broken = new WorkshopPiece(ctx, bad);
            check(!broken.data().valid(), "坏数据应该记成无效");
            CompoundTag noSw = saved.copy();
            noSw.remove("SW");
            check(!new WorkshopPiece(ctx, noSw).data().valid(), "缺 SW 应该记成无效");
            BlockState before = level.getBlockState(origin);
            BoundingBox all = pd.box().inflatedBy(4);
            broken.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                    RandomSource.create(1), all, new ChunkPos(origin), origin);
            check(level.getBlockState(origin) == before, "无效 piece 的 postProcess 不该动世界");
            check(broken.getTerrainAdjustment() == TerrainAdjustment.NONE, "无效 piece 不参与地形融合");
        });
    }

    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoRestoresEverything(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = asymmetric();
            // 原有的东西：一层泥土、一个装了东西的箱子
            for (int x = 4; x <= 16; x++) {
                for (int z = 4; z <= 16; z++) {
                    helper.setBlock(new BlockPos(x, 2, z), Blocks.DIRT.defaultBlockState());
                }
            }
            BlockPos chestRel = new BlockPos(8, 3, 8);
            helper.setBlock(chestRel, Blocks.CHEST.defaultBlockState());
            helper.getBlockEntity(chestRel).loadWithComponents(chestNbt(), helper.getLevel().registryAccess());
            BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 6));
            PieceData pd = piece(t, origin, Rotation.CLOCKWISE_90, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            PlaceJob.Region region = PlaceJob.Region.of(pd, level);
            Map<BlockPos, BlockState> before = new HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(region.box().minX(), region.box().minY(), region.box().minZ(),
                    region.box().maxX(), region.box().maxY(), region.box().maxZ())) {
                before.put(p.immutable(), level.getBlockState(p));
            }
            Path dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID)
                    .resolve("test-undo-" + System.nanoTime());
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceJob job = PlaceJob.place(level, owner, t, pd, region, store, List.of());
                int ticks = PlaceJob.runTicked(job, 1L);
                PlaceOutcome out = job.future().getNow(null);
                check(out != null && out.status() == PlaceStatus.PLACED && out.undoable(), "放置应该成功且能撤销："
                        + out);
                int chunks = (pd.box().maxX() >> 4) - (pd.box().minX() >> 4) + 1;
                chunks *= (pd.box().maxZ() >> 4) - (pd.box().minZ() >> 4) + 1;
                check(job.slicesRun() == chunks, "应该按区块分片放：" + job.slicesRun() + " 片 / " + chunks + " 区块");
                check(ticks >= job.slicesRun(), "每 tick 预算很小时应该一片一 tick：" + ticks);
                check(level.getBlockState(vanilla(new BlockPos(0, 0, 0), t.size(), Rotation.CLOCKWISE_90, Mirror.NONE,
                        origin)).is(Blocks.DIAMOND_BLOCK), "结构应该放下了");
                List<Entity> stands = level.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(
                        origin).inflate(10), e -> e.getType() == net.minecraft.world.entity.EntityType.ARMOR_STAND);
                check(stands.size() == 1, "应该放了一个盔甲架：" + stands.size());

                // 放下的刷怪笼后来刷出来的怪（记着刷怪笼坐标）撤销时一起收走，别处刷怪笼的不动
                Entity minion = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(9, 3, 9));
                Platform.get().markSpawnerMob(minion, pd.box().getCenter());
                Entity stranger = helper.spawn(net.minecraft.world.entity.EntityType.ZOMBIE, new BlockPos(10, 3, 10));
                Platform.get().markSpawnerMob(stranger, helper.absolutePos(new BlockPos(40, 2, 40)));
                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(loaded != null, "撤销快照应该落盘了");
                check(loaded.record().entities().size() == 1, "快照里应该记下放出来的实体");
                PlaceJob undo = PlaceJob.restore(level, owner, loaded, store);
                PlaceOutcome u = PlaceJob.runNow(undo);
                check(u.status() == PlaceStatus.PLACED, "撤销应该成功：" + u);
                for (Map.Entry<BlockPos, BlockState> e : before.entrySet()) {
                    check(level.getBlockState(e.getKey()) == e.getValue(), "撤销后方块没还原：" + e.getKey() + " 期望 "
                            + e.getValue() + " 实际 " + level.getBlockState(e.getKey()));
                }
                BlockEntity be = helper.getBlockEntity(chestRel);
                check(be != null && be.saveWithoutMetadata(level.registryAccess()).getList("Items", 10).size() == 1, "箱子里的东西应该还原");
                check(stands.get(0).isRemoved(), "放出来的盔甲架应该被移除");
                check(minion.isRemoved(), "放下的刷怪笼刷出来的怪应该一起移除");
                check(!stranger.isRemoved(), "别处刷怪笼刷出来的怪不该动");
                stranger.discard();
                check(store.count(owner).get(20, TimeUnit.SECONDS) == 0, "撤销完快照应该删掉");
            } finally {
                if (Files.isDirectory(dir)) {
                    try (Stream<Path> s = Files.walk(dir)) {
                        s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                    }
                }
            }
        });
    }

    /** 放到一半被取消（关服、某片出错）：撤销快照照样留下，撤销能把放了一半的地方和箱子里的东西还原。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void cancelledPlacementKeepsUndo(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = asymmetric();
            // 对齐到区块边上：第一片（最小角所在区块）里一定有模板的方块
            BlockPos origin = TestUndo.aligned(helper, new BlockPos(6, 2, 6));
            for (BlockPos p : BlockPos.betweenClosed(origin.offset(-2, 0, -2), origin.offset(8, 0, 10))) {
                level.setBlock(p, Blocks.DIRT.defaultBlockState(), 3);
            }
            // 第一片里模板会把这一格换成钻石块
            BlockPos chestRel = helper.relativePos(origin);
            helper.setBlock(chestRel, Blocks.CHEST.defaultBlockState());
            helper.getBlockEntity(chestRel).loadWithComponents(chestNbt(), helper.getLevel().registryAccess());
            PieceData pd = piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            PlaceJob.Region region = PlaceJob.Region.of(pd, level);
            Map<BlockPos, BlockState> before = new HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(region.box().minX(), region.box().minY(), region.box().minZ(),
                    region.box().maxX(), region.box().maxY(), region.box().maxZ())) {
                before.put(p.immutable(), level.getBlockState(p));
            }
            Path dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID)
                    .resolve("test-undo-" + System.nanoTime());
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceJob job = PlaceJob.place(level, owner, t, pd, region, store, List.of());
                // 放一片就取消
                PlaceJob.runSlices(job, 1);
                check(job.slicesRun() == 1 && !job.future().isDone(), "应该停在放了一片的时候：" + job.slicesRun());
                PlaceJob.cancel(job);
                PlaceOutcome out = job.future().getNow(null);
                check(out != null && out.status() == PlaceStatus.ERROR && out.undoable(),
                        "取消后应以出错结束、但能撤销：" + out);
                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(loaded != null, "取消时撤销快照应该照样落盘");
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                check(u.status() == PlaceStatus.PLACED, "撤销应该成功：" + u);
                for (Map.Entry<BlockPos, BlockState> e : before.entrySet()) {
                    check(level.getBlockState(e.getKey()) == e.getValue(), "撤销后方块没还原：" + e.getKey());
                }
                BlockEntity be = helper.getBlockEntity(chestRel);
                check(be != null && be.saveWithoutMetadata(level.registryAccess()).getList("Items", 10).size() == 1, "箱子里的东西应该还原");

                // 还没开始放就取消：什么都没动，不留快照
                PlaceJob early = PlaceJob.place(level, owner, t, pd, region, store, List.of());
                PlaceJob.runSlices(early, 0);
                PlaceJob.cancel(early);
                check(!early.future().getNow(null).undoable(), "没放任何东西时不该留撤销快照");
                check(store.count(owner).get(20, TimeUnit.SECONDS) == 0, "没放任何东西时不该留撤销快照");
            } finally {
                deleteTree(dir);
            }
        });
    }

    private static void deleteTree(Path dir) throws java.io.IOException {
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.walk(dir)) {
                s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static CompoundTag diamonds(int count) {
        CompoundTag nbt = chestNbt();
        nbt.getList("Items", 10).getCompound(0).putInt("count", count);
        return nbt;
    }

    private static int diamondsIn(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return -1;
        }
        ListTag items = be.saveWithoutMetadata(level.registryAccess()).getList("Items", 10);
        return items.isEmpty() ? 0 : items.getCompound(0).getInt("count");
    }

    /** 撤销只还原放置改过、之后也没人动过的格：外扩一圈里的箱子、放置后被换掉的方块、被存取过的箱子都不碰。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoLeavesLaterChanges(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = asymmetric();
            for (int x = 4; x <= 16; x++) {
                for (int z = 4; z <= 16; z++) {
                    helper.setBlock(new BlockPos(x, 2, z), Blocks.DIRT.defaultBlockState());
                }
            }
            BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 6));
            PieceData pd = piece(t, origin, Rotation.CLOCKWISE_90, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            PlaceJob.Region region = PlaceJob.Region.of(pd, level);
            BoundingBox box = pd.box();
            BlockPos ring = new BlockPos(box.minX() - 1, box.minY() + 1, box.minZ());
            check(region.box().isInside(ring) && !box.isInside(ring), "外扩那一格应该在记录范围里、结构外");
            level.setBlock(ring, Blocks.CHEST.defaultBlockState(), 3);
            level.getBlockEntity(ring).loadWithComponents(diamonds(3), level.registryAccess());
            Path dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID)
                    .resolve("test-undo-" + System.nanoTime());
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, region, store, List.of()));
                check(out.status() == PlaceStatus.PLACED && out.undoable(), "放置应该成功且能撤销：" + out);
                BlockPos diamond = vanilla(new BlockPos(0, 0, 0), t.size(), Rotation.CLOCKWISE_90, Mirror.NONE, origin);
                BlockPos gold = vanilla(new BlockPos(4, 0, 0), t.size(), Rotation.CLOCKWISE_90, Mirror.NONE, origin);
                BlockPos chest = vanilla(new BlockPos(3, 1, 5), t.size(), Rotation.CLOCKWISE_90, Mirror.NONE, origin);
                check(level.getBlockState(gold).is(Blocks.GOLD_BLOCK) && diamondsIn(level, chest) == 3,
                        "结构应该放下了");

                // 放置之后别人的改动：外圈箱子多放了两个、一个角块被换掉、放下的箱子被拿空
                level.getBlockEntity(ring).loadWithComponents(diamonds(5), level.registryAccess());
                level.setBlock(diamond, Blocks.EMERALD_BLOCK.defaultBlockState(), 3);
                level.getBlockEntity(chest).loadWithComponents(new CompoundTag(), level.registryAccess());

                UndoStore.Loaded loaded = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(loaded != null && loaded.after() != null, "撤销快照应该带放置后的样子");
                PlaceOutcome u = PlaceJob.runNow(PlaceJob.restore(level, owner, loaded, store));
                check(u.status() == PlaceStatus.PLACED, "撤销应该成功：" + u);
                check(level.getBlockState(gold).is(Blocks.DIRT), "没人动过的格应该还原：" + level.getBlockState(gold));
                check(level.getBlockState(diamond).is(Blocks.EMERALD_BLOCK), "放置后被换掉的方块不该被撤销盖掉");
                check(level.getBlockState(chest).is(Blocks.CHEST) && diamondsIn(level, chest) == 0,
                        "被拿空的箱子不该被撤销还原出东西：" + diamondsIn(level, chest));
                check(diamondsIn(level, ring) == 5, "放置没碰过的箱子不该被撤销改回去：" + diamondsIn(level, ring));
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 同一份撤销快照只能领走一次：并发领取只有一个拿到；一格没写就失败的放回去，写过的作废。 */
    @GameTest(template = XL, timeoutTicks = 200)
    public static void undoSnapshotUsedOnce(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate t = asymmetric();
            BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 6));
            PieceData pd = piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            PlaceJob.Region region = PlaceJob.Region.of(pd, level);
            Path dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID)
                    .resolve("test-undo-" + System.nanoTime());
            UndoStore store = new UndoStore(dir);
            UUID owner = UUID.randomUUID();
            try {
                PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, owner, t, pd, region, store, List.of()));
                check(out.undoable(), "放置应该能撤销：" + out);

                check(PlaceJob.reserve(owner), "没活的人应该能占上");
                check(PlaceJob.busy(owner) && !PlaceJob.reserve(owner), "撤销读快照期间这个人应该算忙");
                PlaceJob.unreserve(owner);
                check(!PlaceJob.busy(owner), "放开之后不该再算忙");

                var a = store.claimLatest(owner);
                var b = store.claimLatest(owner);
                UndoStore.Loaded first = a.get(20, TimeUnit.SECONDS);
                check(first != null, "第一次应该领到快照");
                check(b.get(20, TimeUnit.SECONDS) == null, "同一份快照不该被领两次");

                PlaceJob r1 = PlaceJob.restore(level, owner, first, store);
                PlaceJob.runSlices(r1, 1);
                PlaceJob.cancel(r1);
                UndoStore.Loaded again = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                check(again != null, "一格都没写就失败的撤销，快照应该放回去");

                PlaceJob r2 = PlaceJob.restore(level, owner, again, store);
                PlaceJob.runSlices(r2, 2);
                PlaceJob.cancel(r2);
                // 写过的区块不再重放；还没轮到的区块（如果有）另存一份
                UndoStore.Loaded rest = store.claimLatest(owner).get(20, TimeUnit.SECONDS);
                if (rest != null) {
                    BoundingBox rr = rest.record().region();
                    SwTemplate s = rest.snapshot();
                    for (int y = 0; y < s.sizeY(); y++) {
                        for (int z = 0; z < s.sizeZ(); z++) {
                            for (int x = 0; x < s.sizeX(); x++) {
                                check(s.indexAt(x, y, z) == SwTemplate.VOID
                                        || (rr.minX() + x) >> 4 != rr.minX() >> 4
                                        || (rr.minZ() + z) >> 4 != rr.minZ() >> 4, "写过的区块不该再放进快照");
                            }
                        }
                    }
                    check(rest.record().entities().isEmpty(), "实体已经收过，不该再记");
                    PlaceJob.runNow(PlaceJob.restore(level, owner, rest, store));
                }
                check(store.count(owner).get(20, TimeUnit.SECONDS) == 0, "不该剩下快照");
            } finally {
                deleteTree(dir);
            }
        });
    }

    /** 同一 tick 里两次撤销：第二次直接回忙，只还原一次，之后没有可撤的了。 */
    @GameTest(template = XL, timeoutTicks = 400)
    public static void concurrentUndoAppliesOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UndoStore store = WorldgenServiceImpl.INSTANCE.undoStore();
        check(store != null, "服务端应该有撤销存储");
        ServerPlayer p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "wgundo"),
                ClientInformation.createDefault());
        SwTemplate t = asymmetric();
        BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 6));
        PieceData pd = piece(t, origin, Rotation.NONE, Mirror.NONE, 3L, BARE, EXACT,
                StructureEntry.LootRules.DEFAULT);
        PlaceOutcome out = PlaceJob.runNow(PlaceJob.place(level, p.getUUID(), t, pd, PlaceJob.Region.of(pd, level),
                store, List.of()));
        check(out.undoable(), "放置应该能撤销：" + out);
        var u1 = WorldgenServiceImpl.INSTANCE.undo(p);
        var u2 = WorldgenServiceImpl.INSTANCE.undo(p);
        check(u2.isDone() && u2.join().status() == PlaceStatus.BUSY, "第二次撤销应该直接回忙：" + u2.getNow(null));
        List<java.util.concurrent.CompletableFuture<PlaceOutcome>> third = new ArrayList<>();
        helper.succeedWhen(() -> {
            check(u1.isDone(), "等第一次撤销做完");
            check(u1.join().status() == PlaceStatus.PLACED, "第一次撤销应该成功：" + u1.join());
            if (third.isEmpty()) {
                third.add(WorldgenServiceImpl.INSTANCE.undo(p));
            }
            check(third.get(0).isDone(), "等第三次撤销");
            check(third.get(0).join().status() == PlaceStatus.NOT_FOUND, "快照只该用一次：" + third.get(0).join());
        });
    }

    @GameTest(template = XL)
    public static void liveSamplerSkipsTrees(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            for (int x = 30; x <= 44; x++) {
                for (int z = 30; z <= 44; z++) {
                    helper.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                }
            }
            for (int y = 2; y <= 7; y++) {
                helper.setBlock(new BlockPos(37, y, 37), Blocks.OAK_LOG.defaultBlockState());
            }
            BlockState leaf = Blocks.OAK_LEAVES.defaultBlockState().setValue(BlockStateProperties.PERSISTENT, true);
            for (int x = 33; x <= 41; x++) {
                for (int z = 33; z <= 41; z++) {
                    for (int y = 6; y <= 8; y++) {
                        if (!(x == 37 && z == 37 && y <= 7)) {
                            helper.setBlock(new BlockPos(x, y, z), leaf);
                        }
                    }
                }
            }
            helper.setBlock(new BlockPos(35, 2, 35), Blocks.POPPY.defaultBlockState());
            int ground = helper.absolutePos(new BlockPos(0, 2, 0)).getY();
            // GameTest 的测试区挖在地下（上面还有真地形），从测试区顶上往下扫
            LiveTerrainSampler ts = new LiveTerrainSampler(level, helper.absolutePos(new BlockPos(0, 20, 0)).getY());
            BlockPos center = helper.absolutePos(new BlockPos(37, 2, 37));
            check(ts.floorY(center.getX(), center.getZ()) == ground, "树干那一列的地面应该是草地之上："
                    + ts.floorY(center.getX(), center.getZ()) + " / " + ground);
            BlockPos leafy = helper.absolutePos(new BlockPos(34, 2, 34));
            check(ts.floorY(leafy.getX(), leafy.getZ()) == ground, "树冠下面的地面应该是草地之上");
            BlockPos flower = helper.absolutePos(new BlockPos(35, 2, 35));
            check(ts.floorY(flower.getX(), flower.getZ()) == ground, "花不算地面");

            StructureEntry e = WgTestWorld.height(WgTestWorld.entry("lv", 5, 4, 5), HeightMode.SURFACE, 0, 0);
            GenEntry g = GenSnapshotBuilder.compile(e, level.registryAccess(), new ArrayList<>());
            Evaluator.Result r = Evaluator.evaluate(g, level.getSeed(), DimInfo.of(level.dimensionType(), level.getChunkSource().getGenerator().getSeaLevel()), ts,
                    center.getX() >> 4, center.getZ() >> 4, center, Rotation.NONE, Mirror.NONE, true);
            check(r.baseY == ground, "森林里试放的基准高度应该是地面而不是树冠：" + r.baseY + " / " + ground);

            // 服务入口：只检查不动世界，带回逐项结果
            PlaceOutcome out = WorldgenServiceImpl.INSTANCE.place(level, null, e, center, null, null, PlaceMode.CHECK,
                    false).getNow(null);
            check(out != null && (out.status() == PlaceStatus.CHECK_PASSED || out.status() == PlaceStatus.CHECK_FAILED)
                    && !out.checks().isEmpty(), "只检查应该当场给出逐项结果：" + out);
            check(helper.getBlockState(new BlockPos(37, 2, 37)).is(Blocks.OAK_LOG), "只检查不该动方块");
        });
    }

    // ---------------------------------------------------------------- 容器逐个设置（设计 15.3）

    static final ResourceLocation T1 = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon");
    static final ResourceLocation T2 = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/shipwreck_treasure");

    static StructureEntry.LootOverride ov(int x, int y, int z, LootMode mode, @javax.annotation.Nullable
            ResourceLocation table) {
        return new StructureEntry.LootOverride(new BlockPos(x, y, z), mode, table);
    }

    /** 放下的容器现在是什么：有表写「table:表」，有物品写「items」，都没有写「empty」。 */
    static String contentAt(ServerLevel level, BlockPos p) {
        BlockEntity be = level.getBlockEntity(p);
        if (be == null) {
            return "none";
        }
        CompoundTag n = be.saveWithoutMetadata(level.registryAccess());
        if (n.contains("LootTable")) {
            return "table:" + n.getString("LootTable");
        }
        return n.getList("Items", 10).isEmpty() ? "empty" : "items";
    }

    private static void placeAt(GameTestHelper helper, SwTemplate t, BlockPos rel, Rotation rot, Mirror mir,
                                StructureEntry.LootRules loot) {
        BlockPos o = helper.absolutePos(rel);
        PieceData d = piece(t, o, rot, mir, 7L, BARE, EXACT, loot);
        Placer.place(t, d, helper.getLevel(), d.box(), Placer.FLAGS_LIVE, null);
    }

    /** 五个带物品的箱子：不单设、keep、empty、table 带表、table 不带表；整体分别 keep / table / empty，15 种组合。 */
    @GameTest(template = XL)
    public static void containerOverrideModes(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(9, 1, 1));
            for (int x = 0; x <= 8; x += 2) {
                b.set(x, 0, 0, Blocks.CHEST.defaultBlockState());
                b.blockEntity(x, 0, 0, chestNbt());
            }
            SwTemplate t = b.build().withHash("lootm000");
            List<StructureEntry.LootOverride> list = List.of(ov(2, 0, 0, LootMode.KEEP, null),
                    ov(4, 0, 0, LootMode.EMPTY, T2), ov(6, 0, 0, LootMode.TABLE, T2), ov(8, 0, 0, LootMode.TABLE, null));
            LootMode[] whole = {LootMode.KEEP, LootMode.TABLE, LootMode.EMPTY};
            String[] follow = {"items", "table:" + T1, "empty"};
            for (int w = 0; w < 3; w++) {
                placeAt(helper, t, new BlockPos(1, 2, 1 + w * 3), Rotation.NONE, Mirror.NONE,
                        new StructureEntry.LootRules(whole[w], T1, list));
                String[] want = {follow[w], "items", "empty", "table:" + T2, "table:" + T1};
                for (int k = 0; k < 5; k++) {
                    String got = contentAt(level, helper.absolutePos(new BlockPos(1 + k * 2, 2, 1 + w * 3)));
                    check(got.equals(want[k]), "整体 " + whole[w] + "、第 " + (k + 1) + " 个箱子应是 " + want[k]
                            + "，实际 " + got);
                }
            }
        });
    }

    /** 不对称模板里两个箱子各设一种，12 种旋转 × 镜像下单设都落在同一个模板坐标的箱子上。 */
    @GameTest(template = XL)
    public static void containerOverridesFollowTransform(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(5, 1, 7));
            BlockPos a = new BlockPos(1, 0, 1);
            BlockPos c = new BlockPos(3, 0, 5);
            for (BlockPos p : List.of(a, c)) {
                b.set(p.getX(), 0, p.getZ(), Blocks.CHEST.defaultBlockState());
                b.blockEntity(p.getX(), 0, p.getZ(), chestNbt());
            }
            SwTemplate t = b.build().withHash("lootr000");
            StructureEntry.LootRules loot = new StructureEntry.LootRules(LootMode.KEEP, T1,
                    List.of(ov(1, 0, 1, LootMode.TABLE, T2), ov(3, 0, 5, LootMode.EMPTY, null)));
            for (int i = 0; i < 12; i++) {
                Rotation rot = Rotation.values()[i % 4];
                Mirror mir = Mirror.values()[i / 4];
                BlockPos rel = new BlockPos(1 + (i % 4) * 11, 2, 1 + (i / 4) * 11);
                placeAt(helper, t, rel, rot, mir, loot);
                BlockPos origin = helper.absolutePos(rel);
                String ga = contentAt(level, vanilla(a, t.size(), rot, mir, origin));
                String gc = contentAt(level, vanilla(c, t.size(), rot, mir, origin));
                check(ga.equals("table:" + T2), rot + "/" + mir + "：A 箱应用单设的表，实际 " + ga);
                check(gc.equals("empty"), rot + "/" + mir + "：B 箱应清空，实际 " + gc);
            }
        });
    }

    /** 带 Items 的熔炉：只有单设 empty 会清空，整体 empty、table（单设或整体）、keep 都原样。 */
    @GameTest(template = XL)
    public static void containerItemOnly(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            CompoundTag coal = new CompoundTag();
            coal.putByte("Slot", (byte) 1);
            coal.putString("id", "minecraft:coal");
            coal.putInt("count", 5);
            ListTag items = new ListTag();
            items.add(coal);
            CompoundTag nbt = new CompoundTag();
            nbt.put("Items", items);
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 1));
            b.set(0, 0, 0, Blocks.FURNACE.defaultBlockState());
            b.blockEntity(0, 0, 0, nbt);
            SwTemplate t = b.build().withHash("furn0000");
            List<StructureEntry.LootOverride> none = List.of();
            Object[][] cases = {
                    {LootMode.KEEP, List.of(ov(0, 0, 0, LootMode.EMPTY, null)), "empty"},
                    {LootMode.EMPTY, none, "items"},
                    {LootMode.KEEP, List.of(ov(0, 0, 0, LootMode.TABLE, T2)), "items"},
                    {LootMode.TABLE, none, "items"},
                    {LootMode.EMPTY, List.of(ov(0, 0, 0, LootMode.KEEP, null)), "items"},
            };
            for (int k = 0; k < cases.length; k++) {
                @SuppressWarnings("unchecked")
                List<StructureEntry.LootOverride> list = (List<StructureEntry.LootOverride>) cases[k][1];
                placeAt(helper, t, new BlockPos(1 + k * 2, 2, 1), Rotation.NONE, Mirror.NONE,
                        new StructureEntry.LootRules((LootMode) cases[k][0], T1, list));
                String got = contentAt(level, helper.absolutePos(new BlockPos(1 + k * 2, 2, 1)));
                check(got.equals(cases[k][2]), "熔炉第 " + (k + 1) + " 种情况应是 " + cases[k][2] + "，实际 " + got);
            }
        });
    }

    /** 同一个坐标两条单设：后面的生效。 */
    @GameTest(template = XL)
    public static void containerDuplicateOverride(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 1));
            b.set(0, 0, 0, Blocks.CHEST.defaultBlockState());
            b.blockEntity(0, 0, 0, chestNbt());
            SwTemplate t = b.build().withHash("lootd000");
            placeAt(helper, t, new BlockPos(1, 2, 1), Rotation.NONE, Mirror.NONE, new StructureEntry.LootRules(
                    LootMode.KEEP, T1, List.of(ov(0, 0, 0, LootMode.TABLE, T2), ov(0, 0, 0, LootMode.EMPTY, null))));
            placeAt(helper, t, new BlockPos(3, 2, 1), Rotation.NONE, Mirror.NONE, new StructureEntry.LootRules(
                    LootMode.KEEP, T1, List.of(ov(0, 0, 0, LootMode.EMPTY, null), ov(0, 0, 0, LootMode.TABLE, T2))));
            String g1 = contentAt(level, helper.absolutePos(new BlockPos(1, 2, 1)));
            String g2 = contentAt(level, helper.absolutePos(new BlockPos(3, 2, 1)));
            check(g1.equals("empty"), "后写的 empty 应生效，实际 " + g1);
            check(g2.equals("table:" + T2), "后写的 table 应生效，实际 " + g2);
        });
    }

    /**
     * 剥离开着时：替换成命令方块的规则校验报错、放置时当没有；换了方块且方块实体类型变了不载入原数据，
     * 类型没变（橡木告示牌换白桦告示牌）照留。
     */
    @GameTest(template = XL)
    public static void replaceRulesBlockCommandBlocks(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            check(CommandStrip.enabled(), "测试环境里剥离命令方块应是默认开着");
            ValidationContext ctx = ServerValidationContext.forServer(level.getServer()).create(List.of());
            for (String id : new String[]{"command_block", "chain_command_block", "repeating_command_block"}) {
                check(ctx.blockForbidden(ResourceLocation.fromNamespaceAndPath("minecraft", id)), "不该许替换成 " + id);
            }
            check(!ctx.blockForbidden(ResourceLocation.fromNamespaceAndPath("minecraft", "stone")), "石头不该拦");
            check(!ValidationContext.LENIENT.blockForbidden(ResourceLocation.fromNamespaceAndPath("minecraft", "command_block")),
                    "客户端用的默认实现不该拦");

            ResourceLocation cmd = ResourceLocation.fromNamespaceAndPath("minecraft", "command_block");
            List<StructureEntry.Replace> rules = List.of(
                    new StructureEntry.Replace("minecraft:oak_sign", cmd, 1f),
                    new StructureEntry.Replace("minecraft:stone", cmd, 1f),
                    new StructureEntry.Replace("minecraft:oak_sign", ResourceLocation.fromNamespaceAndPath("minecraft", "birch_sign"), 1f),
                    new StructureEntry.Replace("minecraft:chest", ResourceLocation.fromNamespaceAndPath("minecraft", "barrel"), 1f));
            StructureEntry.BlockRules br = new StructureEntry.BlockRules(PlaceAir.CLEAR, OverwriteMode.ALL, 1f,
                    List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), rules);
            StructureEntry e = WgTestWorld.entry("rcmd", 3, 1, 1).withBlocks(br);
            long bad = EntryValidator.validate(e, ctx).stream()
                    .filter(f -> f.key().equals("valid.forbidden_block")).count();
            check(bad == 2, "两条换成命令方块的规则都该报错：" + bad);
            check(EntryValidator.validate(e, ValidationContext.LENIENT).stream()
                    .noneMatch(f -> f.key().equals("valid.forbidden_block")), "宽松上下文不该报");

            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 1, 1));
            b.set(0, 0, 0, Blocks.OAK_SIGN.defaultBlockState());
            CompoundTag sign = new CompoundTag();
            sign.putString("id", "minecraft:sign");
            CompoundTag front = new CompoundTag();
            ListTag lines = new ListTag();
            lines.add(net.minecraft.nbt.StringTag.valueOf("\"A\""));
            for (int i = 0; i < 3; i++) {
                lines.add(net.minecraft.nbt.StringTag.valueOf("\"\""));
            }
            front.put("messages", lines);
            sign.put("front_text", front);
            b.blockEntity(0, 0, 0, sign);
            b.set(1, 0, 0, Blocks.CHEST.defaultBlockState());
            b.blockEntity(1, 0, 0, chestNbt());
            b.set(2, 0, 0, Blocks.STONE.defaultBlockState());
            SwTemplate t = b.build().withHash("rcmd0000");
            for (int x = 2; x <= 4; x++) {
                helper.setBlock(new BlockPos(x, 1, 2), Blocks.STONE.defaultBlockState());
            }
            BlockPos o = helper.absolutePos(new BlockPos(2, 2, 2));
            PieceData d = piece(t, o, Rotation.NONE, Mirror.NONE, 7L, BARE, br, StructureEntry.LootRules.DEFAULT);
            Placer.place(t, d, level, d.box(), Placer.FLAGS_LIVE, null);

            check(level.getBlockState(o).is(Blocks.BIRCH_SIGN), "告示牌应按第三条换成白桦告示牌：" + level.getBlockState(o));
            BlockEntity sbe = level.getBlockEntity(o);
            check(sbe instanceof net.minecraft.world.level.block.entity.SignBlockEntity s2
                            && s2.getFrontText().getMessage(0, false).getString().equals("A"),
                    "同类型替换应留下告示牌文字");
            check(level.getBlockState(o.east()).is(Blocks.BARREL), "箱子应换成木桶");
            CompoundTag barrel = level.getBlockEntity(o.east()).saveWithoutMetadata(level.registryAccess());
            check(barrel.getList("Items", 10).isEmpty(), "方块实体类型变了，原数据不该载入：" + barrel);
            check(level.getBlockState(o.east(2)).is(Blocks.STONE), "换成命令方块的规则应当没有：" + level.getBlockState(o.east(2)));
        });
    }

    /** 把盒子沿长的那条边切成两块：第一格那一片和剩下的，模拟两个区块各放一趟。 */
    private static BoundingBox[] split(BoundingBox b, boolean firstHalf) {
        if (b.getXSpan() >= b.getZSpan()) {
            int cut = b.minX();
            BoundingBox lo = new BoundingBox(b.minX(), b.minY(), b.minZ(), cut, b.maxY(), b.maxZ());
            BoundingBox hi = new BoundingBox(cut + 1, b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
            return firstHalf ? new BoundingBox[]{lo, hi} : new BoundingBox[]{hi, lo};
        }
        int cut = b.minZ();
        BoundingBox lo = new BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), cut);
        BoundingBox hi = new BoundingBox(b.minX(), b.minY(), cut + 1, b.maxX(), b.maxY(), b.maxZ());
        return firstHalf ? new BoundingBox[]{lo, hi} : new BoundingBox[]{hi, lo};
    }

    @GameTest(template = XL)
    public static void crossChunkEdgeKeepsBedsAndTorches(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder bb = SwTemplate.builder(new Vec3i(1, 1, 2));
            BlockState foot = Blocks.RED_BED.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                    .setValue(BlockStateProperties.BED_PART,
                            net.minecraft.world.level.block.state.properties.BedPart.FOOT);
            bb.set(0, 0, 0, foot);
            bb.set(0, 0, 1, foot.setValue(BlockStateProperties.BED_PART,
                    net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            SwTemplate bed = bb.build().withHash("bed00000");
            SwTemplate.Builder tb = SwTemplate.builder(new Vec3i(2, 1, 1));
            tb.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            tb.set(1, 0, 0, Blocks.WALL_TORCH.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            SwTemplate torch = tb.build().withHash("torch000");
            int i = 0;
            for (Rotation rot : Rotation.values()) {
                for (boolean first : new boolean[]{true, false}) {
                    for (SwTemplate t : new SwTemplate[]{bed, torch}) {
                        BlockPos origin = helper.absolutePos(new BlockPos(2 + (i % 8) * 5, 2, 2 + (i / 8) * 5));
                        i++;
                        PieceData pd = piece(t, origin, rot, Mirror.NONE, 5L, BARE, EXACT,
                                StructureEntry.LootRules.DEFAULT);
                        for (BoundingBox part : split(pd.box(), first)) {
                            Placer.place(t, pd, level, part, Placer.FLAGS_LIVE, null);
                        }
                        BlockState[] pal = t.palette(rot, Mirror.NONE);
                        for (int z = 0; z < t.sizeZ(); z++) {
                            for (int x = 0; x < t.sizeX(); x++) {
                                BlockPos at = vanilla(new BlockPos(x, 0, z), t.size(), rot, Mirror.NONE, origin);
                                BlockState want = pal[t.indexAt(x, 0, z)];
                                check(level.getBlockState(at) == want, t.hash() + " " + rot + " 分两趟放后 ("
                                        + x + ",0," + z + ") 应为 " + want + "，实际 " + level.getBlockState(at));
                            }
                        }
                    }
                }
            }
        });
    }

    @GameTest(template = XL)
    public static void observerFacingAirDoesNotFire(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder ob = SwTemplate.builder(new Vec3i(3, 1, 1));
            ob.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            ob.set(1, 0, 0, Blocks.OBSERVER.defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.EAST));
            ob.set(2, 0, 0, Blocks.AIR.defaultBlockState());
            SwTemplate t = ob.build().withHash("observ00");
            BlockPos origin = helper.absolutePos(new BlockPos(3, 3, 3));
            PieceData pd = piece(t, origin, Rotation.NONE, Mirror.NONE, 1L, BARE, EXACT,
                    StructureEntry.LootRules.DEFAULT);
            Placer.place(t, pd, level, pd.box(), Placer.FLAGS_LIVE, null);
            BlockPos at = origin.offset(1, 0, 0);
            check(level.getBlockState(at).is(Blocks.OBSERVER), "侦测器应该放下");
            check(!level.getBlockTicks().hasScheduledTick(at, Blocks.OBSERVER), "朝着结构里空气的侦测器不该被触发");
            check(!level.getBlockState(at).getValue(BlockStateProperties.POWERED), "侦测器不该处于激活状态");
        });
    }

    @GameTest(template = XL)
    public static void crossChunkDoubleChestPairsBack(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockState left = Blocks.TRAPPED_CHEST.defaultBlockState()
                    .setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.LEFT);
            SwTemplate.Builder cb = SwTemplate.builder(new Vec3i(2, 1, 1));
            cb.set(0, 0, 0, left);
            cb.set(1, 0, 0, left.setValue(ChestBlock.TYPE, ChestType.RIGHT));
            SwTemplate t = cb.build().withHash("chest000");
            int i = 0;
            for (Rotation rot : Rotation.values()) {
                for (boolean first : new boolean[]{true, false}) {
                    for (boolean spoil : new boolean[]{true, false}) {
                        BlockPos origin = helper.absolutePos(new BlockPos(2 + (i % 8) * 5, 2, 2 + (i / 8) * 5));
                        i++;
                        PieceData pd = piece(t, origin, rot, Mirror.NONE, 5L, BARE, EXACT,
                                StructureEntry.LootRules.DEFAULT);
                        BoundingBox[] parts = split(pd.box(), first);
                        Placer.place(t, pd, level, parts[0], Placer.FLAGS_LIVE, null);
                        if (spoil) {
                            // 两趟之间邻块的树按「另一半还没放」更新过先放的那半，双箱成了单箱
                            for (BlockPos p : BlockPos.betweenClosed(parts[0].minX(), parts[0].minY(), parts[0].minZ(),
                                    parts[0].maxX(), parts[0].maxY(), parts[0].maxZ())) {
                                BlockState s = level.getBlockState(p);
                                if (s.is(Blocks.TRAPPED_CHEST)) {
                                    level.setBlock(p, s.setValue(ChestBlock.TYPE, ChestType.SINGLE), 2 | 16);
                                }
                            }
                        }
                        Placer.place(t, pd, level, parts[1], Placer.FLAGS_LIVE, null);
                        BlockState[] pal = t.palette(rot, Mirror.NONE);
                        for (int x = 0; x < 2; x++) {
                            BlockPos at = vanilla(new BlockPos(x, 0, 0), t.size(), rot, Mirror.NONE, origin);
                            BlockState want = pal[t.indexAt(x, 0, 0)];
                            check(level.getBlockState(at) == want, rot + (spoil ? " 先放那半被改成单箱" : "")
                                    + " 分两趟放后 (" + x + ",0,0) 应为 " + want + "，实际 " + level.getBlockState(at));
                        }
                    }
                }
            }
        });
    }

    @GameTest(template = XL)
    public static void crossChunkLostHalfRestored(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            BlockState foot = Blocks.RED_BED.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH)
                    .setValue(BlockStateProperties.BED_PART,
                            net.minecraft.world.level.block.state.properties.BedPart.FOOT);
            SwTemplate.Builder bb = SwTemplate.builder(new Vec3i(1, 1, 2));
            bb.set(0, 0, 0, foot);
            bb.set(0, 0, 1, foot.setValue(BlockStateProperties.BED_PART,
                    net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            SwTemplate bed = bb.build().withHash("bedlost0");
            SwTemplate.Builder tb = SwTemplate.builder(new Vec3i(2, 1, 1));
            tb.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            tb.set(1, 0, 0, Blocks.WALL_TORCH.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
            SwTemplate torch = tb.build().withHash("torchlst");
            int i = 0;
            for (Rotation rot : Rotation.values()) {
                for (boolean first : new boolean[]{true, false}) {
                    for (SwTemplate t : new SwTemplate[]{bed, torch}) {
                        for (boolean neighbourDone : new boolean[]{true, false}) {
                            BlockPos origin = helper.absolutePos(new BlockPos(2 + (i % 8) * 5, 2, 2 + (i / 8) * 5));
                            i++;
                            PieceData pd = piece(t, origin, rot, Mirror.NONE, 5L, BARE, EXACT,
                                    StructureEntry.LootRules.DEFAULT);
                            BoundingBox[] parts = split(pd.box(), first);
                            BoundingBox done = parts[0];
                            Placer.PlacedThere firstOnly = (x, z) -> done.isInside(x, done.minY(), z);
                            Placer.place(t, pd, level, parts[0], Placer.FLAGS_LIVE, null, null, firstOnly);
                            // 两趟之间：邻块的树叶长进后放那半的位置，先放那半的床头 / 火把跟着被拆成空气
                            List<BlockPos> torn = new ArrayList<>();
                            for (BlockPos p : BlockPos.betweenClosed(parts[1].minX(), parts[1].minY(),
                                    parts[1].minZ(), parts[1].maxX(), parts[1].maxY(), parts[1].maxZ())) {
                                level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 2 | 16);
                            }
                            for (BlockPos p : BlockPos.betweenClosed(done.minX(), done.minY(), done.minZ(),
                                    done.maxX(), done.maxY(), done.maxZ())) {
                                BlockState s = level.getBlockState(p);
                                if (s.is(Blocks.RED_BED) || s.is(Blocks.WALL_TORCH)) {
                                    torn.add(p.immutable());
                                    level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                                }
                            }
                            Placer.place(t, pd, level, parts[1], Placer.FLAGS_LIVE, null, null,
                                    neighbourDone ? firstOnly : (x, z) -> false);
                            if (!neighbourDone) {
                                for (BlockPos p : torn) {
                                    check(level.getBlockState(p).isAir(), t.hash() + " " + rot
                                            + " 对面区块还没放过，不该往那边补：" + p + " 是 " + level.getBlockState(p));
                                }
                                continue;
                            }
                            BlockState[] pal = t.palette(rot, Mirror.NONE);
                            for (int z = 0; z < t.sizeZ(); z++) {
                                for (int x = 0; x < t.sizeX(); x++) {
                                    BlockPos at = vanilla(new BlockPos(x, 0, z), t.size(), rot, Mirror.NONE, origin);
                                    BlockState want = pal[t.indexAt(x, 0, z)];
                                    check(level.getBlockState(at) == want, t.hash() + " " + rot
                                            + " 先放那半被拆后，第二趟应补回 (" + x + ",0," + z + ") 为 " + want
                                            + "，实际 " + level.getBlockState(at));
                                }
                            }
                        }
                    }
                }
            }
        });
    }

    @GameTest(template = XL)
    public static void crossChunkIntactObserverStaysQuiet(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(1, 1, 2));
            b.set(0, 0, 0, Blocks.OBSERVER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
            b.set(0, 0, 1, Blocks.SLIME_BLOCK.defaultBlockState());
            SwTemplate t = b.build().withHash("obsquiet");
            int i = 0;
            for (Rotation rot : Rotation.values()) {
                for (boolean first : new boolean[]{true, false}) {
                    BlockPos origin = helper.absolutePos(new BlockPos(2 + (i % 8) * 5, 2, 2 + (i / 8) * 5));
                    i++;
                    PieceData pd = piece(t, origin, rot, Mirror.NONE, 5L, BARE, EXACT,
                            StructureEntry.LootRules.DEFAULT);
                    BoundingBox[] parts = split(pd.box(), first);
                    BoundingBox done = parts[0];
                    Placer.PlacedThere firstOnly = (x, z) -> done.isInside(x, done.minY(), z);
                    Placer.place(t, pd, level, parts[0], Placer.FLAGS_LIVE, null, null, firstOnly);
                    Placer.place(t, pd, level, parts[1], Placer.FLAGS_LIVE, null, null, firstOnly);
                    BlockPos obs = vanilla(BlockPos.ZERO, t.size(), rot, Mirror.NONE, origin);
                    check(level.getBlockState(obs).is(Blocks.OBSERVER), rot + " 侦测器没放下：" + level.getBlockState(obs));
                    check(!level.getBlockTicks().hasScheduledTick(obs, Blocks.OBSERVER),
                            rot + (first ? " 先放侦测器" : " 后放侦测器") + "，两边都完好时不该被叫醒");
                }
            }
        });
    }
}
