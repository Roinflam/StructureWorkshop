package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.block.Blocks;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.ConflictPolicy;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntityFilter;
import pers.roinflam.structworkshop.data.LootMode;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.SaveForm;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.SaveService;
import pers.roinflam.structworkshop.library.ServerNetHandlerImpl;
import pers.roinflam.structworkshop.net.c2s.C2SContainers;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 容器逐个设置（设计 15.3）在结构库这一层的部分：换了模板以后坐标已经不是容器的单设被去掉、还是容器的留着。
 */
public final class LibraryContainerTests {
    private static final String XL = "empty_xl";
    /** 三条单设：(0,1,0) 清空、(2,1,2) 用沉船宝藏表、(1,1,1) 保持原样。 */
    private static final String THREE = """
            [{ "pos": [0, 1, 0], "mode": "empty" },
             { "pos": [2, 1, 2], "mode": "table", "table": "minecraft:chests/shipwreck_treasure" },
             { "pos": [1, 1, 1], "mode": "keep" }]""";

    private LibraryContainerTests() {
    }

    private static CompoundTag chest() {
        CompoundTag c = new CompoundTag();
        c.putString("id", "minecraft:chest");
        c.putString("LootTable", "minecraft:chests/simple_dungeon");
        return c;
    }

    /** 3×3×3：石砖地板，chests 里列的格子放箱子。 */
    private static SwTemplate withChests(BlockPos... chests) {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 3, 3));
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                b.set(x, 0, z, Blocks.STONE_BRICKS.defaultBlockState());
            }
        }
        for (BlockPos p : chests) {
            b.set(p.getX(), p.getY(), p.getZ(), Blocks.CHEST.defaultBlockState());
            b.blockEntity(p.getX(), p.getY(), p.getZ(), chest());
        }
        b.set(1, 2, 1, Blocks.GLOWSTONE.defaultBlockState());
        return b.build();
    }

    private static int patchOverrides(LbKit.Env env, String id) {
        StructureEntry e = env.lib().store().entry(id);
        var r = env.lib().edits().patch(id, e.revision(), Map.of("loot.overrides", JsonParser.parseString(THREE)),
                false, "T");
        check(r.status() == EditStatus.OK, "写单设应成功：" + r);
        StructureEntry after = env.lib().store().entry(id);
        check(after.loot().overrides().size() == 3, "应有三条单设：" + after.loot().overrides());
        return after.revision();
    }

    private static void checkPruned(StructureEntry e, int revBefore, String what) {
        List<StructureEntry.LootOverride> left = e.loot().overrides();
        check(left.size() == 2 && left.get(0).pos().equals(new BlockPos(0, 1, 0))
                && left.get(0).mode() == LootMode.EMPTY && left.get(1).pos().equals(new BlockPos(1, 1, 1)),
                what + "：(2,1,2) 已不是容器应去掉，另外两条留着、顺序不变：" + left);
        check(e.revision() == revBefore + 1, what + "：revision 应 + 1，实际 " + revBefore + " → " + e.revision());
    }

    /** 手动换 .swt 再重载：以文件为准更新 template 段，坐标已经不是容器的单设去掉。 */
    @GameTest(template = XL)
    public static void reloadSwappedTemplatePrunesOverrides(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            BlockPos a = new BlockPos(0, 1, 0), b = new BlockPos(2, 1, 2), c = new BlockPos(1, 1, 1);
            LbKit.writePair(root, "chests", "箱子屋", withChests(a, b, c), false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                int rev = patchOverrides(env, "chests");
                SwTemplate next = withChests(a, c);
                SwTemplateIO.Written w = SwTemplateIO.write(next);
                Files.write(root.resolve("structures/chests.swt"), w.gzip());
                env.lib().store().reloadAll("", s -> { });
                StructureEntry e = env.lib().store().entry("chests");
                check(e.template().hash().equals(w.hash()) && e.template().containers().size() == 2,
                        "template 段应换成新模板：" + e.template());
                checkPruned(e, rev, "换 .swt 重载");
                String json = Files.readString(root.resolve("structures/chests.json"));
                check(!json.contains("shipwreck_treasure"), "写回的参数文件里不该再有去掉的那条");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    private static CompoundTag items(int... counts) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < counts.length; i++) {
            CompoundTag it = new CompoundTag();
            it.putByte("Slot", (byte) i);
            it.putString("id", "minecraft:coal");
            it.putByte("Count", (byte) counts[i]);
            list.add(it);
        }
        CompoundTag nbt = new CompoundTag();
        nbt.put("Items", list);
        return nbt;
    }

    /**
     * 3×2×1：(0,0,0) 带自带表的箱子、(1,0,0) 两格物品的熔炉、(2,0,0) 缺模组的箱子（调色板认不出）、
     * (0,1,0) 一格 5 个物品的箱子。清单应是三项，按 y、z、x 排；template.containers 有四个。
     */
    private static SwTemplate mixed() {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 2, 1));
        b.set(0, 0, 0, Blocks.CHEST.defaultBlockState());
        b.blockEntity(0, 0, 0, chest());
        b.set(1, 0, 0, Blocks.FURNACE.defaultBlockState());
        b.blockEntity(1, 0, 0, items(3, 4));
        CompoundTag missing = new CompoundTag();
        missing.putString("Name", "othermod:crate");
        b.setMissing(2, 0, 0, missing);
        b.blockEntity(2, 0, 0, items(1));
        b.set(0, 1, 0, Blocks.CHEST.defaultBlockState());
        b.blockEntity(0, 1, 0, items(5));
        return b.build();
    }

    private static <T> T reply(LbKit.Env env, Class<T> type) {
        return env.out().last(type);
    }

    /** C2SContainers：权限、清单内容和顺序、截断、缺方块的格、模板删掉后回失败、连发不读盘。 */
    @GameTest(template = XL)
    public static void containerListing(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "mixed", "混合", mixed(), false);
            SwTemplate.Builder big = SwTemplate.builder(new Vec3i(33, 1, 32));
            for (int z = 0; z < 32; z++) {
                for (int x = 0; x < 33; x++) {
                    big.set(x, 0, z, Blocks.BARREL.defaultBlockState());
                    big.blockEntity(x, 0, z, items());
                }
            }
            LbKit.writePair(root, "big", "大仓库", big.build(), false);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            int oldView = pers.roinflam.structworkshop.core.SwConfig.PERM_VIEW.get();
            boolean oldOwner = pers.roinflam.structworkshop.core.SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get();
            ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
            try {
                pers.roinflam.structworkshop.core.SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(false);
                pers.roinflam.structworkshop.core.SwConfig.PERM_VIEW.set(3);
                p.server.getPlayerList().getOps().add(new ServerOpListEntry(p.getGameProfile(), 2, false));
                h.handle(p, new C2SContainers(1, "mixed"));
                S2CRequestFailed denied = reply(env, S2CRequestFailed.class);
                check(denied.reqId() == 1 && denied.error() == ReqError.DENIED, "没有 view 应回 DENIED：" + denied);
                pers.roinflam.structworkshop.core.SwConfig.PERM_VIEW.set(2);

                // 清单内容
                env.out().clear();
                h.handle(p, new C2SContainers(2, "mixed"));
                S2CContainers c = reply(env, S2CContainers.class);
                StructureEntry mixed = env.lib().store().entry("mixed");
                check(c.reqId() == 2 && c.id().equals("mixed") && c.hash().equals(mixed.template().hash()),
                        "回包的结构和哈希不对：" + c);
                check(mixed.template().containers().size() == 4, "template.containers 应含缺模组的那格");
                check(c.total() == 3 && c.items().size() == 3, "缺模组的那格不该在清单里：" + c.items());
                ContainerInfo a = c.items().get(0), f = c.items().get(1), d = c.items().get(2);
                check(a.pos().equals(new BlockPos(0, 0, 0)) && f.pos().equals(new BlockPos(1, 0, 0))
                        && d.pos().equals(new BlockPos(0, 1, 0)), "顺序应先 y 再 z 再 x：" + c.items());
                check(a.lootable() && a.block().toString().equals("minecraft:chest")
                        && a.table().equals("minecraft:chests/simple_dungeon") && a.stacks() == 0,
                        "带表的箱子不对：" + a);
                check(!f.lootable() && f.block().toString().equals("minecraft:furnace") && f.stacks() == 2
                        && f.count() == 7 && f.table().isEmpty(), "熔炉不对：" + f);
                check(d.lootable() && d.stacks() == 1 && d.count() == 5, "有物品的箱子不对：" + d);

                // 超过 1024 个：截断，total 是实际个数
                env.out().clear();
                h.handle(p, new C2SContainers(3, "big"));
                S2CContainers bc = reply(env, S2CContainers.class);
                check(bc.total() == 33 * 32 && bc.items().size() == S2CContainers.MAX_ITEMS,
                        "应截到 1024 个、total 是 1056：" + bc.total() + " / " + bc.items().size());

                // 连发十次：都现拿扫描时算好的清单，不再读模板文件
                int reads = env.lib().store().probeReads();
                for (int i = 0; i < 10; i++) {
                    h.resetLimits(p.getUUID());
                    env.out().clear();
                    h.handle(p, new C2SContainers(10 + i, "mixed"));
                    check(reply(env, S2CContainers.class).reqId() == 10 + i, "第 " + (i + 1) + " 次没回清单");
                }
                check(env.lib().store().probeReads() == reads, "连发不该读模板：" + reads + " → "
                        + env.lib().store().probeReads());

                // 清单不在手上时读一次补上，之后又不读了
                env.lib().store().forgetContainersForTest("mixed");
                h.resetLimits(p.getUUID());
                env.out().clear();
                h.handle(p, new C2SContainers(30, "mixed"));
                check(reply(env, S2CContainers.class).total() == 3, "补算后应照常回清单");
                check(env.lib().store().probeReads() == reads + 1, "补算应只读一次");
                h.resetLimits(p.getUUID());
                h.handle(p, new C2SContainers(31, "mixed"));
                check(env.lib().store().probeReads() == reads + 1, "补算过之后不该再读");

                // 模板文件删掉、重载后：回失败
                Files.delete(root.resolve("structures/mixed.swt"));
                env.lib().store().reloadAll("", s -> { });
                h.resetLimits(p.getUUID());
                env.out().clear();
                h.handle(p, new C2SContainers(40, "mixed"));
                S2CRequestFailed gone = reply(env, S2CRequestFailed.class);
                check(gone.reqId() == 40 && gone.error() == ReqError.ERROR, "模板没了应回 ERROR：" + gone);
                h.resetLimits(p.getUUID());
                h.handle(p, new C2SContainers(41, "nope"));
                check(reply(env, S2CRequestFailed.class).reqId() == 41, "不存在的结构应回失败");
            } finally {
                pers.roinflam.structworkshop.core.SwConfig.PERM_VIEW.set(oldView);
                pers.roinflam.structworkshop.core.SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(oldOwner);
                p.server.getPlayerList().getOps().remove(p.getGameProfile());
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    private static SaveForm form(String id, String name, ConflictPolicy c) {
        return new SaveForm(id, name, "", "", List.of(), CaptureAir.SMART, EntityFilter.NONE, List.of(), false,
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

    /** 从选区更新模板：拆掉一个箱子再覆盖保存，那个箱子的单设去掉。 */
    @GameTest(template = XL)
    public static void updateTemplatePrunesOverrides(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            BlockPos base = new BlockPos(10, 1, 10);
            for (int x = 0; x < 3; x++) {
                for (int z = 0; z < 3; z++) {
                    helper.setBlock(base.offset(x, 0, z), Blocks.STONE_BRICKS.defaultBlockState());
                }
            }
            for (BlockPos p : List.of(new BlockPos(0, 1, 0), new BlockPos(2, 1, 2), new BlockPos(1, 1, 1))) {
                helper.setBlock(base.offset(p), Blocks.CHEST.defaultBlockState());
            }
            helper.setBlock(base.offset(1, 2, 1), Blocks.GLOWSTONE.defaultBlockState());
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer pl = LbKit.player(helper);
            try {
                env.lib().selections().put(pl.getUUID(), new SelectionBox(helper.getLevel().dimension(),
                        helper.absolutePos(base), helper.absolutePos(base.offset(2, 2, 2))));
                SaveService.Outcome first = saveNow(env, pl, form("", "箱子屋", ConflictPolicy.ASK));
                check(first.status() == SaveStatus.OK, "第一次保存应成功：" + first);
                String id = first.id();
                check(env.lib().store().entry(id).template().containers().size() == 3,
                        "空箱子也带 Items，应记下三个容器：" + env.lib().store().entry(id).template().containers());
                int rev = patchOverrides(env, id);
                helper.setBlock(base.offset(2, 1, 2), Blocks.STONE_BRICKS.defaultBlockState());
                SaveService.Outcome upd = saveNow(env, pl, form(id, "箱子屋", ConflictPolicy.OVERWRITE));
                check(upd.status() == SaveStatus.OK, "更新模板应成功：" + upd);
                checkPruned(env.lib().store().entry(id), rev, "更新模板");
            } finally {
                LbKit.removePlayer(pl);
                LbKit.cleanup(env);
            }
        });
    }
}
