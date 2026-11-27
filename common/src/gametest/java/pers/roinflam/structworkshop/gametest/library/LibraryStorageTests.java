package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.EntryOps;
import pers.roinflam.structworkshop.library.Ids;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.library.TrashService;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 结构库存储（设计 4.1~4.5）：新建 / 读回 / 改名 / 复制 / 删除进回收站 / 恢复 / 彻底删除，history 份数，
 * 手放进来的各种文件，参数文件语法错时保留上次读成功的版本，ID 生成与重名口径。
 */
public final class LibraryStorageTests {
    private static final String EMPTY = "empty";

    private LibraryStorageTests() {
    }

    @GameTest(template = EMPTY)
    public static void lifecycleInTempDir(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            StructureEntry written = LbKit.writePair(root, "hut", "海边小屋", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                LibraryStore store = env.lib().store();
                check(store.contains("hut"), "开服后应读到 hut");
                check(store.snapshot().usable().size() == 1, "启用且模板完好的条目应进 usable");
                StructureEntry e = store.entry("hut");
                check(e.template().hash().equals(written.template().hash()) && e.meta().name().equals("海边小屋"),
                        "读回的参数和写的不一样");

                // 复制：默认停用、换了位置种子、名称加序号
                EntryOps.Result copy = env.lib().ops().duplicate("hut", null, "T").join();
                check(copy.ok() && copy.id().equals("hut_2"), "复制应得到 hut_2，实际 " + copy);
                StructureEntry c = store.entry("hut_2");
                check(!c.enabled() && c.placement().salt() == StructureEntry.saltFor("hut_2")
                        && c.meta().name().equals("海边小屋 (2)"), "复制品应停用、重算 salt、名称加序号");
                check(Files.isRegularFile(root.resolve("structures/hut_2.swt"))
                        && Files.isRegularFile(root.resolve("structures/hut_2.json")), "复制后应有一对文件");

                // 改 ID：文件跟着改名，salt 不变
                int salt = c.placement().salt();
                EntryOps.Result ren = env.lib().ops().renameId("hut_2", "cabin", "T").join();
                check(ren.ok() && store.contains("cabin") && !store.contains("hut_2"), "改名没生效");
                check(store.entry("cabin").placement().salt() == salt, "改名不该改 salt");
                check(!Files.exists(root.resolve("structures/hut_2.json"))
                        && Files.isRegularFile(root.resolve("structures/cabin.swt")), "改名后旧文件应不在、新文件应在");

                // 删除进回收站 → 恢复
                TrashService.Result del = env.lib().trash().delete("cabin", "T", false).join();
                check(del.ok() && !store.contains("cabin"), "删除没生效");
                List<TrashService.TrashItem> trash = env.lib().trash().listNow();
                check(trash.size() == 1 && trash.get(0).id().equals("cabin") && trash.get(0).by().equals("T"),
                        "回收站里应有一项 cabin");
                check(Files.isRegularFile(root.resolve("trash").resolve(trash.get(0).key()).resolve("deleted.json")),
                        "回收站目录里应有 deleted.json");
                check(store.usedIds().contains("cabin"), "回收站里的 ID 不该被编号复用");
                TrashService.Result res = env.lib().trash().restore(trash.get(0).key(), null, "T").join();
                check(res.ok() && store.contains("cabin") && env.lib().trash().listNow().isEmpty(), "恢复没生效");
                check(store.entry("cabin").template().hash().equals(written.template().hash()), "恢复后模板不对");

                // 再删 → 彻底删除
                env.lib().trash().delete("cabin", "T", false).join();
                String key = env.lib().trash().listNow().get(0).key();
                check(Ids.TRASH_KEY.matcher(key).matches(), "回收站键格式不对：" + key);
                int purged = env.lib().trash().purge(key).join();
                check(purged == 1 && env.lib().trash().listNow().isEmpty()
                        && !Files.exists(root.resolve("trash").resolve(key)), "彻底删除没生效");

                // 重载一遍，状态和文件一致
                int[] total = {-1};
                store.reloadAll("T", s -> total[0] = s.total());
                check(total[0] == 1 && store.contains("hut"), "重载后应只剩 hut，实际 " + total[0]);
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void historyKeepsOnlyN(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "tower", "塔", LbKit.sampleTemplate(0), false);
            LbKit.Env env = LbKit.start(helper, root);
            int old = SwConfig.STORAGE_HISTORY_KEEP.get();
            SwConfig.STORAGE_HISTORY_KEEP.set(2);
            try {
                for (int i = 1; i <= 4; i++) {
                    env.lib().ops().writePair("tower", LbKit.sampleTemplate(i), true, w -> null);
                }
                Path h = root.resolve("history/tower");
                long n;
                try (var s = Files.list(h)) {
                    n = s.filter(p -> p.toString().endsWith(".swt")).count();
                }
                check(n == 2, "history 应只留 2 份，实际 " + n);
            } finally {
                SwConfig.STORAGE_HISTORY_KEEP.set(old);
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void handPlacedFiles(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            Path dir = root.resolve("structures");
            // 只有 .swt
            LbKit.writePair(root, "only_swt", "x", LbKit.sampleTemplate(1), true);
            Files.delete(dir.resolve("only_swt.json"));
            // 只有 .json
            LbKit.writePair(root, "only_json", "y", LbKit.sampleTemplate(2), true);
            Files.delete(dir.resolve("only_json.swt"));
            // 文件名不合规
            Files.write(dir.resolve("小屋.swt"), SwTemplateIO.write(LbKit.sampleTemplate(3)).gzip());
            // .swt 读不出来
            LbKit.writePair(root, "broken", "z", LbKit.sampleTemplate(0), true);
            Files.write(dir.resolve("broken.swt"), new byte[]{1, 2, 3, 4});
            // 第一次就语法错、没有可用版本
            Files.writeString(dir.resolve("bad_first.json"), "{ \"format\": 1,\n  \"id\": ", StandardCharsets.UTF_8);
            // 子文件夹忽略
            Files.createDirectories(dir.resolve("sub"));
            LbKit.writePair(root, "good", "好", LbKit.sampleTemplate(0), true);

            LbKit.Env env = LbKit.start(helper, root);
            try {
                LibraryStore store = env.lib().store();
                StructureEntry swtOnly = store.entry("only_swt");
                check(swtOnly != null && !swtOnly.enabled() && Files.isRegularFile(dir.resolve("only_swt.json")),
                        "只有 .swt 时应生成停用的默认参数");
                check((store.get("only_swt").flags() & EntrySummary.NEW_IMPORT) != 0, "应标「新导入，未启用」");
                check((store.get("only_json").flags() & EntrySummary.TEMPLATE_MISSING) != 0
                        && !store.get("only_json").usable(), "只有 .json 应标模板缺失、不参与生成");
                check(!Files.exists(dir.resolve("小屋.swt")), "不合规的文件名应被改掉");
                String renamed = null;
                for (LibraryStore.StoredItem it : store.items()) {
                    if (it.entry() != null && it.entry().meta().name().equals("小屋")) {
                        renamed = it.id;
                    }
                }
                check(renamed != null && Ids.valid(renamed) && Files.isRegularFile(dir.resolve(renamed + ".swt")),
                        "改名后的 ID 不对：" + renamed);
                check((store.get("broken").flags() & EntrySummary.TEMPLATE_BROKEN) != 0
                        && !store.get("broken").usable(), ".swt 读不出应标出来、不参与生成");
                check(store.get("bad_first") != null && store.get("bad_first").entry() == null
                        && (store.get("bad_first").flags() & EntrySummary.JSON_BROKEN) != 0,
                        "第一次就语法错的应标参数文件格式不对");
                check(!store.contains("sub"), "子文件夹应忽略");
                Set<String> usable = Set.copyOf(store.snapshot().usable().stream().map(StructureEntry::id).toList());
                check(usable.equals(Set.of("good")), "只有 good 应参与生成，实际 " + usable);

                // .json 语法错：保留上次读成功的版本
                StructureEntry before = store.entry("good");
                Files.writeString(dir.resolve("good.json"), "{\n  \"format\": 1,\n  oops\n}", StandardCharsets.UTF_8);
                store.reloadAll("T", s -> {
                });
                LibraryStore.StoredItem g = store.get("good");
                check(g.entry() != null && g.entry().template().hash().equals(before.template().hash()),
                        "语法错时应继续用上次读成功的版本");
                check((g.flags() & EntrySummary.JSON_BROKEN) != 0 && g.jsonLine() >= 1, "应标出语法错和行号");
                check(store.snapshot().usable().stream().anyMatch(e -> e.id().equals("good")),
                        "继续用旧版本时照常参与生成");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void idGenerationAndNameKey(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            check(Ids.slug("海边小屋").isEmpty(), "纯中文名的 slug 应为空");
            check(Ids.slug("Seaside Hut 2").equals("seaside_hut_2"), "slug 规则不对：" + Ids.slug("Seaside Hut 2"));
            check(Ids.nextNumbered(Set.of()).equals("structure_001"), "第一个编号应是 structure_001");
            check(Ids.nextNumbered(Set.of("structure_001", "structure_003")).equals("structure_002"),
                    "应取没用过的最小号");
            check(Ids.nameKey("  海边小屋 ").equals(Ids.nameKey("海边小屋"))
                    && Ids.nameKey("Hut").equals(Ids.nameKey(" hUT ")), "名称比较应忽略首尾空白和大小写");
            check(Ids.suggest("hut", Set.of("hut", "hut_2")).equals("hut_3"), "ID 建议不对");
            check(Ids.sanitize("小屋").equals("structure") && Ids.sanitize("My House").equals("my_house"),
                    "清洗规则不对");

            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check("hut".equals(env.lib().store().findByName("  hUT ", null)), "重名查找应忽略大小写和空白");
                check(env.lib().store().findByName("Hut", "hut") == null, "更新自己时不算重名");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }
}
