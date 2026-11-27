package pers.roinflam.structworkshop.gametest.worldgen;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.HeightMode;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.library.VanillaLocateBridge;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.SubRule;
import pers.roinflam.structworkshop.service.OverridesApi;
import pers.roinflam.structworkshop.worldgen.CandidateResolver;
import pers.roinflam.structworkshop.worldgen.GenSnapshot;
import pers.roinflam.structworkshop.worldgen.LevelRegistry;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;
import pers.roinflam.structworkshop.worldgen.WorldgenServiceImpl;

/**
 * 整座顶替的生成侧（设计 17.15 第 14 条里不靠套用的部分）和 avoid 加固（第 15 条）。
 * 规则由假的 OverridesApi 给；承载结构的群系由原版判，这里用 GenerationContext 的群系条件模拟套用后的结果。
 */
public final class SubstituteTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation PYRAMID = ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid");

    private SubstituteTests() {
    }

    /** 只认给定的几个承载结构，其余照 NOOP。 */
    static final class FakeOverrides implements OverridesApi {
        private final Map<ResourceLocation, SubRule> rules;
        private final OverridesSnapshot snapshot;

        FakeOverrides(Map<ResourceLocation, SubRule> rules) {
            this.rules = Map.copyOf(rules);
            this.snapshot = new OverridesSnapshot(1L, OverridesSnapshot.Global.DEFAULT, Map.of(), Map.of(), Map.of(),
                    Map.of(), rules);
        }

        @Override
        public FitChoice terrainFit(ResourceLocation structureId) {
            return FitChoice.DEFAULT;
        }

        @Override
        public OverridesSnapshot snapshot() {
            return snapshot;
        }

        @Override
        public float setScale(ResourceLocation setId) {
            return 1f;
        }

        @Override
        public float ownScale(float entryScale) {
            return OverridesApi.NOOP.ownScale(entryScale);
        }

        @Override
        public boolean ringsScaled() {
            return false;
        }

        @Override
        public @Nullable SubRule substituteRule(Holder<Structure> carrier) {
            return carrier.unwrapKey().map(k -> rules.get(k.location())).orElse(null);
        }

        @Override
        public EditResult submit(ServerPlayer by, NativeKind kind, ResourceLocation id, long baseRev, boolean force,
                                 JsonObject changes) {
            return EditResult.UNAVAILABLE;
        }

        @Override
        public EditResult submitInternal(NativeKind kind, ResourceLocation id, JsonObject changes) {
            return EditResult.UNAVAILABLE;
        }
    }

    private static Structure.GenerationContext ctx(ServerLevel level, WgTestWorld w, ChunkPos cp,
                                                   Predicate<Holder<Biome>> biomes) {
        return new Structure.GenerationContext(w.access, w.generator, w.generator.getBiomeSource(), w.rs,
                level.getServer().getStructureManager(), w.seed, cp, w.heights, biomes);
    }

    private static Holder<Structure> carrier(WgTestWorld w, String path) {
        return w.access.registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, SwIds.id(path)));
    }

    private static Optional<Structure.GenerationStub> point(Holder<Structure> carrier, Structure.GenerationContext c) {
        return carrier.value().findValidGenerationPoint(c);
    }

    @GameTest(template = EMPTY)
    public static void carrierBuildsSubstitutePiece(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            StructureEntry sub = WgTestWorld.height(WgTestWorld.entry("sub", 11, 6, 7), HeightMode.ABSOLUTE, 90, 90)
                    .withEnabled(false);
            StructureEntry wide = WgTestWorld.height(WgTestWorld.entry("wide", 300, 4, 20), HeightMode.ABSOLUTE, 90,
                    90).withEnabled(false);
            OverridesApi before = SwServices.overrides();
            SwServices.setOverrides(new FakeOverrides(Map.of(
                    SwIds.id("substitute_normal_00"), new SubRule(PYRAMID, "sub", WorkshopStage.NORMAL),
                    SwIds.id("substitute_normal_01"), new SubRule(PYRAMID, "gone", WorkshopStage.NORMAL),
                    SwIds.id("substitute_normal_02"), new SubRule(PYRAMID, "wide", WorkshopStage.NORMAL))));
            try (FakeLibrary lib = FakeLibrary.install(List.of(sub, wide), Map.of())) {
                impl.onLibraryChanged(lib.snapshot());
                LevelRegistry.register(li);
                check(GenSnapshot.current().ready(), "生成快照应该已经建好");
                Holder<Structure> c0 = carrier(w, "substitute_normal_00");
                int hits = 0;
                for (int i = 0; i < 16; i++) {
                    ChunkPos cp = new ChunkPos(i * 7 - 40, 13 - i * 5);
                    Optional<Structure.GenerationStub> p = point(c0, ctx(level, w, cp, h -> true));
                    check(p.isPresent(), "有规则、群系放行时承载结构应该在 " + cp + " 给出起点");
                    List<StructurePiece> pieces = p.get().getPiecesBuilder().build().pieces();
                    check(pieces.size() == 1 && pieces.get(0) instanceof WorkshopPiece wp
                            && wp.data().sid().equals("sub") && wp.data().origin().getY() == 90,
                            "起点里应该是顶替者的 WorkshopPiece，高度照它自己的放法");
                    WorkshopPiece wp = (WorkshopPiece) pieces.get(0);
                    int minX = cp.getMinBlockX() + SwIds.START_MIN_OFFSET;
                    int maxX = cp.getMinBlockX() + SwIds.START_MAX_EDGE;
                    check(wp.getBoundingBox().minX() >= minX && wp.getBoundingBox().maxX() <= maxX,
                            "顶替者的盒子应该夹在起点区块能管的范围里");
                    Optional<Structure.GenerationStub> again = point(c0, ctx(level, w, cp, h -> true));
                    check(again.isPresent() && again.get().position().equals(p.get().position()),
                            "同一个区块问两次应该是同一个结果");
                    check(point(c0, ctx(level, w, cp, h -> false)).isEmpty(),
                            "群系不对时原版的群系判定应该把它拦下");
                    hits++;
                }
                check(hits == 16, "每个区块都应该判过");
                ChunkPos cp = new ChunkPos(3, -9);
                check(point(carrier(w, "substitute_normal_01"), ctx(level, w, cp, h -> true)).isEmpty(),
                        "顶替者不在库里时不该生成");
                check(point(carrier(w, "substitute_normal_02"), ctx(level, w, cp, h -> true)).isEmpty(),
                        "比一个起点管得宽的顶替者不该生成");
                check(point(carrier(w, "substitute_normal_03"), ctx(level, w, cp, h -> true)).isEmpty(),
                        "没在用的承载结构不该生成");
                Map.Entry<ResourceLocation, SubRule> found = VanillaLocateBridge.substituteFor(PYRAMID);
                check(found != null, "被顶替的 ID 应该找得到承载结构");
                check(VanillaLocateBridge.substituteFor(ResourceLocation.fromNamespaceAndPath("minecraft", "igloo")) == null,
                        "没被顶替的 ID 不该接管");
            } finally {
                SwServices.setOverrides(before);
                LevelRegistry.unregister(w.state, w.rs);
                impl.onLibraryChanged(SwServices.library().snapshot());
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void noRuleNoSubstitute(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo li = w.info(null, null);
            OverridesApi before = SwServices.overrides();
            SwServices.setOverrides(OverridesApi.NOOP);
            try {
                LevelRegistry.register(li);
                for (String path : new String[]{"substitute_normal_00", "substitute_late_31"}) {
                    check(point(carrier(w, path), ctx(level, w, new ChunkPos(5, 5), h -> true)).isEmpty(),
                            path + " 在没有任何顶替时不该生成");
                }
            } finally {
                SwServices.setOverrides(before);
                LevelRegistry.unregister(w.state, w.rs);
            }
        });
    }

    /**
     * 列表里的 Holder 没有键（列表对象是新的、摆放对象是原来的）：键照样认得回来，
     * avoid 照常生效，avoidAll 不把自己挡死，候选和带键的列表逐个相同。
     */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void avoidWorksWithKeylessHolders(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo keyed = w.info(null, null);
            List<Holder<StructureSet>> bare = new ArrayList<>();
            for (Holder<StructureSet> h : keyed.possibleSets()) {
                bare.add(Holder.direct(h.value()));
            }
            Registry<StructureSet> sets = w.access.registryOrThrow(Registries.STRUCTURE_SET);
            LevelInfo keyless = new LevelInfo(keyed.dim(), null, w.generator, w.state, w.rs, w.heights, List.copyOf(bare),
                    LevelRegistry.keysOf(bare, w.access), null);
            check(keyless.possibleKeys().equals(keyed.possibleKeys()), "没有键的列表应该按摆放对象把键全认回来");
            check(keyed.possibleKeys().contains(ResourceKey.create(Registries.STRUCTURE_SET,
                    ResourceLocation.fromNamespaceAndPath("minecraft", "villages"))), "主世界的集里应该有村庄");
            check(LevelRegistry.isOwnSet(Holder.direct(sets.getOrThrow(
                    ResourceKey.create(Registries.STRUCTURE_SET, SwIds.id("workshop"))))), "没键的自家集也要认得出");

            StructureEntry avoid = WgTestWorld.grid(WgTestWorld.entry("av", 9, 5, 9), 3, 1, 4101, 1f);
            StructureEntry.PlacementRules p = avoid.placement();
            avoid = avoid.withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(),
                    p.spread(), p.chance(), p.salt(), p.priority(), p.weight(), p.minSpawnDistance(),
                    p.maxSpawnDistance(), List.of(new StructureEntry.Avoid(ResourceLocation.fromNamespaceAndPath("minecraft",
                    "villages"), 6)), 0, p.avoidOwn(), p.fixed(), p.rings(), p.scale()));
            StructureEntry all = WgTestWorld.grid(WgTestWorld.entry("aa", 9, 5, 9), 3, 1, 4102, 1f);
            StructureEntry.PlacementRules q = all.placement();
            all = all.withPlacement(new StructureEntry.PlacementRules(q.mode(), q.spacing(), q.separation(),
                    q.spread(), q.chance(), q.salt(), q.priority(), q.weight(), q.minSpawnDistance(),
                    q.maxSpawnDistance(), List.of(), 1, q.avoidOwn(), q.fixed(), q.rings(), q.scale()));
            try {
                // 两个条目分开测，免得自家结构之间的重叠裁决混进 avoid 的计数
                int[] a = sweepCompare(impl, w, keyed, keyless, avoid);
                check(a[0] > 0 && a[1] < a[0], "avoid 应该挡掉一部分网格命中（剩 " + a[1] + " / " + a[0] + "）");
                int[] b = sweepCompare(impl, w, keyed, keyless, all);
                check(b[1] > 0, "avoidAll 不该在没键的列表下把自己挡死");
            } finally {
                LevelRegistry.unregister(w.state, w.rs);
                impl.onLibraryChanged(SwServices.library().snapshot());
            }
        });
    }

    /** 只放这一个条目，逐个区块比两种列表的候选；返回 {网格命中数, 留下来的数}。 */
    private static int[] sweepCompare(WorldgenServiceImpl impl, WgTestWorld w, LevelInfo keyed, LevelInfo keyless,
                                      StructureEntry e) {
        try (FakeLibrary lib = FakeLibrary.install(List.of(e), Map.of())) {
            impl.onLibraryChanged(lib.snapshot());
            GenSnapshot snap = GenSnapshot.current();
            var g = snap.byId().get(e.id());
            check(g != null, "快照里应该有 " + e.id());
            int raw = 0;
            int kept = 0;
            for (int cx = -60; cx < 60; cx++) {
                for (int cz = -60; cz < 60; cz++) {
                    if (!CandidateResolver.gridHit(g, w.seed, cx, cz)) {
                        continue;
                    }
                    raw++;
                    LevelRegistry.register(keyed);
                    List<String> a = names(CandidateResolver.candidates(keyed, snap, cx, cz));
                    LevelRegistry.register(keyless);
                    List<String> b = names(CandidateResolver.candidates(keyless, snap, cx, cz));
                    check(a.equals(b), e.id() + " 在区块 [" + cx + ", " + cz + "] 两种列表的候选应该一样");
                    if (!a.isEmpty()) {
                        kept++;
                    }
                }
            }
            return new int[]{raw, kept};
        }
    }

    /** refreshLevel 换一个新的 LevelInfo；插件卸载、没发 Unload 的世界连着两次扫不到就清掉。 */
    @GameTest(template = EMPTY)
    public static void refreshAndSweep(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            ServerLevel level = helper.getLevel();
            LevelInfo old = LevelRegistry.forLevel(level);
            WorldgenServiceImpl.INSTANCE.refreshLevel(level);
            LevelInfo now = LevelRegistry.forLevel(level);
            check(now != old, "refreshLevel 之后应该是新登记的上下文");
            check(now.possibleKeys().equals(LevelRegistry.keysOf(
                            level.getChunkSource().getGeneratorState().possibleStructureSets(), level.registryAccess())),
                    "键集合应该按当前列表重抄");

            WgTestWorld w = WgTestWorld.overworld(level.getServer(), WgTestWorld.SEED);
            LevelInfo orphan = new LevelInfo(w.dim, level, w.generator, w.state, w.rs, w.heights,
                    w.state.possibleStructureSets(), LevelRegistry.keysOf(w.state.possibleStructureSets(), w.access),
                    null);
            try {
                LevelRegistry.register(orphan);
                LevelRegistry.sweep(level.getServer());
                LevelRegistry.sweep(level.getServer());
                check(LevelRegistry.forState(w.state) == null, "不在服务器世界表里的条目扫两次后应该被清掉");
                check(LevelRegistry.forLevel(level) != null, "还在的世界不能被清");
            } finally {
                LevelRegistry.unregister(w.state, w.rs);
            }
        });
    }

    private static List<String> names(List<CandidateResolver.Cand> cands) {
        List<String> out = new ArrayList<>(cands.size());
        for (CandidateResolver.Cand c : cands) {
            out.add(c.entry().id + "#" + c.fixedPoint());
        }
        return out;
    }

    private static void check(boolean ok, String msg) {
        TestWorldgen.check(ok, msg);
    }
}
