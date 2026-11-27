package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.library.EditService;
import pers.roinflam.structworkshop.library.EntryOps;
import pers.roinflam.structworkshop.library.Ids;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.library.TrashService;
import pers.roinflam.structworkshop.library.Transfers;

/**
 * 结构库的几处防护：撤销标记看结构 ID、文件操作进行中不收参数修改、ID 不以点结尾、恢复找不到文件时不删回收站目录、
 * 不覆盖磁盘上还没重载进来的同名文件、每人传输队列有上限。
 */
public final class LibraryGuardTests {
    private static final String EMPTY = "empty";

    private LibraryGuardTests() {
    }

    @GameTest(template = EMPTY)
    public static void revokeFollowsStructureId(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                LibraryStore store = env.lib().store();
                String hash = store.get("hut").fileHash();
                EntryOps.Result dup = env.lib().ops().duplicate("hut", "hut_2", "T").join();
                check(dup.ok() && store.get("hut_2").fileHash().equals(hash), "复制品应该和原件同一个模板");

                // 删复制品并撤销：原件照常放，复制品的不放
                check(env.lib().trash().delete("hut_2", "T", true).join().ok(), "删除复制品没成功");
                check(!env.lib().isRevoked(hash, "hut"), "删的是复制品，原件的 piece 不该被撤销");
                check(env.lib().isRevoked(hash, "hut_2"), "复制品的 piece 应该被撤销");

                // 删原件并撤销，再从回收站恢复：恢复后照常放
                check(env.lib().trash().delete("hut", "T", true).join().ok(), "删除原件没成功");
                check(env.lib().isRevoked(hash, "hut"), "删了并撤销后原件的 piece 不该再放");
                String key = env.lib().trash().listNow().stream().filter(i -> i.id().equals("hut")).findFirst()
                        .orElseThrow().key();
                check(env.lib().trash().restore(key, null, "T").join().ok(), "恢复没成功");
                check(!env.lib().isRevoked(hash, "hut"), "恢复以后原件的 piece 应该照常放");
                check(env.lib().isRevoked(hash, "hut_2"), "复制品还在回收站里，照样撤销");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void editsWaitForFileOps(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            LibraryStore store = env.lib().store();
            try {
                int rev = store.entry("hut").revision();
                Map<String, JsonElement> change = Map.of("placement.spacing", new JsonPrimitive(40));
                store.markBusy("hut");
                EditService.Outcome o = env.lib().edits().patch("hut", rev, change, true, "T");
                check(o.status() == EditStatus.BUSY, "改 ID / 删除进行中修改应回 BUSY：" + o.status());
                check(env.lib().edits().commit("hut", e -> e.withEnabled(false), "T") == null,
                        "改 ID / 删除进行中直接改也不该生效");
                check(store.entry("hut").revision() == rev, "进行中的修改不该落盘");
                store.clearBusy("hut");
                o = env.lib().edits().patch("hut", rev, change, true, "T");
                check(o.status() == EditStatus.OK, "做完以后修改应该照常：" + o.status());
            } finally {
                store.clearBusy("hut");
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void idsNeverEndWithDot(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            check(!Ids.valid("tower_v1.") && !Ids.valid(".") && !Ids.valid(".."), "以点结尾的 ID 不该合规");
            check(Ids.valid("tower.v1") && Ids.valid(".hidden_ok") && Ids.valid("a"), "中间、开头的点照样可以");
            check(Ids.slug("Tower v1.").equals("tower_v1"), "slug 应去掉结尾的点：" + Ids.slug("Tower v1."));
            check(Ids.slug("...").isEmpty(), "全是点的 slug 应为空");
            check(Ids.sanitize("hut.").equals("hut") && Ids.sanitize("..").equals("structure"),
                    "清洗应去掉结尾的点：" + Ids.sanitize("hut.") + " / " + Ids.sanitize(".."));
            check(!Ids.TRASH_KEY.matcher("20261101-000000_hut.").matches(), "回收站键里的 ID 同样不许以点结尾");
        });
    }

    /** Windows 设备名（带不带扩展名）不能当 ID、新 ID、恢复名；由名字推出来的 ID 自动避开。 */
    @GameTest(template = EMPTY)
    public static void idsRejectWindowsDeviceNames(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (String bad : new String[]{"con", "prn", "aux", "nul", "com1", "com9", "lpt1", "lpt9", "con.a",
                    "nul.json.x"}) {
                check(!Ids.valid(bad), "设备名不该合规：" + bad);
            }
            for (String ok : new String[]{"console", "com0", "lpt10", "con_", "nul_.x", "a.con", "auxiliary"}) {
                check(Ids.valid(ok), "不是设备名的应照常合规：" + ok);
            }
            check(Ids.slug("CON").equals("con_") && Ids.slug("Nul.House").equals("nul_.house"),
                    "名字推出的 ID 应避开设备名：" + Ids.slug("CON") + " / " + Ids.slug("Nul.House"));
            check(Ids.sanitize("COM1").equals("com1_") && Ids.valid(Ids.sanitize("lpt3.x")),
                    "清洗应避开设备名：" + Ids.sanitize("COM1") + " / " + Ids.sanitize("lpt3.x"));

            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                EntryOps.Result ren = env.lib().ops().renameId("hut", "aux", "T").join();
                check(!ren.ok() && "valid.bad_id".equals(ren.error()), "改 ID 成设备名应拒绝：" + ren.error());
                EntryOps.Result dup = env.lib().ops().duplicate("hut", "lpt1", "T").join();
                check(!dup.ok() && "valid.bad_id".equals(dup.error()), "复制成设备名应拒绝：" + dup.error());
                check(env.lib().trash().delete("hut", "T", false).join().ok(), "删除没成功");
                String key = env.lib().trash().listNow().get(0).key();
                TrashService.Result r = env.lib().trash().restore(key, "nul", "T").join();
                check(!r.ok() && "valid.bad_id".equals(r.error()), "恢复成设备名应拒绝：" + r.error());
                check(!Files.exists(root.resolve("structures").resolve("nul.swt")), "不该建出设备名的文件");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void restoreKeepsTrashWhenFilesMissing(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(env.lib().trash().delete("hut", "T", false).join().ok(), "删除没成功");
                String key = env.lib().trash().listNow().get(0).key();
                Path dir = root.resolve("trash").resolve(key);
                // 文件名和键里的 ID 对不上（Windows 去掉结尾的点就是这样）
                Files.move(dir.resolve("hut.swt"), dir.resolve("hut..swt"));
                Files.move(dir.resolve("hut.json"), dir.resolve("hut..json"));
                TrashService.Result r = env.lib().trash().restore(key, null, "T").join();
                check(!r.ok(), "找不到文件时恢复应该失败");
                check(Files.isRegularFile(dir.resolve("hut..swt")) && Files.isRegularFile(dir.resolve("hut..json")),
                        "什么都没挪出来时回收站目录和文件都要留着");
                check(!env.lib().store().isBusy("hut"), "失败后不该一直占着 ID");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void newIdsSkipFilesOnDisk(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                // 启动之后才手动拷进来、还没重载的一对文件
                Path s = root.resolve("structures");
                Files.copy(s.resolve("hut.swt"), s.resolve("structure_001.swt"));
                Files.copy(s.resolve("hut.json"), s.resolve("structure_001.json"));
                byte[] before = Files.readAllBytes(s.resolve("structure_001.json"));
                LibraryStore store = env.lib().store();
                check(!store.contains("structure_001") && store.usedIds().contains("structure_001"),
                        "磁盘上已有的文件应该算占用");
                check(Ids.nextNumbered(store.usedIds()).equals("structure_002"), "自动编号不该分到磁盘上已有的");
                EntryOps.Result dup = env.lib().ops().duplicate("hut", "structure_001", "T").join();
                check(!dup.ok() && "msg.id_taken".equals(dup.error()), "复制到磁盘上已有的 ID 应回 id_taken：" + dup);
                check(java.util.Arrays.equals(before, Files.readAllBytes(s.resolve("structure_001.json"))),
                        "拷进来的文件不该被覆盖");
                EntryOps.Result ren = env.lib().ops().renameId("hut", "structure_001", "T").join();
                check(!ren.ok() && store.contains("hut"), "改 ID 到磁盘上已有的 ID 应失败");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void transferQueueIsBounded(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            int oldMax = SwConfig.NETWORK_MAX_PREVIEW_BYTES.get();
            try {
                Transfers tr = env.lib().transfers();
                tr.setWritable(x -> false);
                SwConfig.NETWORK_MAX_PREVIEW_BYTES.set(100_000);
                Vec3i size = new Vec3i(1, 1, 1);
                for (int i = 0; i < Transfers.MAX_QUEUED; i++) {
                    check(tr.enqueue(p, i, "0123456789abcdef", TransferKind.TEMPLATE, "a.swt", new byte[10], size),
                            "前 " + Transfers.MAX_QUEUED + " 个应该排得进去");
                }
                check(tr.full(p.getUUID()), "条数到上限应该算满");
                check(!tr.enqueue(p, 99, "0123456789abcdef", TransferKind.TEMPLATE, "a.swt", new byte[10], size),
                        "条数到上限后不该再排");
                check(tr.queued(p.getUUID()) == Transfers.MAX_QUEUED, "队列长度不对：" + tr.queued(p.getUUID()));

                // 字节上限：空队列总能排一个大的，之后没发出去的字节不许超过两倍
                tr.forget(p.getUUID());
                check(tr.enqueue(p, 1, "0123456789abcdef", TransferKind.EXPORT_FILE, "a.nbt", new byte[150_000],
                        size), "空队列应该能排一个大文件");
                check(!tr.enqueue(p, 2, "0123456789abcdef", TransferKind.TEMPLATE, "a.swt", new byte[60_000],
                        size), "没发出去的字节超过上限时不该再排");
                check(tr.enqueue(p, 3, "0123456789abcdef", TransferKind.TEMPLATE, "a.swt", new byte[40_000], size),
                        "没超上限的应该照常排");
            } finally {
                SwConfig.NETWORK_MAX_PREVIEW_BYTES.set(oldMax);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }
}
