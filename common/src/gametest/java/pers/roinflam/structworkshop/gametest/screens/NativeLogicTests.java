package pers.roinflam.structworkshop.gametest.screens;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.client.ui.screen.LibraryClientState;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDraft;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeGlobal;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.data.NsLabel;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.data.TemplateState;
import pers.roinflam.structworkshop.net.s2c.S2CNativeChanged;
import pers.roinflam.structworkshop.net.s2c.S2CNativeDetail;
import pers.roinflam.structworkshop.net.s2c.S2CNativeEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeList;
import pers.roinflam.structworkshop.net.s2c.S2CNativeState;
import pers.roinflam.structworkshop.net.s2c.S2CNativeTemplates;

/** 17.15 第 17 条的逻辑部分：客户端缓存、草稿、分组搜索筛选排序。 */
public final class NativeLogicTests {
    private static final String EMPTY = "empty";

    private NativeLogicTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static ResourceLocation rl(String s) {
        return ResourceLocation.parse(s);
    }

    private static NativeSetSummary set(String id, PlacementKind k, int spacing, int eff, float freq, int flags) {
        return new NativeSetSummary(rl(id), k, rl("minecraft:random_spread"), spacing, spacing / 4, eff, eff / 4,
                freq, 1, flags);
    }

    private static NativeStructureSummary structure(String id, ContentClass c, String set, boolean enabled,
                                                    int flags) {
        return new NativeStructureSummary(rl(id), rl("minecraft:jigsaw"), c, set == null ? List.of() : List.of(rl(set)),
                1, 5, enabled, "", 0, FitChoice.DEFAULT, true, flags);
    }

    private static NativeQuery.Context ctx(List<NativeSetSummary> sets, Map<String, String> labels) {
        java.util.Map<ResourceLocation, NativeSetSummary> m = new java.util.LinkedHashMap<>();
        sets.forEach(s -> m.put(s.id(), s));
        return new NativeQuery.Context(m, labels, Set.of());
    }

    @GameTest(template = EMPTY)
    public static void listPagesAssembleAndChangesUpsert(GameTestHelper helper) {
        NativeClientState st = NativeClientState.offlineForTest();
        NativeSetSummary villages = set("minecraft:villages", PlacementKind.RANDOM_SPREAD, 34, 34, 1f, 0);
        S2CNativeList p0 = new S2CNativeList(0, 7L, 0, 2, List.of(new NsLabel("minecraft", "原版")),
                List.of(villages), List.of(structure("minecraft:village_plains", ContentClass.JIGSAW,
                "minecraft:villages", true, 0)), List.of(new OrphanInfo(NativeKind.STRUCTURE, rl("gone:thing"))));
        S2CNativeList p1 = new S2CNativeList(0, 7L, 1, 2, List.of(), List.of(),
                List.of(structure("cataclysm:ruined_citadel", ContentClass.TEMPLATE, null, true, 0)), List.of());
        st.onNativeList(p0);
        check(!st.loaded(), "a half list must not be shown");
        st.onNativeList(p1);
        check(st.loaded() && st.structures().size() == 2, "both pages are merged");
        check(st.label("minecraft").equals("原版") && st.label("cataclysm").equals("cataclysm"),
                "namespace without a label falls back to itself");
        check(st.orphans().size() == 1, "orphans come from page 0");

        NativeStructureSummary off = structure("minecraft:village_plains", ContentClass.JIGSAW,
                "minecraft:villages", false, NativeStructureSummary.FLAG_MODIFIED);
        st.onNativeChanged(new S2CNativeChanged(8L, List.of(), List.of(off),
                List.of(new OrphanInfo(NativeKind.STRUCTURE, rl("gone:thing")))));
        check(!st.structure(rl("minecraft:village_plains")).enabled(), "changed summary replaces the old one");
        check(st.orphans().isEmpty(), "removed orphan disappears");
        check(st.revision() == 8L, "revision follows the push");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void reopenedPanelRefetchesList(GameTestHelper helper) {
        NativeClientState st = NativeClientState.offlineForTest();
        NativeSetSummary villages = set("minecraft:villages", PlacementKind.RANDOM_SPREAD, 34, 34, 1f, 0);
        st.onNativeList(new S2CNativeList(0, 7L, 0, 1, List.of(), List.of(villages), List.of(), List.of()));
        NativeClientState.Key k = new NativeClientState.Key(NativeKind.SET, villages.id());
        st.onNativeDetail(new S2CNativeDetail(0, NativeKind.SET, villages.id(), 5L, SET_DETAIL_JSON));
        check(st.detail(k) != null && !st.detailStale(k), "detail is loaded");
        st.ensureList();
        check(!st.loading(), "a loaded list is not fetched again");
        st.markListStale();
        st.ensureList();
        check(st.loading() && !st.listStale(), "after the panel was reopened the list is fetched again");
        NativeSetSummary changed = set("minecraft:villages", PlacementKind.RANDOM_SPREAD, 40, 40, 1f,
                NativeSetSummary.FLAG_MODIFIED);
        st.onNativeList(new S2CNativeList(0, 9L, 0, 1, List.of(), List.of(changed), List.of(), List.of()));
        check(st.loaded() && !st.loading() && st.revision() == 9L, "new list replaces the old one");
        check(st.detailStale(k), "details cached before the refetch are stale");

        // 开面板这一步真的会把全局那份标过期
        NativeClientState global = NativeClientState.get();
        global.onNativeList(new S2CNativeList(0, 1L, 0, 1, List.of(), List.of(villages), List.of(), List.of()));
        try {
            LibraryClientState.offlineForTest().openPanel();
            check(global.listStale(), "opening the library panel marks the game structure list stale");
        } finally {
            global.reset();
        }
        helper.succeed();
    }

    private static final String SET_DETAIL_JSON = """
            {"default": {"spacing": 34, "separation": 8, "spread": "linear", "salt": 10387312, "frequency": 1.0},
             "override": {}, "effective": {"spacing": 34, "separation": 8},
             "placement": "random_spread", "scale": 1.0, "frequencyMethod": "default",
             "members": [{"id": "minecraft:village_plains", "weight": 1, "current": 1}]}
            """;

    @GameTest(template = EMPTY)
    public static void stateDefaultsBeforeFirstPacket(GameTestHelper helper) {
        NativeClientState st = NativeClientState.offlineForTest();
        check(st.available() && st.global().equals(NativeGlobal.DEFAULT), "no state packet yet = available, scale 1");
        st.onNativeState(new S2CNativeState(false, (byte) 2, false, 3L,
                new NativeGlobal(2f, true, false, false, false, List.of()), 30, 12));
        check(!st.available() && st.reasonCode() == 2, "unavailable with reason");
        check(st.global().scale() == 2f && st.editedCount() == 30 && st.disabledCount() == 12, "counters kept");
        helper.succeed();
    }

    private static NativeDetail setDetail() {
        JsonObject o = JsonParser.parseString("""
                {"default": {"spacing": 34, "separation": 8, "spread": "linear", "salt": 10387312, "frequency": 1.0},
                 "override": {"spacing": 40},
                 "effective": {"spacing": 80, "separation": 16},
                 "placement": "random_spread", "scale": 2.0, "frequencyMethod": "default",
                 "members": [{"id": "minecraft:village_plains", "weight": 1, "current": 4}],
                 "exclusion": {"set": "minecraft:pillager_outposts", "chunks": 10},
                 "restartPending": ["rings.count"], "warnings": ["w"]}
                """).getAsJsonObject();
        return NativeDetail.of(NativeKind.SET, rl("minecraft:villages"), 5L, o);
    }

    @GameTest(template = EMPTY)
    public static void detailParsesAndTolerates(GameTestHelper helper) {
        NativeDetail d = setDetail();
        check(d.current("spacing").getAsInt() == 40, "override wins over default");
        check(d.current("separation").getAsInt() == 8, "default when not overridden");
        check(d.effectiveValue("spacing").getAsInt() == 80, "effective kept apart");
        check(d.placement() == PlacementKind.RANDOM_SPREAD && d.scale() == 2f, "set fields");
        check(d.members().get(0).current() == 4 && d.exclusion().chunks() == 10, "members and exclusion");
        check(d.restartPending("rings.count") && d.warnings().size() == 1, "restart and warnings");

        NativeDetail empty = NativeDetail.parse(NativeKind.STRUCTURE, rl("a:b"), 1L, "{}");
        check(empty != null && empty.levels().isEmpty() && empty.dimExcludeAvailable()
                && empty.klass() == ContentClass.CODE, "missing keys fall back");
        check(NativeDetail.parse(NativeKind.SET, rl("a:b"), 1L, "{not json") == null, "bad json = null");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void draftSetResetAndRebase(GameTestHelper helper) {
        NativeDraft d = new NativeDraft(setDetail());
        d.set("separation", new JsonPrimitive(10));
        check(d.count() == 1 && d.value("separation").getAsInt() == 10, "edit shows up");
        d.set("separation", new JsonPrimitive(8));
        check(!d.dirty(), "back to the current value = no edit");
        d.set("spacing", new JsonPrimitive(34));
        check(d.changes().get("spacing").isJsonNull(), "overridden field set back to default sends null");
        d.reset("spacing");
        check(d.changes().get("spacing").isJsonNull() && d.value("spacing").getAsInt() == 34, "reset shows default");
        d.reset("salt");
        check(!d.changes().containsKey("salt"), "reset of an untouched default is not an edit");

        d.set("separation", new JsonPrimitive(50));
        check(d.errorFor("separation") != null, "separation must stay under spacing");
        d.set("separation", new JsonPrimitive(9));

        d.beginSubmit();
        d.set("frequency", new JsonPrimitive(0.5));
        JsonObject next = setDetail().root().deepCopy();
        next.getAsJsonObject("override").remove("spacing");
        next.getAsJsonObject("override").addProperty("separation", 9);
        d.rebase(NativeDetail.of(NativeKind.SET, rl("minecraft:villages"), 6L, next));
        check(d.count() == 1 && d.changes().containsKey("frequency"), "edits made while submitting survive");
        check(d.baseRev() == 6L && !d.submitting(), "new base revision");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void restartPathsByPlacement(GameTestHelper helper) {
        check(NativeDraft.restartPath(NativeKind.SET, PlacementKind.RANDOM_SPREAD_OWN, "spacing"),
                "own-spacing sets need a restart for spacing");
        check(!NativeDraft.restartPath(NativeKind.SET, PlacementKind.RANDOM_SPREAD, "spacing"),
                "plain random spread is live");
        check(NativeDraft.restartPath(NativeKind.SET, PlacementKind.RINGS, "rings.distance"), "rings restart");
        check(NativeDraft.restartPath(NativeKind.POOL, null, "weights.minecraft:a"), "pool edits restart");
        check(!NativeDraft.restartPath(NativeKind.STRUCTURE, null, "enabled"), "enabled is live");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void editResultUpdatesDraftAndConflict(GameTestHelper helper) {
        NativeClientState st = NativeClientState.offlineForTest();
        NativeDetail d = setDetail();
        st.putDetailForTest(d);
        NativeClientState.Key k = new NativeClientState.Key(NativeKind.SET, d.id());
        st.draftOrCreate(k).set("salt", new JsonPrimitive(1));
        st.draftOrCreate(k).beginSubmit();
        st.onNativeEditResult(new S2CNativeEditResult(1, NativeEditStatus.CONFLICT, NativeKind.SET, d.id(), 9L,
                List.of(), List.of("salt"), d.root().toString(), List.of(), "Alex", 0L));
        check(st.conflict(k) != null && st.draft(k).dirty() && !st.draft(k).submitting(), "conflict keeps the draft");
        st.clearConflict(k);

        st.draft(k).beginSubmit();
        JsonObject after = d.root().deepCopy();
        after.getAsJsonObject("override").addProperty("salt", 1);
        st.onNativeEditResult(new S2CNativeEditResult(2, NativeEditStatus.OK, NativeKind.SET, d.id(), 10L,
                List.of(), List.of(), after.toString(), List.of(), "", 0L));
        check(st.draft(k) == null, "clean draft is dropped after OK");
        check(st.detail(k).rev() == 10L && st.detail(k).current("salt").getAsInt() == 1, "detail replaced");

        st.onNativeDetail(new S2CNativeDetail(3, NativeKind.SET, d.id(), 11L, "{oops"));
        check(st.detail(k).rev() == 10L, "unreadable detail keeps the old one");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void templatePagesAccumulate(GameTestHelper helper) {
        NativeClientState st = NativeClientState.offlineForTest();
        ResourceLocation s = rl("minecraft:village_plains");
        NativeTemplateInfo t = new NativeTemplateInfo(rl("minecraft:village/plains/houses/a"), 7, 6, 9, 2, 0, 1,
                rl("minecraft:village/plains/houses"), 2, "", TemplateState.ORIGINAL);
        st.acceptTemplatesForTest("", new S2CNativeTemplates(1, s, ContentClass.JIGSAW, 0, 1, 1, List.of(t)));
        NativeClientState.Templates got = st.templates(s, "");
        check(got != null && got.complete() && got.items().size() == 1 && got.klass() == ContentClass.JIGSAW,
                "single page completes");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void queryGroupsVanillaFirstAndFilters(GameTestHelper helper) {
        NativeSetSummary villages = set("minecraft:villages", PlacementKind.RANDOM_SPREAD, 34, 68, 1f,
                NativeSetSummary.FLAG_MODIFIED);
        NativeSetSummary rings = set("minecraft:strongholds", PlacementKind.RINGS, 0, 0, 1f, 0);
        NativeQuery.Context c = ctx(List.of(villages, rings), Map.of("minecraft", "原版", "aaa", "Zeta",
                "cataclysm", "Cataclysm"));
        List<NativeStructureSummary> all = List.of(
                structure("cataclysm:citadel", ContentClass.TEMPLATE, null, true, 0),
                structure("aaa:tower", ContentClass.CODE, null, false, 0),
                structure("minecraft:village_plains", ContentClass.JIGSAW, "minecraft:villages", true, 0),
                structure("minecraft:stronghold", ContentClass.CODE, "minecraft:strongholds", true, 0));

        List<NativeStructureSummary> sorted = NativeQuery.apply(all, NativeQuery.Scope.ALL, "", NativeQuery.Filter.NONE,
                NativeQuery.Sort.NAME, true, c);
        List<NativeQuery.Group> g = NativeQuery.group(sorted, c);
        check(g.get(0).ns().equals("minecraft"), "vanilla first");
        check(g.get(1).label().equals("Cataclysm") && g.get(2).label().equals("Zeta"), "others by display name");

        check(NativeQuery.apply(all, NativeQuery.Scope.of(NativeQuery.Bucket.MODIFIED), "", NativeQuery.Filter.NONE,
                NativeQuery.Sort.NAME, true, c).size() == 1, "set flag counts as modified for its members");
        check(NativeQuery.apply(all, NativeQuery.Scope.of(NativeQuery.Bucket.DISABLED), "", NativeQuery.Filter.NONE,
                NativeQuery.Sort.NAME, true, c).size() == 1, "disabled bucket");
        check(NativeQuery.apply(all, NativeQuery.Scope.ALL, "villages", NativeQuery.Filter.NONE,
                NativeQuery.Sort.NAME, true, c).size() == 1, "search matches the set id");
        check(NativeQuery.apply(all, NativeQuery.Scope.ALL, "cata", NativeQuery.Filter.NONE,
                NativeQuery.Sort.NAME, true, c).size() == 1, "search matches the mod name");
        check(NativeQuery.apply(all, NativeQuery.Scope.ALL, "", NativeQuery.Filter.NONE.withSpacingOnly(true),
                NativeQuery.Sort.NAME, true, c).size() == 1, "only grid spreads have spacing");

        List<NativeStructureSummary> bySpacing = NativeQuery.apply(all, NativeQuery.Scope.ALL, "",
                NativeQuery.Filter.NONE, NativeQuery.Sort.SPACING, true, c);
        check(bySpacing.get(0).id().getPath().equals("village_plains"), "structures without spacing sort last");

        List<NativeQuery.ScopeRow> rows = NativeQuery.scopes(all, 3, c, b -> b.name());
        check(rows.size() == 7 && rows.get(3).count() == 3 && rows.get(4).scope().ns().equals("minecraft"),
                "four buckets then namespaces, vanilla first");
        check(NativeQuery.tier(all.get(2), c) >= 0 && NativeQuery.tier(all.get(3), c) == -1,
                "rarity tier only for grid spreads");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void rowKeysRoundTrip(GameTestHelper helper) {
        ResourceLocation id = rl("minecraft:village_plains");
        check(id.equals(NativeQuery.structureOf(NativeQuery.structureKey(id))), "structure key");
        check(NativeQuery.structureOf(NativeQuery.GLOBAL_ROW) == null, "global row is not a structure");
        check(NativeQuery.isOrphanKey(NativeQuery.orphanKey(new OrphanInfo(NativeKind.SET, id))), "orphan key");
        NativeQuery.Totals t = NativeQuery.totals(List.of(
                new NativeStructureSummary(id, rl("minecraft:jigsaw"), ContentClass.JIGSAW, List.of(), 1, 1, false,
                        "my_house", 3, FitChoice.DEFAULT, true, NativeStructureSummary.FLAG_MODIFIED)), List.of());
        check(t.disabled() == 1 && t.modifiedStructures() == 1 && t.templatesReplaced() == 3
                && t.structuresReplaced() == 1, "totals");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void poolChangesCountAsModified(GameTestHelper helper) {
        NativeQuery.Context c = ctx(List.of(), Map.of());
        NativeStructureSummary pooled = structure("minecraft:village_plains", ContentClass.JIGSAW, null, true,
                NativeStructureSummary.FLAG_POOLS_MODIFIED);
        NativeStructureSummary plain = structure("minecraft:bastion_remnant", ContentClass.JIGSAW, null, true, 0);
        check(NativeQuery.modified(pooled, c) && !NativeQuery.modified(plain, c), "pool change marks the structure");
        check(NativeQuery.totals(List.of(pooled, plain), List.of()).modifiedStructures() == 1, "footer count");
        check(NativeQuery.scopes(List.of(pooled, plain), 0, c, b -> b.name()).get(1).count() == 1,
                "modified bucket count");

        // 池详情带原权重：「↺」后显示原值，不是清单里叠过记录的值
        JsonObject o = JsonParser.parseString("""
                {"default": {"weights.minecraft:village/plains/houses/a": 2},
                 "override": {"weights.minecraft:village/plains/houses/a": 9}}
                """).getAsJsonObject();
        NativeDraft d = new NativeDraft(NativeDetail.of(NativeKind.POOL, rl("minecraft:village/plains/houses"), 3L, o));
        String path = "weights.minecraft:village/plains/houses/a";
        check(d.value(path).getAsInt() == 9 && d.differsFromDefault(path), "override shown before reset");
        d.reset(path);
        check(d.value(path).getAsInt() == 2 && !d.differsFromDefault(path), "reset shows the original weight");
        check(d.changes().get(path).isJsonNull(), "reset is sent as a removal");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void afterRestartKeptApartFromEffective(GameTestHelper helper) {
        JsonObject o = JsonParser.parseString("""
                {"default": {"spacing": 32, "separation": 8},
                 "override": {"spacing": 64},
                 "effective": {"spacing": 32, "separation": 8},
                 "afterRestart": {"spacing": 64, "separation": 8},
                 "placement": "random_spread_own"}
                """).getAsJsonObject();
        NativeDetail d = NativeDetail.of(NativeKind.SET, rl("mymod:towers"), 2L, o);
        check(d.effectiveValue("spacing").getAsInt() == 32, "still running the old spacing");
        check(d.afterRestart("spacing").getAsInt() == 64, "new spacing after a restart");
        check(d.afterRestart("salt") == null, "nothing pending for other paths");
        check(setDetail().afterRestart("spacing") == null, "older servers send no afterRestart");
        helper.succeed();
    }
}
