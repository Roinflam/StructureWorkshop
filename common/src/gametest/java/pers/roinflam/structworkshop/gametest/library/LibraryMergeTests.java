package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.EditService;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;

/**
 * 多人同时修改（设计 6.8）：改不同路径合并、同一路径冲突、force 覆盖、base 等于当前直接 OK、
 * OK / MERGED 都带回整份 JSON、记录丢了（重启）一律冲突、列表开关和重载发现文件变了都会让旧草稿冲突、
 * 改 ID 时订阅者收到改名映射。
 */
public final class LibraryMergeTests {
    private static final String EMPTY = "empty";

    private LibraryMergeTests() {
    }

    private static Map<String, JsonElement> change(String path, Object v) {
        JsonElement e = v instanceof Number n ? new JsonPrimitive(n) : v instanceof Boolean b ? new JsonPrimitive(b)
                : new JsonPrimitive(String.valueOf(v));
        return Map.of(path, e);
    }

    @GameTest(template = EMPTY)
    public static void mergeConflictForce(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                EditService ed = env.lib().edits();
                int base = env.lib().store().entry("hut").revision();
                EditService.Outcome a = ed.patch("hut", base, change("placement.spacing", 40), false, "Alex");
                check(a.status() == EditStatus.OK && a.newRevision() == base + 1, "base 等于当前应直接 OK：" + a);
                check(a.currentJson() != null && EntryCodecs.readJson(a.currentJson()).entry().placement().spacing() == 40,
                        "OK 应带回应用后的整份 JSON");
                EditService.Outcome b = ed.patch("hut", base, change("placement.separation", 10), false, "Steve");
                check(b.status() == EditStatus.MERGED && b.by().equals("Alex"), "改不同路径应合并，并说明和谁合并：" + b);
                StructureEntry merged = EntryCodecs.readJson(b.currentJson()).entry();
                check(merged.placement().spacing() == 40 && merged.placement().separation() == 10,
                        "MERGED 带回的 JSON 应包含两个人的修改");
                EditService.Outcome c = ed.patch("hut", base, change("placement.spacing", 50), false, "Steve");
                check(c.status() == EditStatus.CONFLICT && c.conflictPaths().equals(List.of("placement.spacing"))
                        && c.by().equals("Alex") && c.currentJson() != null, "同一路径应冲突并带冲突路径：" + c);
                check(env.lib().store().entry("hut").placement().spacing() == 40, "冲突不该改动参数");
                EditService.Outcome d = ed.patch("hut", base, change("placement.spacing", 50), true, "Steve");
                check(d.status() == EditStatus.OK && env.lib().store().entry("hut").placement().spacing() == 50,
                        "force 应直接覆盖");
                EditService.Outcome bad = ed.patch("hut", d.newRevision(), change("template.hash", "x"), false, "S");
                check(bad.status() == EditStatus.INVALID, "template.* 不允许改");
                EditService.Outcome inv = ed.patch("hut", d.newRevision(), change("placement.separation", 999), false, "S");
                check(inv.status() == EditStatus.INVALID && !inv.errors().isEmpty(), "校验器不过应回 INVALID");

                // 重启之后修改记录清空：base 落后一律冲突，冲突路径为空
                int cur = env.lib().store().entry("hut").revision();
                ed.clear();
                EditService.Outcome e = ed.patch("hut", cur - 1, change("meta.notes", "n"), false, "S");
                check(e.status() == EditStatus.CONFLICT && e.conflictPaths().isEmpty(), "记录缺失时应冲突：" + e);
                EditService.Outcome f = ed.patch("hut", cur + 5, change("meta.notes", "n"), false, "S");
                check(f.status() == EditStatus.CONFLICT, "base 比当前还新也应冲突");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void actionAndReloadMakeOldDraftsConflict(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                EditService ed = env.lib().edits();
                int base = env.lib().store().entry("hut").revision();
                check(env.lib().ops().setEnabled("hut", false, "Alex").ok(), "停用失败");
                check(env.lib().store().entry("hut").revision() == base + 1, "列表开关也要 revision + 1");
                EditService.Outcome o = ed.patch("hut", base, change("enabled", true), false, "Steve");
                check(o.status() == EditStatus.CONFLICT && o.conflictPaths().contains("enabled"),
                        "停用之后旧草稿改 enabled 应冲突：" + o);

                // 手改 .json：重载发现内容变了，revision + 1，旧草稿提交冲突
                int before = env.lib().store().entry("hut").revision();
                Path json = root.resolve("structures/hut.json");
                String text = Files.readString(json, StandardCharsets.UTF_8).replace("\"spacing\": 32", "\"spacing\": 64");
                Files.writeString(json, text, StandardCharsets.UTF_8);
                env.lib().store().reloadAll("", s -> {
                });
                StructureEntry now = env.lib().store().entry("hut");
                check(now.placement().spacing() == 64 && now.revision() == before + 1,
                        "重载应读到手改的值并 revision + 1，实际 " + now.placement().spacing() + " / " + now.revision());
                EditService.Outcome p = ed.patch("hut", before, change("meta.notes", "x"), false, "Steve");
                check(p.status() == EditStatus.CONFLICT, "重载发现文件变了之后旧草稿应冲突：" + p);

                // 没改动的重载不动 revision
                env.lib().store().reloadAll("", s -> {
                });
                check(env.lib().store().entry("hut").revision() == before + 1, "内容没变的重载不该加 revision");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void renameIdSendsMapping(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "hut", "Hut", LbKit.sampleTemplate(0), true);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            var ops = p.server.getPlayerList().getOps();
            ops.add(new ServerOpListEntry(p.getGameProfile(), 2, false));
            try {
                env.lib().subs().setOpen(p, true);
                env.out().clear();
                check(env.lib().ops().renameId("hut", "cabin", "Alex").join().ok(), "改名失败");
                List<S2CLibraryChanged> pk = env.out().of(S2CLibraryChanged.class);
                check(!pk.isEmpty() && pk.get(0).renamed().equals(List.of(new RenamePair("hut", "cabin"))),
                        "改名应带「旧 ID → 新 ID」映射：" + pk);
                check(!pk.get(0).removed().contains("hut"), "改名不该当成删除");
                check(pk.get(0).upserted().stream().anyMatch(s -> s.id().equals("cabin")), "新 ID 应在 upserted 里");
                // 路径记录跟着搬过去：旧 ID 上的记录在新 ID 下照样能合并
                int rev = env.lib().store().entry("cabin").revision();
                EditService.Outcome o = env.lib().edits().patch("cabin", rev - 1, change("meta.notes", "n"), false, "S");
                check(o.status() == EditStatus.MERGED, "改名后路径记录应跟着搬：" + o);
            } finally {
                ops.remove(p.getGameProfile());
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }
}
