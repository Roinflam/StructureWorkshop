package pers.roinflam.structworkshop.gametest.overrides;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.Pools;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;

public final class AccessTests {
    private static final String EMPTY = "empty";

    private AccessTests() {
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

    @GameTest(template = EMPTY)
    public static void selfCheckAllAvailable(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess.Check c = VanillaAccess.get().selfCheck();
            check(c.level() == VanillaAccess.Level.FULL, "自检应为全部可用，实际 " + c.level() + "，缺 " + c.missing());
            check(c.reasonCode() == VanillaAccess.Check.REASON_NONE, "全部可用时原因码应为 0");
            check(c.dimensionExclude() && c.pools(), "按维度排除和模板池都应可用");
            check(c.missing().isEmpty(), "不应有缺项：" + c.missing());
        });
    }

    @GameTest(template = EMPTY)
    public static void placementWriteReadBack(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess a = VanillaAccess.get();
            RandomSpreadStructurePlacement p = new RandomSpreadStructurePlacement(34, 8, RandomSpreadType.LINEAR, 10387312);
            a.writeSpacing(p, 51);
            a.writeSeparation(p, 13);
            a.setSalt(p, 77);
            a.setFrequency(p, 0.4F);
            a.setSpreadType(p, RandomSpreadType.TRIANGULAR);
            // 开启全局倍率后，公开读数应和按目标值新建的摆放对象一致，底层字段仍是未缩放的值。
            RandomSpreadStructurePlacement expected = new RandomSpreadStructurePlacement(51, 13, RandomSpreadType.TRIANGULAR, 77);
            check(a.readSpacing(p) == 51 && p.spacing() == expected.spacing(), "间距读回不一致");
            check(a.readSeparation(p) == 13 && p.separation() == expected.separation(), "间隔读回不一致");
            check(a.inPlaceSpacing(p), "改过间距后仍应判为原地可改");
            check(a.readSalt(p) == 77, "种子读回不一致");
            check(a.readFrequency(p) == 0.4F, "概率读回不一致");
            check(p.spreadType() == RandomSpreadType.TRIANGULAR, "格内分布读回不一致");

            ConcentricRingsStructurePlacement r = new ConcentricRingsStructurePlacement(32, 3, 128, HolderSet.direct());
            a.setRings(r, 64, 6, 200);
            check(r.distance() == 64 && r.spread() == 6 && r.count() == 200, "环形三项读回不一致");
        });
    }

    // 17.5 的三步：间隔写成 min(P0, P1) → 间距写成 S1 → 间隔写成 P1。相邻两步之间读方可能一新一旧地拼，
    // 每种拼法都得满足间距 > 间隔，否则 spacing - separation 不是正数，nextInt 抛异常
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void threeStepWriteNeverInvalid(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess a = VanillaAccess.get();
            int pairs = 0;
            for (int s0 = 1; s0 <= 16; s0++) {
                for (int p0 = 0; p0 < s0; p0++) {
                    for (int s1 = 1; s1 <= 16; s1++) {
                        for (int p1 = 0; p1 < s1; p1++) {
                            RandomSpreadStructurePlacement p = new RandomSpreadStructurePlacement(s0, p0, RandomSpreadType.LINEAR, 1);
                            int[][] states = new int[4][];
                            states[0] = new int[]{a.readSpacing(p), a.readSeparation(p)};
                            a.writeSeparation(p, Math.min(p0, p1));
                            states[1] = new int[]{a.readSpacing(p), a.readSeparation(p)};
                            a.writeSpacing(p, s1);
                            states[2] = new int[]{a.readSpacing(p), a.readSeparation(p)};
                            a.writeSeparation(p, p1);
                            states[3] = new int[]{a.readSpacing(p), a.readSeparation(p)};
                            check(states[3][0] == s1 && states[3][1] == p1, "三步写完不是目标值");
                            for (int i = 0; i < 3; i++) {
                                for (int sp : new int[]{states[i][0], states[i + 1][0]}) {
                                    for (int se : new int[]{states[i][1], states[i + 1][1]}) {
                                        check(sp > se, "(" + s0 + "," + p0 + ")→(" + s1 + "," + p1 + ") 第 " + (i + 1)
                                                + " 步前后能拼出 间距 " + sp + " ≤ 间隔 " + se);
                                    }
                                }
                            }
                            pairs++;
                        }
                    }
                }
            }
            check(pairs == 136 * 136, "组合数不对：" + pairs);
        });
    }

    @GameTest(template = EMPTY)
    public static void inPlaceProbe(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess a = VanillaAccess.get();
            check(a.inPlaceSpacing(new RandomSpreadStructurePlacement(20, 5, RandomSpreadType.LINEAR, 3)), "原版随机分布应判为原地可改");
            check(!a.inPlaceSpacing(new OwnSpacing(20, 5)), "自己另存间距的子类应判为不可原地改");
            check(!a.inPlaceSpacing(new ConcentricRingsStructurePlacement(32, 3, 128, HolderSet.direct())), "环形不是随机分布");
            Registry<StructureSet> sets = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
            StructureSet villages = sets.get(ResourceLocation.fromNamespaceAndPath("minecraft", "villages"));
            check(villages != null && a.inPlaceSpacing(villages.placement()), "minecraft:villages 应判为原地可改");
        });
    }

    @GameTest(template = EMPTY)
    public static void biomesWriteAndRestore(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess a = VanillaAccess.get();
            Registry<Structure> reg = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
            Structure s = reg.get(ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid"));
            check(s != null, "找不到 desert_pyramid");
            Structure.StructureSettings original = PlatformWorldgen.get().structureSettings(s);
            int before = s.biomes().size();
            check(before > 0, "沙漠神殿原本应有群系");
            try {
                a.setBiomes(s, HolderSet.direct());
                check(s.biomes().size() == 0, "写空群系后 biomes() 没变");
                check(s.step() == original.step() && s.terrainAdaptation() == original.terrainAdaptation(), "其余设置应原样带上");
            } finally {
                a.restoreSettings(s, original);
            }
            check(PlatformWorldgen.get().structureSettings(s) == original && s.biomes().size() == before, "恢复后应是原来的设置对象");
        });
    }

    // mixin 版是原地改：Holder、注册表里一直是原对象，内容换成 next 的；传回原对象时还原。
    // 列表只比内容：Structurify 包了 structures()，每次返回拷贝
    @GameTest(template = EMPTY)
    public static void swapSetWritesInPlace(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess a = VanillaAccess.get();
            Registry<StructureSet> reg = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("minecraft", "villages");
            Holder.Reference<StructureSet> holder = reg.getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, id));
            StructureSet original = holder.value();
            List<StructureSet.StructureSelectionEntry> list0 = original.structures();
            StructurePlacement placement0 = original.placement();
            int index = reg.getId(original);
            List<StructureSet.StructureSelectionEntry> heavier = list0.stream()
                    .map(e -> new StructureSet.StructureSelectionEntry(e.structure(), e.weight() + 5)).toList();
            StructureSet next = new StructureSet(heavier, placement0);
            try {
                a.swapSet(reg, holder, next, null);
                check(holder.value() == original && reg.get(id) == original, "应还是原对象");
                check(original.structures().equals(heavier), "原对象应读到新权重");
                check(original.placement() == placement0, "摆放对象不应变");
                check(id.equals(reg.getKey(original)) && reg.getId(original) == index, "注册表的键和序号不应变");
                check(reg.getKey(next) == null, "next 不应进注册表");

                List<StructureSet.StructureSelectionEntry> one = List.of(heavier.get(0));
                StructureSet next2 = new StructureSet(one, placement0);
                a.swapSet(reg, holder, next2, next);
                check(original.structures().equals(one), "第二次改应读到第二次的列表");
            } finally {
                a.swapSet(reg, holder, original, null);
            }
            check(holder.value() == original, "恢复后应是原对象");
            check(original.structures().equals(list0) && original.placement() == placement0, "传回原对象后应还原开服时的内容");
        });
    }

    // 维度的两张表、定位缓存、模板池：拿现有内容原样写回，只核 accessor 能走通、写回后内容不变
    @GameTest(template = EMPTY)
    public static void levelTablesAndPoolRoundTrip(GameTestHelper helper) {
        run(helper, () -> {
            VanillaAccess a = VanillaAccess.get();
            ServerLevel level = helper.getLevel();
            ChunkGeneratorStructureState st = level.getChunkSource().getGeneratorState();
            List<Holder<StructureSet>> sets = a.possibleSets(st);
            a.replacePossibleSets(st, sets);
            check(st.possibleStructureSets().equals(sets), "可能出现的集写回后应不变");
            Map<Structure, List<StructurePlacement>> placements = a.placements(st);
            a.replacePlacements(st, placements);
            check(a.placements(st).equals(placements), "定位表写回后应不变");
            a.clearFeatureChecks(level);

            // 模板池用临时 new 的，不动真池子：别的测试的固定种子世界会生成村庄
            StructurePoolElement empty = EmptyPoolElement.INSTANCE;
            Holder<StructureTemplatePool> fallback = level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL)
                    .getHolderOrThrow(Pools.EMPTY);
            StructureTemplatePool pool = new StructureTemplatePool(fallback, List.of(Pair.of(empty, 2)));
            check(pool.size() == 2, "临时池初始条数不对");
            List<Pair<StructurePoolElement, Integer>> raw = new ArrayList<>();
            raw.add(Pair.of(empty, 5));
            a.rebuildPool(pool, raw);
            check(pool.size() == 5, "重建后条数应为 5，实际 " + pool.size());
        });
    }

    private static final class OwnSpacing extends RandomSpreadStructurePlacement {
        private final int ownSpacing;
        private final int ownSeparation;

        OwnSpacing(int spacing, int separation) {
            super(spacing, separation, RandomSpreadType.LINEAR, 9);
            this.ownSpacing = spacing;
            this.ownSeparation = separation;
        }

        @Override
        public int spacing() {
            return ownSpacing;
        }

        @Override
        public int separation() {
            return ownSeparation;
        }
    }
}
