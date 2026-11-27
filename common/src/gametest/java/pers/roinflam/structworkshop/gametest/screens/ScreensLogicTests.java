package pers.roinflam.structworkshop.gametest.screens;

import pers.roinflam.structworkshop.client.ui.screen.logic.RemapDraft;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopSkin;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.client.ui.theme.UiSkin;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath;
import java.lang.reflect.Proxy;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.client.ui.kit.LayoutMath.Breakpoint;
import pers.roinflam.structworkshop.client.ui.screen.LibraryClientState;
import pers.roinflam.structworkshop.client.ui.theme.LibraryLayout;
import pers.roinflam.structworkshop.client.ui.kit.Rect;
import pers.roinflam.structworkshop.client.ui.screen.Names;
import pers.roinflam.structworkshop.client.ui.screen.SummaryText;
import pers.roinflam.structworkshop.client.ui.screen.logic.BiomeCoverage;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.DensityModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.logic.HeightRanges;
import pers.roinflam.structworkshop.client.ui.screen.logic.LibraryQuery;
import pers.roinflam.structworkshop.client.ui.screen.logic.RarityBadge;
import pers.roinflam.structworkshop.client.ui.screen.logic.SaveIds;
import pers.roinflam.structworkshop.client.ui.theme.WorkshopLayout;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.Rarity;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.data.SimplePlace;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.client.ui.screen.logic.ContainerModel;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryList;

/**
 * 结构库界面的纯逻辑：草稿与提交后的基线替换、列表搜索 / 筛选 / 排序 / 分组、稀有度徽标、密度示意、ID 生成、
 * 生成摘要的拼法、各断点下的布局、列表分页与改名、群系覆盖数、按维度推的高度区间，以及界面语言键的中英对齐。
 * 这些类都不碰客户端类，专用服的 GameTest 里能直接跑。
 */
public final class ScreensLogicTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation OVERWORLD = ResourceLocation.tryParse("minecraft:overworld");
    private static final ResourceLocation NETHER = ResourceLocation.tryParse("minecraft:the_nether");

    private ScreensLogicTests() {
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Exception e) {
            throw new GameTestAssertException(e.toString());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static StructureEntry entry(String id) {
        StructureEntry.TemplateInfo t = new StructureEntry.TemplateInfo("0123456789abcdef", new Vec3i(12, 8, 15), 1204,
                6, 0, StructureEntry.TemplateInfo.DEFAULT.airMode(), 1, List.of(), List.of());
        return StructureEntry.defaults(id, t, Level.OVERWORLD, "Roinflam", Instant.ofEpochSecond(1_700_000_000L))
                .withEnabled(true);
    }

    private static EntrySummary summary(String id, String name, String category, boolean enabled, int size,
                                        int spacing, float chance, long modified, int flags) {
        return new EntrySummary(id, name, category, List.of("tag_" + id), "Roinflam", enabled, new Vec3i(size, 8, size),
                size * size * 4, 0, 0, "", PlacementMode.GRID, spacing, Math.max(0, spacing / 4), chance,
                List.of(OVERWORLD), flags, modified, 1, modified, 0, -1f, "");
    }

    private static EntrySummary withMode(EntrySummary s, PlacementMode mode) {
        return new EntrySummary(s.id(), s.name(), s.category(), s.tags(), s.author(), s.enabled(), s.size(), s.blocks(),
                s.blockEntities(), s.entities(), s.hash(), mode, s.spacing(), s.separation(), s.chance(), s.dims(),
                s.flags(), s.modified(), s.revision(), s.created(), mode == PlacementMode.RINGS ? 3 : 0, s.scale(),
                s.origin());
    }

    // ------------------------------------------------------------------ 草稿

    /** 底栏计数：容器单设表按改了几个容器算（新增、删除、改动），整体模式和默认表各算一处。 */
    @GameTest(template = EMPTY)
    public static void draftCountsContainerOverridesOneByOne(GameTestHelper helper) {
        run(helper, () -> {
            var table = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon");
            var other = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/abandoned_mineshaft");
            var keep = new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(1, 0, 1),
                    pers.roinflam.structworkshop.data.LootMode.KEEP, null);
            var gone = new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(2, 0, 1),
                    pers.roinflam.structworkshop.data.LootMode.TABLE, table);
            var same = new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(3, 0, 1),
                    pers.roinflam.structworkshop.data.LootMode.TABLE, table);
            StructureEntry base0 = entry("chests");
            StructureEntry base = base0.withLoot(new StructureEntry.LootRules(base0.loot().mode(), table,
                    List.of(keep, gone, same)));
            Draft d = new Draft(base);
            var changedKeep = new StructureEntry.LootOverride(keep.pos(), keep.mode(), other);
            var added = new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(4, 0, 1),
                    pers.roinflam.structworkshop.data.LootMode.TABLE, other);
            d.update(e -> e.withLoot(new StructureEntry.LootRules(e.loot().mode(), e.loot().table(),
                    List.of(changedKeep, same, added))));
            check(d.changes().size() == 1 && d.count() == 3, "改一个、删一个、加一个应是 3 处，实际 " + d.count());
            d.update(e -> e.withLoot(new StructureEntry.LootRules(pers.roinflam.structworkshop.data.LootMode.TABLE,
                    other, e.loot().overrides())));
            check(d.count() == 5, "再改整体模式和默认表应是 5 处，实际 " + d.count());
            d.discard();
            d.update(e -> e.withLoot(new StructureEntry.LootRules(e.loot().mode(), e.loot().table(),
                    List.of(same, gone, keep))));
            check(d.dirty() && d.count() == 1, "只换了顺序也算 1 处，实际 " + d.count());
            d.discard();
            d.set("placement.spacing", new JsonPrimitive(48));
            check(d.count() == 1, "别的字段照旧一个算一处");
        });
    }

    @GameTest(template = EMPTY)
    public static void draftTracksChangesAndRebases(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry base = entry("seaside_hut").withRevision(3);
            Draft d = new Draft(base);
            check(!d.dirty() && d.count() == 0, "新草稿应是干净的");
            check(d.baseRevision() == 3, "baseRevision 取基线版本");
            d.set("placement.spacing", new JsonPrimitive(48));
            check(d.dirty() && d.count() == 1, "改一项后应有 1 处修改");
            check(d.changes().containsKey("placement.spacing"), "修改里应有 placement.spacing");
            check(d.working().placement().spacing() == 48, "工作副本应是 48");

            // 提交途中又改了一项：服务端接受后，新基线上只剩后改的那项
            d.beginSubmit();
            d.set("placement.chance", new JsonPrimitive(0.5));
            StructureEntry accepted = base.withRevision(4).withPlacement(withSpacing(base.placement(), 48));
            d.rebase(accepted);
            check(d.baseRevision() == 4, "rebase 后基线版本应是 4");
            check(d.count() == 1 && d.changes().containsKey("placement.chance"), "rebase 后只剩提交后改的 chance");
            check(d.working().placement().spacing() == 48, "spacing 留在新基线上");

            // 自己的即时操作：本地没应用的修改照样叠在新版本上
            d.rebaseLocal(accepted.withRevision(5).withEnabled(false));
            check(d.baseRevision() == 5 && !d.working().enabled(), "rebaseLocal 换了基线");
            check(Math.abs(d.working().placement().chance() - 0.5f) < 1e-6, "rebaseLocal 保留本地修改");

            d.renamed("hut2");
            check(d.working().id().equals("hut2") && d.base().id().equals("hut2"), "改 ID 后两份一起换");
            d.discard();
            check(!d.dirty(), "放弃后应是干净的");
            String json = Draft.toJson(Map.of("placement.spacing", new JsonPrimitive(20)));
            check(JsonParser.parseString(json).getAsJsonObject().get("placement.spacing").getAsInt() == 20,
                    "toJson 写成按路径的对象");
        });
    }

    private static StructureEntry.PlacementRules withSpacing(StructureEntry.PlacementRules p, int spacing) {
        return new StructureEntry.PlacementRules(p.mode(), spacing, p.separation(), p.spread(), p.chance(), p.salt(),
                p.priority(), p.weight(), p.minSpawnDistance(), p.maxSpawnDistance(), p.avoid(), p.avoidAll(),
                p.avoidOwn(), p.fixed(), p.rings(), p.scale());
    }

    // ------------------------------------------------------------------ 列表

    @GameTest(template = EMPTY)
    public static void libraryQuerySearchFilterSortGroup(GameTestHelper helper) {
        run(helper, () -> {
            List<EntrySummary> all = List.of(
                    summary("seaside_hut", "海边小屋", "村落", true, 12, 32, 1f, 300, 0),
                    summary("watch_tower", "瞭望塔", "村落", false, 7, 48, 1f, 200, 0),
                    summary("old_ruin", "Old Ruin", "", true, 80, 80, 0.5f, 100,
                            EntrySummary.TEMPLATE_MISSING));

            check(LibraryQuery.tokens("  海边  hut ").size() == 2, "两个关键词");
            List<EntrySummary> hit = LibraryQuery.apply(all, "村落 塔", LibraryQuery.Filter.NONE,
                    LibraryQuery.Sort.NAME, true);
            check(hit.size() == 1 && hit.get(0).id().equals("watch_tower"), "多个关键词都要匹配（分类 + 名称）");
            check(LibraryQuery.apply(all, "OLD_RUIN", LibraryQuery.Filter.NONE, LibraryQuery.Sort.NAME, true).size() == 1,
                    "按 ID 搜、不分大小写");
            check(LibraryQuery.apply(all, "tag_watch", LibraryQuery.Filter.NONE, LibraryQuery.Sort.NAME, true).size()
                    == 1, "按标签搜");

            LibraryQuery.Filter enabled = LibraryQuery.Filter.NONE.withStatus(LibraryQuery.Status.ENABLED);
            check(LibraryQuery.apply(all, "", enabled, LibraryQuery.Sort.NAME, true).size() == 2, "只看生成中的");
            LibraryQuery.Filter problems = LibraryQuery.Filter.NONE.withProblemsOnly(true);
            List<EntrySummary> p = LibraryQuery.apply(all, "", problems, LibraryQuery.Sort.NAME, true);
            check(p.size() == 1 && p.get(0).id().equals("old_ruin"), "只看有问题的");
            check(LibraryQuery.sizeClass(all.get(2)) == LibraryQuery.SizeClass.LARGE, "最长边 80 算大");
            check(LibraryQuery.sizeClass(all.get(1)) == LibraryQuery.SizeClass.SMALL, "最长边 8 算小");

            List<EntrySummary> byModified = LibraryQuery.apply(all, "", LibraryQuery.Filter.NONE,
                    LibraryQuery.Sort.MODIFIED, false);
            check(byModified.get(0).id().equals("seaside_hut"), "最近修改降序：最新的在前");
            check(LibraryQuery.grouped(LibraryQuery.Sort.NAME) && !LibraryQuery.grouped(LibraryQuery.Sort.SIZE),
                    "只有按名称 / 分类排序才分组");
            List<LibraryQuery.Group> groups = LibraryQuery.group(LibraryQuery.apply(all, "", LibraryQuery.Filter.NONE,
                    LibraryQuery.Sort.NAME, true));
            check(groups.size() == 2 && groups.get(0).category().equals("村落") && groups.get(1).category().isEmpty(),
                    "未分类排在最后");
            check(CategoryModel.counts(all).getOrDefault("村落", 0) == 2, "分类计数");
        });
    }

    // ------------------------------------------------------------------ 分类表（设计 15.2「客户端」）

    @GameTest(template = EMPTY)
    public static void categoryModelOrderAndCounts(GameTestHelper helper) {
        run(helper, () -> {
            List<EntrySummary> all = List.of(
                    summary("a", "A", "村落", true, 8, 32, 1f, 1, 0),
                    summary("b", "B", "村落", true, 8, 32, 1f, 1, 0),
                    summary("c", "C", "@ruin", true, 8, 32, 1f, 1, 0),
                    summary("d", "D", "@future", true, 8, 32, 1f, 1, 0),
                    summary("e", "E", "旧名", true, 8, 32, 1f, 1, 0),
                    summary("f", "F", "", true, 8, 32, 1f, 1, 0));
            List<CategoryModel.Category> cats = CategoryModel.build(true, List.of("海边", "村落"), all);
            List<String> keys = cats.stream().map(CategoryModel.Category::key).toList();
            check(keys.equals(List.of(CategoryModel.ALL, "@house", "@ruin", "@dungeon", "@tower", "@decor", "海边", "村落",
                    "旧名", "")), "顺序：全部 → 自带 → 表里的自建 → 表外在用的 → 未分类：" + keys);
            check(cats.get(0).count() == 6 && cats.get(0).kind() == CategoryModel.Kind.SYSTEM, "全部计全部结构");
            check(cats.get(2).count() == 1 && cats.get(6).count() == 0 && cats.get(7).count() == 2, "各分类计数");
            check(cats.get(9).count() == 2, "不认识的 @ 键算进未分类：" + cats.get(9));
            check(cats.get(7).inTable() && !cats.get(8).inTable(), "表外在用的名字不算在表里");

            List<String> off = CategoryModel.build(false, List.of(), all).stream().map(CategoryModel.Category::key)
                    .toList();
            check(off.equals(List.of(CategoryModel.ALL, "@ruin", "旧名", "村落", "")),
                    "关掉自带分类时空的不出现、有结构的照出；表没到时在用的名字按字符串顺序兜住：" + off);

            List<LibraryQuery.Group> groups = LibraryQuery.group(all, CategoryModel.order(true, List.of("海边", "村落"),
                    all));
            List<String> g = groups.stream().map(LibraryQuery.Group::category).toList();
            check(g.equals(List.of("@ruin", "村落", "旧名", "")), "分组按表的顺序、空组不出现、未分类最后：" + g);
            check(groups.get(3).items().size() == 2, "不认识的 @ 键分到未分类组");

            LibraryQuery.Filter ruin = LibraryQuery.Filter.NONE.withCategories(Set.of(""));
            check(LibraryQuery.apply(all, "", ruin, LibraryQuery.Sort.NAME, true).size() == 2, "筛未分类也筛到 @future");
            check(LibraryQuery.apply(all, "遗迹", LibraryQuery.Filter.NONE, LibraryQuery.Sort.NAME, true,
                    k -> k.equals("@ruin") ? "遗迹" : k).size() == 1, "搜索词匹配分类的显示名");
        });
    }

    @GameTest(template = EMPTY)
    public static void categorySelectionAndCleanup(GameTestHelper helper) {
        run(helper, () -> {
            // 分类栏点一项 / Ctrl 点 / 筛选弹层改的是同一个集合
            Set<String> sel = CategoryModel.click("村落");
            check(sel.equals(Set.of("村落")) && CategoryModel.selected(sel, "村落")
                    && !CategoryModel.selected(sel, CategoryModel.ALL), "点一项只剩它");
            sel = CategoryModel.toggle(sel, "@house");
            check(sel.equals(Set.of("村落", "@house")), "Ctrl 点加一项");
            sel = CategoryModel.toggle(sel, "村落");
            check(sel.equals(Set.of("@house")), "Ctrl 点再点去掉");
            check(CategoryModel.click(CategoryModel.ALL).isEmpty() && CategoryModel.selected(Set.of(), CategoryModel.ALL),
                    "点全部清空，空集合时全部选中");

            // 收到新表后失效的键去掉；改名先换键；列表没到时不清「没有结构在用」的
            List<EntrySummary> all = List.of(summary("a", "A", "村落", true, 8, 32, 1f, 1, 0));
            CategoryModel.Fix fix = CategoryModel.Fix.of(List.of(new CategoryModel.Rename("海边", "海岸")),
                    List.of("海岸", "空分类"), all, true);
            Set<String> got = fix.apply(Set.of("海边", "村落", "已删", "@house", "", "@future", "空分类"));
            check(got.equals(Set.of("海岸", "村落", "@house", "", "空分类")), "换键并去掉失效的：" + got);
            CategoryModel.Fix early = CategoryModel.Fix.of(List.of(), List.of(), List.of(), false);
            check(early.apply(Set.of("民居外的旧名")).equals(Set.of("民居外的旧名")), "列表没到不清理");
            check(fix.applyOne("已删").isEmpty() && fix.applyOne("海边").equals("海岸") && fix.applyOne("@tower")
                    .equals("@tower"), "保存框的上次分类：失效回未分类、改名跟着换、自带一直有效");
            CategoryModel.Fix chain = CategoryModel.Fix.of(List.of(new CategoryModel.Rename("甲", "乙"),
                    new CategoryModel.Rename("乙", "")), List.of(), all, true);
            check(chain.applyOne("甲").isEmpty(), "连着改名、并进未分类跟到最后");

            // 客户端状态：收表时登记过的地方跟着换键
            LibraryClientState st = LibraryClientState.offlineForTest();
            Set<String>[] held = new Set[]{Set.of("海边")};
            st.addKeyFixer(f -> held[0] = f.apply(held[0]));
            st.openPanel();
            st.onCategories(new pers.roinflam.structworkshop.net.s2c.S2CCategories(true, List.of("海岸"),
                    List.of(new pers.roinflam.structworkshop.net.s2c.S2CCategories.Renamed("海边", "海岸"))));
            check(held[0].equals(Set.of("海岸")) && st.categoryCustom().equals(List.of("海岸")), "收表换键：" + held[0]);
            held[0] = Set.of("海岸", "不存在");
            st.onCategories(new pers.roinflam.structworkshop.net.s2c.S2CCategories(true, List.of("海岸"), List.of()));
            check(held[0].size() == 2 && !st.categoriesReady(), "列表还没到时不清理");
            st.onList(new S2CLibraryList(1, 10, 0, 1, all));
            check(held[0].equals(Set.of("海岸")) && st.categoriesReady(), "列表到了以后去掉失效的：" + held[0]);
        });
    }

    @GameTest(template = EMPTY)
    public static void categoryNameChecks(GameTestHelper helper) {
        run(helper, () -> {
            java.util.function.Function<String, String> zh = k -> switch (k) {
                case "@house" -> "民居";
                case "@ruin" -> "遗迹";
                default -> k;
            };
            List<EntrySummary> all = List.of(summary("a", "A", "表外", true, 8, 32, 1f, 1, 0));
            List<String> table = List.of("海边");
            check(CategoryModel.checkName("  ", table, all, zh, null).problem() == CategoryModel.NameProblem.EMPTY,
                    "空名");
            check(CategoryModel.checkName("x".repeat(33), table, all, zh, null).problem()
                    == CategoryModel.NameProblem.TOO_LONG, "超长");
            check(CategoryModel.checkName("@x", table, all, zh, null).problem() == CategoryModel.NameProblem.INVALID,
                    "@ 开头");
            CategoryModel.NameCheck p = CategoryModel.checkName(" 民居 ", table, all, zh, null);
            check(p.problem() == CategoryModel.NameProblem.EXISTS_PRESET && p.key().equals("@house"), "撞自带分类显示名");
            check(CategoryModel.checkName("表外", table, all, zh, null).problem()
                    == CategoryModel.NameProblem.EXISTS_CUSTOM, "撞表外在用的名字");
            check(CategoryModel.checkName("海边", table, all, zh, "海边").ok(), "改名时自己不算撞名");
            check(CategoryModel.checkName("新的", table, all, zh, null).name().equals("新的"), "可用");
            List<String> full = new ArrayList<>();
            for (int i = 0; i < 256; i++) {
                full.add("c" + i);
            }
            check(CategoryModel.checkName("新的", full, all, zh, null).problem() == CategoryModel.NameProblem.FULL,
                    "表满直接提示");

            check(CategoryModel.keyForInput("遗迹", table, all, zh).equals("@ruin"), "输入自带分类的显示名换成键");
            check(CategoryModel.keyForInput("海边 ", table, all, zh).equals("海边"), "已有的自建名");
            check(CategoryModel.keyForInput("全新", table, all, zh).equals("全新") && CategoryModel.keyForInput("", table,
                    all, zh).isEmpty(), "新名字原样、空是未分类");
        });
    }

    @GameTest(template = EMPTY)
    public static void rarityBadgeUsesEffectiveSpacing(GameTestHelper helper) {
        run(helper, () -> {
            check(RarityBadge.tier(12, 1f) == 0, "12 → 很常见");
            check(RarityBadge.tier(20, 1f) == 1, "20 → 常见");
            check(RarityBadge.tier(32, 1f) == 2, "32 → 普通");
            check(RarityBadge.tier(48, 1f) == 3, "48 → 少见");
            check(RarityBadge.tier(80, 1f) == 4, "80 → 稀有");
            check(RarityBadge.tier(128, 1f) == 5, "128 → 传说");
            // 概率 25% 时有效间距翻倍：32 → 64，落到少见
            check(RarityBadge.tier(32, 0.25f) == 3, "32 / √0.25 = 64 → 少见");
            check(RarityBadge.tier(32, 0f) == 5, "概率 0 → 传说");
            RarityBadge rings = RarityBadge.of(PlacementMode.RINGS, 32, 1f, 3);
            check(rings.mode() == PlacementMode.RINGS && rings.rings() == 3, "环形徽标带个数");
            check(RarityBadge.of(PlacementMode.GRID, 80, 1f, 0).rarity() == Rarity.RARE, "档位对应稀有度");
            EntrySummary grid = summary("g", "G", "", true, 8, 32, 1f, 1, 0);
            check(LibraryQuery.tierOf(grid) == 2, "网格按有效间距分档");
            check(LibraryQuery.tierOf(withMode(grid, PlacementMode.FIXED)) == LibraryQuery.TIER_FIXED,
                    "筛选里固定坐标单独一档");
            check(LibraryQuery.tierOf(withMode(grid, PlacementMode.RINGS)) == LibraryQuery.TIER_RINGS,
                    "筛选里环形单独一档");
        });
    }

    @GameTest(template = EMPTY)
    public static void densityModelIsStableAndThinsByChance(GameTestHelper helper) {
        run(helper, () -> {
            DensityModel.Result a = DensityModel.compute(32, 8, 1f, 7);
            DensityModel.Result b = DensityModel.compute(32, 8, 1f, 7);
            check(a.points().size() == b.points().size(), "同样的参数点数一样");
            for (int i = 0; i < a.points().size(); i++) {
                check(a.points().get(i)[0] == b.points().get(i)[0] && a.points().get(i)[1] == b.points().get(i)[1],
                        "同样的参数点位一样");
            }
            check(Math.abs(a.cellFrac() - 32 * 16 / 2048f) < 1e-4, "网格宽度 = spacing × 16 / 2048");
            for (float[] pt : a.points()) {
                check(pt[0] >= 0f && pt[0] <= 1f && pt[1] >= 0f && pt[1] <= 1f, "点都在图里");
            }
            int full = a.points().size();
            check(full >= 16 && full <= 25, "2048 格里 32 区块的网格大约 4×4 ~ 5×5 个点，实际 " + full);
            int half = DensityModel.compute(32, 8, 0.5f, 7).points().size();
            check(half < full && half > 0, "概率 50% 时点变少");
            check(DensityModel.compute(32, 8, 0f, 7).points().isEmpty(), "概率 0 时没有点");
            check(DensityModel.compute(32, 8, 1f, 8).points().size() == full, "换种子点数不变");
        });
    }

    @GameTest(template = EMPTY)
    public static void saveIdsSlugSuggestAndSameName(GameTestHelper helper) {
        run(helper, () -> {
            check(SaveIds.slug("Seaside Hut!").equals("seaside_hut"), "slug：小写、空格变 _、去掉别的");
            check(SaveIds.slug("海边小屋").isEmpty(), "纯中文名 slug 为空");
            Set<String> taken = new HashSet<>(List.of("structure_001", "seaside_hut"));
            check(SaveIds.suggest("海边小屋", taken).equals("structure_002"), "纯中文名用最小的空编号");
            check(SaveIds.suggest("Watch Tower", taken).equals("watch_tower"), "能 slug 的直接用");
            String again = SaveIds.suggest("Seaside Hut", taken);
            check(!taken.contains(again) && SaveIds.validId(again), "重名时换一个可用的 ID：" + again);
            check(SaveIds.validId("a.b-c_1") && !SaveIds.validId("Bad ID") && !SaveIds.validId(""), "ID 格式");
            List<EntrySummary> all = List.of(summary("seaside_hut", "海边小屋", "", true, 12, 32, 1f, 1, 0));
            check(SaveIds.sameName("  海边小屋 ", all) != null, "去掉首尾空白后同名");
            check(SaveIds.sameName("SEASIDE", all) == null, "不同名");
            List<EntrySummary> en = List.of(summary("hut", "Seaside Hut", "", true, 12, 32, 1f, 1, 0));
            check(SaveIds.sameName("seaside hut", en) != null, "忽略大小写");
            List<EntrySummary> two = List.of(summary("a", "海边小屋", "", true, 12, 32, 1f, 1, 0),
                    summary("b", "海边小屋 (2)", "", true, 12, 32, 1f, 1, 0));
            check(SaveIds.freeName("海边小屋", two).equals("海边小屋 (3)"), "另存时名字跳过已占的序号");
            check(SaveIds.freeName("瞭望塔", two).equals("瞭望塔"), "没重名就原样");
            check(SaveIds.freeName("x".repeat(64), List.of(summary("c", "x".repeat(64), "", true, 12, 32, 1f, 1, 0)))
                    .length() == 64, "加序号后不超过 64 字");
        });
    }

    // ------------------------------------------------------------------ 摘要

    private static void collectKeys(Component c, Set<String> out) {
        if (c.getContents() instanceof TranslatableContents t) {
            out.add(t.getKey());
            for (Object a : t.getArgs()) {
                if (a instanceof Component ac) {
                    collectKeys(ac, out);
                }
            }
        }
        for (Component s : c.getSiblings()) {
            collectKeys(s, out);
        }
    }

    @GameTest(template = EMPTY)
    public static void summarySentenceFollowsSettings(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry e = entry("seaside_hut");
            Set<String> keys = new TreeSet<>();
            collectKeys(SummaryText.sentence(e), keys);
            String ns = Names.NS;
            check(keys.contains(ns + "overview.summary.where"), "没选群系时用 where：" + keys);
            check(keys.contains(ns + "dim.overworld"), "保存时的维度是主世界：" + keys);
            check(keys.contains(ns + "overview.summary.place.surface"), "默认放在地表：" + keys);
            check(keys.contains(ns + "overview.summary.rarity"), "带稀有度：" + keys);
            check(keys.contains(ns + "overview.summary.rotate"), "默认随机朝向：" + keys);
            check(keys.contains(ns + "overview.summary.end"), "句号收尾：" + keys);

            StructureEntry biomes = e.withWhere(new StructureEntry.Where(List.of(OVERWORLD, NETHER), List.of(),
                    List.of("#minecraft:is_beach", "minecraft:plains"), List.of("#minecraft:is_ocean"),
                    e.where().biomeCheck()));
            keys.clear();
            collectKeys(SummaryText.sentence(SimpleMappings.withRandomRotation(biomes, false)), keys);
            check(keys.contains(ns + "overview.summary.where_biomes"), "选了群系用 where_biomes：" + keys);
            check(keys.contains(ns + "biome.card.beach"), "常用标签用卡片名：" + keys);
            check(keys.contains(ns + "overview.summary.except"), "排除的群系单独一句：" + keys);
            check(keys.contains(ns + "overview.summary.no_rotate"), "关了随机朝向：" + keys);

            keys.clear();
            collectKeys(SummaryText.sentence(e.withEnabled(false)), keys);
            check(keys.equals(Set.of(ns + "overview.disabled")), "停用时只有一句：" + keys);

            keys.clear();
            collectKeys(SummaryText.sentence(SimpleMappings.withPlace(e, SimplePlace.CAVE)), keys);
            check(keys.contains(ns + "overview.summary.place.cave"), "洞穴：" + keys);

            check(SummaryText.effectiveBlocks(32, 1f) == 512, "32 区块 = 512 格");
            check(SummaryText.effectiveBlocks(32, 0.25f) == 1024, "概率 25% 时有效间距翻倍");
            check(SummaryText.minGapBlocks(8) == 144, "(8 + 1) × 16 = 144");
            check(Math.abs(SummaryText.perMillion(32, 1f) - 3906.25 / 1024) < 1e-9, "每百万格候选数");
            check(SummaryText.fmt1(3.0).equals("3") && SummaryText.fmt1(3.14).equals("3.1"), "一位小数");
        });
    }

    @GameTest(template = EMPTY)
    public static void squeezeEstimateCountsOverlappingEntries(GameTestHelper helper) {
        run(helper, () -> {
            StructureEntry e = entry("seaside_hut");
            List<EntrySummary> alone = List.of(summary("seaside_hut", "海边小屋", "", true, 12, 32, 1f, 1, 0));
            check(SummaryText.squeezePercent(e, alone) == 0, "只有自己时不会被挤");
            List<EntrySummary> crowd = new ArrayList<>(alone);
            for (int i = 0; i < 5; i++) {
                crowd.add(summary("other" + i, "别的" + i, "", true, 16, 12, 1f, 1, 0));
            }
            int many = SummaryText.squeezePercent(e, crowd);
            check(many > 0 && many < 100, "有其它启用的结构时会被挤掉一部分：" + many);
            List<EntrySummary> off = new ArrayList<>(alone);
            off.add(summary("off", "停用的", "", false, 16, 12, 1f, 1, 0));
            check(SummaryText.squeezePercent(e, off) == 0, "停用的不算");
            check(SummaryText.enabledCount(crowd) == 6, "启用数");
        });
    }

    // ------------------------------------------------------------------ 布局

    private static void inside(Rect r, Rect outer, String what) {
        if (r.w() <= 0 || r.h() <= 0) {
            return;
        }
        check(r.x() >= outer.x() - 0.01f && r.y() >= outer.y() - 0.01f && r.right() <= outer.right() + 0.01f
                && r.bottom() <= outer.bottom() + 0.01f, what + " 超出了窗口");
    }

    @GameTest(template = EMPTY)
    public static void libraryLayoutBreakpoints(GameTestHelper helper) {
        run(helper, () -> {
            // 854×480 在倍数 1 下的界面像素
            LibraryLayout lg = WorkshopLayout.compute(1280f, 720f, false, false, false);
            check(lg.bp() == Breakpoint.LG && lg.sideBySide(), "1280×720 是 LG，三栏");
            check(lg.list().w() == 240f, "LG 列表 240 宽");
            check(lg.preview().right() <= lg.params().x(), "预览在参数左边");
            check(lg.summary().h() == LibraryLayout.SUMMARY_H, "LG 预览下面有生成摘要");
            for (Rect r : List.of(lg.list(), lg.detail(), lg.preview(), lg.summary(), lg.params(),
                    lg.applyBar())) {
                inside(r, lg.win(), "LG");
            }
            LibraryLayout md = WorkshopLayout.compute(854f, 480f, false, false, false);
            check(md.bp() == Breakpoint.MD && !md.sideBySide(), "854×480 是 MD，详情竖排");
            check(md.preview().bottom() <= md.params().y(), "MD 预览在参数上面");
            LibraryLayout sm = WorkshopLayout.compute(600f, 340f, false, false, false);
            check(sm.bp() == Breakpoint.SM, "600×340 是 SM，实际 " + sm.bp());
            check(sm.list().w() >= 150f && sm.list().w() <= 190f, "SM 列表 150~190");
            // 854×480 自动倍数 2 时的界面：内宽 403 < 440 是单栏，断点仍是 SM（内边距 8）；
            // 详情占满整个主体，矮，预览默认折叠成一条，参数区才有地方
            LibraryLayout smList = WorkshopLayout.compute(427f, 240f, false, false, false);
            check(smList.singleColumn() && smList.bp() == Breakpoint.SM, "427×240 是单栏 SM，实际 " + smList.bp());
            check(smList.listVisible() && !smList.detailVisible() && smList.list().w() == smList.body().w(),
                    "427×240 列表页占满主体");
            LibraryLayout smShort = WorkshopLayout.compute(427f, 240f, true, false, false);
            check(!smShort.listVisible() && smShort.detailVisible() && smShort.detail().equals(smShort.body()),
                    "427×240 详情页占满主体");
            check(smShort.previewCollapsed(), "427×240 详情预览默认折叠");
            check(!WorkshopLayout.compute(427f, 240f, true, false, true).previewCollapsed(), "手动展开过就不折叠");
            check(WorkshopLayout.compute(455f, 256f, false, false, false).singleColumn(), "455×256（内宽 431）单栏");
            LibraryLayout two = WorkshopLayout.compute(480f, 270f, false, false, false);
            check(!two.singleColumn() && two.listVisible() && two.detailVisible(), "480×270（内宽 448）两栏");
            check(Math.round(two.list().w()) == 179 && Math.round(two.detail().w()) == 261,
                    "480×270 列表 179、详情 261，实际 " + two.list().w() + " / " + two.detail().w());
            check(!WorkshopLayout.compute(464f, 270f, false, false, false).singleColumn()
                    && WorkshopLayout.compute(463.5f, 270f, false, false, false).singleColumn(), "界面宽 464 起两栏");
            LibraryLayout xsList = WorkshopLayout.compute(360f, 640f, false, false, false);
            check(xsList.bp() == Breakpoint.XS && xsList.singleColumn() && xsList.listVisible()
                    && !xsList.detailVisible(), "XS 列表页");
            LibraryLayout xsDetail = WorkshopLayout.compute(360f, 640f, true, false, false);
            check(!xsDetail.listVisible() && xsDetail.detailVisible(), "XS 详情页");
            check(xsDetail.compact(), "XS 用紧凑密度");
            LibraryLayout collapsed = WorkshopLayout.compute(854f, 480f, false, true, false);
            check(collapsed.previewCollapsed() && collapsed.preview().h() == LibraryLayout.COLLAPSED_PREVIEW_H,
                    "折叠后预览只剩一条");
            LibraryLayout huge = WorkshopLayout.compute(3000f, 2000f, false, false, false);
            check(huge.win().w() == LibraryLayout.MAX_W && huge.win().h() == LibraryLayout.MAX_H, "大屏不超过最大尺寸");
        });
    }

    // ------------------------------------------------------------------ 换主题

    /** 只有工坊一套真皮肤：拿一套 id 是经典菜单、其余照工坊的假皮肤顶上，测切过去再切回来。 */
    private static UiSkin fakeSkin(UiThemeId id) {
        return (UiSkin) Proxy.newProxyInstance(UiSkin.class.getClassLoader(), new Class<?>[]{UiSkin.class},
                (proxy, m, args) -> switch (m.getName()) {
                    case "id" -> id;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "FakeSkin(" + id + ")";
                    default -> m.invoke(WorkshopSkin.INSTANCE, args);
                });
    }

    /**
     * 换主题前后结构库的状态不丢（规格 6.4 第 4 步）：未应用的修改、摘要、列表都在 LibraryClientState 里，
     * 换主题只动皮肤；版式换了以后列表按「第一条看得见的 + 几成」滚回同一条。
     */
    @GameTest(template = EMPTY)
    public static void themeSwitchKeepsLibraryState(GameTestHelper helper) {
        run(helper, () -> {
            UiThemeId before = Skins.requested();
            UiSkin fake = fakeSkin(UiThemeId.CLASSIC);
            Skins.overrideForTest(UiThemeId.CLASSIC, fake);
            int[] notified = {0};
            Runnable l = () -> notified[0]++;
            Skins.addListener(l);
            try {
                Skins.apply(UiThemeId.WORKSHOP);
                // 开测前可能停在别的主题上，换到工坊那一次也会通知，从这里起才算
                notified[0] = 0;
                LibraryClientState st = LibraryClientState.offlineForTest();
                st.putSummaryForTest(summary("a", "A", "", true, 8, 32, 1f, 1, 0));
                st.putSummaryForTest(summary("b", "B", "", true, 8, 32, 1f, 2, 0));
                Draft d = new Draft(entry("a"));
                d.set("placement.spacing", new JsonPrimitive(48));
                st.putDraftForTest("a", d);
                check(Skins.implemented(UiThemeId.CLASSIC), "假皮肤登记上了");

                check(Skins.apply(UiThemeId.CLASSIC), "换到经典菜单要重建");
                check(Skins.current() == fake && notified[0] == 1, "在用假皮肤、通知一次");
                check(!Skins.apply(UiThemeId.CLASSIC), "再换同一套不重建");
                check(st.draft("a") == d && d.dirty() && d.working().placement().spacing() == 48, "未应用的修改还在");
                check(st.dirtyIds().equals(List.of("a")) && st.summaries().size() == 2, "列表和修改标记还在");
                check(Skins.apply(UiThemeId.WORKSHOP) && Skins.current() == WorkshopSkin.INSTANCE && notified[0] == 2,
                        "换回工坊");
                check(st.draft("a") == d && d.count() == 1, "来回一趟修改还在");

                // 列表行高 24 → 30（换了主题），滚在第 7 行一半：换算后仍在第 7 行一半
                float[] tops24 = tops(20, 24f), tops30 = tops(20, 30f);
                float[] h24 = fill(20, 24f), h30 = fill(20, 30f);
                float scroll = tops24[7] + 12f;
                float[] a = LayoutMath.scrollAnchor(tops24, h24, 20, scroll);
                check(a[0] == 7f && Math.abs(a[1] - 0.5f) < 1e-6f, "锚点 第 7 行一半：" + a[0] + " " + a[1]);
                float y = LayoutMath.scrollFromAnchor(tops30, h30, 20, (int) a[0], a[1], 10000f);
                check(Math.abs(y - (tops30[7] + 15f)) < 1e-4f, "换算回第 7 行一半：" + y);
                check(LayoutMath.scrollFromAnchor(tops30, h30, 20, 7, 0.5f, 100f) == 100f, "夹到新范围");
                check(LayoutMath.scrollFromAnchor(tops30, h30, 20, 40, 0f, 10000f) == tops30[19], "行少了取最后一行");
                check(LayoutMath.scrollAnchor(tops24, h24, 0, 50f)[0] == -1f
                        && LayoutMath.scrollFromAnchor(tops30, h30, 0, -1, 0f, 50f) == 0f, "空列表");
                // 列表重建（SwList.restore 的算法）：按 equals 找回锚点那一行，行高变了、前面多了一个组标题也对得上；
                // 那一行没了照搬像素，夹到新范围
                List<Object> oldRows = new ArrayList<>();
                for (int i = 0; i < 20; i++) {
                    oldRows.add("e" + i);
                }
                Object row = oldRows.get((int) a[0]);
                List<Object> newRows = new ArrayList<>();
                newRows.add(List.of("组标题"));
                newRows.addAll(oldRows);
                float[] t21 = tops(21, 30f), h21 = fill(21, 30f);
                float y2 = LayoutMath.restoreScroll(newRows, t21, h21, row, a[1], 999f, 10000f);
                check(Math.abs(y2 - (t21[8] + 15f)) < 1e-4f, "重建后回到 e7 一半：" + y2);
                List<Object> gone = new ArrayList<>(newRows);
                gone.remove("e7");
                check(LayoutMath.restoreScroll(gone, t21, h21, row, a[1], 180f, 10000f) == 180f, "那一行没了照搬像素");
                check(LayoutMath.restoreScroll(gone, t21, h21, row, a[1], 180f, 100f) == 100f, "照搬也夹到新范围");
                check(LayoutMath.restoreScroll(newRows, t21, h21, null, 0f, -5f, 100f) == 0f, "没有锚点行、负像素夹到 0");
                check(LayoutMath.restoreScroll(newRows, t21, h21, List.of("组标题"), 0.5f, 0f, 10000f) == t21[0] + 15f,
                        "锚点是组标题也找得回");
                float[] top = LayoutMath.scrollAnchor(tops24, h24, 20, 0f);
                check(top[0] == 0f && top[1] < 0f
                        && LayoutMath.scrollFromAnchor(tops30, h30, 20, 0, top[1], 1000f) >= 0f, "滚在顶上的留白里");
            } finally {
                Skins.removeListener(l);
                Skins.overrideForTest(UiThemeId.CLASSIC, null);
                Skins.apply(before);
            }
        });
    }

    private static float[] tops(int n, float h) {
        float[] t = new float[n];
        for (int i = 0; i < n; i++) {
            t[i] = 4f + i * (h + 2f);
        }
        return t;
    }

    private static float[] fill(int n, float v) {
        float[] t = new float[n];
        java.util.Arrays.fill(t, v);
        return t;
    }

    // ------------------------------------------------------------------ 列表状态

    @GameTest(template = EMPTY)
    public static void libraryStatePendingUntilFreshList(GameTestHelper helper) {
        run(helper, () -> {
            LibraryClientState st = LibraryClientState.offlineForTest();
            check(st.listPending() && st.listGen() == 0, "没拿到过列表时算还没到");
            // 保存框取过一次空列表、之后没订阅：摘要是旧的空列表
            st.requestList();
            st.onList(new S2CLibraryList(1, 10, 0, 1, List.of()));
            check(!st.listPending() && st.listGen() == 1 && !st.subscribed(), "收齐一份后不再算没到");
            // 结构库打开时重新取：手里是空的旧列表、新的还在路上，不能当成「还没有结构」
            st.requestList();
            check(st.listPending(), "空的旧列表 + 新列表在路上应算还没到");
            st.onList(new S2CLibraryList(2, 11, 0, 1, List.of(summary("a", "A", "", true, 8, 32, 1f, 1, 0))));
            check(!st.listPending() && st.listGen() == 2 && st.summaries().size() == 1, "新列表到了");
            // 手里有内容的旧列表照常显示，不退回骨架
            st.requestList();
            check(!st.listPending(), "有内容的旧列表刷新时照常显示");
        });
    }

    @GameTest(template = EMPTY)
    public static void libraryStateAssemblesPagesAndRenames(GameTestHelper helper) {
        run(helper, () -> {
            LibraryClientState st = LibraryClientState.offlineForTest();
            int[] fired = {0};
            List<RenamePair> renames = new ArrayList<>();
            st.addListener(() -> fired[0]++);
            st.addRenameListener(renames::add);
            st.onList(new S2CLibraryList(1, 10, 0, 2, List.of(summary("a", "A", "", true, 8, 32, 1f, 1, 0))));
            check(!st.loaded() && fired[0] == 0, "第一页到了还没齐，不算载入");
            st.onList(new S2CLibraryList(1, 10, 1, 2, List.of(summary("b", "B", "", true, 8, 32, 1f, 1, 0))));
            check(st.loaded() && st.summaries().size() == 2 && fired[0] == 1, "两页齐了才一次性换上");

            st.draftOrCreate("a");
            st.onChanged(new S2CLibraryChanged(11, List.of(summary("a2", "A", "", true, 8, 32, 1f, 2, 0)),
                    List.of("b"), List.of(new RenamePair("a", "a2"))));
            check(st.summary("a") == null && st.summary("a2") != null, "改名后摘要挂到新 ID");
            check(st.summary("b") == null, "删掉的不在了");
            check(renames.size() == 1 && renames.get(0).to().equals("a2"), "改名通知");
            check(st.draft("a") == null, "旧 ID 下没有草稿了");

            st.putSummaryForTest(summary("c", "C", "", false, 8, 32, 1f, 3, 0));
            check(st.summaries().size() == 2, "测试用摘要");
            st.reset();
            check(!st.loaded() && st.summaries().isEmpty(), "断线后清空");
        });
    }

    // ------------------------------------------------------------------ 群系、高度区间

    @GameTest(template = EMPTY)
    public static void biomeCoverageUnionMinusExclude(GameTestHelper helper) {
        run(helper, () -> {
            Set<String> all = Set.of("m:a", "m:b", "m:c", "m:d");
            Map<String, Set<String>> tags = Map.of("m:warm", Set.of("m:a", "m:b"), "m:wet", Set.of("m:b", "m:c"));
            check(BiomeCoverage.count(List.of(), List.of(), all, tags) == 4, "什么都没选 = 全部");
            check(BiomeCoverage.count(List.of("#m:warm"), List.of(), all, tags) == 2, "一个标签");
            check(BiomeCoverage.count(List.of("#m:warm", "#m:wet"), List.of(), all, tags) == 3, "并集");
            check(BiomeCoverage.count(List.of("#m:warm", "#m:wet"), List.of("m:b"), all, tags) == 2, "减去排除");
            check(BiomeCoverage.count(List.of(), List.of("#m:wet"), all, tags) == 2, "只排除时从全部里减");
            check(BiomeCoverage.count(List.of("#m:nope"), List.of(), all, tags) == 0, "认不出的标签算空");
        });
    }

    @GameTest(template = EMPTY)
    public static void heightRangesFollowDimension(GameTestHelper helper) {
        run(helper, () -> {
            int[] ug = HeightRanges.auto(-64, 384, false, 63, false);
            check(ug[0] == -48 && ug[1] == 31, "主世界地下 -48..31");
            int[] cave = HeightRanges.auto(-64, 384, false, 63, true);
            check(cave[0] == -48 && cave[1] == 47, "主世界洞穴 -48..47");
            int[] nug = HeightRanges.auto(0, 128, true, 32, false);
            check(nug[0] == 8 && nug[1] == 88, "下界地下 8..88");
            int[] ncave = HeightRanges.auto(0, 128, true, 32, true);
            check(ncave[0] == 32 && ncave[1] == 100, "下界洞穴 32..100");
            int[] end = HeightRanges.auto(0, 256, false, 0, false);
            check(end[0] == 16 && end[1] == 64, "末地算出空区间时用 [m + 16, m + 64]");
        });
    }

    // ------------------------------------------------------------------ 语言键

    private static JsonObject lang(String locale) throws Exception {
        String path = "/assets/" + SwIds.MODID + "/lang/" + locale + ".json";
        try (InputStream in = ScreensLogicTests.class.getResourceAsStream(path)) {
            check(in != null, "找不到 " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static final List<String> PREFIXES = List.of("library.", "detail.", "tab.", "overview.", "simple.",
            "pro.", "save.", "biome.", "dim.", "apply.", "confirm.", "toast.", "param.", "enum.", "trash.",
            "import.", "test.");

    private static Set<String> ownKeys(JsonObject o) {
        Set<String> out = new TreeSet<>();
        for (String k : o.keySet()) {
            for (String p : PREFIXES) {
                if (k.startsWith(Names.NS + p)) {
                    out.add(k);
                }
            }
        }
        return out;
    }

    @GameTest(template = EMPTY)
    public static void screensLangKeysMatch(GameTestHelper helper) {
        run(helper, () -> {
            Set<String> zh = ownKeys(lang("zh_cn"));
            Set<String> en = ownKeys(lang("en_us"));
            Set<String> onlyZh = new TreeSet<>(zh);
            onlyZh.removeAll(en);
            Set<String> onlyEn = new TreeSet<>(en);
            onlyEn.removeAll(zh);
            check(onlyZh.isEmpty() && onlyEn.isEmpty(), "中英键不一致：只有中文 " + onlyZh + "，只有英文 " + onlyEn);
            check(zh.size() > 600, "界面键数太少：" + zh.size());
            String ns = Names.NS;
            for (String k : List.of("library.title", "library.footer", "detail.generate", "tab.overview",
                    "overview.disabled", "simple.estimate", "simple.place.surface", "apply.pending",
                    "param.placement.spacing", "param.placement.spacing.help", "enum.height_mode.cave_floor",
                    "enum.adapt.beard_thin.desc", "biome.card.mountain", "dim.the_nether", "save.status.name_taken",
                    "test.status.check_failed", "toast.edit.conflict", "toast.action.relocate_fixed",
                    "trash.left", "import.dedicated_hint", "confirm.discard_title")) {
                check(zh.contains(ns + k), "缺少键 " + k);
            }
            // 枚举键和代码里的序列化名对得上
            for (SimplePlace p : SimplePlace.values()) {
                check(zh.contains(ns + "simple.place." + p.getSerializedName()), "缺少 simple.place." + p);
                check(zh.contains(ns + "overview.summary.place." + p.getSerializedName()),
                        "缺少 overview.summary.place." + p);
            }
            for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
                check(zh.contains(ns + "biome.card." + c.key()), "缺少 biome.card." + c.key());
            }
        });
    }

    // ---------------------------------------------------------------- 容器页（设计 15.3）

    private static pers.roinflam.structworkshop.data.ContainerInfo ci(int x, boolean lootable, int stacks, int count,
                                                                      String table) {
        return new pers.roinflam.structworkshop.data.ContainerInfo(new net.minecraft.core.BlockPos(x, 0, 0),
                ResourceLocation.fromNamespaceAndPath("minecraft", lootable ? "chest" : "furnace"), lootable, stacks, count, table);
    }

    @GameTest(template = EMPTY)
    public static void containerModelNowAndStats(GameTestHelper helper) {
        run(helper, () -> {
            var keepM = pers.roinflam.structworkshop.data.LootMode.KEEP;
            var tableM = pers.roinflam.structworkshop.data.LootMode.TABLE;
            var emptyM = pers.roinflam.structworkshop.data.LootMode.EMPTY;
            ResourceLocation def = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon");
            ResourceLocation t2 = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/shipwreck_treasure");
            // 0 带自带表的箱子、1 有物品的箱子、2 空箱子、3 有物品的熔炉、4 单设 table 带表的箱子、5 单设 empty 的熔炉、
            // 6 单设 table 的熔炉（放置时当原样）、7 单设 keep 的箱子
            List<pers.roinflam.structworkshop.data.ContainerInfo> list = List.of(
                    ci(0, true, 0, 0, "minecraft:chests/igloo_chest"), ci(1, true, 2, 9, ""), ci(2, true, 0, 0, ""),
                    ci(3, false, 1, 4, ""), ci(4, true, 1, 1, ""), ci(5, false, 1, 2, ""), ci(6, false, 1, 3, ""),
                    ci(7, true, 1, 6, ""));
            List<StructureEntry.LootOverride> ovs = List.of(
                    new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(4, 0, 0), tableM, t2),
                    new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(5, 0, 0), emptyM, null),
                    new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(6, 0, 0), tableM, null),
                    new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(7, 0, 0), keepM, null));
            String[][] want = {
                    {"STORED_TABLE", "ITEMS", "EMPTY", "ITEMS", "TABLE", "EMPTY", "ITEMS", "ITEMS"},
                    {"TABLE", "TABLE", "TABLE", "UNTOUCHED", "TABLE", "EMPTY", "ITEMS", "ITEMS"},
                    {"EMPTY", "EMPTY", "EMPTY", "UNTOUCHED", "TABLE", "EMPTY", "ITEMS", "ITEMS"}};
            pers.roinflam.structworkshop.data.LootMode[] whole = {keepM, tableM, emptyM};
            for (int w = 0; w < 3; w++) {
                StructureEntry.LootRules rules = new StructureEntry.LootRules(whole[w], def, ovs);
                var rows = ContainerModel.rows(rules, list);
                for (int k = 0; k < list.size(); k++) {
                    check(rows.get(k).now().kind().name().equals(want[w][k]), "整体 " + whole[w] + " 第 " + k
                            + " 个应是 " + want[w][k] + "，实际 " + rows.get(k).now());
                }
                if (w == 1) {
                    check(rows.get(0).now().table().equals(def.toString()), "跟随整体用默认表");
                    check(rows.get(4).now().table().equals(t2.toString()), "单设带表用自己的表");
                    var st = ContainerModel.stats(rules, list, 9, 10);
                    // 用表：0 1 2 4；清空：5；其余 3 6 7 原样；单设 4 个；缺方块 1 个；9 个只列了 8 个
                    check(st.table() == 4 && st.empty() == 1 && st.keep() == 3 && st.custom() == 4
                            && st.missing() == 1 && st.listed() == 8 && st.truncated(), "统计不对：" + st);
                }
            }
            StructureEntry.LootRules keepRules = new StructureEntry.LootRules(keepM, def, ovs);
            var rows = ContainerModel.rows(keepRules, list);
            var r1 = rows.get(1);
            check(r1.now().items() == 9 && r1.choice() == ContainerModel.Choice.FOLLOW && r1.tableAllowed(),
                    "有物品的箱子：9 件、跟随、能选表");
            check(!rows.get(3).tableAllowed(), "熔炉不能选战利品表");
            check(rows.get(5).choice() == ContainerModel.Choice.EMPTY, "单设清空的选项");
            check(ContainerModel.nowText(r1.now()).getString().length() > 0, "现在一行应有文字");
            check(!ContainerModel.stats(keepRules, list, 8, 8).truncated(), "全列出来时不算截断");
        });
    }

    @GameTest(template = EMPTY)
    public static void containerModelWriteBack(GameTestHelper helper) {
        run(helper, () -> {
            var tableM = pers.roinflam.structworkshop.data.LootMode.TABLE;
            ResourceLocation def = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/simple_dungeon");
            ResourceLocation t2 = ResourceLocation.fromNamespaceAndPath("minecraft", "chests/shipwreck_treasure");
            var pos = new net.minecraft.core.BlockPos(3, 1, 5);
            StructureEntry.LootRules base = new StructureEntry.LootRules(
                    pers.roinflam.structworkshop.data.LootMode.KEEP, def, List.of());
            StructureEntry.LootRules a = ContainerModel.choose(base, pos, ContainerModel.Choice.TABLE);
            check(a != null && a.overrides().size() == 1 && a.overrides().get(0).mode() == tableM
                    && a.overrides().get(0).table() == null, "刚选战利品表时不带表：" + a);
            StructureEntry.LootRules b = ContainerModel.pickTable(a, pos, t2);
            check(b.overrides().size() == 1 && t2.equals(b.overrides().get(0).table()), "选表后带上表：" + b);
            StructureEntry.LootRules c = ContainerModel.choose(b, pos, ContainerModel.Choice.EMPTY);
            check(c.overrides().size() == 1
                    && c.overrides().get(0).mode() == pers.roinflam.structworkshop.data.LootMode.EMPTY
                    && t2.equals(c.overrides().get(0).table()), "改成清空时表留着：" + c);
            StructureEntry.LootRules d = ContainerModel.choose(c, pos, ContainerModel.Choice.TABLE);
            check(t2.equals(d.overrides().get(0).table()), "切回战利品表还记得原来的表");
            StructureEntry.LootRules e = ContainerModel.choose(d, pos, ContainerModel.Choice.FOLLOW);
            check(e.overrides().isEmpty(), "改回跟随后列表里没有这一项：" + e);
            // 旧文件里同一坐标两条：改一次只留一条，放在原来第一条的位置，表用生效的那条
            var other = new net.minecraft.core.BlockPos(0, 0, 0);
            StructureEntry.LootRules dup = new StructureEntry.LootRules(base.mode(), def, List.of(
                    new StructureEntry.LootOverride(pos, tableM, def), new StructureEntry.LootOverride(other, tableM, null),
                    new StructureEntry.LootOverride(pos, tableM, t2)));
            StructureEntry.LootRules f = ContainerModel.choose(dup, pos, ContainerModel.Choice.KEEP);
            check(f.overrides().size() == 2 && f.overrides().get(0).pos().equals(pos)
                    && t2.equals(f.overrides().get(0).table()), "重复坐标应合成一条：" + f.overrides());
            // 256 条满了：新坐标加不进去，已有的照样能改、能删
            List<StructureEntry.LootOverride> full = new ArrayList<>();
            for (int i = 0; i < StructureEntry.LootRules.MAX_OVERRIDES; i++) {
                full.add(new StructureEntry.LootOverride(new net.minecraft.core.BlockPos(i, 9, 0), tableM, null));
            }
            StructureEntry.LootRules fr = new StructureEntry.LootRules(base.mode(), def, full);
            var known = new net.minecraft.core.BlockPos(0, 9, 0);
            check(ContainerModel.choose(fr, pos, ContainerModel.Choice.EMPTY) == null, "第 257 条应加不进去");
            check(ContainerModel.pickTable(fr, pos, t2) == null, "第 257 条选表也加不进去");
            check(!ContainerModel.canSet(fr, pos) && ContainerModel.canSet(fr, known), "满了以后只有已经设过的能改");
            check(ContainerModel.choose(fr, known, ContainerModel.Choice.EMPTY) != null, "已有的照样能改");
            check(ContainerModel.choose(fr, known, ContainerModel.Choice.FOLLOW).overrides().size()
                    == StructureEntry.LootRules.MAX_OVERRIDES - 1, "已有的能删");
        });
    }

    // ---------------------------------------------------------------- 缺失方块处理（设计 15.4）

    @GameTest(template = EMPTY)
    public static void remapDraftChoicesAndJson(GameTestHelper helper) {
        run(helper, () -> {
            ResourceLocation oak = ResourceLocation.fromNamespaceAndPath("minecraft", "oak_stairs");
            ResourceLocation stone = ResourceLocation.fromNamespaceAndPath("minecraft", "stone");
            List<MissingKind> kinds = List.of(
                    new MissingKind("somemod:lamp", 40, 2, RemapAction.VOID, null),
                    new MissingKind("somemod:fancy_stairs", 12, 1, RemapAction.REPLACE, oak),
                    new MissingKind("othermod:pipe", 3, 1, RemapAction.KEEP, null));
            RemapDraft d = new RemapDraft(kinds, 2);
            check(d.size() == 3 && !d.empty() && d.moreKinds() == 2, "三行、另有两种没列出");
            check(d.row(0).choice().equals(RemapRule.VOID) && d.row(1).choice().equals(RemapRule.replace(oak))
                    && d.row(2).choice().equals(RemapRule.KEEP), "初始值应取记住的规则");
            check(!d.dirty(), "没改过");
            RemapDraft.Stats st = d.stats();
            check(st.replaced() == 1 && st.voided() == 1 && st.kept() == 1 && st.blocks() == 55 && st.more() == 2,
                    "统计不对：" + st);

            d.replace(2, stone);
            check(d.row(2).changed() && d.dirty() && d.stats().replaced() == 2, "逐行改成换成");
            d.allClear();
            check(d.stats().voided() == 3, "全部清空");
            d.allReplace(stone);
            check(d.rows().stream().allMatch(r -> r.choice().equals(RemapRule.replace(stone))), "全部换成");
            d.allKeep();
            check(d.stats().kept() == 3 && d.stats().replaced() == 0, "全部保留");

            // 生成的 JSON 带上每一种，保留的是 null
            d.clear(0);
            JsonObject o = JsonParser.parseString(d.rulesJson()).getAsJsonObject();
            check(o.size() == 3 && o.get("somemod:lamp").getAsString().isEmpty() && o.get("othermod:pipe").isJsonNull()
                    && o.get("somemod:fancy_stairs").isJsonNull(), "JSON 应列出每一种：" + o);
            check(new ArrayList<>(d.rules().keySet()).equals(List.of("somemod:lamp", "somemod:fancy_stairs",
                    "othermod:pipe")), "顺序和列表一样");

            d.markInvalid("somemod:fancy_stairs");
            check("somemod:fancy_stairs".equals(d.invalid()), "标出不行的那一行");
            d.clear(0);
            check(d.invalid() != null, "改别的行不清标记");
            d.replace(d.indexOf("somemod:fancy_stairs"), oak);
            check(d.invalid() == null, "改了那一行标记清掉");
            d.reset();
            check(!d.dirty(), "回到记住的规则");
            check(new RemapDraft(List.of(), 0).empty() && !new RemapDraft(List.of(), 1).empty(),
                    "没列出的也算有缺失方块");

            // 离线时发不出去：当场按失败回调，返回 0
            LibraryClientState off = LibraryClientState.offlineForTest();
            LibraryClientState.ProbeReply[] got = new LibraryClientState.ProbeReply[1];
            int req = off.probeRemap(RemapSource.IMPORT_FILES, List.of("a.nbt"), null, r -> got[0] = r);
            check(req == 0 && got[0] != null && got[0].error() == ReqError.ERROR, "离线时应当场失败");
            LibraryClientState.ApplyReply[] ap = new LibraryClientState.ApplyReply[1];
            List<String> tooMany = new ArrayList<>();
            for (int i = 0; i < 33; i++) {
                tooMany.add("f" + i + ".nbt");
            }
            off.applyRemap(RemapSource.IMPORT_FILES, tooMany, d, null, r -> ap[0] = r);
            check(ap[0] != null && ap[0].error() == ReqError.ERROR, "超过 32 个名字不发");
        });
    }
}
