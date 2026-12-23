package pers.roinflam.structworkshop.gametest.overrides;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.TemplateState;
import pers.roinflam.structworkshop.library.Exporters;
import pers.roinflam.structworkshop.library.FileLayout;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.TemplateRecord;
import pers.roinflam.structworkshop.overrides.ContentClassifier;
import pers.roinflam.structworkshop.overrides.content.AdoptService;
import pers.roinflam.structworkshop.overrides.content.SampleGenerator;
import pers.roinflam.structworkshop.overrides.content.TemplateIndex;
import pers.roinflam.structworkshop.overrides.content.TemplateReader;
import pers.roinflam.structworkshop.overrides.content.TemplateSubstitution;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

public final class ContentTests {
    private static final String EMPTY = "empty";
    private static final Path BASE = Path.of("structworkshop-ctest");
    private static final ResourceLocation SMALL_HOUSE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/houses/plains_small_house_1");
    private static final ResourceLocation WEAPONSMITH =
            ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/houses/plains_weaponsmith_1");

    private ContentTests() {
    }

    private interface Body {
        void run() throws Exception;
    }

    private static void run(GameTestHelper helper, Body body) {
        try {
            body.run();
        } catch (GameTestAssertException e) {
            throw e;
        } catch (Throwable t) {
            t.printStackTrace();
            throw new GameTestAssertException(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
        helper.succeed();
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    private static Path newRoot() throws Exception {
        Files.createDirectories(BASE);
        return Files.createTempDirectory(BASE.toAbsolutePath(), "c");
    }

    private static CompoundTag original(MinecraftServer server, ResourceLocation id) throws Exception {
        CompoundTag t = TemplateReader.readResource(server.getResourceManager(), id);
        check(t != null, "jar 里应有模板 " + id);
        return TemplateReader.upgrade(t);
    }

    private static CompoundTag withOneBlock(CompoundTag orig, String block) {
        CompoundTag c = orig.copy();
        ListTag palette = TemplateReader.palette(c);
        CompoundTag pe = new CompoundTag();
        pe.putString("Name", block);
        palette.add(pe);
        ListTag blocks = c.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            String name = palette.getCompound(b.getInt("state")).getString("Name");
            if (!name.equals("minecraft:jigsaw") && !b.contains("nbt")) {
                b.putInt("state", palette.size() - 1);
                return c;
            }
        }
        throw new GameTestAssertException("模板里找不到可以换的格子");
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void jigsawListing(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            TemplateIndex.clear();
            TemplateIndex.Listing l = TemplateIndex.list(server, ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains"))
                    .get(60, TimeUnit.SECONDS);
            check(l != null && l.klass() == ContentClass.JIGSAW, "平原村庄应是拼图类");
            Set<ResourceLocation> ids = new HashSet<>();
            for (TemplateIndex.Row r : l.rows()) {
                check(ids.add(r.id()), "模板重复：" + r.id());
                check(r.summary() != null, "读不出模板 " + r.id());
                check(server.getResourceManager().getResource(TemplateReader.resourcePath(r.id())).isPresent(),
                        "清单里的模板在数据里找不到：" + r.id());
            }
            check(ids.size() >= 100, "平原村庄只列出 " + ids.size() + " 个模板");
            check(ids.contains(SMALL_HOUSE), "应列出 plains_small_house_1");
            check(ids.stream().noneMatch(id -> id.getPath().startsWith("village/desert/")), "混进了沙漠村庄的模板");
            check(!l.truncated(), "不该被截断");
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void prefixAndCodeListing(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            TemplateIndex.Listing igloo = TemplateIndex.list(server, ResourceLocation.fromNamespaceAndPath("minecraft", "igloo"))
                    .get(30, TimeUnit.SECONDS);
            check(igloo.klass() == ContentClass.TEMPLATE, "雪屋应是按模板摆放");
            check(igloo.rows().size() == 3, "雪屋应有 3 个模板，实际 " + igloo.rows().size());
            TemplateIndex.Listing pyramid = TemplateIndex.list(server,
                    ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid")).get(30, TimeUnit.SECONDS);
            check(pyramid.klass() == ContentClass.CODE && pyramid.rows().isEmpty(), "沙漠神殿应是代码类、没有模板");
            check(TemplateIndex.list(server, ResourceLocation.fromNamespaceAndPath("minecraft", "no_such_structure"))
                    .get(5, TimeUnit.SECONDS) == null, "不存在的结构应返回 null");
        });
    }

    @GameTest(template = EMPTY)
    public static void startPoolGuessedFromName(GameTestHelper helper) {
        run(helper, () -> {
            ResourceLocation monastery = ResourceLocation.fromNamespaceAndPath("mowziesmobs", "monastery");
            List<ResourceLocation> c = ContentClassifier.startPoolCandidates(monastery, monastery);
            check(c.equals(List.of(ResourceLocation.fromNamespaceAndPath("mowziesmobs", "monastery/start_pool"),
                    ResourceLocation.fromNamespaceAndPath("mowziesmobs", "monastery/start"))), "莫氏修道院的候选起始池不对：" + c);
            check(ContentClassifier.startPoolCandidates(ResourceLocation.fromNamespaceAndPath("minecraft", "igloo"),
                    ResourceLocation.fromNamespaceAndPath("minecraft", "igloo")).isEmpty(), "原版的不该猜");
            MinecraftServer server = helper.getLevel().getServer();
            Structure pyramid = server.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .get(ResourceLocation.fromNamespaceAndPath("minecraft", "desert_pyramid"));
            check(ContentClassifier.startPool(pyramid, server.registryAccess()) == null, "沙漠神殿没有起始池");
            Structure village = server.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .get(ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains"));
            check(ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/town_centers")
                    .equals(ContentClassifier.startPool(village, server.registryAccess())), "村庄的起始池应取定义里的");
        });
    }

    // NeoForge 把 Structure.settings 改成私有，Mo' Structures 1.6.0 的编解码器直接读它，一编码就抛 IllegalAccessError。
    private static final class UnencodableStructure extends Structure {
        private static final MapCodec<UnencodableStructure> CODEC = Codec.INT.fieldOf("x").xmap(
                i -> new UnencodableStructure(), s -> {
                    throw new IllegalAccessError("settings");
                });

        UnencodableStructure() {
            super(new StructureSettings(HolderSet.direct(), Map.of(), GenerationStep.Decoration.SURFACE_STRUCTURES,
                    TerrainAdjustment.NONE));
        }

        @Override
        public Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
            return Optional.empty();
        }

        @Override
        public StructureType<?> type() {
            return (StructureType<UnencodableStructure>) () -> CODEC;
        }
    }

    @GameTest(template = EMPTY)
    public static void unencodableStructureIsCode(GameTestHelper helper) {
        run(helper, () -> {
            RegistryAccess access = helper.getLevel().registryAccess();
            Structure broken = new UnencodableStructure();
            boolean thrown = false;
            try {
                Structure.DIRECT_CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE, access), broken);
            } catch (IllegalAccessError e) {
                thrown = true;
            }
            check(thrown, "这个结构编码时应抛 IllegalAccessError");
            check(ContentClassifier.classify(broken, access) == ContentClass.CODE, "编不出来的结构应按代码生成处理");
            check(ContentClassifier.startPool(broken, access) == null, "编不出来的结构没有起始池");
        });
    }

    // 有的模组的池里有 location 写成 minecraft:empty 的元素，它不是模板，不能出现在模板清单里。
    @GameTest(template = EMPTY)
    public static void emptyLocationIsNotTemplate(GameTestHelper helper) {
        run(helper, () -> {
            com.google.gson.JsonObject pool = com.google.gson.JsonParser.parseString("{\"elements\":["
                    + "{\"weight\":10,\"element\":{\"element_type\":\"x:custom\",\"location\":\"minecraft:empty\"}},"
                    + "{\"weight\":2,\"element\":{\"element_type\":\"minecraft:single_pool_element\","
                    + "\"location\":\"x:room\"}}]}").getAsJsonObject();
            List<TemplateIndex.PoolEntry> e = TemplateIndex.entries(pool);
            check(e.size() == 1 && e.get(0).template().equals(ResourceLocation.fromNamespaceAndPath("x", "room")),
                    "只该列出 x:room：" + e);
        });
    }

    // 一列空字符串：每项计量 42 字节、实际只占 2 字节，几十 MB 的数据就能越过上限
    private static byte[] emptyStrings(int n) throws Exception {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.io.DataOutputStream out = new java.io.DataOutputStream(new java.io.BufferedOutputStream(
                new java.util.zip.GZIPOutputStream(bytes), 1 << 16))) {
            out.writeByte(Tag.TAG_COMPOUND);
            out.writeUTF("");
            out.writeByte(Tag.TAG_LIST);
            out.writeUTF("x");
            out.writeByte(Tag.TAG_STRING);
            out.writeInt(n);
            for (int i = 0; i < n; i++) {
                out.writeShort(0);
            }
            out.writeByte(Tag.TAG_END);
        }
        return bytes.toByteArray();
    }

    @GameTest(template = EMPTY, timeoutTicks = 600)
    public static void hugeGameTemplateReportsSize(GameTestHelper helper) {
        run(helper, () -> {
            // 约 378 MB 计量，和凯拉要塞主体一档：超过导入文件的 256 MB，游戏内模板应读得进
            CompoundTag ok = TemplateReader.readBytes(emptyStrings(9_000_000));
            check(ok.getList("x", Tag.TAG_STRING).size() == 9_000_000, "凯拉要塞这一档应能读完");
            try {
                // 原版不计字符串本身的长度头（Forge 的 readUTF 多计 2 字节），每条少计一些，取两边都超的数
                TemplateReader.readBytes(emptyStrings(14_000_000));
                throw new GameTestAssertException("超过上限的应读失败");
            } catch (TemplateReader.TooLarge e) {
                check(e.limit == TemplateReader.GAME_LIMIT, "上限应是游戏内模板那一档");
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath("structworkshop", "huge");
                var r = AdoptService.readFailure(id,
                        new java.util.concurrent.CompletionException(e));
                check(!r.lines().isEmpty() && r.lines().get(0).getContents()
                        instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                        && tc.getKey().equals("structworkshop.content.template_too_large"),
                        "提示应说模板过大：" + r.lines());
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void listingLeavesManagerCacheAlone(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("minecraft", "village/plains/houses/plains_butcher_shop_1");
            Path f = TemplateReader.generatedFile(TemplateReader.generatedDir(server), id);
            check(f != null, "generated 路径应合法");
            try {
                IoExecutor.writeAtomic(f, Exporters.gzip(Exporters.toNbt(cube(1))));
                // 别的用例跑 /locate、加载新区块时生成过平原村庄的话，管理器里早就有原版这份了
                server.getStructureManager().remove(id);
                TemplateIndex.clear();
                TemplateIndex.list(server, ResourceLocation.fromNamespaceAndPath("minecraft", "village_plains")).get(60, TimeUnit.SECONDS);
                TemplateReader.Summary s = TemplateIndex.summary(server, id);
                check(s != null && s.size().getX() == 1, "清单应先读存档 generated 下的同名文件");
                IoExecutor.writeAtomic(f, Exporters.gzip(Exporters.toNbt(cube(2))));
                Optional<StructureTemplate> t = server.getStructureManager().get(id);
                check(t.isPresent() && t.get().getSize().getX() == 2, "管理器应读到第二次写的文件，说明清单没往缓存里放");
            } finally {
                Files.deleteIfExists(f);
                server.getStructureManager().remove(id);
                TemplateIndex.clear();
            }
        });
    }

    private static SwTemplate cube(int n) {
        SwTemplate.Builder b = SwTemplate.builder(new net.minecraft.core.Vec3i(n, 1, 1));
        for (int x = 0; x < n; x++) {
            b.set(x, 0, 0, Blocks.STONE.defaultBlockState());
        }
        return b.build();
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void compareRules(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            CompoundTag orig = original(server, SMALL_HOUSE);
            TemplateSubstitution.Diff same = TemplateSubstitution.compare(orig, withOneBlock(orig, "minecraft:gold_block"));
            check(!same.rejected() && same.missingMarkers() == 0, "只换一个方块不该被拒");

            CompoundTag bigger = orig.copy();
            ListTag size = bigger.getList("size", Tag.TAG_INT);
            size.set(0, IntTag.valueOf(size.getInt(0) + 1));
            check(TemplateSubstitution.compare(orig, bigger).sizeMismatch(), "尺寸变了应被拒");

            CompoundTag moved = orig.copy();
            ListTag palette = TemplateReader.palette(moved);
            ListTag blocks = moved.getList("blocks", Tag.TAG_COMPOUND);
            int jig = -1, other = -1;
            for (int i = 0; i < blocks.size(); i++) {
                boolean isJig = palette.getCompound(blocks.getCompound(i).getInt("state")).getString("Name")
                        .equals("minecraft:jigsaw");
                if (isJig && jig < 0) {
                    jig = i;
                } else if (!isJig && other < 0) {
                    other = i;
                }
            }
            check(jig >= 0 && other >= 0, "小屋里应有拼图方块");
            Tag p = blocks.getCompound(jig).get("pos");
            blocks.getCompound(jig).put("pos", blocks.getCompound(other).get("pos").copy());
            blocks.getCompound(other).put("pos", p.copy());
            TemplateSubstitution.Diff d = TemplateSubstitution.compare(orig, moved);
            check(d.rejected() && !d.jigsaws().isEmpty(), "拼图方块挪了位置应被拒");
            check(!TemplateSubstitution.describe(d).isEmpty(), "被拒时应列出差异");

            CompoundTag smith = original(server, WEAPONSMITH);
            CompoundTag opened = smith.copy();
            int lootCells = 0;
            ListTag sb = opened.getList("blocks", Tag.TAG_COMPOUND);
            for (int i = 0; i < sb.size(); i++) {
                CompoundTag b = sb.getCompound(i);
                if (b.contains("nbt", Tag.TAG_COMPOUND) && b.getCompound("nbt").contains("LootTable")) {
                    b.getCompound("nbt").remove("LootTable");
                    b.getCompound("nbt").put("Items", new ListTag());
                    lootCells++;
                }
            }
            check(lootCells > 0, "武器匠小屋里应有带战利品表的箱子");
            TemplateSubstitution.Diff ld = TemplateSubstitution.compare(smith, opened);
            check(ld.restoredLoot() == lootCells, "打开过的箱子应全部换回，实际 " + ld.restoredLoot() + " / " + lootCells);
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void replacementTakesEffect(GameTestHelper helper) {
        run(helper, () -> {
            MinecraftServer server = helper.getLevel().getServer();
            Path root = newRoot();
            FileLayout layout = new FileLayout(root.resolve("config"), root.resolve("world"));
            Path manifest = layout.generatedOwned();
            Path gen = TemplateReader.generatedDir(server);
            byte[] bytes = Exporters.gzip(withOneBlock(original(server, SMALL_HOUSE), "minecraft:gold_block"));
            String hash = SwTemplateIO.hashOf(bytes);
            IoExecutor.writeAtomic(layout.nativeTemplate(hash), bytes);
            try {
                TemplateSubstitution.SyncReport r = TemplateSubstitution.syncFiles(gen, layout, manifest,
                        Map.of(SMALL_HOUSE, new TemplateRecord("small", hash)), false);
                check(r.states().get(SMALL_HOUSE) == TemplateState.REPLACED, "应顶替成功");
                server.getStructureManager().remove(SMALL_HOUSE);
                check(hasGold(server), "顶替后管理器应拿到改过的模板");
                r = TemplateSubstitution.syncFiles(gen, layout, manifest, Map.of(), false);
                check(r.changed().contains(SMALL_HOUSE), "撤销后应删掉写过去的文件");
                server.getStructureManager().remove(SMALL_HOUSE);
                check(!hasGold(server), "撤销后管理器应拿到原模板");
            } finally {
                Path f = TemplateReader.generatedFile(gen, SMALL_HOUSE);
                if (f != null) {
                    Files.deleteIfExists(f);
                }
                server.getStructureManager().remove(SMALL_HOUSE);
                IoExecutor.deleteTree(root);
            }
        });
    }

    private static boolean hasGold(MinecraftServer server) {
        StructureTemplate t = server.getStructureManager().getOrCreate(SMALL_HOUSE);
        return !t.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.GOLD_BLOCK).isEmpty();
    }

    @GameTest(template = EMPTY)
    public static void syncRules(GameTestHelper helper) {
        run(helper, () -> {
            Path root = newRoot();
            try {
                FileLayout layout = new FileLayout(root.resolve("config"), root.resolve("w1/structworkshop"));
                Path gen1 = root.resolve("w1/generated");
                Path gen2 = root.resolve("w2/generated");
                ResourceLocation a = ResourceLocation.fromNamespaceAndPath("minecraft", "test/a");
                ResourceLocation b = ResourceLocation.fromNamespaceAndPath("minecraft", "test/b");
                ResourceLocation c = ResourceLocation.fromNamespaceAndPath("minecraft", "test/c");
                byte[] bytes = Exporters.gzip(Exporters.toNbt(cube(3)));
                String hash = SwTemplateIO.hashOf(bytes);
                IoExecutor.writeAtomic(layout.nativeTemplate(hash), bytes);

                Path fb = TemplateReader.generatedFile(gen1, b);
                IoExecutor.writeAtomic(fb, new byte[]{1, 2, 3});
                Map<ResourceLocation, TemplateRecord> table = Map.of(a, new TemplateRecord("e", hash),
                        b, new TemplateRecord("e", hash), c, new TemplateRecord("e", "0123456789abcdef"));
                Path m1 = root.resolve("w1/structworkshop/generated-owned.json");
                TemplateSubstitution.SyncReport r = TemplateSubstitution.syncFiles(gen1, layout, m1, table, false);
                check(r.states().get(a) == TemplateState.REPLACED, "a 应写进去");
                check(r.states().get(b) == TemplateState.BLOCKED, "b 应被存档里的同名文件挡住");
                check(r.states().get(c) == TemplateState.SOURCE_MISSING, "c 应标来源已删除");
                check(Files.readAllBytes(fb).length == 3, "玩家的同名文件不该被覆盖");
                check(TemplateSubstitution.readManifest(m1).keySet().equals(Set.of(a)), "清单里只该有 a");

                Path m2 = root.resolve("w2/structworkshop/generated-owned.json");
                TemplateSubstitution.syncFiles(gen2, layout, m2, Map.of(a, new TemplateRecord("e", hash)), false);
                check(java.util.Arrays.equals(Files.readAllBytes(TemplateReader.generatedFile(gen2, a)), bytes),
                        "新存档里同步进去的应是顶替时那份字节");

                r = TemplateSubstitution.syncFiles(gen1, layout, m1, Map.of(), true);
                check(!Files.exists(TemplateReader.generatedFile(gen1, a)), "表里没有的文件应删掉");
                check(Files.exists(fb), "不在清单里的文件不该删");
                check(r.pruned() == 1 && !Files.exists(layout.nativeTemplate(hash)), "没人指向的字节文件应清掉");
            } finally {
                IoExecutor.deleteTree(root);
            }
        });
    }

    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void sampleKeepsOnlyChangedCells(GameTestHelper helper) {
        run(helper, () -> {
            ServerLevel level = helper.getLevel();
            Holder<Structure> hut = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                    .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE,
                            ResourceLocation.fromNamespaceAndPath("minecraft", "swamp_hut")));
            BlockPos at = helper.absolutePos(BlockPos.ZERO).offset(3000, 0, 3000);
            int cx = at.getX() >> 4, cz = at.getZ() >> 4;
            for (int dx = -1; dx <= 2; dx++) {
                for (int dz = -1; dz <= 2; dz++) {
                    level.getChunk(cx + dx, cz + dz);
                }
            }
            SampleGenerator.Sampled s = SampleGenerator.sample(level, hut, at, "test");
            check(s.status() == NativeActionStatus.OK && s.template() != null, "取样失败：" + s.key());
            SwTemplate t = s.template();
            Set<String> blocks = new HashSet<>();
            long kept = 0;
            for (int i = 0; i < t.volume(); i++) {
                int p = t.indexAt(i);
                if (p != SwTemplate.VOID) {
                    kept++;
                    BlockState st = t.state(p);
                    blocks.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString());
                }
            }
            check(kept > 0 && blocks.contains("minecraft:spruce_planks"), "取样里应有小屋的云杉木板：" + blocks);
            for (String ground : List.of("minecraft:grass_block", "minecraft:dirt", "minecraft:bedrock")) {
                check(!blocks.contains(ground), "没变的地面不该带进来：" + ground);
            }
            check(kept < t.volume(), "包围盒里没变的格子应是空位");
        });
    }
}
