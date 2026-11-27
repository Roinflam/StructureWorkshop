package pers.roinflam.structworkshop.gametest.library;

import static pers.roinflam.structworkshop.gametest.library.LbKit.check;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.core.Direction;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.library.CommandStrip;
import pers.roinflam.structworkshop.library.EntryOps;
import pers.roinflam.structworkshop.library.Exporters;
import pers.roinflam.structworkshop.library.ImportExport;
import pers.roinflam.structworkshop.library.NbtImporter;
import pers.roinflam.structworkshop.library.SchemImporter;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 导入导出（设计 6.6）：EC5 风格的空 .nbt、代码生成的多调色板 .nbt、.schem v2 / v3 样本导入；
 * 导出 .nbt 再导入逐格相等；数据版本比当前新的拒绝。样本都在这里现生成，写进测试用的临时目录。
 */
public final class LibraryImportTests {
    private static final String EMPTY = "empty";

    private LibraryImportTests() {
    }

    private static int dv() {
        return NbtImporter.currentDataVersion();
    }

    /** 3×2×3：底层石头，(1,1,1) 一个带东西的箱子，(0,1,0) 朝东的橡木楼梯，(2,1,2) 一个命令方块。 */
    private static CompoundTag nbtSample(boolean multiPalette, int dataVersion) {
        CompoundTag root = new CompoundTag();
        root.put("size", LbKit.ints(3, 2, 3));
        ListTag pal = new ListTag();
        pal.add(LbKit.paletteEntry("minecraft:stone"));
        pal.add(LbKit.paletteEntry("minecraft:chest", "facing", "south", "type", "single", "waterlogged", "false"));
        pal.add(LbKit.paletteEntry("minecraft:oak_stairs", "facing", "east", "half", "bottom", "shape", "straight",
                "waterlogged", "false"));
        pal.add(LbKit.paletteEntry("minecraft:command_block", "facing", "up", "conditional", "false"));
        pal.add(LbKit.paletteEntry("minecraft:air"));
        pal.add(LbKit.paletteEntry("somemod:fancy_block"));
        ListTag blocks = new ListTag();
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                blocks.add(block(x, 0, z, 0, null));
            }
        }
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putString("LootTable", "minecraft:chests/simple_dungeon");
        blocks.add(block(1, 1, 1, 1, chest));
        blocks.add(block(0, 1, 0, 2, null));
        blocks.add(block(2, 1, 2, 3, null));
        blocks.add(block(2, 1, 0, 4, null));
        blocks.add(block(0, 1, 2, 5, null));
        if (multiPalette) {
            ListTag palettes = new ListTag();
            palettes.add(pal);
            ListTag other = new ListTag();
            for (int i = 0; i < pal.size(); i++) {
                other.add(LbKit.paletteEntry("minecraft:dirt"));
            }
            palettes.add(other);
            root.put("palettes", palettes);
        } else {
            root.put("palette", pal);
        }
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        root.putInt("DataVersion", dataVersion);
        return root;
    }

    private static CompoundTag block(int x, int y, int z, int state, CompoundTag nbt) {
        CompoundTag b = new CompoundTag();
        b.put("pos", LbKit.ints(x, y, z));
        b.putInt("state", state);
        if (nbt != null) {
            b.put("nbt", nbt);
        }
        return b;
    }

    /** 检查导入出来的模板和 nbtSample 的内容一致（命令方块已换成空气）。 */
    private static void checkSample(SwTemplate t, String what) {
        check(t.size().getX() == 3 && t.size().getY() == 2 && t.size().getZ() == 3, what + "：尺寸不对");
        check(t.stateAt(0, 0, 0).is(Blocks.STONE) && t.stateAt(2, 0, 2).is(Blocks.STONE), what + "：底层应是石头");
        check(t.stateAt(1, 1, 1).is(Blocks.CHEST) && t.stateAt(1, 1, 1).getValue(ChestBlock.FACING) == Direction.SOUTH,
                what + "：箱子不对");
        CompoundTag be = t.blockEntityAt(t.linear(1, 1, 1));
        check(be != null && be.getString("LootTable").equals("minecraft:chests/simple_dungeon"), what + "：箱子的方块实体不对");
        check(t.stateAt(0, 1, 0).is(Blocks.OAK_STAIRS) && t.stateAt(0, 1, 0).getValue(StairBlock.FACING) == Direction.EAST,
                what + "：楼梯不对");
        check(t.stateAt(2, 1, 2).isAir() && t.indexAt(2, 1, 2) != SwTemplate.VOID, what + "：命令方块应换成空气");
        check(t.stateAt(2, 1, 0).isAir() && t.indexAt(2, 1, 0) != SwTemplate.VOID, what + "：显式写的空气应保留");
        check(t.indexAt(1, 1, 0) == SwTemplate.VOID, what + "：没写到的位置应是空位");
        check(t.missing(t.indexAt(0, 1, 2)) && t.meta().missingBlocks().contains("somemod:fancy_block"),
                what + "：不认识的方块应记为缺失");
    }

    @GameTest(template = EMPTY)
    public static void importNbtFiles(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            LbKit.Env env = LbKit.start(helper);
            try {
                Path imp = env.root().resolve("import");
                Files.createDirectories(imp);
                // EC5 风格的空模板：就用 jar 里那份 empty.nbt
                try (InputStream in = LibraryImportTests.class.getResourceAsStream(
                        "/data/structworkshop/structure/empty.nbt")) {
                    check(in != null, "jar 里找不到 empty.nbt");
                    Files.write(imp.resolve("empty.nbt"), in.readAllBytes());
                }
                NbtIo.writeCompressed(nbtSample(false, dv()), imp.resolve("gen.nbt"));
                NbtIo.writeCompressed(nbtSample(true, dv()), imp.resolve("multi.nbt"));
                check(env.lib().importExport().listFiles().size() == 3, "导入框应列出 3 个文件");

                EntryOps.Result empty = env.lib().importExport().importFile("empty.nbt", null, Map.of(), "T").join();
                check(empty.ok() && empty.id().equals("empty"), "空模板导入失败：" + empty);
                StructureEntry e = env.lib().store().entry("empty");
                check(!e.enabled() && e.template().size().getX() == 5 && e.template().blocks() == 0,
                        "空模板应停用、5 宽、0 个方块");
                check((env.lib().store().get("empty").flags() & EntrySummary.NEW_IMPORT) != 0, "应标新导入");
                check(!Files.exists(imp.resolve("empty.nbt")) && Files.isRegularFile(imp.resolve("imported/empty.nbt")),
                        "转完原文件应移进 import/imported/");

                EntryOps.Result gen = env.lib().importExport().importFile("gen.nbt", "gen_x", Map.of(), "T").join();
                check(gen.ok() && gen.id().equals("gen_x") && gen.args().get(0).equals("1"),
                        "生成的 .nbt 导入失败或命令方块没计数：" + gen);
                checkSample(env.lib().templates().resolve(env.lib().store().get("gen_x").fileHash(), "gen_x", false),
                        "gen.nbt");
                EntryOps.Result multi = env.lib().importExport().importFile("multi.nbt", null, Map.of(), "T").join();
                check(multi.ok(), "多调色板导入失败：" + multi);
                checkSample(env.lib().templates().resolve(env.lib().store().get(multi.id()).fileHash(), multi.id(),
                        false), "multi.nbt");
                check(!env.lib().importExport().importFile("../x.nbt", null, Map.of(), "T").join().ok(), "不许跳出导入文件夹");
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    /** 按 Sponge 规范拼 .schem；v3 时包一层 Schematic、方块放进 Blocks。 */
    private static CompoundTag schemSample(int version, int dataVersion) {
        String[] palette = {"minecraft:air", "minecraft:stone",
                "minecraft:chest[facing=south,type=single,waterlogged=false]",
                "minecraft:oak_stairs[facing=east,half=bottom,shape=straight,waterlogged=false]",
                "minecraft:command_block[conditional=false,facing=up]", "somemod:fancy_block"};
        int[][][] grid = new int[3][2][3];
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                grid[x][0][z] = 1;
            }
        }
        grid[1][1][1] = 2;
        grid[0][1][0] = 3;
        grid[2][1][2] = 4;
        grid[0][1][2] = 5;
        java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
        for (int y = 0; y < 2; y++) {
            for (int z = 0; z < 3; z++) {
                for (int x = 0; x < 3; x++) {
                    int v = grid[x][y][z];
                    while ((v & ~0x7f) != 0) {
                        data.write((v & 0x7f) | 0x80);
                        v >>>= 7;
                    }
                    data.write(v);
                }
            }
        }
        CompoundTag pal = new CompoundTag();
        for (int i = 0; i < palette.length; i++) {
            pal.putInt(palette[i], i);
        }
        CompoundTag chestBe = new CompoundTag();
        chestBe.putIntArray("Pos", new int[]{1, 1, 1});
        chestBe.putString("Id", "minecraft:chest");
        CompoundTag body = new CompoundTag();
        body.putString("LootTable", "minecraft:chests/simple_dungeon");
        ListTag bes = new ListTag();
        if (version == 3) {
            chestBe.put("Data", body);
        } else {
            chestBe.merge(body);
        }
        bes.add(chestBe);
        CompoundTag s = new CompoundTag();
        s.putInt("Version", version);
        s.putInt("DataVersion", dataVersion);
        s.putShort("Width", (short) 3);
        s.putShort("Height", (short) 2);
        s.putShort("Length", (short) 3);
        s.putIntArray("Offset", new int[]{5, 6, 7});
        if (version == 3) {
            CompoundTag blocks = new CompoundTag();
            blocks.put("Palette", pal);
            blocks.putByteArray("Data", data.toByteArray());
            blocks.put("BlockEntities", bes);
            s.put("Blocks", blocks);
            CompoundTag root = new CompoundTag();
            root.put("Schematic", s);
            return root;
        }
        s.putInt("PaletteMax", palette.length);
        s.put("Palette", pal);
        s.putByteArray("BlockData", data.toByteArray());
        s.put("BlockEntities", bes);
        return s;
    }

    private static ListTag doubles(double... v) {
        ListTag l = new ListTag();
        for (double d : v) {
            l.add(net.minecraft.nbt.DoubleTag.valueOf(d));
        }
        return l;
    }

    private static CompoundTag entityBody(String id) {
        CompoundTag e = new CompoundTag();
        e.putString("id", id);
        return e;
    }

    /** 剥离开着时：命令方块矿车（连骑着它的）不收，告示牌文字上的点击事件去掉、文字留着；关着时原样。 */
    @GameTest(template = EMPTY)
    public static void importStripsCommandEntitiesAndSignClicks(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            String click = "{\"text\":\"hi\",\"clickEvent\":{\"action\":\"run_command\",\"value\":\"/op x\"},"
                    + "\"extra\":[{\"text\":\"!\",\"clickEvent\":{\"action\":\"run_command\",\"value\":\"/kill\"}}]}";
            CompoundTag root = nbtSample(false, dv());
            ListTag pal = root.getList("palette", 10);
            pal.add(LbKit.paletteEntry("minecraft:oak_sign", "rotation", "0", "waterlogged", "false"));
            CompoundTag sign = new CompoundTag();
            sign.putString("id", "minecraft:sign");
            CompoundTag front = new CompoundTag();
            ListTag lines = new ListTag();
            lines.add(net.minecraft.nbt.StringTag.valueOf(click));
            for (int i = 0; i < 3; i++) {
                lines.add(net.minecraft.nbt.StringTag.valueOf("\"\""));
            }
            front.put("messages", lines);
            sign.put("front_text", front);
            root.getList("blocks", 10).add(block(1, 1, 0, pal.size() - 1, sign));
            ListTag ents = new ListTag();
            CompoundTag pig = entityBody("minecraft:pig");
            ListTag riders = new ListTag();
            riders.add(entityBody("minecraft:command_block_minecart"));
            pig.put("Passengers", riders);
            for (CompoundTag body : new CompoundTag[]{entityBody("minecraft:command_block_minecart"), pig,
                    entityBody("minecraft:armor_stand")}) {
                CompoundTag et = new CompoundTag();
                et.put("pos", doubles(0.5, 1, 0.5));
                et.put("blockPos", LbKit.ints(0, 1, 0));
                et.put("nbt", body);
                ents.add(et);
            }
            root.put("entities", ents);

            NbtImporter.Imported on = NbtImporter.parse(root, true, "T");
            check(on.template().entities().size() == 1
                    && on.template().entities().get(0).nbt().getString("id").equals("minecraft:armor_stand"),
                    ".nbt：命令方块矿车和骑着它的猪都不该收：" + on.template().entities());
            check(on.strippedCommandBlocks() == 3, ".nbt：应记剥掉 1 个命令方块 + 2 个实体：" + on.strippedCommandBlocks());
            CompoundTag be = on.template().blockEntityAt(on.template().linear(1, 1, 0));
            String line = be.getCompound("front_text").getList("messages", 8).getString(0);
            check(!line.contains("clickEvent") && line.contains("hi") && line.contains("!"),
                    ".nbt：告示牌应去掉点击事件、留下文字：" + line);

            NbtImporter.Imported off = NbtImporter.parse(root, false, "T");
            check(off.template().entities().size() == 3, ".nbt：剥离关着时实体应原样收下");
            check(off.template().blockEntityAt(off.template().linear(1, 1, 0)).getCompound("front_text")
                    .getList("messages", 8).getString(0).contains("clickEvent"), ".nbt：剥离关着时告示牌原样");

            CompoundTag schem = schemSample(2, dv());
            ListTag sEnts = new ListTag();
            for (String id : new String[]{"minecraft:command_block_minecart", "minecraft:armor_stand"}) {
                CompoundTag et = new CompoundTag();
                et.putString("Id", id);
                et.put("Pos", doubles(0.5, 1, 0.5));
                sEnts.add(et);
            }
            schem.put("Entities", sEnts);
            NbtImporter.Imported s = SchemImporter.parse(schem, true, "T");
            check(s.template().entities().size() == 1 && s.strippedCommandBlocks() == 2,
                    ".schem：命令方块矿车不该收：" + s.template().entities() + " / " + s.strippedCommandBlocks());
        });
    }

    /** 命令方块矿车的 id 大小写、省略命名空间、旧叫法都认；别的矿车不误伤。 */
    @GameTest(template = EMPTY)
    public static void stripNormalizesCommandMinecartIds(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (String id : new String[]{"Minecraft:Command_Block_Minecart", "command_block_minecart",
                    "MINECRAFT:COMMAND_BLOCK_MINECART", "minecraft:commandblock_minecart"}) {
                check(CommandStrip.isCommandEntity(entityBody(id)), "应认出命令方块矿车：" + id);
            }
            CompoundTag pig = entityBody("minecraft:pig");
            ListTag riders = new ListTag();
            CompoundTag cow = entityBody("minecraft:cow");
            ListTag inner = new ListTag();
            inner.add(entityBody("COMMAND_BLOCK_MINECART"));
            cow.put("Passengers", inner);
            riders.add(cow);
            pig.put("Passengers", riders);
            check(CommandStrip.isCommandEntity(pig), "第二层乘客是命令方块矿车，整组都该认出");
            for (String id : new String[]{"minecraft:minecart", "minecraft:chest_minecart", "Minecart", "",
                    "somemod:command_block_minecart"}) {
                check(!CommandStrip.isCommandEntity(entityBody(id)), "不该当成命令方块矿车：" + id);
            }

            CompoundTag root = nbtSample(false, dv());
            ListTag ents = new ListTag();
            for (String id : new String[]{"Command_Block_Minecart", "minecraft:minecart"}) {
                CompoundTag et = new CompoundTag();
                et.put("pos", doubles(0.5, 1, 0.5));
                et.put("nbt", entityBody(id));
                ents.add(et);
            }
            root.put("entities", ents);
            NbtImporter.Imported on = NbtImporter.parse(root, true, "T");
            check(on.template().entities().size() == 1
                    && on.template().entities().get(0).nbt().getString("id").equals("minecraft:minecart"),
                    ".nbt：写法不规范的命令方块矿车也不该收：" + on.template().entities());
        });
    }

    private static CompoundTag signWith(String... lines) {
        CompoundTag sign = new CompoundTag();
        sign.putString("id", "minecraft:sign");
        CompoundTag front = new CompoundTag();
        ListTag list = new ListTag();
        for (String l : lines) {
            list.add(net.minecraft.nbt.StringTag.valueOf(l));
        }
        front.put("messages", list);
        sign.put("front_text", front);
        return sign;
    }

    /** 告示牌：载入时会解析的 nbt / selector / score 整行换成纯文字，转义写法的点击事件也去掉；普通文字和样式原样。 */
    @GameTest(template = EMPTY)
    public static void stripSignResolvableText(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            String[] bad = {
                    "{\"selector\":\"@a\"}",
                    "{\"text\":\"a\",\"extra\":[{\"nbt\":\"Inventory\",\"entity\":\"@p\"}]}",
                    "{\"translate\":\"%s\",\"with\":[{\"score\":{\"name\":\"@p\",\"objective\":\"o\"}}]}",
                    "{\"text\":\"h\",\"hoverEvent\":{\"action\":\"show_text\",\"contents\":{\"selector\":\"@e\"}}}",
                    "{\"text\":\"x\",\"\\u0063lickEvent\":{\"action\":\"run_command\",\"value\":\"/op x\"}}",
                    "{\"text\":",
            };
            CompoundTag sign = signWith(bad);
            sign.putString("Text1", "{\"selector\":\"@s\"}");
            CommandStrip.cleanBlockEntity(sign);
            ListTag out = sign.getCompound("front_text").getList("messages", 8);
            check(out.size() == bad.length, "行数不该变：" + out);
            for (int i = 0; i < out.size(); i++) {
                String l = out.getString(i);
                check(!l.contains("selector") && !l.contains("\"nbt\"") && !l.contains("score")
                        && !l.contains("clickEvent") && !l.contains("lickEvent"), "第 " + i + " 行没清干净：" + l);
                check(net.minecraft.network.chat.Component.Serializer.fromJson(l, helper.getLevel().registryAccess()) != null, "第 " + i + " 行应能被原版读回：" + l);
            }
            check(out.getString(1).contains("\"a\"") && out.getString(3).contains("\"h\"")
                    && out.getString(4).contains("\"x\""), "文字本身应留下：" + out);
            check(!sign.getString("Text1").contains("selector"), "旧存法 Text1 也该清：" + sign.getString("Text1"));

            String styled = "{\"text\":\"keep\",\"color\":\"red\",\"bold\":true,"
                    + "\"hoverEvent\":{\"action\":\"show_text\",\"contents\":\"tip\"}}";
            CompoundTag plain = signWith(styled, "\"plain\"");
            CommandStrip.cleanBlockEntity(plain);
            ListTag kept = plain.getCompound("front_text").getList("messages", 8);
            net.minecraft.network.chat.Component k = net.minecraft.network.chat.Component.Serializer.fromJson(kept.getString(0),
                    helper.getLevel().registryAccess());
            check(k != null && k.getString().equals("keep") && k.getStyle().isBold()
                    && k.getStyle().getColor() != null && k.getStyle().getHoverEvent() != null,
                    "普通文字的颜色、粗体、悬停提示应原样：" + kept.getString(0));
            check(net.minecraft.network.chat.Component.Serializer.fromJson(kept.getString(1), helper.getLevel().registryAccess()).getString().equals("plain"),
                    "纯文字行应原样：" + kept.getString(1));
        });
    }

    private static CompoundTag spawnEntry(CompoundTag entity) {
        CompoundTag data = new CompoundTag();
        data.put("entity", entity);
        CompoundTag w = new CompoundTag();
        w.put("data", data);
        w.putInt("weight", 1);
        return w;
    }

    private static CompoundTag fallingBlock(String block) {
        CompoundTag e = entityBody("minecraft:falling_block");
        CompoundTag st = new CompoundTag();
        st.putString("Name", block);
        e.put("BlockState", st);
        return e;
    }

    /** 刷怪笼、刷怪笼矿车、falling_block、文字展示实体、讲台成书：要丢的丢、要清的清，普通内容不动。 */
    @GameTest(template = EMPTY)
    public static void stripSpawnersFallingBlocksAndBooks(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            check(CommandStrip.isCommandEntity(fallingBlock("minecraft:command_block"))
                    && CommandStrip.isCommandEntity(fallingBlock("Repeating_Command_Block")), "落下的命令方块应整个丢掉");
            check(!CommandStrip.isCommandEntity(fallingBlock("minecraft:sand")), "落下的沙子不该丢");

            CompoundTag nested = entityBody("minecraft:spawner_minecart");
            CompoundTag nestedData = new CompoundTag();
            nestedData.put("entity", entityBody("minecraft:command_block_minecart"));
            nested.put("SpawnData", nestedData);
            CompoundTag spawner = new CompoundTag();
            spawner.putString("id", "minecraft:mob_spawner");
            CompoundTag sd = new CompoundTag();
            sd.put("entity", entityBody("minecraft:command_block_minecart"));
            spawner.put("SpawnData", sd);
            ListTag pots = new ListTag();
            pots.add(spawnEntry(entityBody("minecraft:pig")));
            pots.add(spawnEntry(fallingBlock("minecraft:chain_command_block")));
            pots.add(spawnEntry(nested));
            spawner.put("SpawnPotentials", pots);
            CommandStrip.cleanBlockEntity(spawner);
            check(!spawner.contains("SpawnData"), "刷命令方块矿车的 SpawnData 应去掉：" + spawner);
            ListTag left = spawner.getList("SpawnPotentials", 10);
            check(left.size() == 2 && left.getCompound(0).getCompound("data").getCompound("entity").getString("id")
                    .equals("minecraft:pig"), "SpawnPotentials 只该删掉落下的命令方块那项：" + left);
            CompoundTag cart = left.getCompound(1).getCompound("data").getCompound("entity");
            check(cart.getString("id").equals("minecraft:spawner_minecart") && !cart.contains("SpawnData"),
                    "刷怪笼矿车留着，里面一层的 SpawnData 也该清：" + cart);

            CompoundTag zombie = new CompoundTag();
            zombie.putString("id", "minecraft:mob_spawner");
            CompoundTag zd = new CompoundTag();
            zd.put("entity", entityBody("minecraft:zombie"));
            zombie.put("SpawnData", zd);
            CompoundTag before = zombie.copy();
            CommandStrip.cleanBlockEntity(zombie);
            check(zombie.equals(before), "普通刷怪笼不该动：" + zombie);

            CompoundTag fallingSpawner = fallingBlock("minecraft:spawner");
            CompoundTag ted = new CompoundTag();
            CompoundTag td = new CompoundTag();
            td.put("entity", entityBody("minecraft:command_block_minecart"));
            ted.put("SpawnData", td);
            fallingSpawner.put("TileEntityData", ted);
            CompoundTag display = entityBody("minecraft:text_display");
            display.putString("text", "{\"text\":\"t\",\"extra\":[{\"selector\":\"@a\"}]}");
            ListTag riders = new ListTag();
            riders.add(display);
            fallingSpawner.put("Passengers", riders);
            check(!CommandStrip.isCommandEntity(fallingSpawner), "落下的刷怪笼本身不该丢");
            CommandStrip.cleanEntity(fallingSpawner);
            check(!fallingSpawner.getCompound("TileEntityData").contains("SpawnData"), "落下方块带的刷怪数据应清");
            String shown = fallingSpawner.getList("Passengers", 10).getCompound(0).getString("text");
            // 1.21 起没有样式的纯文字写成 JSON 字符串（"t@a"），不再包一层 {"text":...}
            check(!shown.contains("selector") && (shown.startsWith("{\"text\":\"t") || shown.startsWith("\"t")),
                    "乘客里文字展示的选择器应去掉：" + shown);

            CompoundTag lectern = new CompoundTag();
            lectern.putString("id", "minecraft:lectern");
            // 1.21.1 的书页在数据组件里：components."minecraft:written_book_content".pages[]，每页 {raw, filtered}
            CompoundTag book = new CompoundTag();
            book.putString("id", "minecraft:written_book");
            book.putInt("count", 1);
            CompoundTag content = new CompoundTag();
            CompoundTag title = new CompoundTag();
            title.putString("raw", "t");
            content.put("title", title);
            content.putString("author", "a");
            ListTag pages = new ListTag();
            CompoundTag p0 = new CompoundTag();
            p0.putString("raw", "{\"nbt\":\"Inventory\",\"entity\":\"@p\"}");
            p0.putString("filtered", "{\"score\":{\"name\":\"@p\",\"objective\":\"o\"}}");
            pages.add(p0);
            CompoundTag p1 = new CompoundTag();
            p1.putString("raw", "{\"text\":\"page two\"}");
            pages.add(p1);
            content.put("pages", pages);
            CompoundTag components = new CompoundTag();
            components.put("minecraft:written_book_content", content);
            book.put("components", components);
            lectern.put("Book", book);
            CommandStrip.cleanBlockEntity(lectern);
            ListTag cp = lectern.getCompound("Book").getCompound("components")
                    .getCompound("minecraft:written_book_content").getList("pages", 10);
            check(!cp.getCompound(0).getString("raw").contains("nbt") && cp.getCompound(1).getString("raw").contains("page two"),
                    "成书页面应去掉 nbt、普通页留着：" + cp);
            check(!cp.getCompound(0).getString("filtered").contains("score"), "成书书页的 filtered 也该清");
            CompoundTag writable = lectern.copy();
            CompoundTag wComponents = writable.getCompound("Book").getCompound("components");
            writable.getCompound("Book").putString("id", "minecraft:writable_book");
            CompoundTag wContent = wComponents.getCompound("minecraft:written_book_content");
            wComponents.remove("minecraft:written_book_content");
            wComponents.put("minecraft:writable_book_content", wContent);
            wContent.getList("pages", 10).getCompound(0).putString("raw", "{\"selector\":\"@a\"}");
            CompoundTag wBefore = writable.copy();
            CommandStrip.cleanBlockEntity(writable);
            check(writable.equals(wBefore), "书与笔不会被解析，不该动");

            CompoundTag root = nbtSample(false, dv());
            ListTag ents = new ListTag();
            for (CompoundTag body : new CompoundTag[]{fallingBlock("minecraft:command_block"), fallingBlock("minecraft:sand")}) {
                CompoundTag et = new CompoundTag();
                et.put("pos", doubles(0.5, 1, 0.5));
                et.put("nbt", body);
                ents.add(et);
            }
            root.put("entities", ents);
            NbtImporter.Imported on = NbtImporter.parse(root, true, "T");
            check(on.template().entities().size() == 1 && on.strippedCommandBlocks() == 2,
                    ".nbt：落下的命令方块应算一个剥离：" + on.template().entities() + " / " + on.strippedCommandBlocks());
            NbtImporter.Imported off = NbtImporter.parse(root, false, "T");
            check(off.template().entities().size() == 2, ".nbt：剥离关着时原样收下");
        });
    }

    /** 试炼刷怪笼和普通刷怪笼一样只有 OP 能设数据：顶层 spawn_data、两套配置的 spawn_potentials 照样清，普通内容不动。 */
    @GameTest(template = EMPTY)
    public static void stripTrialSpawner(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            CompoundTag trial = new CompoundTag();
            trial.putString("id", "minecraft:trial_spawner");
            CompoundTag sd = new CompoundTag();
            sd.put("entity", entityBody("minecraft:command_block_minecart"));
            trial.put("spawn_data", sd);
            for (String cfg : new String[]{"normal_config", "ominous_config"}) {
                CompoundTag c = new CompoundTag();
                ListTag pots = new ListTag();
                pots.add(spawnEntry(entityBody("minecraft:zombie")));
                pots.add(spawnEntry(fallingBlock("minecraft:command_block")));
                c.put("spawn_potentials", pots);
                trial.put(cfg, c);
            }
            CommandStrip.cleanBlockEntity(trial);
            check(!trial.contains("spawn_data"), "刷命令方块矿车的 spawn_data 应去掉：" + trial);
            for (String cfg : new String[]{"normal_config", "ominous_config"}) {
                ListTag left = trial.getCompound(cfg).getList("spawn_potentials", 10);
                check(left.size() == 1 && left.getCompound(0).getCompound("data").getCompound("entity").getString("id")
                        .equals("minecraft:zombie"), cfg + " 只该删掉落下的命令方块那项：" + left);
            }

            CompoundTag plain = new CompoundTag();
            plain.putString("id", "minecraft:trial_spawner");
            CompoundTag zd = new CompoundTag();
            zd.put("entity", entityBody("minecraft:zombie"));
            plain.put("spawn_data", zd);
            CompoundTag nc = new CompoundTag();
            ListTag zp = new ListTag();
            zp.add(spawnEntry(entityBody("minecraft:skeleton")));
            nc.put("spawn_potentials", zp);
            plain.put("normal_config", nc);
            CompoundTag before = plain.copy();
            CommandStrip.cleanBlockEntity(plain);
            check(plain.equals(before), "普通试炼刷怪笼不该动：" + plain);
        });
    }

    @GameTest(template = EMPTY)
    public static void importSchemV2V3(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            for (int v : new int[]{2, 3}) {
                NbtImporter.Imported imp = SchemImporter.parse(schemSample(v, dv()), true, "T");
                SwTemplate t = imp.template();
                String what = ".schem v" + v;
                check(imp.strippedCommandBlocks() == 1, what + "：应去掉 1 个命令方块");
                check(t.stateAt(0, 0, 0).is(Blocks.STONE) && t.stateAt(1, 1, 1).is(Blocks.CHEST)
                        && t.stateAt(0, 1, 0).getValue(StairBlock.FACING) == Direction.EAST, what + "：方块不对");
                CompoundTag be = t.blockEntityAt(t.linear(1, 1, 1));
                check(be != null && be.getString("id").equals("minecraft:chest")
                        && be.getString("LootTable").equals("minecraft:chests/simple_dungeon") && !be.contains("Pos"),
                        what + "：方块实体应转成 {id, …}：" + be);
                check(t.missing(t.indexAt(0, 1, 2)), what + "：不认识的方块应记为缺失");
                check(t.stateAt(2, 1, 0).isAir(), what + "：空气位置不对");
            }
            // 走一遍文件：写进导入文件夹再导入
            LbKit.Env env = LbKit.start(helper);
            try {
                Path imp = env.root().resolve("import");
                Files.createDirectories(imp);
                NbtIo.writeCompressed(schemSample(2, dv()), imp.resolve("小屋 v2.schem"));
                EntryOps.Result r = env.lib().importExport().importFile("小屋 v2.schem", null, Map.of(), "T").join();
                check(r.ok() && env.lib().store().entry(r.id()).meta().name().equals("小屋 v2"),
                        "中文带空格的文件名应能导入，名称取文件名：" + r);
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void exportThenImportIsEqual(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            Path root = LbKit.newRoot();
            SwTemplate src = LbKit.sampleTemplate(3);
            LbKit.writePair(root, "hut", "Hut", src, false);
            LbKit.Env env = LbKit.start(helper, root);
            try {
                ImportExport.Exported nbt = env.lib().importExport().export("hut", false, null, 0).join();
                check(nbt.ok() && Files.isRegularFile(root.resolve("export/hut.nbt")), "导出 .nbt 失败");
                SwTemplate back = NbtImporter.read(root.resolve("export/hut.nbt"), true, "T").template();
                check(Exporters.sameBlocks(src, back), ".nbt 导出再导入应逐格相等");
                CompoundTag be = back.blockEntityAt(back.linear(1, 1, 1));
                check(be != null && be.getString("LootTable").equals("minecraft:chests/simple_dungeon"),
                        "导出再导入后方块实体不对");

                ImportExport.Exported schem = env.lib().importExport().export("hut", true, null, 0).join();
                check(schem.ok(), "导出 .schem 失败");
                SwTemplate s = SchemImporter.read(root.resolve("export/hut.schem"), true, "T").template();
                for (int y = 0; y < src.sizeY(); y++) {
                    for (int z = 0; z < src.sizeZ(); z++) {
                        for (int x = 0; x < src.sizeX(); x++) {
                            if (src.indexAt(x, y, z) != SwTemplate.VOID) {
                                check(src.stateAt(x, y, z) == s.stateAt(x, y, z), ".schem 往返在 (" + x + "," + y + ","
                                        + z + ") 不同");
                            } else {
                                check(s.stateAt(x, y, z).isAir(), ".schem 里空位应写成空气");
                            }
                        }
                    }
                }
            } finally {
                LbKit.cleanup(env);
            }
        });
    }

    @GameTest(template = EMPTY)
    public static void rejectNewerDataVersion(GameTestHelper helper) {
        LbKit.run(helper, () -> {
            int newer = dv() + 100;
            try {
                NbtImporter.parse(nbtSample(false, newer), true, "T");
                check(false, ".nbt 数据版本比当前新应拒绝");
            } catch (NbtImporter.ImportException e) {
                check(e.key.equals("msg.import_newer"), "拒绝原因不对：" + e.key);
            }
            try {
                SchemImporter.parse(schemSample(3, newer), true, "T");
                check(false, ".schem 数据版本比当前新应拒绝");
            } catch (NbtImporter.ImportException e) {
                check(e.key.equals("msg.import_newer"), "拒绝原因不对：" + e.key);
            }
            // 旧版本的照常升级读进来
            NbtImporter.Imported old = NbtImporter.parse(nbtSample(false, 3337), true, "T");
            check(old.template().stateAt(0, 0, 0).is(Blocks.STONE), "旧版本 .nbt 升级后应能读");
            check(NbtUtils.getDataVersion(Exporters.toNbt(old.template()), 0) == dv(), "导出应写当前数据版本");
            check(BlockPos.ZERO.equals(old.template().meta().sourceMin()), "导入的来源坐标应是原点");
        });
    }
}
