package pers.roinflam.structworkshop.gametest.overrides;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.overrides.Applier;
import pers.roinflam.structworkshop.overrides.BaselineData;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.EffectiveValues;
import pers.roinflam.structworkshop.overrides.LevelTables;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.OverridesStore;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;

/**
 * 套用（设计 17.15 的 4～10、8a、8b，18.8 的 1～4、6、7、7a、7b）。
 * 这些用例直接改测试服注册表里的对象，每个用例结束前都恢复默认再套用一遍。
 */
public final class ApplyTests {
    private static final String EMPTY = "empty";
    private static final long SEED = 0x2545F4914F6CDD1DL * 20261116L;
    private static final ResourceLocation VILLAGES = ResourceLocation.fromNamespaceAndPath("minecraft", "villages");
    private static final ResourceLocation STRONGHOLDS = ResourceLocation.fromNamespaceAndPath("minecraft", "strongholds");
    private static final ResourceLocation PYRAMIDS = ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramids");
    private static final ResourceLocation PLAINS = ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains");
    private static final ResourceLocation SNOWY = ResourceLocation.fromNamespaceAndPath("minecraft", "village_snowy");
    private static final ResourceLocation IGLOO = ResourceLocation.fromNamespaceAndPath("minecraft", "igloo");

    private ApplyTests() {
    }

    private record Env(OverridesStore store, Applier applier, BaselineData base, RegistryAccess access, Path dir) {
        void restore() {
            store.resetAll();
            applier.applyAtStart(store.snapshot());
        }

        Holder.Reference<StructureSet> set(ResourceLocation id) {
            return access.registryOrThrow(Registries.STRUCTURE_SET)
                    .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, id));
        }

        Structure structure(ResourceLocation id) {
            return access.registryOrThrow(Registries.STRUCTURE).get(id);
        }

        EditResult submit(NativeKind kind, ResourceLocation id, JsonObject ch) {
            return store.submitInternal(kind, id, ch);
        }
    }

    private interface Body {
        void run(Env env) throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        Env env = null;
        try {
            Path root = Path.of("structworkshop-test").toAbsolutePath();
            Files.createDirectories(root);
            Path dir = Files.createTempDirectory(root, "ap");
            RegistryAccess access = helper.getLevel().getServer().registryAccess();
            VanillaAccess va = VanillaAccess.get();
            OverridesStore store = new OverridesStore(dir.resolve("overrides.json"),
                    dir.resolve("overrides.json.broken"), dir.resolve("overrides.json.bak"), IoExecutor.direct());
            store.load();
            BaselineData base = pers.roinflam.structworkshop.overrides.Baseline.build(access, va);
            store.setBaseline(base);
            Applier applier = new Applier(access, va, base);
            store.setRestartPolicy(applier::restart);
            applier.applyAtStart(store.snapshot());
            env = new Env(store, applier, base, access, dir);
            body.run(env);
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            if (env != null) {
                env.restore();
                try {
                    IoExecutor.deleteTree(env.dir());
                } catch (Exception ignored) {
                    // 测试目录删不掉不影响结果
                }
            }
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static JsonObject ch(String k, Object v) {
        JsonObject o = new JsonObject();
        if (v instanceof Number n) {
            o.addProperty(k, n);
        } else if (v instanceof Boolean b) {
            o.addProperty(k, b);
        } else if (v instanceof JsonArray a) {
            o.add(k, a);
        } else if (v == null) {
            o.add(k, com.google.gson.JsonNull.INSTANCE);
        } else {
            o.addProperty(k, v.toString());
        }
        return o;
    }

    private static ChunkGeneratorStructureState overworldState(RegistryAccess access) {
        Holder<MultiNoiseBiomeSourceParameterList> params = access
                .registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD);
        MultiNoiseBiomeSource biomes = MultiNoiseBiomeSource.createFromPreset(params);
        Holder<NoiseGeneratorSettings> settings = access.registryOrThrow(Registries.NOISE_SETTINGS)
                .getHolderOrThrow(NoiseGeneratorSettings.OVERWORLD);
        RandomState rs = RandomState.create(settings.value(), access.lookupOrThrow(Registries.NOISE), SEED);
        ChunkGeneratorStructureState st = ChunkGeneratorStructureState.createForNormal(rs, SEED, biomes,
                access.lookupOrThrow(Registries.STRUCTURE_SET));
        st.ensureStructuresGenerated();
        return st;
    }

    private static MultiNoiseBiomeSource overworldBiomes(RegistryAccess access) {
        return MultiNoiseBiomeSource.createFromPreset(access.registryOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getHolderOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    }

    private static int candidates(StructurePlacement p, ChunkGeneratorStructureState st, int size) {
        int n = 0;
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                if (p.isStructureChunk(st, x, z)) {
                    n++;
                }
            }
        }
        return n;
    }

    @GameTest(template = EMPTY)
    public static void spacingAtStartMatchesFreshPlacement(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            RandomSpreadStructurePlacement p = (RandomSpreadStructurePlacement) env.set(VILLAGES).value().placement();
            int salt = va.readSalt(p);
            env.submit(NativeKind.SET, VILLAGES, ch("spacing", 40));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(p) == 40 && va.readSeparation(p) == 8, "开服套用后应是 40 / 8");
            ChunkGeneratorStructureState st = overworldState(env.access());
            RandomSpreadStructurePlacement fresh = new RandomSpreadStructurePlacement(40, 8, RandomSpreadType.LINEAR, salt);
            for (int x = 0; x < 64; x++) {
                for (int z = 0; z < 64; z++) {
                    check(p.isStructureChunk(st, x, z) == fresh.isStructureChunk(st, x, z),
                            "区块 " + x + "," + z + " 的判定和新建的 40 / 8 不同");
                }
            }
            env.store().resetRecord(NativeKind.SET, VILLAGES);
            env.applier().applyAtStart(env.store().snapshot());
            BaselineData.SetBase b = env.base().sets().get(VILLAGES);
            check(va.readSpacing(p) == b.spacing() && va.readSeparation(p) == b.separation(), "恢复默认后应回到基线");
        });
    }

    @GameTest(template = EMPTY)
    public static void runtimeWritesInThreeSteps(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            RandomSpreadStructurePlacement p = (RandomSpreadStructurePlacement) env.set(VILLAGES).value().placement();
            env.submit(NativeKind.SET, VILLAGES, ch("spacing", 12));
            env.applier().applyRuntime(env.store().snapshot());
            check(env.applier().stepping(), "运行中改间距应进入三步写");
            for (int i = 0; i < 25; i++) {
                env.applier().tick();
                check(va.readSpacing(p) > va.readSeparation(p), "第 " + i + " tick 间距不大于间隔");
            }
            // 三步没走完又改一次：按最新目标重走
            env.submit(NativeKind.SET, VILLAGES, ch("spacing", 60));
            env.applier().applyRuntime(env.store().snapshot());
            for (int i = 0; i < 2 * Applier.STEP_TICKS + 5; i++) {
                env.applier().tick();
                check(va.readSpacing(p) > va.readSeparation(p), "重走时第 " + i + " tick 间距不大于间隔");
            }
            check(!env.applier().stepping(), "三步应已走完");
            check(va.readSpacing(p) == 60 && va.readSeparation(p) == 8, "最后应停在最新的 60 / 8");
        });
    }

    @GameTest(template = EMPTY)
    public static void disablingKeepsOtherSettings(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            Structure s = env.structure(PLAINS);
            Structure.StructureSettings before = PlatformWorldgen.get().structureSettings(s);
            env.submit(NativeKind.STRUCTURE, PLAINS, ch("enabled", false));
            env.applier().applyAtStart(env.store().snapshot());
            Structure.StructureSettings off = PlatformWorldgen.get().structureSettings(s);
            check(off.biomes().size() == 0, "关掉后群系应为空");
            check(off.step() == before.step() && off.terrainAdaptation() == before.terrainAdaptation()
                    && off.spawnOverrides().equals(before.spawnOverrides()), "生成步骤、地形适配、刷怪覆盖应原样带上");
            env.store().resetRecord(NativeKind.STRUCTURE, PLAINS);
            env.applier().applyAtStart(env.store().snapshot());
            check(PlatformWorldgen.get().structureSettings(s) == env.base().structures().get(PLAINS).settings(),
                    "重新打开后应写回基线的设置对象");

            BaselineData.SetBase villages = env.base().sets().get(VILLAGES);
            for (BaselineData.Member m : villages.members()) {
                env.submit(NativeKind.STRUCTURE, m.structure(), ch("enabled", false));
            }
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readFrequency(env.set(VILLAGES).value().placement()) == 0f, "集里全关时概率的有效值应是 0");
        });
    }

    // 访问层原地改写结构集的内容（不换对象），所以只按内容判断
    @GameTest(template = EMPTY)
    public static void weightsRewriteTheSet(GameTestHelper helper) {
        run(helper, env -> {
            Registry<StructureSet> reg = env.access().registryOrThrow(Registries.STRUCTURE_SET);
            BaselineData.SetBase base = env.base().sets().get(VILLAGES);
            int snowyBase = base.members().stream().filter(m -> m.structure().equals(SNOWY)).findFirst()
                    .map(BaselineData.Member::weight).orElse(-1);
            env.submit(NativeKind.SET, VILLAGES, ch("weights." + SNOWY, 100));
            env.applier().applyAtStart(env.store().snapshot());
            StructureSet first = env.set(VILLAGES).value();
            check(weightOf(first, SNOWY) == 100, "雪原村庄的权重应是 100");
            check(first.placement() == base.placement(), "摆放对象应是原来那个");
            check(first.structures().size() == base.entries().size(), "成员个数不变");
            check(VILLAGES.equals(reg.getKey(first)), "注册表里应还查得到键");
            env.submit(NativeKind.SET, VILLAGES, ch("weights." + SNOWY, 50));
            env.applier().applyAtStart(env.store().snapshot());
            check(weightOf(env.set(VILLAGES).value(), SNOWY) == 50, "再改一次应是 50");
            env.store().resetRecord(NativeKind.SET, VILLAGES);
            env.applier().applyAtStart(env.store().snapshot());
            StructureSet back = env.set(VILLAGES).value();
            check(weightOf(back, SNOWY) == snowyBase, "恢复默认后权重应回到 " + snowyBase);
            check(back.structures().equals(base.entries()), "恢复默认后列表应和基线抄下的一样");
        });
    }

    private static int weightOf(StructureSet set, ResourceLocation id) {
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            if (e.structure().unwrapKey().map(k -> k.location().equals(id)).orElse(false)) {
                return e.weight();
            }
        }
        return -1;
    }

    @GameTest(template = EMPTY)
    public static void biomeAdjustAndReplace(GameTestHelper helper) {
        run(helper, env -> {
            Structure igloo = env.structure(IGLOO);
            List<ResourceLocation> before = ids(igloo);
            check(!before.isEmpty(), "雪屋默认应有群系");
            JsonArray add = new JsonArray();
            add.add("minecraft:desert");
            JsonArray remove = new JsonArray();
            remove.add(before.get(0).toString());
            env.submit(NativeKind.STRUCTURE, IGLOO, ch("biomes.add", add));
            env.submit(NativeKind.STRUCTURE, IGLOO, ch("biomes.remove", remove));
            env.applier().applyAtStart(env.store().snapshot());
            List<ResourceLocation> adjusted = ids(igloo);
            check(adjusted.contains(ResourceLocation.fromNamespaceAndPath("minecraft", "desert")), "adjust 应加上沙漠");
            check(!adjusted.contains(before.get(0)), "adjust 应去掉 " + before.get(0));
            check(adjusted.size() == before.size(), "加一个去一个，个数应不变");
            env.submit(NativeKind.STRUCTURE, IGLOO, ch("biomes.mode", "replace"));
            env.applier().applyAtStart(env.store().snapshot());
            check(ids(igloo).equals(List.of(ResourceLocation.fromNamespaceAndPath("minecraft", "desert"))), "replace 只照 add 来");
        });
    }

    private static List<ResourceLocation> ids(Structure s) {
        List<ResourceLocation> out = new ArrayList<>();
        s.biomes().forEach(h -> h.unwrapKey().ifPresent(k -> out.add(k.location())));
        return out;
    }

    @GameTest(template = EMPTY)
    public static void dimensionExclusionPerLevel(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            VanillaAccess.Check c = va.selfCheck();
            check(c.dimensionExclude(), "按维度排除应可用");
            LevelTables tables = new LevelTables(va, c, env.access().registryOrThrow(Registries.STRUCTURE_SET));
            ChunkGeneratorStructureState a = overworldState(env.access());
            ChunkGeneratorStructureState b = overworldState(env.access());
            ResourceLocation other = ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "other_world");
            tables.trackForTest(Level.OVERWORLD.location(), a, overworldBiomes(env.access()));
            tables.trackForTest(other, b, overworldBiomes(env.access()));
            List<Holder<StructureSet>> bBefore = List.copyOf(b.possibleStructureSets());

            JsonArray dims = new JsonArray();
            dims.add(Level.OVERWORLD.location().toString());
            EditResult er = env.submit(NativeKind.STRUCTURE, PLAINS, ch("dimensions.exclude", dims));
            check(er.status() == NativeEditStatus.OK, "排除提交应成功：" + er.status() + " " + er.errors());
            OverridesSnapshot snap = env.store().snapshot();
            check(snap.structures().containsKey(PLAINS), "快照里应有平原村庄的记录");
            tables.rebuildForTest(a, snap, false);
            tables.rebuildForTest(b, snap, false);
            Holder<StructureSet> villages = find(a, VILLAGES);
            check(villages != null && villages.unwrapKey().isEmpty(), "部分排除的集应换成没有键的 Holder："
                    + snap.structures().get(PLAINS).dimensionsExclude() + " 列表 "
                    + a.possibleStructureSets().stream().map(h -> h.unwrapKey().map(k -> k.location().toString())
                    .orElse("direct")).toList());
            check(weightOf(villages.value(), PLAINS) < 0, "换上去的集里应没有平原村庄");
            check(!va.placements(a).containsKey(env.structure(PLAINS)), "定位表里应没有平原村庄");
            check(b.possibleStructureSets().equals(bBefore), "别的世界不变");

            JsonArray all = new JsonArray();
            all.add(Level.OVERWORLD.location().toString());
            for (BaselineData.Member m : env.base().sets().get(VILLAGES).members()) {
                env.submit(NativeKind.STRUCTURE, m.structure(), ch("dimensions.exclude", all));
            }
            tables.rebuildForTest(a, env.store().snapshot(), false);
            check(find(a, VILLAGES) == null, "整个集都排除后列表里应没有它");

            env.store().resetAll();
            tables.rebuildForTest(a, env.store().snapshot(), false);
            Holder<StructureSet> back = find(a, VILLAGES);
            check(back != null && back.unwrapKey().isPresent(), "取消排除后应换回注册表的 Holder");
        });
    }

    @GameTest(template = EMPTY)
    public static void unkeyedHoldersKeepEditing(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            VanillaAccess.Check c = va.selfCheck();
            LevelTables tables = new LevelTables(va, c, env.access().registryOrThrow(Registries.STRUCTURE_SET));
            env.store().setLockedSets(tables::takenOver);
            ChunkGeneratorStructureState st = overworldState(env.access());
            ResourceLocation igloos = ResourceLocation.fromNamespaceAndPath("minecraft", "igloos");
            // 村庄集照 Create: Structures Arise 的做法换成新摆放的 Holder.direct；冰屋集照混合端换成同摆放的拷贝
            List<Holder<StructureSet>> list = new ArrayList<>();
            int villageCount = 0;
            for (Holder<StructureSet> h : st.possibleStructureSets()) {
                if (h.is(ResourceKey.create(Registries.STRUCTURE_SET, VILLAGES))) {
                    list.add(Holder.direct(new StructureSet(h.value().structures(),
                            new RandomSpreadStructurePlacement(50, 20, RandomSpreadType.LINEAR, 10387312))));
                    villageCount++;
                } else if (h.is(ResourceKey.create(Registries.STRUCTURE_SET, igloos))) {
                    list.add(Holder.direct(new StructureSet(h.value().structures(), h.value().placement())));
                } else {
                    list.add(h);
                }
            }
            check(villageCount == 1, "主世界列表里应有村庄集");
            va.replacePossibleSets(st, list);
            check(tables.trackForTest(Level.OVERWORLD.location(), st, overworldBiomes(env.access())), "应能登记世界");
            check(tables.takenOver(VILLAGES), "换了摆放的村庄集应认成被接管");
            check(!tables.takenOver(igloos), "摆放没换的冰屋集不算接管");
            check(tables.inAnyBase(VILLAGES), "认出来的村庄集应算在列表里");

            tables.rebuildForTest(st, env.store().snapshot(), true);
            int villages = 0;
            boolean iglooKeyed = false;
            for (Holder<StructureSet> h : st.possibleStructureSets()) {
                for (StructureSet.StructureSelectionEntry e : h.value().structures()) {
                    if (e.structure().is(ResourceKey.create(Registries.STRUCTURE, PLAINS))) {
                        villages++;
                    }
                }
                iglooKeyed |= h.is(ResourceKey.create(Registries.STRUCTURE_SET, igloos));
            }
            check(villages == 1, "补表时不该再加一份注册表里的村庄集：" + villages);
            check(iglooKeyed, "同摆放同成员的拷贝应换回注册表的 Holder");

            EditResult locked = env.store().submit(null, NativeKind.SET, VILLAGES, 0, true, ch("spacing", 40));
            check(locked.status() == NativeEditStatus.INVALID, "被接管的集改间距应拒绝：" + locked.status());
            EditResult ok = env.store().submit(null, NativeKind.SET, PYRAMIDS, 0, true, ch("spacing", 40));
            check(ok.status() == NativeEditStatus.OK, "别的集照常能改：" + ok.status() + " " + ok.errors());
            EditResult biome = env.store().submit(null, NativeKind.STRUCTURE, PLAINS, 0, true,
                    ch("enabled", false));
            check(biome.status() == NativeEditStatus.OK, "被接管的集里的结构照常能改：" + biome.status());
        });
    }

    private static Holder<StructureSet> find(ChunkGeneratorStructureState st, ResourceLocation setId) {
        for (Holder<StructureSet> h : st.possibleStructureSets()) {
            if (h.unwrapKey().map(k -> k.location().equals(setId)).orElse(false)) {
                return h;
            }
            if (h.unwrapKey().isEmpty()) {
                for (StructureSet.StructureSelectionEntry e : h.value().structures()) {
                    if (e.structure().unwrapKey().map(k -> k.location().getPath().startsWith("village_")).orElse(false)
                            && setId.equals(VILLAGES)) {
                        return h;
                    }
                }
            }
        }
        return null;
    }

    @GameTest(template = EMPTY)
    public static void ringsWaitForRestart(GameTestHelper helper) {
        run(helper, env -> {
            ConcentricRingsStructurePlacement p = (ConcentricRingsStructurePlacement) env.set(STRONGHOLDS).value()
                    .placement();
            int before = p.distance();
            EditResult r = env.store().submit(null, NativeKind.SET, STRONGHOLDS, 0, false,
                    ch("rings.distance", before + 10));
            env.applier().applyRuntime(env.store().snapshot());
            check(p.distance() == before, "运行中改环距对象上的值应不变");
            check(r.restartPaths().contains("rings.distance"), "回包里应写明环距要重启后生效");
            check(env.store().pendingRestart(NativeKind.SET, STRONGHOLDS).contains("rings.distance"),
                    "状态里应记下等重启");
        });
    }

    // 开服时已经套上的环距，全部恢复默认后也要等重启才回原样
    @GameTest(template = EMPTY)
    public static void resetAllRemembersRestart(GameTestHelper helper) {
        run(helper, env -> {
            ConcentricRingsStructurePlacement p = (ConcentricRingsStructurePlacement) env.set(STRONGHOLDS).value()
                    .placement();
            env.submit(NativeKind.SET, STRONGHOLDS, ch("rings.distance", p.distance() + 10));
            OverridesStore again = new OverridesStore(env.dir().resolve("overrides.json"),
                    env.dir().resolve("overrides.json.broken"), env.dir().resolve("overrides.json.bak"),
                    IoExecutor.direct());
            again.load();
            again.setBaseline(env.base());
            again.setRestartPolicy(env.applier()::restart);
            check(!again.anyPendingRestart(), "重新读文件后不该有等重启的项");
            check(again.snapshot().sets().containsKey(STRONGHOLDS), "文件里应有环距这条");
            again.resetAll();
            check(again.pendingRestart(NativeKind.SET, STRONGHOLDS).contains("rings.distance"),
                    "全部恢复默认后环距应记成等重启");
            check(again.anyPendingRestart(), "状态里应提示有改动要重启");
        });
    }

    @GameTest(template = EMPTY)
    public static void reconcileRestoresAndRemembers(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            StructurePlacement p = env.set(VILLAGES).value().placement();
            float base = va.readFrequency(p);
            StructurePlacement pyramids = env.set(PYRAMIDS).value().placement();
            float pyramidsBase = va.readFrequency(pyramids);
            try {
                env.submit(NativeKind.SET, VILLAGES, ch("frequency", 0.5));
                env.applier().applyAtStart(env.store().snapshot());
                va.setFrequency(p, 0.3f);
                va.setFrequency(pyramids, 0.2f);
                env.applier().reconcile();
                check(va.readFrequency(p) == 0.5f, "对账后应改回 0.5");
                check(va.readFrequency(pyramids) == 0.2f, "没改过的集不碰");
                va.setFrequency(p, 0.4f);
                env.applier().reconcile();
                check(va.readFrequency(p) == 0.5f, "再对一遍又改回来了");
                env.store().resetRecord(NativeKind.SET, VILLAGES);
                env.applier().applyAtStart(env.store().snapshot());
                check(va.readFrequency(p) == 0.4f, "恢复默认写回的应是别的模组的值");
            } finally {
                va.setFrequency(p, base);
                va.setFrequency(pyramids, pyramidsBase);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void globalScaleDoublesSpacing(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            RandomSpreadStructurePlacement p = (RandomSpreadStructurePlacement) env.set(VILLAGES).value().placement();
            ChunkGeneratorStructureState st = overworldState(env.access());
            int at1 = candidates(p, st, 256);
            List<Boolean> before = new ArrayList<>();
            for (int i = 0; i < 64 * 64; i++) {
                before.add(p.isStructureChunk(st, i / 64, i % 64));
            }
            env.submit(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, ch("spacing.scale", 2));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(p) == 68 && va.readSeparation(p) == 16, "倍率 2 时村庄应是 68 / 16");
            int at2 = candidates(p, st, 256);
            check(at2 >= at1 * 0.25 * 0.7 && at2 <= at1 * 0.25 * 1.3, "候选数应约为四分之一：" + at1 + " → " + at2);
            env.submit(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, ch("spacing.scale", 1));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(p) == 34 && va.readSeparation(p) == 8, "恢复 1 后应回到 34 / 8");
            for (int i = 0; i < 64 * 64; i++) {
                check(p.isStructureChunk(st, i / 64, i % 64) == before.get(i), "恢复后候选位置应和改之前逐个相同");
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void roundingAndClamping(GameTestHelper helper) {
        check(EffectiveValues.scaledSpacing(1, 0.5f) == 1 && EffectiveValues.scaledSeparation(0, 0.5f, 1) == 0,
                "1 / 0 ×0.5 应仍是 1 / 0");
        check(EffectiveValues.scaledSpacing(2, 0.5f) == 1 && EffectiveValues.scaledSeparation(1, 0.5f, 1) == 0,
                "2 / 1 ×0.5 应是 1 / 0");
        int s = EffectiveValues.scaledSpacing(4000, 2f);
        check(s == 4096 && EffectiveValues.scaledSeparation(100, 2f, s) == 200, "4000 / 100 ×2 应是 4096 / 200");
        for (float k = 0.25f; k <= 8f; k += 0.05f) {
            for (int sp = 1; sp <= 64; sp++) {
                for (int sep = 0; sep < sp; sep++) {
                    int s2 = EffectiveValues.scaledSpacing(sp, k);
                    check(EffectiveValues.scaledSeparation(sep, k, s2) < s2, "任何 k 下都应有 P' < S'");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void perSetScaleAndEditedBase(GameTestHelper helper) {
        run(helper, env -> {
            VanillaAccess va = VanillaAccess.get();
            RandomSpreadStructurePlacement v = (RandomSpreadStructurePlacement) env.set(VILLAGES).value().placement();
            RandomSpreadStructurePlacement d = (RandomSpreadStructurePlacement) env.set(PYRAMIDS).value().placement();
            env.submit(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, ch("spacing.scale", 2));
            env.submit(NativeKind.SET, VILLAGES, ch("scale", 1));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(v) == 34 && va.readSeparation(v) == 8, "单设 1 的村庄应是 34 / 8");
            check(va.readSpacing(d) == 64 && va.readSeparation(d) == 16, "沙漠神殿跟随全局应是 64 / 16");
            env.submit(NativeKind.SET, VILLAGES, ch("scale", 3));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(v) == 102 && va.readSeparation(v) == 24, "单设 3 的村庄应是 102 / 24");
            env.submit(NativeKind.SET, VILLAGES, ch("scale", null));
            env.submit(NativeKind.SET, VILLAGES, ch("spacing", 40));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(v) == 80, "基准 40 ×2 应是 80");
            env.submit(NativeKind.SET, VILLAGES, ch("spacing", null));
            env.applier().applyAtStart(env.store().snapshot());
            check(va.readSpacing(v) == 68, "恢复基准后应回到 68");
        });
    }

    @GameTest(template = EMPTY)
    public static void ringsNotScaledUnlessAsked(GameTestHelper helper) {
        run(helper, env -> {
            ConcentricRingsStructurePlacement p = (ConcentricRingsStructurePlacement) env.set(STRONGHOLDS).value()
                    .placement();
            int d0 = p.distance();
            env.submit(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, ch("spacing.scale", 2));
            env.applier().applyAtStart(env.store().snapshot());
            check(p.distance() == d0, "spacing.rings 关时环距不变");
            EditResult r = env.store().submit(null, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, 0, true,
                    ch("spacing.rings", true));
            env.applier().applyRuntime(env.store().snapshot());
            check(p.distance() == d0, "运行中打开环形倍率，环距仍不变");
            check(r.restartPaths().contains("spacing.rings"), "应记下重启后生效");
            env.applier().applyAtStart(env.store().snapshot());
            check(p.distance() == Math.min(1023, Math.round(d0 * 2f)), "开服套用时环距乘倍率");
        });
    }

    private static int intOf(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsInt() : 0;
    }

    private static BaselineData.SetBase fake(BaselineData.SetBase like, PlacementKind kind, JsonObject json) {
        return new BaselineData.SetBase(ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "fake_set"), kind,
                ResourceLocation.fromNamespaceAndPath(SwIds.MODID, "fake_placement"), json, like.placement(), like.original(),
                // 和 Baseline 一样：其它摆放的间距从 JSON 顶层读，没有就是 0
                kind == PlacementKind.OTHER ? intOf(json, "spacing") : 20,
                kind == PlacementKind.OTHER ? intOf(json, "separation") : 5, RandomSpreadType.LINEAR, 7,
                0.8f, 0, 0, 0, null, 0, like.members(), like.entries());
    }

    @GameTest(template = EMPTY)
    public static void approximationForUnknownPlacements(GameTestHelper helper) {
        run(helper, env -> {
            BaselineData.SetBase like = env.base().sets().get(VILLAGES);
            JsonObject json = new JsonObject();
            json.addProperty("type", "structworkshop:fake_placement");
            json.addProperty("salt", 7);
            BaselineData.SetBase b = fake(like, PlacementKind.OTHER, json);
            OverridesSnapshot.Global on2 = new OverridesSnapshot.Global(2f, true, false, true);
            OverridesSnapshot s2 = new OverridesSnapshot(1, on2, Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
            Float f = EffectiveValues.set(b, null, s2, Map.of()).frequency();
            check(f != null && Math.abs(f - 0.2f) < 0.001f, "k = 2 时概率应是原来的四分之一，实际 " + f);
            OverridesSnapshot sHalf = new OverridesSnapshot(1, new OverridesSnapshot.Global(0.5f, true, false, true),
                    Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
            check(EffectiveValues.set(b, null, sHalf, Map.of()).frequency() == null, "k = 0.5 时不动");
            OverridesSnapshot off = new OverridesSnapshot(1, new OverridesSnapshot.Global(2f, true, false, false),
                    Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
            check(EffectiveValues.set(b, null, off, Map.of()).frequency() == null, "开关关着时不动");
        });
    }

    @GameTest(template = EMPTY)
    public static void restartOnlyPlacementsGetNewJson(GameTestHelper helper) {
        run(helper, env -> {
            BaselineData.SetBase like = env.base().sets().get(VILLAGES);
            OverridesSnapshot s2 = new OverridesSnapshot(1, new OverridesSnapshot.Global(2f, true, false, false),
                    Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
            JsonObject own = new JsonObject();
            own.addProperty("type", "structworkshop:fake_placement");
            own.addProperty("spacing", 20);
            own.addProperty("separation", 5);
            own.addProperty("salt", 7);
            EffectiveValues.SetTarget t = EffectiveValues.set(fake(like, PlacementKind.RANDOM_SPREAD_OWN, own), null,
                    s2, Map.of());
            check(t.placementJson() != null && t.placementJson().get("spacing").getAsInt() == 40
                    && t.placementJson().get("separation").getAsInt() == 10, "自己另存间距的 JSON 应是两倍");
            check(t.spacing() == null, "这种摆放不走原地写字段");
            JsonObject other = own.deepCopy();
            EffectiveValues.SetTarget o = EffectiveValues.set(fake(like, PlacementKind.OTHER, other), null, s2, Map.of());
            check(o.placementJson() != null && o.placementJson().get("spacing").getAsInt() == 40,
                    "顶层有 spacing 的其它摆放也乘");
            check(env.applier().restart(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, "spacing.scale")
                    == env.base().sets().values().stream().anyMatch(x -> x.kind() == PlacementKind.RANDOM_SPREAD_OWN
                    || (x.kind() == PlacementKind.OTHER && OverridesStore.hasTopLevelInt(x, "spacing"))),
                    "运行中改倍率时，有这两种集才算等重启");
        });
    }

    @GameTest(template = EMPTY)
    public static void gridPlacementOffsetFollowsScale(GameTestHelper helper) {
        run(helper, env -> {
            BaselineData.SetBase like = env.base().sets().get(VILLAGES);
            // 照 structure_gel 的 grid_placement：只有 spacing 和 offset，没有 separation
            JsonObject grid = new JsonObject();
            grid.addProperty("type", "structworkshop:fake_grid");
            grid.addProperty("spacing", 40);
            grid.addProperty("offset", 15);
            grid.addProperty("salt", 7);
            BaselineData.SetBase b = fake(like, PlacementKind.OTHER, grid);
            JsonObject two = EffectiveValues.set(b, null, scaled(2f), Map.of()).placementJson();
            check(two != null && two.get("spacing").getAsInt() == 80 && two.get("offset").getAsInt() == 30,
                    "k = 2 时 spacing 和 offset 都应翻倍：" + two);
            check(!two.has("separation"), "原来没有 separation 的不应多写一个");
            JsonObject half = EffectiveValues.set(b, null, scaled(0.5f), Map.of()).placementJson();
            check(half != null && half.get("spacing").getAsInt() == 20 && half.get("offset").getAsInt() == 8,
                    "k = 0.5 时减半（四舍五入）：" + half);
            JsonObject wide = grid.deepCopy();
            wide.addProperty("offset", 40);
            JsonObject third = EffectiveValues.set(fake(like, PlacementKind.OTHER, wide), null, scaled(0.3f),
                    Map.of()).placementJson();
            check(third != null && third.get("offset").getAsInt() <= third.get("spacing").getAsInt(),
                    "offset 不应超过新的 spacing：" + third);
            check(EffectiveValues.set(b, null, scaled(1f), Map.of()).placementJson() == null, "k = 1 时不换 JSON");
        });
    }

    private static OverridesSnapshot scaled(float k) {
        return new OverridesSnapshot(1, new OverridesSnapshot.Global(k, true, false, false),
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
    }
}
