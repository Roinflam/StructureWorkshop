package pers.roinflam.structworkshop.gametest.overrides;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.Level;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.overrides.Baseline;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverrideCodec;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.OverridesStore;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;

/** 改动表的读写、范围校验、修订号（设计 17.15 的 2、3）。 */
public final class StoreTests {
    private static final String EMPTY = "empty";
    private static final ResourceLocation VILLAGES = ResourceLocation.fromNamespaceAndPath("minecraft", "villages");
    private static final ResourceLocation PYRAMID = ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid");

    private StoreTests() {
    }

    private interface Body {
        void run(Path dir) throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        Path dir = null;
        try {
            Files.createDirectories(Path.of("structworkshop-test").toAbsolutePath());
            dir = Files.createTempDirectory(Path.of("structworkshop-test").toAbsolutePath(), "ov");
            body.run(dir);
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            if (dir != null) {
                try {
                    IoExecutor.deleteTree(dir);
                } catch (Exception ignored) {
                    // 测试目录删不掉不影响结果
                }
            }
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    static OverridesStore store(GameTestHelper helper, Path dir) {
        OverridesStore s = new OverridesStore(dir.resolve("overrides.json"), dir.resolve("overrides.json.broken"),
                dir.resolve("overrides.json.bak"), IoExecutor.direct());
        s.load();
        s.setBaseline(Baseline.build(helper.getLevel().getServer().registryAccess(), VanillaAccess.get()));
        return s;
    }

    private static JsonObject ch(Object... kv) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < kv.length; i += 2) {
            Object v = kv[i + 1];
            String k = (String) kv[i];
            if (v == null) {
                o.add(k, JsonNull.INSTANCE);
            } else if (v instanceof Number n) {
                o.addProperty(k, n);
            } else if (v instanceof Boolean b) {
                o.addProperty(k, b);
            } else if (v instanceof JsonElement j) {
                o.add(k, j);
            } else {
                o.addProperty(k, v.toString());
            }
        }
        return o;
    }

    @GameTest(template = EMPTY)
    public static void roundTripThroughFile(GameTestHelper helper) {
        run(helper, dir -> {
            OverridesStore s = store(helper, dir);
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40, "frequency", 0.8)).status()
                    == NativeEditStatus.OK, "改村庄间距应成功");
            check(s.submit(null, NativeKind.STRUCTURE, PYRAMID, 0, false, ch("enabled", false)).status()
                    == NativeEditStatus.OK, "关沙漠神殿应成功");
            check(s.submit(null, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, 0, false, ch("spacing.scale", 2.0))
                    .status() == NativeEditStatus.OK, "改统一倍率应成功");
            String text = Files.readString(dir.resolve("overrides.json"), StandardCharsets.UTF_8);
            OverridesSnapshot read = OverrideCodec.read(text).data();
            check(read.sets().get(VILLAGES).spacing() == 40, "文件里的间距应是 40");
            check(read.sets().get(VILLAGES).frequency() == 0.8f, "文件里的概率应是 0.8");
            check(Boolean.FALSE.equals(read.structures().get(PYRAMID).enabled()), "文件里神殿应是关着的");
            check(read.global().scale() == 2f, "文件里的倍率应是 2");

            OverridesStore again = store(helper, dir);
            check(again.data().sets().equals(s.data().sets()) && again.data().global().equals(s.data().global()),
                    "重新读进来的表应和写出去的一样");
        });
    }

    @GameTest(template = EMPTY)
    public static void rangesAreChecked(GameTestHelper helper) {
        run(helper, dir -> {
            OverridesStore s = store(helper, dir);
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 5000)).status()
                    == NativeEditStatus.INVALID, "间距 5000 超出范围");
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("frequency", 1.5)).status()
                    == NativeEditStatus.INVALID, "概率 1.5 超出范围");
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("separation", 34)).status()
                    == NativeEditStatus.INVALID, "间隔不小于默认间距 34 应被拒");
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("weights.minecraft:igloo", 3)).status()
                    == NativeEditStatus.INVALID, "不在集里的结构不能设权重");
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("rings.distance", 3)).status()
                    == NativeEditStatus.INVALID, "随机分布的集没有环距");
            check(s.submit(null, NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, 0, false, ch("spacing.scale", 9))
                    .status() == NativeEditStatus.INVALID, "倍率 9 超出范围");
            check(s.data().sets().isEmpty() && s.revision() == s.data().revision(), "被拒的提交不应留下记录");
        });
    }

    @GameTest(template = EMPTY)
    public static void recordDroppedWhenBackToDefault(GameTestHelper helper) {
        run(helper, dir -> {
            OverridesStore s = store(helper, dir);
            EditResult r = s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40, "salt", 5));
            r = s.submit(null, NativeKind.SET, VILLAGES, r.newRev(), false, ch("spacing", null));
            check(s.data().sets().get(VILLAGES).spacing() == null, "间距设成 null 应回到默认");
            s.submit(null, NativeKind.SET, VILLAGES, r.newRev(), false, ch("salt", null));
            check(!s.data().sets().containsKey(VILLAGES), "所有字段都回到默认后整条应删掉");
            s.submit(null, NativeKind.STRUCTURE, PYRAMID, 0, false, ch("enabled", false));
            s.submit(null, NativeKind.STRUCTURE, PYRAMID, s.recordRev(NativeKind.STRUCTURE, PYRAMID), false,
                    ch("enabled", true));
            check(!s.data().structures().containsKey(PYRAMID), "重新打开等于默认，记录应删掉");
        });
    }

    @GameTest(template = EMPTY)
    public static void brokenFileIsRenamed(GameTestHelper helper) {
        run(helper, dir -> {
            Files.writeString(dir.resolve("overrides.json"), "{ \"format\": 1, \"sets\": ", StandardCharsets.UTF_8);
            OverridesStore s = store(helper, dir);
            check(s.loadedBroken(), "应认出文件坏了");
            check(Files.exists(dir.resolve("overrides.json.broken")), "坏文件应改名成 .broken");
            check(!Files.exists(dir.resolve("overrides.json")), "原文件应已挪走");
            check(s.data().sets().isEmpty(), "坏文件按空表开服");
            check(s.takeBrokenNotice() && !s.takeBrokenNotice(), "坏文件的提示只给一次");

            Files.writeString(dir.resolve("overrides.json"), "{ \"format\": 7 }", StandardCharsets.UTF_8);
            check(store(helper, dir).loadedBroken(), "不认识的 format 也算坏");
        });
    }

    @GameTest(template = EMPTY)
    public static void unknownIdsAreKept(GameTestHelper helper) {
        run(helper, dir -> {
            Files.writeString(dir.resolve("overrides.json"), "{\n  \"format\": 1,\n  \"sets\": {\n"
                    + "    \"othermod:towers\": { \"spacing\": 40, \"bogus\": 1 },\n"
                    + "    \"minecraft:villages\": { \"spacing\": 9999 }\n  },\n"
                    + "  \"structures\": { \"othermod:tower\": { \"enabled\": false } }\n}\n", StandardCharsets.UTF_8);
            OverridesStore s = store(helper, dir);
            ResourceLocation towers = ResourceLocation.fromNamespaceAndPath("othermod", "towers");
            check(s.data().sets().get(towers).spacing() == 40, "没装的模组的记录应原样读进来");
            check(!s.data().sets().containsKey(VILLAGES), "超范围的字段应只丢那一个");
            check(!s.loadWarnings().isEmpty(), "不认识的字段、超范围的值应有警告");
            s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40));
            OverridesSnapshot read = OverrideCodec.read(Files.readString(dir.resolve("overrides.json"),
                    StandardCharsets.UTF_8)).data();
            check(read.sets().containsKey(towers), "再写出去没装的模组的记录不能丢");
            check(read.structures().containsKey(ResourceLocation.fromNamespaceAndPath("othermod", "tower")), "结构记录也不能丢");
        });
    }

    @GameTest(template = EMPTY)
    public static void differentPathsMergeSamePathConflicts(GameTestHelper helper) {
        run(helper, dir -> {
            OverridesStore s = store(helper, dir);
            EditResult a = s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40));
            check(a.status() == NativeEditStatus.OK, "第一个提交应成功");
            EditResult b = s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("salt", 7));
            check(b.status() == NativeEditStatus.MERGED, "改不同路径应自动合并，实际 " + b.status());
            EditResult c = s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 50));
            check(c.status() == NativeEditStatus.CONFLICT && c.conflictPaths().contains("spacing"),
                    "改同一路径应冲突，实际 " + c.status());
            check(c.current() != null && c.current().get("spacing").getAsInt() == 40, "冲突时应带上当前值");
            EditResult d = s.submit(null, NativeKind.SET, VILLAGES, 0, true, ch("spacing", 50));
            check(d.status() == NativeEditStatus.OK && s.data().sets().get(VILLAGES).spacing() == 50, "force 应覆盖");
            EditResult e = s.submit(null, NativeKind.SET, VILLAGES, d.newRev(), false, ch("weights", weights()));
            check(e.status() == NativeEditStatus.OK, "整张权重表提交应成功：" + e.status() + " " + e.errors());
            EditResult f = s.submit(null, NativeKind.SET, VILLAGES, d.newRev(), false,
                    ch("weights.minecraft:village_plains", 3));
            check(f.status() == NativeEditStatus.CONFLICT, "整张权重表和单个权重应算撞");
        });
    }

    private static JsonObject weights() {
        JsonObject w = new JsonObject();
        w.addProperty("minecraft:village_plains", 5);
        return w;
    }

    @GameTest(template = EMPTY)
    public static void deletedRecordStillConflicts(GameTestHelper helper) {
        run(helper, dir -> {
            OverridesStore s = store(helper, dir);
            s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40));
            long seen = s.recordRev(NativeKind.SET, VILLAGES);
            check(s.resetRecord(NativeKind.SET, VILLAGES), "整条恢复默认应删掉记录");
            check(!s.data().sets().containsKey(VILLAGES), "记录应已删掉");
            s.submit(null, NativeKind.SET, VILLAGES, s.recordRev(NativeKind.SET, VILLAGES), false, ch("spacing", 44));
            EditResult r = s.submit(null, NativeKind.SET, VILLAGES, seen, false, ch("spacing", 48));
            check(r.status() == NativeEditStatus.CONFLICT, "删掉又重建后拿旧修订号改同一路径应冲突");
        });
    }

    private static final ResourceLocation DESERT = ResourceLocation.fromNamespaceAndPath("minecraft", "village_desert");
    private static final ResourceLocation PLAINS = ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains");
    private static final ResourceLocation SAVANNA = ResourceLocation.fromNamespaceAndPath("minecraft", "village_savanna");
    private static final ResourceLocation SNOWY = ResourceLocation.fromNamespaceAndPath("minecraft", "village_snowy");

    private static StructureEntry entry(String id, WorkshopStage stage) {
        StructureEntry.TemplateInfo t = new StructureEntry.TemplateInfo("0123456789abcdef", new Vec3i(12, 8, 15), 1204,
                6, 0, StructureEntry.TemplateInfo.DEFAULT.airMode(), 1, List.of(), List.of());
        StructureEntry e = StructureEntry.defaults(id, t, Level.OVERWORLD, "test", Instant.ofEpochSecond(1_700_000_000L))
                .withEnabled(true);
        StructureEntry.TerrainRules d = e.terrain();
        return e.withTerrain(new StructureEntry.TerrainRules(d.adapt(), stage, d.foundation(), d.clear(), d.fit()));
    }

    private static Map<String, StructureEntry> library() {
        Map<String, StructureEntry> lib = new HashMap<>();
        for (String id : List.of("sw_test_a", "sw_test_b", "sw_test_c", "sw_test_d")) {
            lib.put(id, entry(id, WorkshopStage.NORMAL));
        }
        return lib;
    }

    private static OverridesStore storeWith(GameTestHelper helper, Path dir, Map<String, StructureEntry> lib) {
        OverridesStore s = new OverridesStore(dir.resolve("overrides.json"), dir.resolve("overrides.json.broken"),
                dir.resolve("overrides.json.bak"), IoExecutor.direct());
        s.setEntryLookup(lib::get);
        s.load();
        s.setBaseline(Baseline.build(helper.getLevel().getServer().registryAccess(), VanillaAccess.get()));
        return s;
    }

    private static ResourceLocation normal(int i) {
        return OverridesStore.carrierId(WorkshopStage.NORMAL, i);
    }

    private static void replace(OverridesStore s, ResourceLocation id, String entry) {
        EditResult r = s.submit(null, NativeKind.STRUCTURE, id, s.recordRev(NativeKind.STRUCTURE, id), false,
                ch("replacedBy", entry));
        check(r.status() == NativeEditStatus.OK, "顶替 " + id + " 应成功：" + r.status() + " " + r.errors());
    }

    @GameTest(template = EMPTY)
    public static void substituteCarriersStayPut(GameTestHelper helper) {
        run(helper, dir -> {
            Map<String, StructureEntry> lib = library();
            OverridesStore s = storeWith(helper, dir, lib);
            replace(s, PLAINS, "sw_test_a");
            replace(s, SAVANNA, "sw_test_b");
            replace(s, SNOWY, "sw_test_c");
            check(s.carriers().equals(Map.of(PLAINS, normal(0), SAVANNA, normal(1), SNOWY, normal(2))),
                    "按提交先后分号，实际 " + s.carriers());

            s.submit(null, NativeKind.STRUCTURE, PLAINS, s.recordRev(NativeKind.STRUCTURE, PLAINS), false,
                    ch("enabled", false));
            check(s.data().substitute(normal(0)) == null, "关掉的顶替不再生效");
            check(s.data().substitute(normal(1)).original().equals(SAVANNA)
                    && s.data().substitute(normal(2)).original().equals(SNOWY), "关掉排在前面的一条，其余编号不变");

            lib.remove("sw_test_b");
            s.libraryChanged();
            check(s.data().substitute(normal(1)) == null && s.data().substitute(normal(2)).original().equals(SNOWY),
                    "顶替用的条目删了，后面的编号不变");

            replace(s, DESERT, "sw_test_d");
            check(s.carriers().get(DESERT).equals(normal(3)), "字典序排在最前的新规则拿空号，实际 " + s.carriers());
            check(s.carriers().get(SNOWY).equals(normal(2)) && s.carriers().get(PLAINS).equals(normal(0)),
                    "新加规则不挪动已有的号");

            check(s.resetRecord(NativeKind.STRUCTURE, PLAINS), "恢复默认应删掉记录");
            check(!s.carriers().containsKey(PLAINS), "记录删了号要收回");
            check(s.carriers().get(SNOWY).equals(normal(2)) && s.carriers().get(DESERT).equals(normal(3)),
                    "删掉一条后其余编号不变");

            OverridesStore again = storeWith(helper, dir, lib);
            check(again.carriers().equals(s.carriers()), "存盘读回来分配应一样，实际 " + again.carriers());
            check(again.data().substitutes().equals(s.data().substitutes()), "读回来生效的顶替应一样");
            replace(again, PLAINS, "sw_test_a");
            check(again.carriers().get(PLAINS).equals(normal(0)), "收回的号可以再分出去");
        });
    }

    @GameTest(template = EMPTY)
    public static void legacyFileGetsCarriersInOldOrder(GameTestHelper helper) {
        run(helper, dir -> {
            Path f = dir.resolve("overrides.json");
            Files.writeString(f, "{\n  \"format\": 1,\n  \"structures\": {\n"
                    + "    \"minecraft:village_snowy\": { \"replacedBy\": \"sw_test_c\" },\n"
                    + "    \"minecraft:village_plains\": { \"replacedBy\": \"sw_test_a\" },\n"
                    + "    \"minecraft:village_desert\": { \"replacedBy\": \"sw_test_d\", \"enabled\": false },\n"
                    + "    \"minecraft:village_savanna\": { \"replacedBy\": \"sw_test_b\" }\n  }\n}\n",
                    StandardCharsets.UTF_8);
            Map<String, StructureEntry> lib = library();
            OverridesStore s = storeWith(helper, dir, lib);
            // 早先现算的编号：生效的按原结构 ID 字典序 0、1、2，关掉的沙漠村庄不占号
            check(s.carriers().equals(Map.of(PLAINS, normal(0), SAVANNA, normal(1), SNOWY, normal(2))),
                    "旧文件按原来的顺序分号，实际 " + s.carriers());
            check(OverrideCodec.read(Files.readString(f, StandardCharsets.UTF_8)).data().carriers()
                    .equals(s.carriers()), "分完要存进文件");

            s.submit(null, NativeKind.STRUCTURE, DESERT, s.recordRev(NativeKind.STRUCTURE, DESERT), false,
                    ch("enabled", null));
            check(s.carriers().get(DESERT).equals(normal(3)), "重新打开的规则拿空号，不挤占别人的");
            OverridesStore again = storeWith(helper, dir, lib);
            check(again.carriers().equals(s.carriers()), "升级后再开服编号不变");

            Files.writeString(f, Files.readString(f, StandardCharsets.UTF_8).replace("\"format\": 1,",
                    "\"format\": 1,\n  \"futureKey\": {},"), StandardCharsets.UTF_8);
            OverridesStore third = storeWith(helper, dir, lib);
            check(!third.loadedBroken() && third.carriers().equals(s.carriers()), "不认识的顶层字段不影响读");
        });
    }

    // 记事本另存成 Unicode 的样子：UTF-16LE 带 BOM，按 UTF-8 读会抛 MalformedInputException
    private static final byte[] UTF16_FILE = {(byte) 0xFF, (byte) 0xFE, 0x7B, 0x00, 0x7D, 0x00};

    @GameTest(template = EMPTY)
    public static void unreadableFileIsCopiedBeforeOverwrite(GameTestHelper helper) {
        run(helper, dir -> {
            Path f = dir.resolve("overrides.json");
            Files.write(f, UTF16_FILE);
            OverridesStore s = store(helper, dir);
            check(s.readFailed() && !s.writeBlocked(), "读不出来但能复制，应按空表开服、照常可写");
            check(Arrays.equals(Files.readAllBytes(dir.resolve("overrides.json.broken")), UTF16_FILE),
                    ".broken 应是原文件的副本");
            check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40)).status()
                    == NativeEditStatus.OK, "留底后改动应能保存");
            check(Arrays.equals(Files.readAllBytes(dir.resolve("overrides.json.broken")), UTF16_FILE),
                    "写盘后 .broken 里的原件不能变");
        });
    }

    @GameTest(template = EMPTY)
    public static void reloadReadFailureKeepsTable(GameTestHelper helper) {
        run(helper, dir -> {
            OverridesStore s = store(helper, dir);
            s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40));
            long rev = s.revision();
            Files.write(dir.resolve("overrides.json"), UTF16_FILE);
            check(s.reload() != null, "读不出来时 reload 应报错");
            check(s.data().sets().get(VILLAGES) != null && s.data().sets().get(VILLAGES).spacing() == 40,
                    "reload 读失败应保留内存里的旧表");
            check(s.revision() == rev, "reload 读失败不应改修订号");
            check(Arrays.equals(Files.readAllBytes(dir.resolve("overrides.json")), UTF16_FILE),
                    "reload 读失败不应改动文件");
        });
    }

    @GameTest(template = EMPTY)
    public static void brokenCopiesAreNotOverwritten(GameTestHelper helper) {
        run(helper, dir -> {
            Files.writeString(dir.resolve("overrides.json.broken"), "first", StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("overrides.json"), "{ \"format\": 1, \"sets\": ", StandardCharsets.UTF_8);
            OverridesStore s = store(helper, dir);
            check(s.loadedBroken(), "应认出文件坏了");
            check(Files.readString(dir.resolve("overrides.json.broken"), StandardCharsets.UTF_8).equals("first"),
                    "已有的 .broken 不能被覆盖");
            check(Files.exists(dir.resolve("overrides.json.broken.1")), "第二份坏文件应另起名字");
            check("overrides.json.broken.1".equals(s.brokenFileName()), "状态里应报实际的文件名");
        });
    }

    @GameTest(template = EMPTY)
    public static void lockedFileBlocksWrites(GameTestHelper helper) {
        run(helper, dir -> {
            Path f = dir.resolve("overrides.json");
            OverridesStore first = store(helper, dir);
            first.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("spacing", 40));
            byte[] original = Files.readAllBytes(f);
            OverridesStore s;
            try (FileChannel chan = FileChannel.open(f, StandardOpenOption.READ, StandardOpenOption.WRITE);
                 FileLock lock = chan.lock()) {
                boolean readable;
                try {
                    Files.readAllBytes(f);
                    readable = true;
                } catch (IOException e) {
                    readable = false;
                }
                if (readable) {
                    // 只有 Windows 的文件锁挡得住别的句柄读，别的系统上这条没法造出来
                    return;
                }
                s = store(helper, dir);
                check(s.readFailed() && s.writeBlocked(), "读不出来也复制不了，应停止写盘");
                check(s.submit(null, NativeKind.SET, VILLAGES, 0, false, ch("salt", 5)).status()
                        == NativeEditStatus.UNAVAILABLE, "停止写盘时改动应被拒");
                check(!s.resetRecord(NativeKind.SET, VILLAGES), "停止写盘时恢复默认也应被拒");
            }
            check(Arrays.equals(Files.readAllBytes(f), original), "原文件不能被改写");
            check(s.reload() == null && !s.writeBlocked(), "锁放开后 reload 应读成功并恢复写盘");
            check(s.data().sets().get(VILLAGES).spacing() == 40, "reload 后应读回原来的改动");
            check(s.submit(null, NativeKind.SET, VILLAGES, s.recordRev(NativeKind.SET, VILLAGES), false,
                    ch("salt", 5)).status() == NativeEditStatus.OK, "恢复后改动应能保存");
        });
    }
}
