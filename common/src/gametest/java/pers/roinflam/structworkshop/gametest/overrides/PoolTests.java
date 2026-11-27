package pers.roinflam.structworkshop.gametest.overrides;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.Pools;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import pers.roinflam.structworkshop.overrides.NativeCatalog;
import pers.roinflam.structworkshop.overrides.OverridePaths;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolAdd;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolRecord;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.overrides.content.PoolEditor;
import pers.roinflam.structworkshop.overrides.content.TemplateIndex;

/** 设计 17.15 第 13b 条：模板池改权重、拿掉、新加之后展开的列表对得上；拿空被拒。 */
public final class PoolTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation A = ResourceLocation.fromNamespaceAndPath("structworkshop", "ptest/a");
    private static final ResourceLocation B = ResourceLocation.fromNamespaceAndPath("structworkshop", "ptest/b");
    private static final ResourceLocation C = ResourceLocation.fromNamespaceAndPath("structworkshop", "ptest/c");
    private static final ResourceLocation D = PoolEditor.addedTemplateId("ptest_d");

    private PoolTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static RegistryOps<JsonElement> ops(GameTestHelper h) {
        return RegistryOps.create(JsonOps.INSTANCE, h.getLevel().getServer().registryAccess());
    }

    // 不进注册表的一个池，改它不影响别的测试
    private static StructureTemplatePool scratchPool(GameTestHelper h) {
        Registry<StructureTemplatePool> reg = h.getLevel().getServer().registryAccess()
                .registryOrThrow(Registries.TEMPLATE_POOL);
        Holder<StructureTemplatePool> fallback = reg.getHolderOrThrow(Pools.EMPTY);
        return new StructureTemplatePool(fallback, List.of(
                Pair.of(StructurePoolElement.single(A.toString()).apply(StructureTemplatePool.Projection.TERRAIN_MATCHING), 2),
                Pair.of(StructurePoolElement.single(B.toString()).apply(StructureTemplatePool.Projection.RIGID), 3),
                Pair.of(StructurePoolElement.single(C.toString()).apply(StructureTemplatePool.Projection.RIGID), 4)));
    }

    private static Map<String, Integer> expanded(StructureTemplatePool pool, RegistryOps<JsonElement> ops,
                                                 Map<String, String> projections) {
        Map<String, Integer> out = new HashMap<>();
        for (StructurePoolElement e : pool.getShuffledTemplates(RandomSource.create(1L))) {
            JsonElement j = StructurePoolElement.CODEC.encodeStart(ops, e).result().orElseThrow();
            String loc = j.getAsJsonObject().get("location").getAsString();
            out.merge(loc, 1, Integer::sum);
            projections.put(loc, j.getAsJsonObject().get("projection").getAsString());
        }
        return out;
    }

    @GameTest(template = EMPTY)
    public static void weightsRemoveAndAdd(GameTestHelper h) {
        check(VanillaAccess.get().selfCheck().pools(), "pool fields not available");
        RegistryOps<JsonElement> ops = ops(h);
        StructureTemplatePool pool = scratchPool(h);
        List<PoolEditor.BaseEntry> base = PoolEditor.entries(pool, ops);
        check(base.size() == 3, "baseline entries " + base.size());
        PoolRecord rec = new PoolRecord(Map.of(B, 7), List.of(C), List.of(new PoolAdd(D, A, 5)));
        PoolEditor.Built built = PoolEditor.build(base, rec, ops);
        check(built.warnings().isEmpty(), "warnings " + built.warnings());
        VanillaAccess.get().rebuildPool(pool, built.raw());

        Map<String, String> proj = new HashMap<>();
        Map<String, Integer> n = expanded(pool, ops, proj);
        check(n.getOrDefault(A.toString(), 0) == 2, "A " + n);
        check(n.getOrDefault(B.toString(), 0) == 7, "B " + n);
        check(!n.containsKey(C.toString()), "C still there " + n);
        check(n.getOrDefault(D.toString(), 0) == 5, "D " + n);
        check(n.values().stream().mapToInt(Integer::intValue).sum() == 14, "total " + n);
        // 新加的照 A 的投影（贴地）
        check("terrain_matching".equals(proj.get(D.toString())), "D projection " + proj.get(D.toString()));

        // 重建后再编码一遍，元素表本身也是新的（存档重开时 DIRECT_CODEC 看到的一样）
        List<PoolEditor.BaseEntry> after = PoolEditor.entries(pool, ops);
        List<String> seen = new ArrayList<>();
        for (PoolEditor.BaseEntry e : after) {
            seen.add(e.templates() + "=" + e.weight());
        }
        check(after.size() == 3, "raw after " + seen);
        h.succeed();
    }

    // 池详情的 default 是池原来的权重（客户端「↺」后显示它），路径和池记录一样
    @GameTest(template = EMPTY)
    public static void poolDetailDefaultsAreOriginalWeights(GameTestHelper h) {
        List<PoolEditor.BaseEntry> base = PoolEditor.entries(scratchPool(h), ops(h));
        JsonObject def = NativeCatalog.poolWeights(PoolEditor.weightsOf(base));
        check(def.size() == 3, "default " + def);
        check(def.get(OverridePaths.WEIGHTS + "." + A).getAsInt() == 2
                && def.get(OverridePaths.WEIGHTS + "." + B).getAsInt() == 3
                && def.get(OverridePaths.WEIGHTS + "." + C).getAsInt() == 4, "default " + def);
        h.succeed();
    }

    // 「服务器重启后」那行：和现在在用的不一样的才报，算法和开服重建一致
    @GameTest(template = EMPTY)
    public static void poolAfterRestartListsOnlyChangedWeights(GameTestHelper h) {
        RegistryOps<JsonElement> ops = ops(h);
        StructureTemplatePool pool = scratchPool(h);
        List<PoolEditor.BaseEntry> base = PoolEditor.entries(pool, ops);
        PoolRecord rec = new PoolRecord(Map.of(B, 7), List.of(C), List.of());
        Map<ResourceLocation, Integer> target = PoolEditor.targetWeights(base, rec);
        check(target.equals(Map.of(A, 2, B, 7)), "target " + target);

        Map<ResourceLocation, Integer> live = PoolEditor.weightsOf(base);
        check(NativeCatalog.poolAfterRestart(live, target).equals(Map.of(B, 7)), "before restart");
        check(NativeCatalog.poolAfterRestart(Map.of(), target).isEmpty(), "unreadable pool reports nothing");

        VanillaAccess.get().rebuildPool(pool, PoolEditor.build(base, rec, ops).raw());
        Map<ResourceLocation, Integer> rebuilt = PoolEditor.weightsOf(PoolEditor.entries(pool, ops));
        check(NativeCatalog.poolAfterRestart(rebuilt, target).isEmpty(), "after rebuild " + rebuilt);
        h.succeed();
    }

    // 改过的池要能反查到用它的结构，清单的「已修改」才算得上
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void structurePoolsReachChildPools(GameTestHelper h) {
        var server = h.getLevel().getServer();
        ResourceLocation plains = ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains");
        h.succeedWhen(() -> {
            if (!TemplateIndex.poolsScanned()) {
                // 别的用例会清缓存，扫到一半被清掉就再扫
                TemplateIndex.scanPools(server, () -> {
                });
                throw new GameTestAssertException("still scanning");
            }
            Set<ResourceLocation> pools = TemplateIndex.poolsOf(plains);
            check(pools.contains(ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/town_centers")),
                    "start pool missing " + pools);
            check(pools.contains(ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/houses")),
                    "child pool missing " + pools);
            check(TemplateIndex.poolsOf(ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid")).isEmpty(),
                    "desert pyramid is not a jigsaw structure");
        });
    }

    @GameTest(template = EMPTY)
    public static void removingEverythingIsRejected(GameTestHelper h) {
        RegistryOps<JsonElement> ops = ops(h);
        StructureTemplatePool pool = scratchPool(h);
        List<PoolEditor.BaseEntry> base = PoolEditor.entries(pool, ops);
        PoolEditor.Built built = PoolEditor.build(base, new PoolRecord(Map.of(), List.of(A, B, C), List.of()), ops);
        check(built.raw().isEmpty(), "everything removed should leave nothing, got " + built.raw().size());

        // 真池子走提交前的校验：池里的模板全拿掉被拒，留一个就过
        var server = h.getLevel().getServer();
        ResourceLocation real = ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/town_centers");
        StructureTemplatePool rp = server.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).get(real);
        check(rp != null, "no " + real);
        List<ResourceLocation> all = new ArrayList<>();
        for (PoolEditor.BaseEntry e : PoolEditor.baseline(real, rp, ops)) {
            for (ResourceLocation t : e.templates()) {
                if (!all.contains(t)) {
                    all.add(t);
                }
            }
        }
        check(all.size() > 1, "town_centers has " + all.size());
        check(PoolEditor.check(server, real, new PoolRecord(Map.of(), all, List.of())) != null,
                "removing every element passed the check");
        check(PoolEditor.check(server, real, new PoolRecord(Map.of(), all.subList(1, all.size()), List.of())) == null,
                "keeping one element was rejected");
        check(PoolEditor.check(server, real, new PoolRecord(Map.of(A, 3), List.of(), List.of())) != null,
                "weight for a template not in the pool passed");
        h.succeed();
    }
}
