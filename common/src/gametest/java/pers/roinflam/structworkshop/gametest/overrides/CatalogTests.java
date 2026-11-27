package pers.roinflam.structworkshop.gametest.overrides;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NsLabel;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.net.s2c.S2CNativeChanged;
import pers.roinflam.structworkshop.net.s2c.S2CNativeList;
import pers.roinflam.structworkshop.overrides.NativeCatalog;
import pers.roinflam.structworkshop.overrides.NativeCommands;
import pers.roinflam.structworkshop.overrides.NativeNet;
import pers.roinflam.structworkshop.overrides.OverridePaths;
import pers.roinflam.structworkshop.overrides.OverridesModule;

/** 清单、摘要、详情和命令取值（只读测试服上开着的那份改动表）。 */
public final class CatalogTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation VILLAGES = ResourceLocation.fromNamespaceAndPath("minecraft", "villages");
    private static final ResourceLocation PLAINS = ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains");

    private CatalogTests() {
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static NativeCatalog catalog() {
        OverridesModule.Runtime rt = OverridesModule.runtime();
        check(rt != null, "测试服上应有改动表的运行时");
        return new NativeCatalog(rt);
    }

    @GameTest(template = EMPTY)
    public static void listCoversRegistriesWithinLimits(GameTestHelper helper) {
        NativeCatalog cat = catalog();
        List<NativeSetSummary> sets = cat.setSummaries();
        List<NativeStructureSummary> structures = cat.structureSummaries();
        check(sets.stream().noneMatch(s -> s.id().getNamespace().equals(SwIds.MODID)), "不应列出结构工坊自己的结构集");
        check(structures.stream().noneMatch(s -> s.id().getNamespace().equals(SwIds.MODID)), "不应列出承载结构");
        List<S2CNativeList> pages = NativeNet.pages(7, 1, cat);
        int s = 0, t = 0;
        for (int i = 0; i < pages.size(); i++) {
            S2CNativeList p = pages.get(i);
            check(p.page() == i && p.pages() == pages.size() && p.reqId() == 7, "页号不对");
            check(p.sets().size() <= S2CNativeList.MAX_SETS && p.structures().size() <= S2CNativeList.MAX_STRUCTURES,
                    "一页超出上限");
            check(i == 0 || (p.namespaces().isEmpty() && p.orphans().isEmpty()), "命名空间和孤儿只在第一页");
            s += p.sets().size();
            t += p.structures().size();
        }
        check(s == sets.size() && t == structures.size(), "分页后条数应和清单相同");
        List<NsLabel> ns = pages.get(0).namespaces();
        check(ns.stream().anyMatch(n -> n.ns().equals("minecraft") && !n.label().isEmpty()), "命名空间里应有原版");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void summariesMatchBaseline(GameTestHelper helper) {
        NativeCatalog cat = catalog();
        OverridesModule.Runtime rt = OverridesModule.runtime();
        if (rt.store.data().sets().containsKey(VILLAGES) || rt.store.data().global().scale() != 1f) {
            helper.succeed();
            return;
        }
        NativeSetSummary v = cat.setSummaryMap().get(VILLAGES);
        check(v != null, "应有村庄结构集");
        check(v.spacing() == 34 && v.separation() == 8 && v.effSpacing() == 34 && v.effSeparation() == 8,
                "村庄应是 34 / 8，实际 " + v.spacing() + " / " + v.separation());
        check((v.flags() & NativeSetSummary.FLAG_MODIFIED) == 0, "没改过不应带改过标记");
        NativeStructureSummary p = cat.structureSummaryMap().get(PLAINS);
        check(p != null && p.sets().contains(VILLAGES), "平原村庄应在 villages 里");
        check(p.weight() > 0 && p.weight() < p.weightTotal(), "权重应是集里的一部分");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void detailHasAllParts(GameTestHelper helper) {
        NativeCatalog cat = catalog();
        JsonObject set = cat.detail(NativeKind.SET, VILLAGES);
        check(set != null, "应有村庄的详情");
        for (String k : List.of("default", "override", "effective", "placementJson", "members", "restartPending",
                "warnings")) {
            check(set.has(k), "结构集详情缺 " + k);
        }
        check(set.getAsJsonObject("default").get("spacing").getAsInt() == 34, "默认间距应是 34");
        check(set.getAsJsonArray("members").size() == 5, "村庄集应有 5 个结构");
        JsonObject st = cat.detail(NativeKind.STRUCTURE, PLAINS);
        check(st != null, "应有平原村庄的详情");
        for (String k : List.of("biomesDefault", "biomesExpanded", "dimensions", "levels", "sets")) {
            check(st.has(k), "结构详情缺 " + k);
        }
        JsonElement def = st.get("biomesDefault");
        check(def.isJsonPrimitive() && def.getAsString().startsWith("#"), "平原村庄的默认群系应是标签");
        check(st.getAsJsonArray("biomesExpanded").size() > 0, "展开后的群系不应为空");
        check(cat.detail(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID) != null, "应有全局详情");
        check(cat.detail(NativeKind.SET, ResourceLocation.fromNamespaceAndPath("nope", "nothing")) == null, "不存在的应返回空");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void changedPacketsSplit(GameTestHelper helper) {
        NativeCatalog cat = catalog();
        List<NativeStructureSummary> all = cat.structureSummaries();
        List<NativeStructureSummary> many = new ArrayList<>();
        while (many.size() < S2CNativeChanged.MAX_STRUCTURES + 10) {
            many.addAll(all);
        }
        List<OrphanInfo> gone = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            gone.add(new OrphanInfo(NativeKind.STRUCTURE, ResourceLocation.fromNamespaceAndPath("gone", "s" + i)));
        }
        List<S2CNativeChanged> packets = NativeNet.changed(3, List.of(), many, gone);
        int n = 0, g = 0;
        for (S2CNativeChanged c : packets) {
            check(c.structures().size() <= S2CNativeChanged.MAX_STRUCTURES
                    && c.orphansRemoved().size() <= S2CNativeChanged.MAX_ORPHANS, "推送超出上限");
            n += c.structures().size();
            g += c.orphansRemoved().size();
        }
        check(n == many.size() && g == gone.size(), "拆开后条数应不变");
        check(NativeNet.changed(3, List.of(), List.of(), List.of()).isEmpty(), "没有变化不发包");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void commandValuesParse(GameTestHelper helper) {
        OverridePaths.PathInfo spacing = OverridePaths.find(NativeKind.SET, "spacing");
        OverridePaths.PathInfo spread = OverridePaths.find(NativeKind.SET, "spread");
        OverridePaths.PathInfo add = OverridePaths.find(NativeKind.STRUCTURE, "biomes.add");
        OverridePaths.PathInfo enabled = OverridePaths.find(NativeKind.STRUCTURE, "enabled");
        OverridePaths.PathInfo placement = OverridePaths.find(NativeKind.SET, "placement");
        check(NativeCommands.parseValue(spacing, "40").getAsInt() == 40, "整数");
        check(NativeCommands.parseValue(spacing, "abc") == null, "整数写错应拒绝");
        check(NativeCommands.parseValue(spacing, "default").isJsonNull(), "default 表示恢复");
        check(NativeCommands.parseValue(spread, "triangular").getAsString().equals("triangular"), "枚举照原样");
        check(NativeCommands.parseValue(add, "minecraft:desert #minecraft:is_ocean").getAsJsonArray().size() == 2,
                "空格分开的列表");
        check(NativeCommands.parseValue(enabled, "yes") == null, "开关只认 true / false");
        check(NativeCommands.parseValue(placement, "{\"type\":\"x\"}").isJsonObject(), "摆放参数是 JSON 对象");
        helper.succeed();
    }
}
