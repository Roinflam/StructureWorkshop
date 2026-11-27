package pers.roinflam.structworkshop.gametest.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.SubstituteOverlap;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.overrides.SubRule;
import pers.roinflam.structworkshop.service.OverridesApi;
import pers.roinflam.structworkshop.worldgen.JigsawReach;
import pers.roinflam.structworkshop.worldgen.LevelRegistry;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;
import pers.roinflam.structworkshop.worldgen.SubstituteClash;
import pers.roinflam.structworkshop.worldgen.WgSettings;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;
import pers.roinflam.structworkshop.worldgen.WorldgenServiceImpl;

/** 整座顶替不压邻近结构（设计 17.6「顶替出来的建筑和邻近结构」）。 */
public final class SubstituteClashTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation PYRAMID = ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid");
    private static final ResourceLocation VILLAGES = ResourceLocation.fromNamespaceAndPath("minecraft", "villages");

    private SubstituteClashTests() {
    }

    private static Structure.GenerationContext ctx(ServerLevel level, WgTestWorld w, ChunkPos cp) {
        return new Structure.GenerationContext(w.access, w.generator, w.generator.getBiomeSource(), w.rs,
                level.getServer().getStructureManager(), w.seed, cp, w.heights, h -> true);
    }

    private static Holder<Structure> carrier(WgTestWorld w, String path) {
        return w.access.registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, SwIds.id(path)));
    }

    /** 结果写成一行字：没有起点 / 顶替者 + 盒子 / 别的 piece 类名。 */
    private static String outcome(Holder<Structure> carrier, Structure.GenerationContext c) {
        Optional<Structure.GenerationStub> p = carrier.value().findValidGenerationPoint(c);
        if (p.isEmpty()) {
            return "none";
        }
        List<StructurePiece> pieces = p.get().getPiecesBuilder().build().pieces();
        if (pieces.size() == 1 && pieces.get(0) instanceof WorkshopPiece wp) {
            return "sub:" + wp.data().sid() + "@" + wp.getBoundingBox();
        }
        return "orig:" + pieces.get(0).getClass().getSimpleName() + "@" + p.get().position();
    }

    private interface Body {
        void run(ServerLevel level, WgTestWorld w) throws Exception;
    }

    /** 装好库和假的顶替规则：substitute_normal_00 → rules 里第一个，依次往后。 */
    private static void with(GameTestHelper helper, List<StructureEntry> lib, List<String> subs, Body body) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            Map<ResourceLocation, SubRule> rules = new java.util.HashMap<>();
            for (int i = 0; i < subs.size(); i++) {
                rules.put(SwIds.id(String.format("substitute_normal_%02d", i)),
                        new SubRule(PYRAMID, subs.get(i), WorkshopStage.NORMAL));
            }
            OverridesApi before = SwServices.overrides();
            SwServices.setOverrides(new SubstituteTests.FakeOverrides(rules));
            try (FakeLibrary f = FakeLibrary.install(lib, Map.of())) {
                impl.onLibraryChanged(f.snapshot());
                LevelRegistry.register(li);
                body.run(level, w);
            } finally {
                WgSettings.substituteOverlap = null;
                SwServices.setOverrides(before);
                LevelRegistry.unregister(w.state, w.rs);
                impl.onLibraryChanged(SwServices.library().snapshot());
            }
        });
    }

    /** 自存结构铺得很密（高处），大的顶替放在同一高度一定会压到，小的放在更高处碰不到。 */
    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void bigSubstituteYieldsToOwnNeighbours(GameTestHelper helper) {
        StructureEntry nb = WgTestWorld.height(WgTestWorld.grid(WgTestWorld.entry("nb", 9, 5, 9), 2, 1, 5101, 1f),
                HeightMode.ABSOLUTE, 200, 200);
        StructureEntry big = WgTestWorld.height(WgTestWorld.entry("big", 120, 6, 120), HeightMode.ABSOLUTE, 200, 200)
                .withEnabled(false);
        StructureEntry small = WgTestWorld.height(WgTestWorld.entry("small", 5, 3, 5), HeightMode.ABSOLUTE, 260, 260)
                .withEnabled(false);
        with(helper, List.of(nb, big, small), List.of("big", "small"), (level, w) -> {
            Holder<Structure> cBig = carrier(w, "substitute_normal_00");
            Holder<Structure> cSmall = carrier(w, "substitute_normal_01");
            int back = 0;
            for (int i = 0; i < 8; i++) {
                ChunkPos cp = new ChunkPos(i * 11 - 40, 17 - i * 9);
                WgSettings.substituteOverlap = SubstituteOverlap.IGNORE;
                check(outcome(cBig, ctx(level, w, cp)).startsWith("sub:big"), "不检查时大的顶替照旧放在 " + cp);
                WgSettings.substituteOverlap = SubstituteOverlap.SKIP;
                long clashed = SubstituteClash.clashed();
                check(outcome(cBig, ctx(level, w, cp)).equals("none"), "留空时 " + cp + " 不该有起点");
                check(SubstituteClash.clashed() == clashed + 1, "让开时应该记一笔");
                WgSettings.substituteOverlap = SubstituteOverlap.ORIGINAL;
                // 原结构自己也有条件（神殿不出在海平面以下），不一定出得来；出来的话是它自己的 piece
                String o = outcome(cBig, ctx(level, w, cp));
                check(!o.startsWith("sub:"), "退回原结构时 " + cp + " 不该再放顶替者，实际 " + o);
                back += o.startsWith("orig:") ? 1 : 0;
                check(outcome(cSmall, ctx(level, w, cp)).startsWith("sub:small"), "碰不到邻居的顶替在 " + cp + " 照常放");
            }
            check(back > 0, "至少有一处应该退回成原结构");
        });
    }

    /** 大的顶替紧挨一座原版村庄：压上去就让开；同一处换成小的、碰不到村庄的照常放。 */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void bigSubstituteYieldsToVillage(GameTestHelper helper) {
        WgTestWorld probe = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
        StructureStart village = findVillage(helper.getLevel(), probe);
        if (village == null) {
            helper.fail("测试种子附近应该找得到一座村庄");
            return;
        }
        BoundingBox vb = village.getBoundingBox();
        int y = village.getPieces().get(0).getBoundingBox().minY() + 1;
        StructureEntry big = WgTestWorld.height(WgTestWorld.entry("bigv", 48, 8, 48), HeightMode.ABSOLUTE, y, y)
                .withEnabled(false);
        StructureEntry small = WgTestWorld.height(WgTestWorld.entry("smallv", 3, 3, 3), HeightMode.ABSOLUTE, 300, 300)
                .withEnabled(false);
        with(helper, List.of(big, small), List.of("bigv", "smallv"), (level, w) -> {
            ChunkPos cp = new ChunkPos(village.getChunkPos().x + 1, village.getChunkPos().z);
            Holder<Structure> cBig = carrier(w, "substitute_normal_00");
            WgSettings.substituteOverlap = SubstituteOverlap.IGNORE;
            String raw = outcome(cBig, ctx(level, w, cp));
            check(raw.startsWith("sub:bigv"), "不检查时应该放顶替者，实际 " + raw + "，村庄 " + vb);
            WgSettings.substituteOverlap = SubstituteOverlap.SKIP;
            check(outcome(cBig, ctx(level, w, cp)).equals("none"), "紧挨村庄的大顶替应该让开（村庄 " + vb + "）");
            check(outcome(carrier(w, "substitute_normal_01"), ctx(level, w, cp)).startsWith("sub:smallv"),
                    "碰不到村庄的顶替照常放");
        });
    }

    /** 同种子同配置：换个线程、倒着问一遍，每个区块的结果都一样。 */
    @GameTest(template = EMPTY, timeoutTicks = 1200)
    public static void sameSeedSameAnswer(GameTestHelper helper) {
        StructureEntry nb = WgTestWorld.height(WgTestWorld.grid(WgTestWorld.entry("nb2", 9, 5, 9), 7, 3, 5102, 1f),
                HeightMode.ABSOLUTE, 200, 200);
        StructureEntry big = WgTestWorld.height(WgTestWorld.entry("big2", 28, 6, 28), HeightMode.ABSOLUTE, 200, 200)
                .withEnabled(false);
        with(helper, List.of(nb, big), List.of("big2"), (level, w) -> {
            WgSettings.substituteOverlap = SubstituteOverlap.ORIGINAL;
            Holder<Structure> c = carrier(w, "substitute_normal_00");
            List<ChunkPos> chunks = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                chunks.add(new ChunkPos(i * 5 - 60, (i * 7) % 23 - 11));
            }
            List<String> first = new ArrayList<>();
            for (ChunkPos cp : chunks) {
                first.add(outcome(c, ctx(level, w, cp)));
            }
            List<String> second = CompletableFuture.supplyAsync(() -> {
                List<String> out = new ArrayList<>();
                for (int i = chunks.size() - 1; i >= 0; i--) {
                    out.add(0, outcome(c, ctx(level, w, chunks.get(i))));
                }
                return out;
            }).get(60, TimeUnit.SECONDS);
            int kept = 0, back = 0;
            for (int i = 0; i < chunks.size(); i++) {
                check(first.get(i).equals(second.get(i)), chunks.get(i) + " 两次结果不同：" + first.get(i) + " / "
                        + second.get(i));
                if (first.get(i).startsWith("sub:")) {
                    kept++;
                } else {
                    back++;
                }
            }
            check(kept > 0 && back > 0, "这组区块里应该有放下的也有让开的（放下 " + kept + "，让开 " + back + "）");
        });
    }

    /** 查邻居时按拼图结构的范围筛起点：原版每种拼图结构在一片区块里整套生成，所有 piece 都落在估出的范围里。 */
    @GameTest(template = EMPTY, timeoutTicks = 2400)
    public static void jigsawReachCoversPieces(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            var mgr = level.getServer().getStructureManager();
            var pools = w.access.registryOrThrow(Registries.TEMPLATE_POOL);
            int kinds = 0, starts = 0, pieces = 0;
            for (Map.Entry<ResourceKey<Structure>, Structure> e : w.access.registryOrThrow(Registries.STRUCTURE)
                    .entrySet()) {
                Structure s = e.getValue();
                if (!(s instanceof net.minecraft.world.level.levelgen.structure.structures.JigsawStructure)) {
                    continue;
                }
                JigsawReach.Reach r = JigsawReach.of(s, mgr, pools);
                // 带池别名的（试炼密室）照设计不估、退回整套推算
                if (!((pers.roinflam.structworkshop.overrides.access.mixin.JigsawStructureAccessor) s)
                        .structworkshop$poolAliases().isEmpty()) {
                    check(r == null, "带池别名的 " + e.getKey().location() + " 应退回整套推算");
                    continue;
                }
                check(r != null, "原版拼图结构 " + e.getKey().location() + " 应该估得出范围");
                kinds++;
                for (int i = 0; i < 12; i++) {
                    ChunkPos cp = new ChunkPos(i * 37 - 200, 150 - i * 29);
                    // 群系一律放行，多出几座
                    StructureStart st = s.generate(w.access, w.generator, w.generator.getBiomeSource(), w.rs, mgr,
                            w.seed, cp, 0, w.heights, h -> true);
                    if (!st.isValid()) {
                        continue;
                    }
                    starts++;
                    for (StructurePiece piece : st.getPieces()) {
                        BoundingBox b = piece.getBoundingBox();
                        pieces++;
                        check(r.minX() <= b.minX() - cp.getMinBlockX() && b.maxX() - cp.getMinBlockX() <= r.maxX()
                                        && r.minZ() <= b.minZ() - cp.getMinBlockZ()
                                        && b.maxZ() - cp.getMinBlockZ() <= r.maxZ(),
                                e.getKey().location() + " 在 " + cp + " 的 piece " + b + " 超出估的范围 " + r);
                    }
                }
            }
            check(kinds >= 5 && starts > 20, "应该查到几种拼图结构（" + kinds + " 种，" + starts + " 座，" + pieces + " 块）");
        });
    }

    private static StructureStart findVillage(ServerLevel level, WgTestWorld w) {
        StructureSet set = w.access.registryOrThrow(Registries.STRUCTURE_SET).get(VILLAGES);
        RandomSpreadStructurePlacement pl = (RandomSpreadStructurePlacement) set.placement();
        int sp = pl.spacing();
        for (int r = 0; r < 12; r++) {
            for (int gx = -r; gx <= r; gx++) {
                for (int gz = -r; gz <= r; gz++) {
                    if (Math.max(Math.abs(gx), Math.abs(gz)) != r) {
                        continue;
                    }
                    ChunkPos p = pl.getPotentialStructureChunk(w.seed, gx * sp, gz * sp);
                    for (StructureSet.StructureSelectionEntry e : set.structures()) {
                        Structure s = e.structure().value();
                        StructureStart st = s.generate(w.access, w.generator, w.generator.getBiomeSource(), w.rs,
                                level.getServer().getStructureManager(), w.seed, p, 0, w.heights, s.biomes()::contains);
                        if (st.isValid() && st.getPieces().size() > 3) {
                            return st;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static void check(boolean ok, String msg) {
        TestWorldgen.check(ok, msg);
    }
}
