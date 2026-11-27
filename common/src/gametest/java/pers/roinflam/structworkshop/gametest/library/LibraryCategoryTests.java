package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.CategoryCommands;
import pers.roinflam.structworkshop.library.CategoryService;
import pers.roinflam.structworkshop.library.EditService;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.library.ServerNetHandlerImpl;
import pers.roinflam.structworkshop.net.c2s.C2SCategoryOp;
import pers.roinflam.structworkshop.net.c2s.C2SEntryAction;
import pers.roinflam.structworkshop.net.c2s.C2SPanel;
import pers.roinflam.structworkshop.net.s2c.S2CCategories;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;

/**
 * 分类表（设计 15.2）：建表和对账、五种操作、表文件的读写和损坏、权限、推送顺序、命令，以及旧数据里不合规的分类名。
 */
public final class LibraryCategoryTests {
    private static final String EMPTY = "empty";

    private LibraryCategoryTests() {
    }

    // ---- 工具 ----

    /** 写一对文件，分类是 cat。 */
    private static StructureEntry put(Path root, String id, String cat, boolean enabled) throws Exception {
        StructureEntry e = LbKit.writePair(root, id, id, LbKit.sampleTemplate(0), enabled);
        StructureEntry.Meta m = e.meta();
        e = e.withMeta(new StructureEntry.Meta(m.name(), m.description(), cat, m.tags(), m.author(), m.notes(),
                m.created(), m.modified(), m.modifiedBy()));
        Files.writeString(json(root, id), EntryCodecs.writeJson(e, null), StandardCharsets.UTF_8);
        return e;
    }

    private static Path json(Path root, String id) {
        return root.resolve("structures").resolve(id + ".json");
    }

    private static Path table(Path root) {
        return root.resolve("categories.json");
    }

    private static List<String> fileTable(Path root) throws Exception {
        JsonArray a = JsonParser.parseString(Files.readString(table(root), StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonArray("custom");
        List<String> out = new ArrayList<>();
        for (JsonElement e : a) {
            out.add(e.getAsString());
        }
        return out;
    }

    private static String cat(LbKit.Env env, String id) {
        return env.lib().store().entry(id).meta().category();
    }

    private static int rev(LbKit.Env env, String id) {
        return env.lib().store().entry(id).revision();
    }

    private static List<String> custom(LbKit.Env env) {
        return env.lib().categories().custom();
    }

    private static CategoryService.Outcome op(LbKit.Env env, CategoryOp op, String key, String arg) {
        return env.lib().categoryService().apply(op, key, arg, "tester");
    }

    private static void opLevel(ServerPlayer p, int level) {
        p.server.getPlayerList().getOps().add(new ServerOpListEntry(p.getGameProfile(), level, false));
    }

    private static void deop(ServerPlayer p) {
        p.server.getPlayerList().getOps().remove(p.getGameProfile());
    }

    /** 发给某个人的包，按发送顺序。 */
    private static List<Object> to(LbKit.Rec out, ServerPlayer p) {
        synchronized (out) {
            List<Object> l = new ArrayList<>();
            for (int i = 0; i < out.sent.size(); i++) {
                if (out.to.get(i) == p) {
                    l.add(out.sent.get(i));
                }
            }
            return l;
        }
    }

    private static int first(List<Object> l, Class<?> type) {
        for (int i = 0; i < l.size(); i++) {
            if (type.isInstance(l.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static long count(List<Object> l, Class<?> type) {
        return l.stream().filter(type::isInstance).count();
    }

    /** 关掉一个库但不删目录（重启用）。 */
    private static void stop(LbKit.Env env) {
        env.lib().stopping();
        env.lib().stopped();
    }

    // ---- 1、2：建表、持久化 ----

    /** 1. 没有表文件时开服：表 = 结构在用的分类按中文排序，文件已写出；结构文件一个没动。 */
    @GameTest(template = EMPTY)
    public static void bootstrapFromStructures(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "海边", false);
            put(root, "b", "村落", false);
            put(root, "c", "村落", false);
            byte[] before = Files.readAllBytes(json(root, "a"));
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(custom(env).equals(List.of("村落", "海边")), "表应是中文排序的两个名字，实际 " + custom(env));
                check(Files.isRegularFile(table(root)), "表文件应已写出");
                check(fileTable(root).equals(List.of("村落", "海边")), "文件里的表不对：" + fileTable(root));
                check(java.util.Arrays.equals(before, Files.readAllBytes(json(root, "a"))), "结构文件不该被改写");
                check(rev(env, "a") == 1 && rev(env, "b") == 1, "revision 不该变");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 2. 新建的空分类重启后还在、位置不变。 */
    @GameTest(template = EMPTY)
    public static void createdCategoryPersists(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            LbKit.Env env = LbKit.start(helper, root);
            CategoryService.Outcome o = op(env, CategoryOp.CREATE, "", "  空分类 ");
            check(o.status() == CategoryStatus.OK && o.key().equals("空分类"), "新建应成功并去掉首尾空白：" + o);
            stop(env);
            LbKit.Env env2 = LbKit.start(helper, root);
            try {
                check(custom(env2).equals(List.of("村落", "空分类")), "重启后表不对：" + custom(env2));
            } finally {
                LbKit.cleanup(env2);
            }
        });
    }

    // ---- 3～8：五种操作 ----

    /** 3、15. 改名：结构跟着改、revision + 1、记 meta.category；每个订阅者只收到一份表，且排在结构变动前面。 */
    @GameTest(template = EMPTY)
    public static void renameMovesStructuresAndPushesOnce(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            put(root, "b", "村落", false);
            put(root, "c", "海边", false);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p1 = LbKit.player(helper);
            ServerPlayer p2 = LbKit.player(helper);
            try {
                opLevel(p1, 2);
                opLevel(p2, 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                h.handle(p1, new C2SPanel(true));
                h.handle(p2, new C2SPanel(true));
                check(env.out().of(S2CCategories.class).size() == 2, "两个人订阅时各收到一份表");
                env.out().clear();

                h.handle(p1, new C2SCategoryOp(7, CategoryOp.RENAME, "村落", "村子"));
                S2CCategoryResult r = env.out().last(S2CCategoryResult.class);
                check(r.reqId() == 7 && r.status() == CategoryStatus.OK && r.key().equals("村子") && r.moved() == 2
                        && r.failed() == 0, "改名回包不对：" + r);
                check(cat(env, "a").equals("村子") && cat(env, "b").equals("村子") && cat(env, "c").equals("海边"),
                        "结构的分类没跟着改");
                check(rev(env, "a") == 2 && rev(env, "b") == 2 && rev(env, "c") == 1, "revision 应各 + 1");
                List<EditService.Change> ch = env.lib().edits().changes("a");
                check(!ch.isEmpty() && ch.get(ch.size() - 1).paths() != null
                        && ch.get(ch.size() - 1).paths().contains("meta.category"), "修改记录应是 meta.category");
                check(custom(env).equals(List.of("村子", "海边")), "表里应原位换名：" + custom(env));
                for (ServerPlayer p : List.of(p1, p2)) {
                    List<Object> got = to(env.out(), p);
                    check(count(got, S2CCategories.class) == 1, "每人只收到一份表，实际 " + got);
                    check(first(got, S2CCategories.class) < first(got, S2CLibraryChanged.class),
                            "表要排在结构变动前面：" + got);
                    S2CCategories t = (S2CCategories) got.get(first(got, S2CCategories.class));
                    check(t.renamed().equals(List.of(new S2CCategories.Renamed("村落", "村子"))),
                            "表里应带上改名：" + t.renamed());
                }
                check(fileTable(root).equals(List.of("村子", "海边")), "文件没跟着改");
            } finally {
                deop(p1);
                deop(p2);
                LbKit.removePlayer(p1);
                LbKit.removePlayer(p2);
                LbKit.cleanup(env);
            }
        });
    }

    /** 4. 改名撞上已有名（含只差大小写）、撞自带分类：回 EXISTS 带已有键，什么都不动；只改自己的大小写能成。 */
    @GameTest(template = EMPTY)
    public static void renameIntoExisting(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "Village", false);
            put(root, "b", "海边", false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                List<String> t0 = List.copyOf(custom(env));
                CategoryService.Outcome o = op(env, CategoryOp.RENAME, "海边", "village");
                check(o.status() == CategoryStatus.EXISTS && o.key().equals("Village"), "撞大小写应 EXISTS：" + o);
                o = op(env, CategoryOp.RENAME, "海边", "@house");
                check(o.status() == CategoryStatus.EXISTS && o.key().equals("@house"), "撞自带分类应 EXISTS：" + o);
                o = op(env, CategoryOp.RENAME, "海边", "@x");
                check(o.status() == CategoryStatus.INVALID, "不认识的 @ 键应 INVALID：" + o);
                check(custom(env).equals(t0) && cat(env, "b").equals("海边") && rev(env, "b") == 1, "不该动任何东西");
                o = op(env, CategoryOp.RENAME, "Village", "VILLAGE");
                check(o.status() == CategoryStatus.OK && cat(env, "a").equals("VILLAGE")
                        && custom(env).get(custom(env).indexOf("VILLAGE")).equals("VILLAGE"), "只改大小写应能成：" + o);
                o = op(env, CategoryOp.CREATE, "", "@house");
                check(o.status() == CategoryStatus.EXISTS && o.key().equals("@house"), "新建 @house 应 EXISTS：" + o);
                o = op(env, CategoryOp.CREATE, "", "HAI");
                check(o.status() == CategoryStatus.OK, "不重名就能建");
                o = op(env, CategoryOp.CREATE, "", "hai");
                check(o.status() == CategoryStatus.EXISTS && o.key().equals("HAI"), "建只差大小写的应 EXISTS：" + o);
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 5. 合并到自建、到自带、到未分类；删除：结构去向对，表项没了。 */
    @GameTest(template = EMPTY)
    public static void mergeAndDelete(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a1", "A", false);
            put(root, "a2", "A", false);
            put(root, "b", "B", false);
            put(root, "c", "C", false);
            put(root, "d", "D", false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                CategoryService.Outcome o = op(env, CategoryOp.MERGE, "A", "B");
                check(o.status() == CategoryStatus.OK && o.key().equals("B") && o.moved() == 2, "合并 A→B：" + o);
                check(cat(env, "a1").equals("B") && cat(env, "a2").equals("B") && !custom(env).contains("A"),
                        "A 的结构应进 B、A 从表里去掉");
                o = op(env, CategoryOp.MERGE, "C", "@ruin");
                check(o.status() == CategoryStatus.OK && cat(env, "c").equals("@ruin") && !custom(env).contains("C"),
                        "合并到 @ruin：" + o);
                o = op(env, CategoryOp.MERGE, "D", "");
                check(o.status() == CategoryStatus.OK && cat(env, "d").isEmpty() && !custom(env).contains("D"),
                        "合并到未分类：" + o);
                check(op(env, CategoryOp.MERGE, "B", "B").status() == CategoryStatus.INVALID, "并到自己应 INVALID");
                check(op(env, CategoryOp.MERGE, "B", "nope").status() == CategoryStatus.INVALID,
                        "并到不存在的分类应 INVALID");
                check(op(env, CategoryOp.MERGE, "B", "@bogus").status() == CategoryStatus.INVALID,
                        "并到不认识的 @ 键应 INVALID");
                o = op(env, CategoryOp.DELETE, "B", "");
                check(o.status() == CategoryStatus.OK && o.moved() == 3 && cat(env, "b").isEmpty()
                        && cat(env, "a1").isEmpty() && custom(env).isEmpty(), "删除 B：" + o + " " + custom(env));
                check(op(env, CategoryOp.DELETE, "B", "").status() == CategoryStatus.NOT_FOUND, "再删一次应 NOT_FOUND");
                check(op(env, CategoryOp.DELETE, "@ruin", "").status() == CategoryStatus.NOT_FOUND,
                        "自带分类删不了");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 6. 有只读结构时改名：PARTIAL、failed = 1，旧名重新出现在表尾，只读的还挂旧名。 */
    @GameTest(template = EMPTY)
    public static void renameWithReadOnlyIsPartial(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            put(root, "ro", "村落", false);
            String text = Files.readString(json(root, "ro"), StandardCharsets.UTF_8);
            String newer = text.replaceFirst("\"format\"\\s*:\\s*1", "\"format\": 99");
            check(!newer.equals(text), "没找到 format 字段");
            Files.writeString(json(root, "ro"), newer, StandardCharsets.UTF_8);
            put(root, "c", "海边", false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(env.lib().store().get("ro").readOnly(), "ro 应是只读");
                CategoryService.Outcome o = op(env, CategoryOp.RENAME, "村落", "村子");
                check(o.status() == CategoryStatus.PARTIAL && o.moved() == 1 && o.failed() == 1, "应 PARTIAL：" + o);
                check(cat(env, "a").equals("村子") && cat(env, "ro").equals("村落"), "只读的应还挂旧名");
                check(custom(env).equals(List.of("村子", "海边", "村落")), "旧名应重新出现在表尾：" + custom(env));
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 7. 挪位置：挪到某项前面、挪到最后、目标不存在按最后；自带分类挪不了。 */
    @GameTest(template = EMPTY)
    public static void moveCategories(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                for (String n : List.of("a", "b", "c")) {
                    check(op(env, CategoryOp.CREATE, "", n).status() == CategoryStatus.OK, "建 " + n);
                }
                check(op(env, CategoryOp.MOVE, "c", "a").status() == CategoryStatus.OK
                        && custom(env).equals(List.of("c", "a", "b")), "c 挪到 a 前面：" + custom(env));
                op(env, CategoryOp.MOVE, "c", "");
                check(custom(env).equals(List.of("a", "b", "c")), "挪到最后：" + custom(env));
                op(env, CategoryOp.MOVE, "a", "gone");
                check(custom(env).equals(List.of("b", "c", "a")), "目标不存在按最后：" + custom(env));
                check(op(env, CategoryOp.MOVE, "@house", "").status() == CategoryStatus.NOT_FOUND, "自带分类挪不了");
                check(op(env, CategoryOp.MOVE, "zzz", "").status() == CategoryStatus.NOT_FOUND, "不存在的挪不了");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 8. 不合规的名字回 INVALID；建满 256 个后回 FULL。 */
    @GameTest(template = EMPTY)
    public static void invalidNamesAndFull(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                for (String bad : List.of("", "   ", "长".repeat(33), "@x", "a\"b", "a\nb", "a§cb", "\u0007")) {
                    CategoryService.Outcome o = op(env, CategoryOp.CREATE, "", bad);
                    check(o.status() == CategoryStatus.INVALID, "「" + bad + "」应 INVALID，实际 " + o);
                }
                check(op(env, CategoryOp.CREATE, "", "长".repeat(32)).status() == CategoryStatus.OK, "32 字能建");
                for (int i = 1; i < CategoryKeys.MAX_CUSTOM; i++) {
                    check(op(env, CategoryOp.CREATE, "", "c" + i).status() == CategoryStatus.OK, "第 " + i + " 个");
                }
                check(custom(env).size() == CategoryKeys.MAX_CUSTOM, "应正好 256 个");
                check(op(env, CategoryOp.CREATE, "", "多一个").status() == CategoryStatus.FULL, "满了应 FULL");
                check(op(env, CategoryOp.CREATE, "", "C1").status() == CategoryStatus.EXISTS, "满了也先判重名");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 8b. 新建、改名撞上自带分类的中英文显示名（不分大小写）：回 EXISTS 带那个自带分类的键，命令报同名。 */
    @GameTest(template = EMPTY)
    public static void presetDisplayNamesAreTaken(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                for (String[] c : new String[][]{{"民居", "@house"}, {" houses ", "@house"}, {"RUINS", "@ruin"},
                        {"地牢", "@dungeon"}, {"塔", "@tower"}, {"Decorations", "@decor"}}) {
                    CategoryService.Outcome o = op(env, CategoryOp.CREATE, "", c[0]);
                    check(o.status() == CategoryStatus.EXISTS && o.key().equals(c[1]), "新建「" + c[0] + "」：" + o);
                }
                check(!custom(env).contains("民居") && op(env, CategoryOp.CREATE, "", "民居 二").status()
                        == CategoryStatus.OK, "只拦整名相同的：" + custom(env));
                CategoryService.Outcome r = op(env, CategoryOp.RENAME, "村落", "遗迹");
                check(r.status() == CategoryStatus.EXISTS && r.key().equals("@ruin") && cat(env, "a").equals("村落"),
                        "改名撞自带分类应不改：" + r);
                CategoryCommands.Reply add = CategoryCommands.run(env.lib(), "add", "民居", "t");
                check(!add.ok() && add.lines().get(0).getContents() instanceof TranslatableContents tc
                        && tc.getKey().equals("structworkshop.cmd.category.exists_preset"), "命令 add 应报同名");
                CategoryCommands.Reply ren = CategoryCommands.run(env.lib(), "rename", "村落 Towers", "t");
                check(!ren.ok() && ren.lines().get(0).getContents() instanceof TranslatableContents tc2
                        && tc2.getKey().equals("structworkshop.cmd.category.rename_exists_preset"), "命令 rename 应报同名");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 8c. 服务端那张自带分类显示名表和语言文件里的中英文一致。 */
    @GameTest(template = EMPTY)
    public static void presetNamesMatchLang(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            check(CategoryService.PRESET_NAMES.keySet().equals(new java.util.LinkedHashSet<>(CategoryKeys.PRESETS)),
                    "表里的键应正好是五个自带分类");
            String[] locales = {"zh_cn", "en_us"};
            for (int i = 0; i < locales.length; i++) {
                String path = "/assets/" + SwIds.MODID + "/lang/" + locales[i] + ".json";
                JsonObject lang;
                try (InputStream in = LibraryCategoryTests.class.getResourceAsStream(path)) {
                    check(in != null, "找不到语言文件 " + path);
                    lang = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                            .getAsJsonObject();
                }
                for (String k : CategoryKeys.PRESETS) {
                    JsonElement v = lang.get("structworkshop." + CategoryKeys.presetLangKey(k));
                    String want = CategoryService.PRESET_NAMES.get(k).get(i);
                    check(v != null && v.getAsString().equals(want), locales[i] + " 的 " + k + " 是 " + v + "，表里是 " + want);
                }
            }
        });
    }

    // ---- 9～14：对账入口、文件、权限、命令、旧数据 ----

    /** 9. 手放带新分类的文件再重载：表尾多一项；移动到分类带新名字：结构改了、表尾多一项；不合规的回 INVALID。 */
    @GameTest(template = EMPTY)
    public static void reloadAndSetCategoryAddToTable(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            try {
                put(root, "b", "新分类", false);
                env.lib().store().reloadAll("", s -> { });
                check(custom(env).equals(List.of("村落", "新分类")), "重载后表尾应多一项：" + custom(env));

                opLevel(p, 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                h.handle(p, new C2SEntryAction(1, EntryAction.SET_CATEGORY, List.of("a"), "  又一个 "));
                check(cat(env, "a").equals("又一个") && custom(env).equals(List.of("村落", "新分类", "又一个")),
                        "移动到新分类：" + cat(env, "a") + " " + custom(env));
                h.handle(p, new C2SEntryAction(2, EntryAction.SET_CATEGORY, List.of("a"), "@bogus"));
                check(env.out().last(S2CEditResult.class).status() == EditStatus.INVALID && cat(env, "a").equals("又一个"),
                        "不合规的应 INVALID、不改");
                h.handle(p, new C2SEntryAction(3, EntryAction.SET_CATEGORY, List.of("a"), "@tower"));
                check(cat(env, "a").equals("@tower"), "自带分类键原样写进去");
                h.handle(p, new C2SEntryAction(4, EntryAction.SET_CATEGORY, List.of("a"), "   "));
                check(cat(env, "a").isEmpty(), "只有空白算未分类");
                // 补丁里的分类也要合规
                EditService.Outcome eo = env.lib().edits().patch("a", rev(env, "a"),
                        EditService.parseChanges("{\"meta.category\": \"x\\\"y\"}"), false, "t");
                check(eo.status() == EditStatus.INVALID, "补丁写不合规的分类应 INVALID：" + eo.status());
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 10. 表文件写坏了再开服：改名成 .broken 留底，表按对账重建并写出好文件。 */
    @GameTest(template = EMPTY)
    public static void brokenTableFile(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            Files.writeString(table(root), "{\"custom\": [\"海边\", ", StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                Path broken = root.resolve("categories.json.broken");
                check(Files.isRegularFile(broken) && Files.readString(broken).startsWith("{\"custom\""),
                        "坏文件应改名留底");
                check(custom(env).equals(List.of("村落")), "表应按对账重建：" + custom(env));
                check(fileTable(root).equals(List.of("村落")), "应写出好文件");
            } finally {
                LbKit.cleanup(env);
            }
            // custom 不是字符串数组也算坏；带 BOM、有不认识的字段照常读，不认识的字段写回时留着
            // （format 更大的不写回，见 newerFormatIsReadButNotWritten）
            Path root2 = LbKit.newRoot();
            Files.writeString(table(root2), "﻿{\"format\": 1, \"custom\": [\"甲\", \"@乙\", \"甲\", \" 丙\"],"
                    + " \"future\": {\"x\": 1}}", StandardCharsets.UTF_8);
            LbKit.Env env2 = LbKit.start(helper, root2);
            try {
                check(custom(env2).equals(List.of("甲")), "不合规、重复的项应丢掉：" + custom(env2));
                op(env2, CategoryOp.CREATE, "", "丁");
                String text = Files.readString(table(root2), StandardCharsets.UTF_8);
                check(text.contains("\"future\"") && fileTable(root2).equals(List.of("甲", "丁")),
                        "写回时应留着不认识的字段：" + text);
            } finally {
                LbKit.cleanup(env2);
            }
            Path root3 = LbKit.newRoot();
            Files.writeString(table(root3), "{\"custom\": [1, 2]}", StandardCharsets.UTF_8);
            LbKit.Env env3 = LbKit.start(helper, root3);
            try {
                check(Files.isRegularFile(root3.resolve("categories.json.broken")) && custom(env3).isEmpty(),
                        "custom 里有数字应算坏文件");
            } finally {
                LbKit.cleanup(env3);
            }
        });
    }

    /** 11. 没有 edit 的人改表回 DENIED；有 view 的人订阅后先收到表；只有 edit 的人打开面板只收表、不订阅。 */
    @GameTest(template = EMPTY)
    public static void permissionsAndSubscribe(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            int oldView = SwConfig.PERM_VIEW.get();
            boolean oldOwner = SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get();
            try {
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(false);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                h.handle(p, new C2SCategoryOp(1, CategoryOp.CREATE, "", "甲"));
                check(env.out().last(S2CCategoryResult.class).status() == CategoryStatus.DENIED
                        && custom(env).isEmpty(), "没有 edit 应 DENIED、表不变");

                opLevel(p, 2);
                env.out().clear();
                h.handle(p, new C2SPanel(true));
                check(env.lib().subs().subscribed(p.getUUID()), "有 view 应订阅");
                check(!env.out().sent.isEmpty() && env.out().sent.get(0) instanceof S2CCategories,
                        "订阅时第一个包应是分类表：" + env.out().sent);
                h.handle(p, new C2SPanel(false));

                SwConfig.PERM_VIEW.set(3);
                env.out().clear();
                h.handle(p, new C2SPanel(true));
                check(!env.lib().subs().subscribed(p.getUUID()), "只有 edit 不该订阅");
                check(env.out().of(S2CCategories.class).size() == 1, "只有 edit 也要收到一份表");
            } finally {
                SwConfig.PERM_VIEW.set(oldView);
                SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.set(oldOwner);
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 12. 命令：add / rename / merge / remove / move / list 各走一遍，带空格的名字和 "" 都能解析。 */
    @GameTest(template = EMPTY)
    public static void categoryCommands(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            LbKit.Env env = LbKit.start(helper, root);
            Library lib = env.lib();
            boolean oldPresets = SwConfig.LIBRARY_PRESET_CATEGORIES.get();
            try {
                check(CategoryCommands.run(lib, "add", "\"海边 小屋\"", "t").ok()
                        && custom(env).equals(List.of("村落", "海边 小屋")), "add 带空格：" + custom(env));
                check(!CategoryCommands.run(lib, "add", "海边 小屋", "t").ok(), "不加引号是两个词，应报用法");
                check(CategoryCommands.run(lib, "rename", "村落 \"村 子\"", "t").ok() && cat(env, "a").equals("村 子"),
                        "rename");
                CategoryCommands.Reply clash = CategoryCommands.run(lib, "rename", "\"村 子\" \"海边 小屋\"", "t");
                check(!clash.ok() && cat(env, "a").equals("村 子"), "rename 撞名应不改");
                check(CategoryCommands.run(lib, "merge", "\"村 子\" \"\"", "t").ok() && cat(env, "a").isEmpty()
                        && !custom(env).contains("村 子"), "merge 到 \"\"：" + cat(env, "a"));
                check(!CategoryCommands.run(lib, "merge", "@house 海边", "t").ok(), "自带分类不能被并走");
                CategoryCommands.run(lib, "add", "甲", "t");
                CategoryCommands.run(lib, "add", "乙", "t");
                check(CategoryCommands.run(lib, "move", "乙 1", "t").ok()
                        && custom(env).equals(List.of("乙", "海边 小屋", "甲")), "move 到第 1：" + custom(env));
                check(CategoryCommands.run(lib, "move", "乙 99", "t").ok()
                        && custom(env).get(custom(env).size() - 1).equals("乙"), "move 超出就是最后");
                check(!CategoryCommands.run(lib, "move", "乙 0", "t").ok(), "序号 0 应报错");
                check(CategoryCommands.run(lib, "remove", "\"海边 小屋\"", "t").ok()
                        && !custom(env).contains("海边 小屋"), "remove");
                check(!CategoryCommands.run(lib, "remove", "不存在", "t").ok(), "删不存在的应失败");

                SwConfig.LIBRARY_PRESET_CATEGORIES.set(true);
                int all = CategoryCommands.list(lib).lines().size();
                SwConfig.LIBRARY_PRESET_CATEGORIES.set(false);
                int noPresets = CategoryCommands.list(lib).lines().size();
                // 标题 + 五个自带 + 甲、乙 + 未分类
                check(all == 1 + 5 + 2 + 1 && noPresets == all - 5, "list 行数：" + all + " / " + noPresets);

                CommandDispatcher<CommandSourceStack> d = helper.getLevel().getServer().getCommands().getDispatcher();
                CommandSourceStack src = helper.getLevel().getServer().createCommandSourceStack();
                for (String c : List.of("category list", "category add \"海边 小屋\"", "category merge 甲 \"\"",
                        "category rename 甲 乙", "category move 甲 2", "category remove 甲")) {
                    ParseResults<CommandSourceStack> pr = d.parse("structworkshop " + c, src);
                    check(!pr.getReader().canRead() && pr.getContext().getLastChild().getCommand() != null,
                            "解析失败：/structworkshop " + c);
                }
            } finally {
                SwConfig.LIBRARY_PRESET_CATEGORIES.set(oldPresets);
                LbKit.cleanup(env);
            }
        });
    }

    /** 13. 旧文件里带尾空格的分类：只有警告，照常可用；这个名字不进表。 */
    @GameTest(template = EMPTY)
    public static void legacyTrailingSpaceIsWarningOnly(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落 ", true);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                LibraryStore.StoredItem it = env.lib().store().get("a");
                List<FieldError> probs = it.problems();
                check(probs.stream().anyMatch(f -> f.key().equals("valid.bad_category")
                        && f.severity() == Severity.WARNING), "应有分类名警告：" + probs);
                check(!EntryValidator.hasErrors(probs) && it.usable(), "只是警告，结构照常可用：" + probs);
                check(custom(env).isEmpty(), "不合规的名字不进表：" + custom(env));
                // 改名能把它改走（键可以是有结构在用、表里没有的）
                CategoryService.Outcome o = op(env, CategoryOp.RENAME, "村落 ", "村落");
                check(o.status() == CategoryStatus.OK && cat(env, "a").equals("村落")
                        && custom(env).equals(List.of("村落")), "改名改走旧名：" + o + " " + custom(env));
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 14. 手改成 40 字的分类再重载不抛、订阅者照常收到变动、表里没有它；表文件写 300 个只留前 256 个。 */
    @GameTest(template = EMPTY)
    public static void oversizedNamesAndTable(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            StringBuilder sb = new StringBuilder("{\"format\": 1, \"custom\": [");
            for (int i = 0; i < 300; i++) {
                sb.append(i == 0 ? "" : ", ").append("\"n").append(i).append('"');
            }
            Files.writeString(table(root), sb.append("]}").toString(), StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            ServerPlayer p = LbKit.player(helper);
            try {
                check(custom(env).size() == CategoryKeys.MAX_CUSTOM && custom(env).get(255).equals("n255"),
                        "只留前 256 个：" + custom(env).size());
                check(!custom(env).contains("村落"), "表满了不补");
                opLevel(p, 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                h.handle(p, new C2SPanel(true));
                env.out().clear();
                put(root, "a", "长".repeat(40), false);
                env.lib().store().reloadAll("", s -> { });
                check(!env.out().of(S2CLibraryChanged.class).isEmpty(), "订阅者应照常收到变动");
                check(!custom(env).contains("长".repeat(40)), "超长的名字不进表");
                // 表满了，表外在用的名字照样能删掉（结构改成未分类）
                CategoryService.Outcome o = op(env, CategoryOp.DELETE, "长".repeat(40), "");
                check(o.status() == CategoryStatus.OK && cat(env, "a").isEmpty(), "表外的名字也能删：" + o);
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 15. 两个订阅者：一个人新建空分类、挪位置，另一个人都收到表（结构没变也推）。 */
    @GameTest(template = EMPTY)
    public static void tableOnlyChangesReachOthers(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p1 = LbKit.player(helper);
            ServerPlayer p2 = LbKit.player(helper);
            try {
                opLevel(p1, 2);
                opLevel(p2, 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                h.handle(p1, new C2SPanel(true));
                h.handle(p2, new C2SPanel(true));
                long version = env.lib().store().version();
                env.out().clear();
                h.handle(p1, new C2SCategoryOp(1, CategoryOp.CREATE, "", "甲"));
                h.handle(p1, new C2SCategoryOp(2, CategoryOp.CREATE, "", "乙"));
                List<Object> got = to(env.out(), p2);
                check(count(got, S2CCategories.class) == 2 && count(got, S2CLibraryChanged.class) == 0,
                        "另一个人应收到两份表、没有结构变动：" + got);
                h.handle(p1, new C2SCategoryOp(3, CategoryOp.MOVE, "乙", "甲"));
                S2CCategories last = (S2CCategories) to(env.out(), p2).get(to(env.out(), p2).size() - 1);
                check(last.custom().equals(List.of("乙", "甲")), "挪位置后另一个人收到新顺序：" + last.custom());
                check(env.lib().store().version() == version, "只改表不该换快照");
                // 重复建、删不存在的：回包照旧，表不变
                h.handle(p1, new C2SCategoryOp(4, CategoryOp.CREATE, "", "甲"));
                check(env.out().last(S2CCategoryResult.class).status() == CategoryStatus.EXISTS, "重复建应 EXISTS");
            } finally {
                deop(p1);
                deop(p2);
                LbKit.removePlayer(p1);
                LbKit.removePlayer(p2);
                LbKit.cleanup(env);
            }
        });
    }

    // ---- 设计找茬补的几条 ----

    /** /sw reload 后手改的表文件生效；改坏了保留内存里的表并写回好文件。 */
    @GameTest(template = EMPTY)
    public static void reloadRereadsTableFile(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "甲", false);
            put(root, "b", "乙", false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(custom(env).equals(List.of("甲", "乙")), "开服时的表：" + custom(env));
                Files.writeString(table(root), "{\"custom\": [\"乙\", \"甲\", \"丙\"]}", StandardCharsets.UTF_8);
                env.lib().reloadAll("", s -> { });
                check(custom(env).equals(List.of("乙", "甲", "丙")), "手改的顺序和新分类应生效：" + custom(env));
                Files.writeString(table(root), "{\"custom\": [\"乙\",", StandardCharsets.UTF_8);
                env.lib().reloadAll("", s -> { });
                check(custom(env).equals(List.of("乙", "甲", "丙")), "坏文件不该清掉内存里的表：" + custom(env));
                check(fileTable(root).equals(List.of("乙", "甲", "丙")), "应按内存写回好文件");
                Files.delete(table(root));
                env.lib().reloadAll("", s -> { });
                check(custom(env).equals(List.of("甲", "乙")), "删掉文件后按对账重建：" + custom(env));
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 旧版本留下的 @Home：按自建名处理（不归进未分类），能被改名、删除；JSON 语法错的结构跳过、算没改成。 */
    @GameTest(template = EMPTY)
    public static void legacyAtNameAndBrokenJson(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "@Home", false);
            put(root, "b", "村落", false);
            put(root, "c", "村落", false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(CategoryKeys.shown("@Home").equals("@Home") && CategoryKeys.shown("@me").isEmpty(),
                        "@Home 不是自带分类的写法，原样显示；@me 归进未分类");
                CategoryService.Outcome o = op(env, CategoryOp.MERGE, "@Home", "村落");
                check(o.status() == CategoryStatus.OK && cat(env, "a").equals("村落"), "@Home 能并走：" + o);

                Files.writeString(json(root, "c"), "{ \"oops\": ", StandardCharsets.UTF_8);
                env.lib().store().reloadAll("", s -> { });
                check(env.lib().store().get("c").jsonLine() >= 0, "c 的 JSON 应是语法错");
                o = op(env, CategoryOp.RENAME, "村落", "村子");
                check(o.status() == CategoryStatus.PARTIAL && o.failed() == 1 && o.moved() == 2, "语法错的应跳过：" + o);
                check(Files.readString(json(root, "c")).startsWith("{ \"oops\""), "手修中的文件不该被覆盖");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    // ---- 边角情况 ----

    private static ServerPlayer subscriber(GameTestHelper helper, ServerNetHandlerImpl h) {
        ServerPlayer p = LbKit.player(helper);
        opLevel(p, 2);
        h.handle(p, new C2SPanel(true));
        return p;
    }

    private static void dropPlayer(ServerPlayer p) {
        deop(p);
        LbKit.removePlayer(p);
    }

    /** 开服后表一次没推过（库里没有自建分类）时改「自带分类」开关：在线的人收到新表；开关没变不重发。 */
    @GameTest(template = EMPTY)
    public static void presetToggleWithoutEarlierPush(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
            ServerPlayer p = subscriber(helper, h);
            boolean old = SwConfig.LIBRARY_PRESET_CATEGORIES.get();
            try {
                env.out().clear();
                SwConfig.LIBRARY_PRESET_CATEGORIES.set(!old);
                env.lib().configReloaded();
                List<S2CCategories> got = env.out().of(S2CCategories.class);
                check(got.size() == 1 && got.get(0).presets() == !old, "开关改了应重发一份表，实际收到 " + got);
                env.out().clear();
                env.lib().configReloaded();
                check(env.out().of(S2CCategories.class).isEmpty(), "开关没变不该重发表");
            } finally {
                SwConfig.LIBRARY_PRESET_CATEGORIES.set(old);
                dropPlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 把表外的旧名字 @Home 并进未分类：这次就推一份带改名的表，推完不留没发的改名记录。 */
    @GameTest(template = EMPTY)
    public static void mergeOutOfTableNamePushesRename(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "@Home", false);
            LbKit.Env env = LbKit.start(helper, root);
            ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
            ServerPlayer p = subscriber(helper, h);
            try {
                env.out().clear();
                h.handle(p, new C2SCategoryOp(3, CategoryOp.MERGE, "@Home", ""));
                S2CCategoryResult r = env.out().last(S2CCategoryResult.class);
                check(r.status() == CategoryStatus.OK && r.moved() == 1, "合并应成功：" + r);
                List<S2CCategories> got = env.out().of(S2CCategories.class);
                List<?> pending = env.lib().categories().renamed();
                check(got.size() == 1 && got.get(0).renamed().equals(List.of(new S2CCategories.Renamed("@Home", ""))),
                        "应推一份带 @Home 改名的表，实际收到 " + got + "；还挂着没发的改名 " + pending);
                check(pending.isEmpty(), "推完不该再挂着改名记录：" + pending);
            } finally {
                dropPlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 写表文件失败一次之后，下一次推送照样把文件补写出来。 */
    @GameTest(template = EMPTY)
    public static void tableWriteFailureIsRetried(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            Path file = table(env.root());
            boolean old = SwConfig.LIBRARY_PRESET_CATEGORIES.get();
            try {
                // 用一个非空目录占住文件名，让原子改名失败
                Files.createDirectories(file.resolve("x"));
                CategoryService.Outcome o = op(env, CategoryOp.CREATE, "", "甲");
                check(o.status() == CategoryStatus.OK, "新建应成功：" + o);
                check(Files.isDirectory(file), "文件名应还被目录占着");
                IoExecutor.deleteTree(file);
                // 内容不变、只是开关变了的推送
                SwConfig.LIBRARY_PRESET_CATEGORIES.set(!old);
                env.lib().configReloaded();
                check(Files.isRegularFile(file) && fileTable(env.root()).equals(List.of("甲")),
                        "写失败之后应重试，表文件里要有「甲」");
            } finally {
                SwConfig.LIBRARY_PRESET_CATEGORIES.set(old);
                LbKit.cleanup(env);
            }
        });
    }

    /** 文件内容没变时 /sw reload：不重写文件（手写的注释留着），也不给订阅者重发表。 */
    @GameTest(template = EMPTY)
    public static void reloadUnchangedTableIsQuiet(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            put(root, "a", "村落", false);
            LbKit.Env env = LbKit.start(helper, root);
            ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
            ServerPlayer p = subscriber(helper, h);
            try {
                String hand = "// hand-written\n{\"custom\": [\"村落\"], \"format\": 1}\n";
                Files.writeString(table(root), hand, StandardCharsets.UTF_8);
                env.out().clear();
                env.lib().reloadAll("t", s -> {
                });
                List<S2CCategories> got = env.out().of(S2CCategories.class);
                check(got.isEmpty(), "表文件没变，reload 后不该重发表，实际收到 " + got.size() + " 份");
                check(Files.readString(table(root), StandardCharsets.UTF_8).equals(hand), "内容没变不该重写文件");
            } finally {
                dropPlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** MERGE 的目标和 CREATE / RENAME 一样先去首尾空白。 */
    @GameTest(template = EMPTY)
    public static void mergeTargetIsStripped(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                op(env, CategoryOp.CREATE, "", "甲");
                op(env, CategoryOp.CREATE, "", "海边");
                CategoryService.Outcome o = op(env, CategoryOp.MERGE, "甲", " 海边");
                check(o.status() == CategoryStatus.OK && o.key().equals("海边"), "目标带首尾空白应照样能并：" + o);
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 零宽空格、方向控制符、行 / 段分隔符不能出现在分类名里。 */
    @GameTest(template = EMPTY)
    public static void invisibleCharsRejected(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (int c : new int[]{0x200B, 0x200E, 0x202E, 0x2028, 0x2029, 0xFEFF}) {
                check(CategoryKeys.normalize("海" + (char) c + "边").isEmpty(),
                        "带 U+" + Integer.toHexString(c).toUpperCase() + " 的名字被接受了");
            }
            check(CategoryKeys.normalize("海边").isPresent(), "正常名字应接受");
        });
    }

    /** 更新版本写的表（format 2）：照读，这次运行不写回，文件原样留着。 */
    @GameTest(template = EMPTY)
    public static void newerFormatIsReadButNotWritten(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            String newer = "{\"format\": 2, \"custom\": [\"甲\"], \"groups\": []}\n";
            Files.createDirectories(root);
            Files.writeString(table(root), newer, StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                op(env, CategoryOp.CREATE, "", "乙");
                check(custom(env).equals(List.of("甲", "乙")), "应读到甲并建出乙：" + custom(env));
                check(Files.readString(table(root), StandardCharsets.UTF_8).equals(newer), "新格式文件不该被改写");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }
}
