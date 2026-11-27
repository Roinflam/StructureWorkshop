package pers.roinflam.structworkshop.gametest.worldgen;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.SubRule;
import pers.roinflam.structworkshop.service.OverridesApi;
import pers.roinflam.structworkshop.worldgen.CandidateResolver;
import pers.roinflam.structworkshop.worldgen.GenEntry;
import pers.roinflam.structworkshop.worldgen.GenSnapshot;
import pers.roinflam.structworkshop.worldgen.GenSnapshotBuilder;
import pers.roinflam.structworkshop.worldgen.WorldgenServiceImpl;

/** 自存结构乘统一倍率（设计 18.8 第 2、5 条）。全局倍率由假的 OverridesApi 给。 */
public final class ScaleTests {
    private static final String EMPTY = "empty";

    private ScaleTests() {
    }

    private static final class FakeOverrides implements OverridesApi {
        private final OverridesSnapshot snapshot;

        FakeOverrides(OverridesSnapshot.Global global, long revision) {
            this.snapshot = new OverridesSnapshot(revision, global, Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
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
            return snapshot.setScale(setId);
        }

        @Override
        public float ownScale(float entryScale) {
            return snapshot.ownScale(entryScale);
        }

        @Override
        public boolean ringsScaled() {
            return snapshot.global().rings();
        }

        @Override
        public @Nullable SubRule substituteRule(Holder<Structure> carrier) {
            return null;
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

    private static OverridesSnapshot.Global global(float scale, boolean own) {
        return new OverridesSnapshot.Global(scale, own, false, false);
    }

    private static OverridesSnapshot snap(float scale, boolean own) {
        return new FakeOverrides(global(scale, own), 1L).snapshot();
    }

    private static StructureEntry withScale(StructureEntry e, float scale) {
        StructureEntry.PlacementRules p = e.placement();
        return e.withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(),
                p.chance(), p.salt(), p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(), p.avoid(),
                p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), scale));
    }

    private static StructureEntry rings(StructureEntry e, int distance) {
        StructureEntry.PlacementRules p = e.placement();
        return e.withPlacement(new StructureEntry.PlacementRules(PlacementMode.RINGS, p.spacing(), p.separation(),
                p.spread(), p.chance(), p.salt(), p.priority(), p.weight(), p.minSpawnDistance(),
                p.maxSpawnDistance(), p.avoid(), p.avoidAll(), p.avoidOwn(), p.fixed(),
                new StructureEntry.Rings(3, distance, 3), p.scale()));
    }

    private static GenEntry compile(WgTestWorld w, StructureEntry e, OverridesSnapshot ov,
                                    @Nullable OverridesSnapshot.Global ringsGlobal) {
        return GenSnapshotBuilder.compile(e, w.access, new ArrayList<>(), ov, ringsGlobal);
    }

    private static boolean is(GenEntry g, int spacing, int separation) {
        return g.spacing == spacing && g.separation == separation;
    }

    private static String sp(GenEntry g) {
        return g.spacing + " / " + g.separation;
    }

    @GameTest(template = EMPTY)
    public static void roundingAndClamp(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            int[][] cases = {
                    // S, P, k×100, S', P'
                    {1, 0, 50, 1, 0},
                    {2, 1, 50, 1, 0},
                    {4000, 100, 200, 4096, 200},
                    {34, 8, 200, 68, 16},
                    {34, 8, 50, 17, 4},
                    {32, 8, 200, 64, 16},
                    {1, 0, 200, 2, 0},
            };
            for (int[] c : cases) {
                float k = c[2] / 100f;
                int s = GenEntry.scaledSpacing(c[0], k);
                int p = GenEntry.scaledSeparation(c[1], k, s);
                check(s == c[3] && p == c[4], c[0] + " / " + c[1] + " ×" + k + " 应该是 " + c[3] + " / " + c[4]
                        + "，实际 " + s + " / " + p);
            }
            int[][] bases = {{1, 0}, {2, 1}, {3, 2}, {34, 8}, {32, 31}, {4096, 4095}, {100, 99}};
            for (int i = 5; i <= 160; i++) {
                float k = i * 0.05f;
                for (int[] b : bases) {
                    int s = GenEntry.scaledSpacing(b[0], k);
                    int p = GenEntry.scaledSeparation(b[1], k, s);
                    check(s >= 1 && s <= 4096 && p >= 0 && p < s, b[0] + " / " + b[1] + " ×" + k + " 得到 " + s
                            + " / " + p + "，不满足 0 ≤ P' < S'");
                }
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void ownEntryScale(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("sc", 9, 5, 9), 32, 8, 5101, 1f);

            GenEntry on = compile(w, e, snap(2f, true), null);
            check(is(on, 64, 16), "spacing.own 开、全局 2：应该是 64 / 16，实际 " + sp(on));
            GenEntry off = compile(w, e, snap(2f, false), null);
            check(is(off, 32, 8), "spacing.own 关：应该是 32 / 8，实际 " + sp(off));
            GenEntry one = compile(w, withScale(e, 1f), snap(2f, true), null);
            check(is(one, 32, 8), "条目单设 1：不管全局多少都该是 32 / 8，实际 " + sp(one));
            GenEntry own3 = compile(w, withScale(e, 3f), snap(2f, false), null);
            check(is(own3, 96, 24), "条目单设 3 不受 spacing.own 管：应该是 96 / 24，实际 " + sp(own3));
            GenEntry half = compile(w, e, snap(0.5f, true), null);
            check(is(half, 16, 4), "全局 0.5：应该是 16 / 4，实际 " + sp(half));

            // 倍率 1 时要和原来的夹取逐个一样（包括 separation ≥ spacing 这种没校验过的输入）
            StructureEntry odd = WgTestWorld.grid(WgTestWorld.entry("odd", 9, 5, 9), 5, 9, 5102, 1f);
            GenEntry plain = compile(w, odd, snap(1f, true), null);
            check(is(plain, 5, 4), "倍率 1 时应该照旧夹成 5 / 4，实际 " + sp(plain));

            // 网格命中数：间距翻倍，同一块区域里正好四分之一
            int a = 0;
            int b = 0;
            for (int cx = -128; cx < 128; cx++) {
                for (int cz = -128; cz < 128; cz++) {
                    if (CandidateResolver.gridHit(off, w.seed, cx, cz)) {
                        a++;
                    }
                    if (CandidateResolver.gridHit(on, w.seed, cx, cz)) {
                        b++;
                    }
                }
            }
            check(a == 64 && b == 16, "256×256 区块里 32 间距应命中 64 个、64 间距 16 个，实际 " + a + " / " + b);

            StructureEntry fixed = e.withPlacement(new StructureEntry.PlacementRules(PlacementMode.FIXED, 32, 8,
                    e.placement().spread(), 1f, 5103, 0, 10, 0, 0, List.of(), 0, 0, List.of(), e.placement().rings(),
                    -1f));
            GenEntry fx = compile(w, fixed, snap(2f, true), null);
            check(fx.scale == 1f, "固定坐标不乘倍率");
        });
    }

    @GameTest(template = EMPTY)
    public static void ringDistanceScale(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            WgTestWorld w = WgTestWorld.overworld(helper.getLevel().getServer(), WgTestWorld.SEED);
            StructureEntry e = rings(WgTestWorld.entry("rg", 9, 5, 9), 8);
            check(compile(w, e, snap(2f, true), null).ringDistance == 8, "spacing.rings 关时环距不变");
            OverridesSnapshot.Global atStart = new OverridesSnapshot.Global(2f, true, true, false);
            GenEntry g = compile(w, e, snap(2f, true), atStart);
            check(g.ringDistance == 16 && g.scale == 1f, "spacing.rings 开、全局 2：环距 16、网格倍率不动，实际 "
                    + g.ringDistance + " / " + g.scale);
            check(compile(w, e, snap(4f, true), atStart).ringDistance == 16,
                    "环距只认开服时记下的倍率，运行中改全局不变");
            check(compile(w, withScale(e, 1f), snap(2f, true), atStart).ringDistance == 8, "条目单设 1 时环距不变");
            check(compile(w, rings(WgTestWorld.entry("rg2", 9, 5, 9), 1000), snap(2f, true), atStart).ringDistance
                    == 1023, "环距夹到 1023");
            OverridesSnapshot.Global ownOff = new OverridesSnapshot.Global(2f, false, true, false);
            check(compile(w, e, snap(2f, false), ownOff).ringDistance == 8, "spacing.own 关时自存的环形也不乘");
        });
    }

    @GameTest(template = EMPTY)
    public static void scaleChangeRebuilds(GameTestHelper helper) {
        TestWorldgen.run(helper, () -> {
            WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
            StructureEntry e = WgTestWorld.grid(WgTestWorld.entry("rb", 9, 5, 9), 32, 8, 5104, 1f);
            OverridesApi before = SwServices.overrides();
            try (FakeLibrary lib = FakeLibrary.install(List.of(e), Map.of())) {
                SwServices.setOverrides(new FakeOverrides(global(1f, true), 1L));
                impl.onLibraryChanged(lib.snapshot());
                GenSnapshot s0 = GenSnapshot.current();
                check(s0.ready() && s0.scale() == 1f, "倍率 1 时快照应该记 1");
                check(is(s0.byId().get("rb"), 32, 8), "倍率 1：32 / 8");

                FakeOverrides two = new FakeOverrides(global(2f, true), 2L);
                SwServices.setOverrides(two);
                impl.onOverridesChanged(two.snapshot());
                GenSnapshot s1 = GenSnapshot.current();
                check(s1.version() > s0.version(), "倍率变了应该重建生成快照");
                check(s1.scale() == 2f && s1.own(), "快照应该记下新倍率");
                check(is(s1.byId().get("rb"), 64, 16), "重建后应该是 64 / 16，实际 " + sp(s1.byId().get("rb")));

                impl.onOverridesChanged(new FakeOverrides(global(2f, true), 3L).snapshot());
                check(GenSnapshot.current().version() == s1.version(), "倍率和开关都没变时不该重建");

                FakeOverrides ownOff = new FakeOverrides(global(2f, false), 4L);
                SwServices.setOverrides(ownOff);
                impl.onOverridesChanged(ownOff.snapshot());
                GenSnapshot s2 = GenSnapshot.current();
                check(s2.version() > s1.version() && !s2.own(), "spacing.own 变了也要重建");
                check(is(s2.byId().get("rb"), 32, 8), "spacing.own 关后回到 32 / 8");
            } finally {
                SwServices.setOverrides(before);
                impl.onLibraryChanged(SwServices.library().snapshot());
            }
        });
    }

    private static void check(boolean ok, String msg) {
        TestWorldgen.check(ok, msg);
    }
}
