package pers.roinflam.structworkshop.gametest.core;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.ClearMode;
import pers.roinflam.structworkshop.data.EntityMode;
import pers.roinflam.structworkshop.data.FoundationMode;
import pers.roinflam.structworkshop.data.OverwriteMode;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.PlaceAir;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TerrainFit;
import pers.roinflam.structworkshop.data.WaterlogMode;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.library.ContainerScan;
import pers.roinflam.structworkshop.template.PaletteRemap;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.worldgen.Placer;

/**
 * 缺失方块逐种处理的纯函数部分（设计 15.4 GameTest 1～5）：换成、清空、不生效时原样返回、同一 ID 多种属性、
 * 方块实体数据的去留。放置那几条在测试区里真放一次看结果。
 */
public final class PaletteRemapTests {
    private static final String XL = "empty_xl";
    private static final StructureEntry.TerrainRules BARE = new StructureEntry.TerrainRules(TerrainAdjustment.NONE,
            WorkshopStage.LATE, new StructureEntry.Foundation(FoundationMode.NONE,
            ResourceLocation.fromNamespaceAndPath("minecraft", "cobblestone"), 1), new StructureEntry.Clear(ClearMode.NONE, 0),
            TerrainFit.ON);
    private static final StructureEntry.BlockRules EXACT = new StructureEntry.BlockRules(PlaceAir.CLEAR,
            OverwriteMode.ALL, 1f, List.of(), true, 0f, WaterlogMode.TEMPLATE, List.of(), List.of());

    private PaletteRemapTests() {
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    static CompoundTag entry(String name, String... props) {
        CompoundTag c = new CompoundTag();
        c.putString("Name", name);
        if (props.length > 0) {
            CompoundTag p = new CompoundTag();
            for (int i = 0; i + 1 < props.length; i += 2) {
                p.put(props[i], StringTag.valueOf(props[i + 1]));
            }
            c.put("Properties", p);
        }
        return c;
    }

    private static Map<String, RemapRule> rules(Object... kv) {
        Map<String, RemapRule> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], (RemapRule) kv[i + 1]);
        }
        return m;
    }

    private static RemapRule to(String id) {
        return RemapRule.replace(ResourceLocation.parse(id));
    }

    private static int paletteCount(SwTemplate t, BlockState s) {
        int n = 0;
        for (int i = 0; i < t.paletteSize(); i++) {
            if (!t.missing(i) && t.state(i) == s) {
                n++;
            }
        }
        return n;
    }

    private static boolean hasMissing(SwTemplate t, String name) {
        for (int i = 0; i < t.paletteSize(); i++) {
            if (t.missing(i) && t.rawName(i).equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static PieceData piece(SwTemplate t, BlockPos origin) {
        return new PieceData(SwIds.PIECE_VERSION, "test", t.hash(), t.size(), origin, Rotation.NONE, Mirror.NONE, 7L,
                0, BARE, EXACT, new StructureEntry.EntityRules(EntityMode.KEEP, true), StructureEntry.LootRules.DEFAULT);
    }

    private static void place(GameTestHelper helper, SwTemplate t, BlockPos rel) {
        BlockPos o = helper.absolutePos(rel);
        PieceData d = piece(t, o);
        Placer.place(t, d, helper.getLevel(), new BoundingBox(o).inflatedBy(16), Placer.FLAGS_LIVE, null);
    }

    /**
     * 1. 换成：4×1×1，(0) 石头，(1)(2) 缺失的朝北上半楼梯（另带一个目标没有的属性、一个不合法的 shape），
     * (3) 缺失的「像石头」的方块。楼梯换橡木楼梯后朝北、上半、shape 用默认；像石头的换成石头后并进已有的石头项。
     */
    @GameTest(template = XL)
    public static void replaceCopiesPropertiesAndMerges(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(4, 1, 1));
            b.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            CompoundTag stairs = entry("somemod:fancy_stairs", "facing", "north", "half", "top", "shape", "weird",
                    "glow", "true");
            b.setMissing(1, 0, 0, stairs);
            b.setMissing(2, 0, 0, stairs);
            b.setMissing(3, 0, 0, entry("somemod:stone_like"));
            SwTemplate src = b.build().withHash("rm000001");
            PaletteRemap.Result r = PaletteRemap.apply(src, rules("somemod:fancy_stairs", to("minecraft:oak_stairs"),
                    "somemod:stone_like", to("minecraft:stone")));
            SwTemplate t = r.out();
            check(r.changed(src) && t.hash().isEmpty(), "应返回新模板、哈希为空");
            check(!hasMissing(t, "somemod:fancy_stairs") && !hasMissing(t, "somemod:stone_like"),
                    "调色板里不该再有处理掉的缺失项");
            check(t.meta().missingBlocks().isEmpty(), "缺失方块清单应为空：" + t.meta().missingBlocks());
            check(r.replacedKinds() == 2 && r.voidedKinds() == 0 && r.replacedBlocks() == 3 && r.voidedBlocks() == 0,
                    "计数不对：" + r);
            BlockState s = t.stateAt(1, 0, 0);
            check(s.is(Blocks.OAK_STAIRS) && s.getValue(StairBlock.FACING) == Direction.NORTH
                    && s.getValue(StairBlock.HALF) == Half.TOP && s.getValue(StairBlock.SHAPE) == StairsShape.STRAIGHT
                    && !s.getValue(StairBlock.WATERLOGGED), "楼梯应朝北、上半，shape 和含水用默认：" + s);
            check(t.stateAt(2, 0, 0) == s && t.indexAt(1, 0, 0) == t.indexAt(2, 0, 0), "同一种的两格应是同一项");
            check(t.stateAt(3, 0, 0) == Blocks.STONE.defaultBlockState()
                    && t.indexAt(3, 0, 0) == t.indexAt(0, 0, 0)
                    && paletteCount(t, Blocks.STONE.defaultBlockState()) == 1, "换成的石头应并进已有的石头项");
            check(t.nonAirCount() == 4, "非空气数应重算成 4：" + t.nonAirCount());
            check(t.meta().author().equals(src.meta().author()) && t.meta().created().equals(src.meta().created()),
                    "作者、创建时间应原样");
        });
    }

    /** 2. 清空：那些格的调色板号是 0，放下时原位的方块不动（不挖成空气）。 */
    @GameTest(template = XL)
    public static void voidLeavesWorldBlocks(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 1, 1));
            b.set(0, 0, 0, Blocks.STONE_BRICKS.defaultBlockState());
            b.setMissing(1, 0, 0, entry("somemod:lamp"));
            b.set(2, 0, 0, Blocks.AIR.defaultBlockState());
            SwTemplate src = b.build().withHash("rm000002");
            PaletteRemap.Result r = PaletteRemap.apply(src, rules("somemod:lamp", RemapRule.VOID));
            SwTemplate t = r.out().withHash("rm000012");
            check(t.indexAt(1, 0, 0) == SwTemplate.VOID, "清空的格应是空位");
            check(r.voidedKinds() == 1 && r.voidedBlocks() == 1 && t.meta().missingBlocks().isEmpty(), "计数不对：" + r);
            check(t.colMax(1, 0) == -1, "空位那一列应没有方块");
            ServerLevel level = helper.getLevel();
            BlockPos rel = new BlockPos(2, 2, 2);
            for (int x = 0; x < 3; x++) {
                level.setBlockAndUpdate(helper.absolutePos(rel.offset(x, 0, 0)), Blocks.GOLD_BLOCK.defaultBlockState());
            }
            place(helper, t, rel);
            check(level.getBlockState(helper.absolutePos(rel)).is(Blocks.STONE_BRICKS), "(0) 应放下石砖");
            check(level.getBlockState(helper.absolutePos(rel.offset(1, 0, 0))).is(Blocks.GOLD_BLOCK),
                    "清空的格放下时应保留原位的方块");
            check(level.getBlockState(helper.absolutePos(rel.offset(2, 0, 0))).isAir(), "显式写的空气应挖成空气");
        });
    }

    /** 3. 保留、规则写了认得的方块、写了模板里没有的 ID：都不生效时返回原对象，哈希不变。 */
    @GameTest(template = XL)
    public static void noEffectReturnsSource(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(2, 1, 1));
            b.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            b.setMissing(1, 0, 0, entry("somemod:lamp"));
            SwTemplate src = b.build().withHash("rm000003");
            PaletteRemap.Result r = PaletteRemap.apply(src, rules("somemod:lamp", RemapRule.KEEP,
                    "minecraft:stone", RemapRule.VOID, "absent:thing", to("minecraft:dirt")));
            check(r.out() == src && !r.changed(src) && r.out().hash().equals("rm000003"), "都不生效时应返回原对象");
            check(r.replacedKinds() == 0 && r.voidedKinds() == 0 && r.keptKinds() == 1, "计数不对：" + r);
            check(PaletteRemap.apply(src, Map.of()).out() == src, "空规则应返回原对象");
            // 规则只按原名比，不把 ID 补成 minecraft: 前缀
            check(PaletteRemap.apply(src, rules("lamp", RemapRule.VOID)).out() == src, "原名要整串相同才算");
        });
    }

    /** 4. 同一个 ID 两种属性的两个调色板项，一条规则都处理到；换成时各自抄自己的属性。 */
    @GameTest(template = XL)
    public static void oneRuleCoversAllStates(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(2, 1, 1));
            b.setMissing(0, 0, 0, entry("somemod:lamp", "lit", "true"));
            b.setMissing(1, 0, 0, entry("somemod:lamp", "lit", "false"));
            SwTemplate src = b.build().withHash("rm000004");
            check(src.paletteSize() == 3, "样本应有两个缺失项");
            SwTemplate v = PaletteRemap.apply(src, rules("somemod:lamp", RemapRule.VOID)).out();
            check(v.indexAt(0, 0, 0) == SwTemplate.VOID && v.indexAt(1, 0, 0) == SwTemplate.VOID, "两种都应清空");
            PaletteRemap.Result r = PaletteRemap.apply(src, rules("somemod:lamp", to("minecraft:redstone_lamp")));
            SwTemplate t = r.out();
            check(r.replacedKinds() == 1 && r.replacedBlocks() == 2, "按 ID 算一种、两格：" + r);
            check(t.stateAt(0, 0, 0).is(Blocks.REDSTONE_LAMP) && t.stateAt(0, 0, 0).getValue(RedstoneLampBlock.LIT)
                    && !t.stateAt(1, 0, 0).getValue(RedstoneLampBlock.LIT), "各自的 lit 应抄过去");
        });
    }

    /**
     * 5. 方块实体数据：被处理的格丢掉、保留的格还在；换成箱子时补一份空的容器数据，放下来是空箱子，
     * 而且算作容器。不补数据时也是空箱子，但不算容器。
     */
    @GameTest(template = XL)
    public static void blockEntityDataOnRemap(GameTestHelper helper) {
        run(helper, () -> {
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 1, 1));
            CompoundTag stuff = new CompoundTag();
            ListTag items = new ListTag();
            CompoundTag it = new CompoundTag();
            it.putByte("Slot", (byte) 0);
            it.putString("id", "minecraft:diamond");
            it.putInt("count", 2);
            items.add(it);
            stuff.put("Items", items);
            b.setMissing(0, 0, 0, entry("somemod:crate"));
            b.blockEntity(0, 0, 0, stuff);
            b.setMissing(1, 0, 0, entry("othermod:pipe"));
            b.blockEntity(1, 0, 0, stuff);
            b.set(2, 0, 0, Blocks.STONE.defaultBlockState());
            SwTemplate src = b.build().withHash("rm000005");
            Map<String, RemapRule> rules = rules("somemod:crate", to("minecraft:chest"));
            SwTemplate bare = PaletteRemap.apply(src, rules).out();
            check(bare.blockEntityAt(bare.linear(0, 0, 0)) == null, "换掉的格不该带原来的方块实体数据");
            check(bare.blockEntityAt(bare.linear(1, 0, 0)) != null
                    && bare.blockEntityAt(bare.linear(1, 0, 0)).equals(stuff), "保留的格的方块实体数据应原样");
            check(!ContainerScan.positions(bare).contains(BlockPos.ZERO), "不补数据时不算容器");

            SwTemplate seeded = PaletteRemap.apply(src, rules, PaletteRemap.containerSeeds(rules.values())).out()
                    .withHash("rm000015");
            CompoundTag seed = seeded.blockEntityAt(seeded.linear(0, 0, 0));
            check(seed != null && seed.getString("id").equals("minecraft:chest") && seed.getList("Items", 10).isEmpty(),
                    "换成箱子应补一份空的容器数据：" + seed);
            check(ContainerScan.positions(seeded).contains(BlockPos.ZERO), "补了数据的箱子应算作容器");
            check(PaletteRemap.containerSeeds(List.of(to("minecraft:stone"), RemapRule.VOID)).isEmpty(),
                    "不是容器的目标不补数据");

            BlockPos rel = new BlockPos(2, 2, 6);
            place(helper, seeded, rel);
            BlockEntity be = helper.getLevel().getBlockEntity(helper.absolutePos(rel));
            check(be instanceof ChestBlockEntity c && c.isEmpty(), "放下来应是空箱子：" + be);
        });
    }
}
