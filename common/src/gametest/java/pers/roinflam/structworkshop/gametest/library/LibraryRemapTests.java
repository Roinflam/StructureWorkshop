package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.ProbeItem;
import pers.roinflam.structworkshop.data.RemapAction;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.library.CategoryCommands;
import pers.roinflam.structworkshop.library.EntryOps;
import pers.roinflam.structworkshop.library.ImportExport;
import pers.roinflam.structworkshop.library.ImportRules;
import pers.roinflam.structworkshop.library.NbtImporter;
import pers.roinflam.structworkshop.library.RemapCommands;
import pers.roinflam.structworkshop.library.SchemImporter;
import pers.roinflam.structworkshop.library.ServerNetHandlerImpl;
import pers.roinflam.structworkshop.library.Transfers;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SRemapApply;
import pers.roinflam.structworkshop.net.c2s.C2SRemapProbe;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 缺失方块逐种处理在结构库这一层的部分（设计 15.4 GameTest 7～16）：带规则导入、记住的规则、目标校验、
 * 处理库里的结构、命令、导出带属性、缺失方块清单及时更新、坏的规则文件直接调服务端函数；探测、应用、分片上传的大规则表、
 * 每人一个任务和取消经过网络处理器。
 */
public final class LibraryRemapTests {
    private static final String EMPTY = "empty";
    private static final String STAIRS = "somemod:fancy_stairs";
    private static final String LAMP = "somemod:lamp";
    private static final String PIPE = "othermod:pipe";

    private LibraryRemapTests() {
    }

    private static RemapRule to(String id) {
        return RemapRule.replace(new ResourceLocation(id));
    }

    private static Map<String, RemapRule> rules(Object... kv) {
        Map<String, RemapRule> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], (RemapRule) kv[i + 1]);
        }
        return m;
    }

    private static CompoundTag block(int x, int y, int z, int state) {
        CompoundTag b = new CompoundTag();
        b.put("pos", LbKit.ints(x, y, z));
        b.putInt("state", state);
        return b;
    }

    /**
     * 4×1×2 的 .nbt：(0,0,0) 石头；朝北的缺失楼梯两格 (1,0,0)(0,0,1)；缺失的灯两格 (2,0,0)(1,0,1)；
     * 缺失的管道一格 (3,0,0)。
     */
    private static void writeSample(Path file) throws Exception {
        CompoundTag root = new CompoundTag();
        root.put("size", LbKit.ints(4, 1, 2));
        ListTag pal = new ListTag();
        pal.add(LbKit.paletteEntry("minecraft:stone"));
        pal.add(LbKit.paletteEntry(STAIRS, "facing", "north", "half", "bottom"));
        pal.add(LbKit.paletteEntry(LAMP));
        pal.add(LbKit.paletteEntry(PIPE));
        ListTag blocks = new ListTag();
        blocks.add(block(0, 0, 0, 0));
        blocks.add(block(1, 0, 0, 1));
        blocks.add(block(0, 0, 1, 1));
        blocks.add(block(2, 0, 0, 2));
        blocks.add(block(1, 0, 1, 2));
        blocks.add(block(3, 0, 0, 3));
        root.put("palette", pal);
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        root.putInt("DataVersion", NbtImporter.currentDataVersion());
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(root, file.toFile());
    }

    private static SwTemplate template(LbKit.Env env, String id) {
        return env.lib().templates().resolve(env.lib().store().get(id).fileHash(), id, false);
    }

    private static JsonObject rulesFile(Path root) throws Exception {
        return JsonParser.parseString(Files.readString(root.resolve("import-rules.json"), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonObject("rules");
    }

    private static String key(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
    }

    private static Object[] args(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getArgs() : new Object[0];
    }

    private static boolean hasLine(CategoryCommands.Reply r, String k) {
        return r.lines().stream().anyMatch(c -> key(c).equals("structworkshop." + k));
    }

    /** 7. 带规则导入、记住的规则合并、超过上限删最早的。 */
    @GameTest(template = EMPTY)
    public static void importWithRules(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                Path imp = env.root().resolve("import");
                writeSample(imp.resolve("mixed.nbt"));
                Map<String, RemapRule> shown = rules(STAIRS, to("minecraft:oak_stairs"), LAMP, RemapRule.VOID,
                        PIPE, RemapRule.KEEP);
                EntryOps.Result r = env.lib().importExport().importFile("mixed.nbt", null, shown, "T").join();
                check(r.ok() && r.args().equals(List.of("0", "1", "1", "1")), "带规则导入应成功、换一种清一种留一种：" + r);
                SwTemplate t = template(env, "mixed");
                check(t.stateAt(1, 0, 0).is(Blocks.OAK_STAIRS)
                        && t.stateAt(1, 0, 0).getValue(StairBlock.FACING) == Direction.NORTH
                        && t.stateAt(0, 0, 1) == t.stateAt(1, 0, 0), "楼梯应换成朝北的橡木楼梯");
                check(t.indexAt(2, 0, 0) == SwTemplate.VOID && t.indexAt(1, 0, 1) == SwTemplate.VOID, "灯应清空");
                check(t.missing(t.indexAt(3, 0, 0)), "管道应保留为缺失方块");
                StructureEntry e = env.lib().store().entry("mixed");
                check(e.template().missingBlocks().equals(List.of(PIPE)), "缺失方块清单只剩管道：" + e.template());
                check((env.lib().store().get("mixed").flags() & EntrySummary.MISSING_BLOCKS) != 0, "应挂缺方块");
                check(!Files.exists(imp.resolve("mixed.nbt")) && Files.isRegularFile(imp.resolve("imported/mixed.nbt")),
                        "原文件应移进 imported/");
                check(!Files.exists(env.root().resolve("import-rules.json")), "导入本身不该改记忆表");

                env.lib().importRules().remember(shown);
                JsonObject f = rulesFile(env.root());
                check(f.get(STAIRS).getAsString().equals("minecraft:oak_stairs") && f.get(LAMP).getAsString().isEmpty()
                        && !f.has(PIPE), "记忆表应只记换成和清空：" + f);

                writeSample(imp.resolve("clean.nbt"));
                r = env.lib().importExport().importFile("clean.nbt", null, rules(STAIRS, to("minecraft:oak_stairs"),
                        LAMP, RemapRule.VOID, PIPE, to("minecraft:stone")), "T").join();
                check(r.ok() && r.args().get(3).equals("0"), "全部处理掉的导入：" + r);
                check(env.lib().store().entry("clean").template().missingBlocks().isEmpty()
                        && (env.lib().store().get("clean").flags() & EntrySummary.MISSING_BLOCKS) == 0,
                        "全部处理掉以后不该挂缺方块");

                env.lib().importRules().remember(rules(STAIRS, RemapRule.KEEP));
                f = rulesFile(env.root());
                check(!f.has(STAIRS) && f.has(LAMP), "选了保留的应从记忆表里删掉：" + f);

                Map<String, RemapRule> fill = new LinkedHashMap<>();
                for (int i = 0; i < ImportRules.MAX; i++) {
                    fill.put("fill:b" + i, RemapRule.VOID);
                }
                env.lib().importRules().remember(fill);
                f = rulesFile(env.root());
                check(f.size() == ImportRules.MAX && !f.has(LAMP) && f.has("fill:b0"), "塞满后最早的一条应被删：" + f.size());
                env.lib().importRules().remember(rules("fill:extra", RemapRule.VOID));
                f = rulesFile(env.root());
                check(f.size() == ImportRules.MAX && !f.has("fill:b0") && f.has("fill:extra"), "再加一条又删最早的");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 8. 目标方块不存在、剥离开着时目标是命令方块：整个请求不做，一个文件都没导，记忆表没变。 */
    @GameTest(template = EMPTY)
    public static void badTargetsRejected(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                check(SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get(), "测试假定命令方块剥离开着");
                Path imp = env.root().resolve("import");
                writeSample(imp.resolve("mixed.nbt"));
                int before = env.lib().store().items().size();
                EntryOps.Result r = env.lib().importExport().importFile("mixed.nbt", null,
                        rules(STAIRS, to("minecraft:oak_stairs"), LAMP, to("minecraft:no_such_block")), "T").join();
                check(!r.ok() && "msg.remap_bad_target".equals(r.error()) && r.args().get(0).equals(LAMP)
                        && r.args().get(2).equals("msg.remap_reason.no_block"), "不存在的目标应拒绝并指出是哪一条：" + r);
                r = env.lib().importExport().importFile("mixed.nbt", null,
                        rules(LAMP, to("minecraft:chain_command_block")), "T").join();
                check(!r.ok() && r.args().get(2).equals("msg.remap_reason.command_block"), "命令方块目标应拒绝：" + r);
                check(Files.isRegularFile(imp.resolve("mixed.nbt")) && env.lib().store().items().size() == before,
                        "被拒时不该导入任何文件");
                check(!Files.exists(env.root().resolve("import-rules.json")) && env.lib().importRules().size() == 0,
                        "被拒时记忆表不变");
                check(ImportRules.checkAll(rules(LAMP, to("minecraft:command_block")), false) == null,
                        "剥离关着时可以换成命令方块");
                check(ImportRules.checkAll(rules(LAMP, RemapRule.VOID, PIPE, RemapRule.KEEP), true) == null,
                        "清空、保留不查目标");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** (0,0,0)(1,0,0)(2,0,0) 石头；(0,1,0) 箱子；(1,1,0) 缺失的板条箱（带物品，算容器）；(2,1,0) 缺失的管道。 */
    private static SwTemplate crates() {
        SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 2, 1));
        for (int x = 0; x < 3; x++) {
            b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
        }
        b.set(0, 1, 0, Blocks.CHEST.defaultBlockState());
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putString("LootTable", "minecraft:chests/simple_dungeon");
        b.blockEntity(0, 1, 0, chest);
        CompoundTag crate = new CompoundTag();
        crate.putString("Name", "somemod:crate");
        b.setMissing(1, 1, 0, crate);
        CompoundTag items = new CompoundTag();
        items.put("Items", new ListTag());
        b.blockEntity(1, 1, 0, items);
        CompoundTag pipe = new CompoundTag();
        pipe.putString("Name", PIPE);
        b.setMissing(2, 1, 0, pipe);
        return b.build();
    }

    private static final String OVERRIDES = """
            [{ "pos": [1, 1, 0], "mode": "empty" }, { "pos": [0, 1, 0], "mode": "keep" }]""";

    /** 10. 处理库里的结构：写回、留底、revision、去掉失效单设；不生效不写；占位、只读、做到一半模板被换。 */
    @GameTest(template = EMPTY)
    public static void remapLibraryEntry(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "crates", "板条箱", crates(), false);
            LbKit.writePair(root, "ro", "只读", crates(), false);
            Path roJson = root.resolve("structures/ro.json");
            String text = Files.readString(roJson, StandardCharsets.UTF_8);
            Files.writeString(roJson, text.replaceFirst("\"format\"\\s*:\\s*1", "\"format\": 99"),
                    StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            var store = env.lib().store();
            Path swt = root.resolve("structures/crates.swt");
            try {
                StructureEntry e0 = store.entry("crates");
                check(e0.template().containers().size() == 2, "样本应有两个容器：" + e0.template().containers());
                var pr = env.lib().edits().patch("crates", e0.revision(),
                        Map.of("loot.overrides", JsonParser.parseString(OVERRIDES)), false, "T");
                check(pr.status() == EditStatus.OK, "写单设应成功：" + pr);
                int rev = store.entry("crates").revision();
                String oldHash = store.get("crates").fileHash();

                // 全是保留：不写文件、revision 不变
                byte[] bytes = Files.readAllBytes(swt);
                EntryOps.Result r = env.lib().importExport().remapEntry("crates", rules(PIPE, RemapRule.KEEP,
                        "minecraft:stone", RemapRule.VOID), "T").join();
                check(r.ok() && r.entry() == null && r.args().get(2).equals("2"), "不生效时应成功、什么都不写：" + r);
                check(Arrays.equals(bytes, Files.readAllBytes(swt)) && store.entry("crates").revision() == rev,
                        "不生效时文件和 revision 都不该动");

                // 占着、只读：文件都没动
                store.markBusy("crates");
                r = env.lib().importExport().remapEntry("crates", rules(PIPE, RemapRule.VOID), "T").join();
                store.clearBusy("crates");
                check(!r.ok() && "msg.remap_busy".equals(r.error()), "占着时应回 BUSY：" + r);
                r = env.lib().importExport().remapEntry("ro", rules(PIPE, RemapRule.VOID), "T").join();
                check(!r.ok() && "msg.read_only".equals(r.error()), "只读的应回 READ_ONLY：" + r);
                check(Arrays.equals(bytes, Files.readAllBytes(swt)) && store.entry("crates").revision() == rev,
                        "被拒时文件和 revision 都不该动");

                // 正常处理：板条箱换成石头（不再是容器），管道保留
                r = env.lib().importExport().remapEntry("crates", rules("somemod:crate", to("minecraft:stone")), "T")
                        .join();
                check(r.ok() && r.args().equals(List.of("1", "0", "1", "1")), "处理应成功、去掉一条单设：" + r);
                StructureEntry e = store.entry("crates");
                String newHash = store.get("crates").fileHash();
                check(!newHash.equals(oldHash) && e.template().hash().equals(newHash), "应换成新哈希");
                check(SwTemplateIO.hashOf(Files.readAllBytes(swt)).equals(newHash), "磁盘上应是新模板");
                check(Files.isRegularFile(root.resolve("structures/history/crates/" + oldHash + ".swt"))
                        || Files.isRegularFile(root.resolve("history/crates/" + oldHash + ".swt")), "旧模板应在 history 里");
                check(e.revision() == rev + 1, "revision 应 + 1：" + rev + " → " + e.revision());
                check(e.loot().overrides().size() == 1 && e.loot().overrides().get(0).pos().getX() == 0,
                        "失效的容器单设应去掉：" + e.loot().overrides());
                check(e.template().missingBlocks().equals(List.of(PIPE)) && e.template().containers().size() == 1,
                        "template 段应按新模板重算：" + e.template());
                check(e.template().airMode() == e0.template().airMode()
                        && e.template().groundLayer() == e0.template().groundLayer(), "空气方式、嵌入层数应沿用");
                SwTemplate t = template(env, "crates");
                check(t.stateAt(1, 1, 0).is(Blocks.STONE) && t.blockEntityAt(t.linear(1, 1, 0)) == null,
                        "板条箱应换成石头、去掉方块实体数据");

                // 做到一半模板被换：结果丢掉，新模板还是当前的
                SwTemplateIO.Written other = SwTemplateIO.write(LbKit.sampleTemplate(2));
                env.lib().importExport().setBeforeRemapWriteForTest(() -> {
                    try {
                        Files.write(swt, other.gzip());
                    } catch (java.io.IOException ex) {
                        throw new RuntimeException(ex);
                    }
                });
                r = env.lib().importExport().remapEntry("crates", rules(PIPE, RemapRule.VOID), "T").join();
                env.lib().importExport().setBeforeRemapWriteForTest(null);
                check(!r.ok() && "msg.remap_busy".equals(r.error()), "模板被换时应丢掉结果：" + r);
                check(SwTemplateIO.hashOf(Files.readAllBytes(swt)).equals(other.hash()), "磁盘上应是换进来的模板");
                check(store.get("crates").fileHash().equals(other.hash())
                        && store.entry("crates").template().hash().equals(other.hash()), "当前模板应是换进来的那份");
                check(!store.isBusy("crates"), "结束后应放开占位");
            } finally {
                env.lib().importExport().setBeforeRemapWriteForTest(null);
                LbKit.cleanup(env);
            }
        });
    }

    /** 11. /sw import 套用记住的规则；/sw missing、/sw importrule 各走一遍。 */
    @GameTest(template = EMPTY)
    public static void remapCommands(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "crates", "板条箱", crates(), false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                ImportRules ir = env.lib().importRules();
                ir.set(STAIRS, to("minecraft:oak_stairs"));
                ir.set(LAMP, RemapRule.VOID);
                ir.set("somemod:crate", to("minecraft:barrel"));
                ir.set("gone:thing", to("gonemod:block"));
                writeSample(env.root().resolve("import/cmd.nbt"));
                CategoryCommands.Reply r = RemapCommands.importFile(env.lib(), "cmd.nbt", "T").join();
                check(r.ok() && hasLine(r, "cmd.imported") && hasLine(r, "cmd.import_remap"), "命令导入：" + r);
                Component summary = r.lines().stream().filter(c -> key(c).equals("structworkshop.cmd.import_remap"))
                        .findFirst().orElseThrow();
                check(Arrays.equals(args(summary), new Object[]{1, 1, 1}), "应换一种、清一种、留一种："
                        + Arrays.toString(args(summary)));
                check(env.lib().store().entry("cmd").template().missingBlocks().equals(List.of(PIPE)),
                        "命令导入应套记住的规则");
                check(ir.size() == 4, "命令导入不改记忆表");

                r = RemapCommands.missing(env.lib(), "crates").join();
                check(r.ok() && hasLine(r, "cmd.missing.header") && hasLine(r, "cmd.missing.apply_hint")
                        && r.lines().size() == 4, "/sw missing 应列出两种和提示：" + r);
                Component header = r.lines().get(0);
                check(Arrays.equals(args(header), new Object[]{"crates", 2, 2L}), "标题应是两种两格："
                        + Arrays.toString(args(header)));
                check(!RemapCommands.missing(env.lib(), "nope").join().ok(), "没有的结构应失败");

                r = RemapCommands.missingApply(env.lib(), "crates", "T").join();
                check(r.ok() && hasLine(r, "cmd.missing.applied"), "/sw missing apply：" + r);
                SwTemplate t = template(env, "crates");
                check(t.stateAt(1, 1, 0).is(Blocks.BARREL)
                        && t.blockEntityAt(t.linear(1, 1, 0)) != null
                        && env.lib().store().entry("crates").template().containers().size() == 2,
                        "换成木桶后应补上空的容器数据、仍算容器");
                r = RemapCommands.missingApply(env.lib(), "crates", "T").join();
                check(r.ok() && hasLine(r, "cmd.missing.nothing"), "再处理一次应无事可做：" + r);

                r = RemapCommands.ruleList(env.lib());
                check(r.ok() && hasLine(r, "cmd.importrule.header") && r.lines().size() == 5, "规则列表：" + r);
                check(r.lines().get(4).getString().length() > 0 && r.lines().get(4).getSiblings().size() == 2,
                        "目标不在的那条应标出来");
                check(!ir.effective(true).containsKey("gone:thing") && ir.all().containsKey("gone:thing"),
                        "目标不在的规则当没有，但留在表里");

                check(RemapCommands.ruleSet(env.lib(), "\"weird name\" void").ok()
                        && RemapRule.VOID.equals(ir.get("weird name")), "带空格的原名应能记");
                check(!RemapCommands.ruleSet(env.lib(), "a:b minecraft:no_such_block").ok() && ir.get("a:b") == null,
                        "不存在的目标不该记");
                check(!RemapCommands.ruleSet(env.lib(), "a:b minecraft:command_block").ok(), "命令方块目标不该记");
                check(!RemapCommands.ruleSet(env.lib(), "onlyone").ok(), "缺参数应给用法");
                check(RemapCommands.ruleSet(env.lib(), "a:b minecraft:stone").ok()
                        && ir.get("a:b").equals(to("minecraft:stone")), "合规的应记下");
                check(RemapCommands.ruleRemove(env.lib(), "\"weird name\"").ok() && ir.get("weird name") == null,
                        "删除应成功");
                check(!RemapCommands.ruleRemove(env.lib(), "\"weird name\"").ok(), "再删应说没有");
                JsonObject f = rulesFile(root);
                check(f.has("a:b") && !f.has("weird name") && f.has("gone:thing"), "命令改动应写进文件：" + f);
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 12. 带属性的缺失方块导出 .nbt / .schem 再导入，原始条目和导出前相同。 */
    @GameTest(template = EMPTY)
    public static void exportKeepsMissingProperties(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            CompoundTag stairs = LbKit.paletteEntry(STAIRS, "half", "top", "facing", "north");
            CompoundTag lamp = LbKit.paletteEntry(LAMP);
            SwTemplate.Builder b = SwTemplate.builder(new Vec3i(3, 1, 1));
            b.set(0, 0, 0, Blocks.STONE.defaultBlockState());
            b.setMissing(1, 0, 0, stairs);
            b.setMissing(2, 0, 0, lamp);
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "props", "带属性", b.build(), false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(env.lib().importExport().export("props", false, null, 0).join().ok(), "导出 .nbt 失败");
                check(env.lib().importExport().export("props", true, null, 0).join().ok(), "导出 .schem 失败");
                SwTemplate n = NbtImporter.read(root.resolve("export/props.nbt"), true, "T").template();
                SwTemplate s = SchemImporter.read(root.resolve("export/props.schem"), true, "T").template();
                for (SwTemplate t : new SwTemplate[]{n, s}) {
                    String what = t == n ? ".nbt" : ".schem";
                    check(t.stateAt(0, 0, 0).is(Blocks.STONE), what + "：石头不对");
                    check(stairs.equals(t.missingEntry(t.indexAt(1, 0, 0))), what + "：楼梯的原始条目应带属性："
                            + t.missingEntry(t.indexAt(1, 0, 0)));
                    check(lamp.equals(t.missingEntry(t.indexAt(2, 0, 0))), what + "：灯的原始条目不对："
                            + t.missingEntry(t.indexAt(2, 0, 0)));
                }
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    private static void setMissingInJson(Path json, String... names) throws Exception {
        JsonObject o = JsonParser.parseString(Files.readString(json, StandardCharsets.UTF_8)).getAsJsonObject();
        check(o.has("template"), "参数文件里应有 template 段");
        JsonArray a = new JsonArray();
        Stream.of(names).forEach(a::add);
        o.getAsJsonObject("template").add("missingBlocks", a);
        Files.writeString(json, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
    }

    /** 15. 把 template.missingBlocks 手改成别的再加载 / 重载：被改回实际的清单。 */
    @GameTest(template = EMPTY)
    public static void missingBlocksFieldRefreshed(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            LbKit.writePair(root, "crates", "板条箱", crates(), false);
            Path json = root.resolve("structures/crates.json");
            setMissingInJson(json, "x:y");
            LbKit.Env env = LbKit.start(helper, root);
            try {
                List<String> want = List.of("somemod:crate", PIPE);
                StructureEntry e = env.lib().store().entry("crates");
                check(e.template().missingBlocks().equals(want), "开服时应改回实际的清单：" + e.template().missingBlocks());
                check(Files.readString(json, StandardCharsets.UTF_8).contains(PIPE)
                        && !Files.readString(json, StandardCharsets.UTF_8).contains("x:y"), "应写回参数文件");
                int rev = e.revision();
                setMissingInJson(json, "z:z");
                env.lib().store().reloadAll("T", s -> { });
                e = env.lib().store().entry("crates");
                check(e.template().missingBlocks().equals(want) && e.revision() == rev + 1,
                        "重载时应改回实际的清单、revision + 1：" + e.template().missingBlocks() + " " + e.revision());
                env.lib().store().reloadAll("T", s -> { });
                check(env.lib().store().entry("crates").revision() == rev + 1, "清单一致时再重载不该再变");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 16. import-rules.json 写坏再启动：改名 .broken、按空表；/sw reload 时手改的生效。 */
    @GameTest(template = EMPTY)
    public static void brokenRulesFile(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            Files.writeString(root.resolve("import-rules.json"), "{ \"format\": 1, \"rules\": [ oops",
                    StandardCharsets.UTF_8);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                check(env.lib().importRules().size() == 0, "坏文件应按空表");
                check(Files.isRegularFile(root.resolve("import-rules.json.broken"))
                        && !Files.exists(root.resolve("import-rules.json")), "坏文件应改名成 .broken");
                env.lib().importRules().set(LAMP, RemapRule.VOID);
                check(rulesFile(root).has(LAMP), "之后的改动应照常写文件");

                Files.writeString(root.resolve("import-rules.json"), """
                        { "format": 1, "rules": { "hand:made": "minecraft:stone", "bad:value": 7, "keep:me": null } }""",
                        StandardCharsets.UTF_8);
                env.lib().reloadAll("T", s -> { });
                ImportRules ir = env.lib().importRules();
                check(ir.size() == 1 && ir.get("hand:made").equals(to("minecraft:stone")) && ir.get(LAMP) == null,
                        "/sw reload 后手改的应生效，读不懂的、保留的丢掉：" + ir.all());
                check(!env.lib().importRulesReloadKept(), "这次重读应换上了文件内容");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    // ---------------------------------------------------------------- 经过包的探测和应用（D6）

    private static void op(ServerPlayer p) {
        p.server.getPlayerList().getOps().add(new ServerOpListEntry(p.getGameProfile(), 2, false));
    }

    private static void deop(ServerPlayer p) {
        p.server.getPlayerList().getOps().remove(p.getGameProfile());
    }

    /** 一个只有缺失的灯的 n×1×1 文件，再加一格石头。 */
    private static void writeLamps(Path file, int n) throws Exception {
        CompoundTag root = new CompoundTag();
        root.put("size", LbKit.ints(n + 1, 1, 1));
        ListTag pal = new ListTag();
        pal.add(LbKit.paletteEntry("minecraft:stone"));
        pal.add(LbKit.paletteEntry(LAMP));
        ListTag blocks = new ListTag();
        blocks.add(block(0, 0, 0, 0));
        for (int i = 1; i <= n; i++) {
            blocks.add(block(i, 0, 0, 1));
        }
        root.put("palette", pal);
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        root.putInt("DataVersion", NbtImporter.currentDataVersion());
        Files.createDirectories(file.getParent());
        NbtIo.writeCompressed(root, file.toFile());
    }

    private static <T> List<T> sentFor(LbKit.Env env, Class<T> type, int reqId) {
        return env.out().of(type).stream().filter(m -> reqIdOf(m) == reqId).toList();
    }

    private static int reqIdOf(Object m) {
        if (m instanceof S2CRemapProbe p) {
            return p.reqId();
        }
        if (m instanceof S2CRemapResult r) {
            return r.reqId();
        }
        if (m instanceof S2CProgress p) {
            return p.reqId();
        }
        if (m instanceof S2CRequestFailed f) {
            return f.reqId();
        }
        return -1;
    }

    private static void upload(ServerNetHandlerImpl h, ServerPlayer p, int reqId, int uploadId, String text) {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        h.handle(p, new C2SUploadBegin(reqId, uploadId, UploadKind.EDIT, "rules.json", b.length, Transfers.sha1(b)));
        for (int off = 0, idx = 0; off < b.length; off += C2SUploadPart.MAX_DATA, idx++) {
            h.handle(p, new C2SUploadPart(uploadId, idx, Arrays.copyOfRange(b, off,
                    Math.min(b.length, off + C2SUploadPart.MAX_DATA))));
        }
    }

    /** 9. 探测两个文件：同种相加、出现在几个里、按格数排、记住的规则填上；坏文件、越界路径只是自己那条带错误；没有 edit 回 DENIED。 */
    @GameTest(template = EMPTY)
    public static void probeMergesFiles(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            op(p);
            try {
                Path imp = env.root().resolve("import");
                writeSample(imp.resolve("a.nbt"));
                writeLamps(imp.resolve("b.nbt"), 3);
                Files.write(imp.resolve("bad.nbt"), new byte[]{1, 2, 3, 4});
                env.lib().importRules().set(LAMP, RemapRule.VOID);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                h.handle(p, new C2SRemapProbe(1, RemapSource.IMPORT_FILES,
                        List.of("a.nbt", "b.nbt", "bad.nbt", "../x.nbt", "a.nbt")));
                S2CRemapProbe r = env.out().last(S2CRemapProbe.class);
                check(r.reqId() == 1 && r.items().size() == 4, "重复的名字应去掉：" + r.items());
                ProbeItem a = r.items().get(0);
                check(a.ok() && a.name().equals("a.nbt") && a.sizeX() == 4 && a.sizeZ() == 2 && a.blocks() == 6
                        && a.missingKinds() == 3 && a.missingBlocks() == 5, "a.nbt 的概况不对：" + a);
                check(r.items().get(1).ok() && r.items().get(1).missingBlocks() == 3, "b.nbt 三格灯");
                check(!r.items().get(2).ok() && r.items().get(2).error().equals("msg.import_bad_file"),
                        "坏文件只是自己那条带错误：" + r.items().get(2));
                check(!r.items().get(3).ok() && r.items().get(3).error().equals("msg.import_bad_file"),
                        "带路径的名字应被拒：" + r.items().get(3));
                List<MissingKind> k = r.kinds();
                check(k.size() == 3 && k.get(0).name().equals(LAMP) && k.get(0).blocks() == 5 && k.get(0).sources() == 2
                        && k.get(0).action() == RemapAction.VOID, "灯两个文件相加 5 格、排第一、带记住的清空：" + k);
                check(k.get(1).name().equals(STAIRS) && k.get(1).blocks() == 2 && k.get(1).sources() == 1
                        && k.get(1).action() == RemapAction.KEEP && k.get(2).name().equals(PIPE), "其余按格数排：" + k);
                check(r.moreKinds() == 0, "没有没列出的");
                check(sentFor(env, S2CProgress.class, 1).size() == 4, "每一项报一次进度");
                check(Files.isRegularFile(imp.resolve("a.nbt")), "探测不动文件");
                check(!env.lib().remapRunning(p.getUUID()), "探测完应放开");

                // 库里的结构：只读文件，不进模板缓存（15.9 的 3-14）
                check(env.lib().importExport().importFile("a.nbt", null, Map.of(), "T").join().ok(), "先导入一个");
                String hash = env.lib().store().get("a").fileHash();
                env.lib().templates().clearMemory();
                h.handle(p, new C2SRemapProbe(2, RemapSource.ENTRIES, List.of("a", "nope")));
                S2CRemapProbe e = env.out().last(S2CRemapProbe.class);
                check(e.reqId() == 2 && e.items().get(0).ok() && e.items().get(0).missingBlocks() == 5
                        && e.items().get(0).blocks() == 6, "结构的概况不对：" + e.items());
                check(!e.items().get(1).ok() && e.items().get(1).error().equals("msg.not_found"), "不存在的结构");
                check(e.kinds().size() == 3, "结构里也是三种");
                check(env.lib().templates().cached(hash) == null, "探测结构不该把模板读进缓存");

                deop(p);
                h.handle(p, new C2SRemapProbe(3, RemapSource.IMPORT_FILES, List.of("b.nbt")));
                check(env.out().last(S2CRequestFailed.class).error() == ReqError.DENIED, "没有 edit 应回 DENIED");
                check(sentFor(env, S2CRemapProbe.class, 3).isEmpty(), "没权限不回探测结果");
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 13. 超过 30000 字节的规则表走分片上传能应用；规则读不懂、目标不行时整个不做。 */
    @GameTest(template = EMPTY)
    public static void applyThroughPackets(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            op(p);
            try {
                Path imp = env.root().resolve("import");
                writeSample(imp.resolve("a.nbt"));
                writeLamps(imp.resolve("b.nbt"), 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);

                h.handle(p, new C2SRemapApply(1, RemapSource.IMPORT_FILES, List.of("b.nbt"),
                        "{\"" + LAMP + "\": \"minecraft:no_such_block\"}", 0));
                S2CRemapResult bad = env.out().last(S2CRemapResult.class);
                check(bad.status() == RemapStatus.INVALID_RULE && bad.badRule().equals(LAMP) && bad.items().isEmpty(),
                        "目标不存在应回 INVALID_RULE 并指出哪一条：" + bad);
                h.handle(p, new C2SRemapApply(2, RemapSource.IMPORT_FILES, List.of("b.nbt"), "[1]", 0));
                check(env.out().last(S2CRemapResult.class).status() == RemapStatus.INVALID_RULE, "不是对象");
                check(Files.isRegularFile(imp.resolve("b.nbt")) && env.lib().store().get("b") == null
                        && env.lib().importRules().size() == 0, "被拒时什么都不做");

                Map<String, RemapRule> big = rules(STAIRS, to("minecraft:oak_stairs"), LAMP, RemapRule.VOID,
                        PIPE, RemapRule.KEEP);
                for (int i = 0; i < 1200; i++) {
                    big.put(String.format("fillermod:filler_block_%04d", i), RemapRule.VOID);
                }
                String json = RemapRule.toJson(big);
                check(C2SRemapApply.inlineBytes(List.of("a.nbt"), json) > C2SRemapApply.MAX_INLINE_BYTES,
                        "样本应超过单包上限：" + json.length());
                upload(h, p, 3, 7, json);
                h.handle(p, new C2SRemapApply(4, RemapSource.IMPORT_FILES, List.of("a.nbt", "b.nbt"), "", 7));
                S2CRemapResult r = env.out().last(S2CRemapResult.class);
                check(r.reqId() == 4 && r.status() == RemapStatus.OK && r.items().size() == 2, "应用应成功：" + r);
                RemapItem ra = r.items().get(0);
                check(ra.ok() && ra.id().equals("a") && ra.args().equals(List.of("0", "1", "1", "1"))
                        && r.items().get(1).ok(), "两个文件都导入：" + r.items());
                check(r.replacedKinds() == 1 && r.voidedKinds() == 1, "灯在两个文件里只算一种：" + r);
                check(template(env, "a").meta().missingBlocks().equals(List.of(PIPE)), "a 里只剩管道");
                check(template(env, "b").meta().missingBlocks().isEmpty(), "b 的灯清空了");
                JsonObject remembered = rulesFile(env.root());
                check(remembered.has(STAIRS) && remembered.has(LAMP) && !remembered.has(PIPE)
                        && remembered.has("fillermod:filler_block_1199"), "一批做完记一次规则");
                check(sentFor(env, S2CProgress.class, 4).size() == 2, "每个文件报一次进度");
                check(!env.lib().remapRunning(p.getUUID()), "应用完应放开");

                JsonObject tooMany = new JsonObject();
                for (int i = 0; i <= RemapRule.MAX_RULES; i++) {
                    tooMany.addProperty("m:b" + i, "");
                }
                upload(h, p, 5, 8, tooMany.toString());
                h.handle(p, new C2SRemapApply(6, RemapSource.ENTRIES, List.of("a"), "", 8));
                check(env.out().last(S2CRemapResult.class).status() == RemapStatus.TOO_MANY_RULES, "超过 4096 条");
                h.handle(p, new C2SRemapApply(7, RemapSource.ENTRIES, List.of("a"), "", 99));
                S2CRequestFailed lost = env.out().last(S2CRequestFailed.class);
                check(lost.reqId() == 7 && lost.error() == ReqError.ERROR, "上传号不存在应回失败");

                // 库里的结构走同一个包
                h.handle(p, new C2SRemapApply(8, RemapSource.ENTRIES, List.of("a", "nope"),
                        "{\"" + PIPE + "\": \"\"}", 0));
                S2CRemapResult er = env.out().last(S2CRemapResult.class);
                check(er.status() == RemapStatus.OK && er.items().get(0).ok()
                        && er.items().get(0).args().equals(List.of("0", "1", "0", "0"))
                        && !er.items().get(1).ok() && er.items().get(1).error().equals("msg.not_found")
                        && er.voidedKinds() == 1, "处理库里的结构：" + er);
                check(template(env, "a").meta().missingBlocks().isEmpty(), "管道清空后不再缺方块");
            } finally {
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 批量探测、应用做到第二项时抛异常：回失败、放开占位，不会一直显示忙。 */
    @GameTest(template = EMPTY)
    public static void batchErrorReleasesJob(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            op(p);
            try {
                Path imp = env.root().resolve("import");
                writeLamps(imp.resolve("a.nbt"), 1);
                writeLamps(imp.resolve("b.nbt"), 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                ImportExport ie = env.lib().importExport();
                ie.setBeforeBatchItemForTest(name -> {
                    if (name.equals("b.nbt")) {
                        throw new IllegalStateException("boom");
                    }
                });
                h.handle(p, new C2SRemapProbe(1, RemapSource.IMPORT_FILES, List.of("a.nbt", "b.nbt")));
                List<S2CRequestFailed> f1 = sentFor(env, S2CRequestFailed.class, 1);
                check(f1.size() == 1 && f1.get(0).error() == ReqError.ERROR, "探测中途出错应回失败：" + f1);
                check(!env.lib().remapRunning(p.getUUID()), "探测出错后应放开");

                h.handle(p, new C2SRemapApply(2, RemapSource.IMPORT_FILES, List.of("a.nbt", "b.nbt"),
                        "{\"" + LAMP + "\": \"\"}", 0));
                List<S2CRequestFailed> f2 = sentFor(env, S2CRequestFailed.class, 2);
                check(f2.size() == 1 && f2.get(0).error() == ReqError.ERROR, "应用中途出错应回失败：" + f2);
                check(!env.lib().remapRunning(p.getUUID()), "应用出错后应放开");

                ie.setBeforeBatchItemForTest(null);
                h.handle(p, new C2SRemapProbe(3, RemapSource.IMPORT_FILES, List.of("b.nbt")));
                check(sentFor(env, S2CRemapProbe.class, 3).size() == 1, "放开后能再探测");
                String nul = "a" + (char) 0 + ".nbt";
                h.handle(p, new C2SRemapProbe(4, RemapSource.IMPORT_FILES, List.of(nul)));
                List<S2CRemapProbe> r4 = sentFor(env, S2CRemapProbe.class, 4);
                check(r4.size() == 1 && !env.lib().remapRunning(p.getUUID()), "带 NUL 的文件名应当只是认不出：" + r4);
            } finally {
                env.lib().importExport().setBeforeBatchItemForTest(null);
                deop(p);
                LbKit.removePlayer(p);
                LbKit.cleanup(env);
            }
        });
    }

    /** 14. 同一个人探测没跑完又发探测、应用：回 BUSY；取消后还没轮到的不做，任务结束后放开。 */
    @GameTest(template = EMPTY)
    public static void oneJobPerPlayerAndCancel(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            ServerPlayer p = LbKit.player(helper);
            ServerPlayer other = LbKit.player(helper);
            op(p);
            op(other);
            try {
                Path imp = env.root().resolve("import");
                writeLamps(imp.resolve("a.nbt"), 1);
                writeLamps(imp.resolve("b.nbt"), 2);
                ServerNetHandlerImpl h = new ServerNetHandlerImpl(env::lib);
                ImportExport ie = env.lib().importExport();
                boolean[] once = {false};
                ie.setBeforeBatchItemForTest(name -> {
                    if (once[0]) {
                        return;
                    }
                    once[0] = true;
                    h.handle(p, new C2SRemapProbe(2, RemapSource.IMPORT_FILES, List.of("a.nbt")));
                    h.handle(p, new C2SRemapApply(3, RemapSource.IMPORT_FILES, List.of("a.nbt"), "{}", 0));
                    h.handle(other, new C2SRemapProbe(4, RemapSource.IMPORT_FILES, List.of("b.nbt")));
                    h.handle(p, new C2SCancel(1));
                });
                h.handle(p, new C2SRemapProbe(1, RemapSource.IMPORT_FILES, List.of("a.nbt", "b.nbt")));
                for (int id : new int[]{2, 3}) {
                    List<S2CRequestFailed> f = sentFor(env, S2CRequestFailed.class, id);
                    check(f.size() == 1 && f.get(0).error() == ReqError.BUSY, "第 " + id + " 个请求应回 BUSY：" + f);
                }
                check(sentFor(env, S2CRemapProbe.class, 4).size() == 1, "别人的探测不受影响");
                check(sentFor(env, S2CRemapProbe.class, 1).isEmpty(), "取消了的探测不回结果");
                check(sentFor(env, S2CProgress.class, 1).size() == 1, "取消后第二个文件不再读");
                check(!env.lib().remapRunning(p.getUUID()), "取消后任务应放开");

                once[0] = false;
                ie.setBeforeBatchItemForTest(name -> {
                    if (!once[0]) {
                        once[0] = true;
                        h.handle(p, new C2SCancel(5));
                    }
                });
                h.handle(p, new C2SRemapApply(5, RemapSource.IMPORT_FILES, List.of("a.nbt", "b.nbt"),
                        "{\"" + LAMP + "\": \"\"}", 0));
                S2CRemapResult r = env.out().last(S2CRemapResult.class);
                check(r.reqId() == 5 && r.items().size() == 2 && r.items().get(0).ok() && !r.items().get(1).ok()
                        && r.items().get(1).error().equals("msg.cancelled"), "取消后还没轮到的记成已取消：" + r.items());
                check(!Files.exists(imp.resolve("a.nbt")) && Files.isRegularFile(imp.resolve("b.nbt")),
                        "做完的那个移走了，没轮到的还在");
                check(env.lib().importRules().get(LAMP) != null, "做了一部分也记规则");
                ie.setBeforeBatchItemForTest(null);
                h.handle(p, new C2SRemapProbe(6, RemapSource.IMPORT_FILES, List.of("b.nbt")));
                check(sentFor(env, S2CRemapProbe.class, 6).size() == 1, "放开后能再探测");
            } finally {
                env.lib().importExport().setBeforeBatchItemForTest(null);
                deop(p);
                deop(other);
                LbKit.removePlayer(p);
                LbKit.removePlayer(other);
                LbKit.cleanup(env);
            }
        });
    }
}
