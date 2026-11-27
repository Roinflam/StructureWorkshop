package pers.roinflam.structworkshop.neoforge.gametest;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;
import pers.roinflam.structworkshop.platform.BeardHint;
import pers.roinflam.structworkshop.terrainfit.TerrainFitBiomeModifier;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.SimpleMappings;
import pers.roinflam.structworkshop.platform.PlatformBiomeTags;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;

// 只在 Forge 上有意义的测试。排在通用测试后面，不挤动它们在测试场地里的摆位。
public final class NeoForgeWorldgenTests {
    private NeoForgeWorldgenTests() {
    }

    public static List<TestFunction> all() {
        return List.of(
                test("pieceshaveloaderbeardhint", NeoForgeWorldgenTests::piecesHaveLoaderBeardHint),
                test("registeredpiecetypereadsloaderpiece", NeoForgeWorldgenTests::registeredPieceTypeReadsLoaderPiece),
                test("beardhintwrapsforgemodifier", NeoForgeWorldgenTests::beardHintWrapsForgeModifier),
                test("biomemodifieronlyaftereverything", NeoForgeWorldgenTests::biomeModifierOnlyAfterEverything),
                test("forgetagsupgradetolivetags", NeoForgeWorldgenTests::forgeTagsUpgradeToLiveTags));
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("defaultBatch", "forgeworldgentests." + name, SwIds.MODID + ":empty", Rotation.NONE,
                100, 0L, true, false, 1, 1, true, body);
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
    }

    // 1.20.1 存下的 #forge: 标签换过来以后得是 1.21.1 里真有的标签，不然老库的群系条件一个都匹配不上、结构不再生成
    private static void forgeTagsUpgradeToLiveTags(GameTestHelper helper) {
        PlatformBiomeTags tags = PlatformBiomeTags.get();
        Registry<Biome> biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (SimpleMappings.BiomeCard c : SimpleMappings.BIOME_CARDS) {
            String ref = c.ref();
            check(ref.startsWith("#") && !ref.startsWith("#forge:"), "卡片 " + c.key() + " 还是旧写法：" + ref);
            TagKey<Biome> key = TagKey.create(Registries.BIOME, ResourceLocation.parse(ref.substring(1)));
            check(biomes.getTag(key).map(set -> set.size() > 0).orElse(false), "卡片 " + c.key() + " 的 " + ref + " 是空的");
        }
        String[] forgeBiomeTags = {"is_hot", "is_hot/overworld", "is_hot/nether", "is_cold/end", "is_sparse",
                "is_sparse/overworld", "is_dense/overworld", "is_wet/overworld", "is_dry/nether", "is_coniferous",
                "is_spooky", "is_dead", "is_lush", "is_mushroom", "is_magical", "is_rare", "is_plateau", "is_modified",
                "is_water", "is_desert", "is_plains", "is_swamp", "is_sandy", "is_snowy", "is_wasteland", "is_void",
                "is_underground", "is_cave", "is_peak", "is_slope", "is_mountain"};
        for (String t : forgeBiomeTags) {
            String up = tags.upgradeTag("#forge:" + t);
            check(up.startsWith("#c:"), "#forge:" + t + " 没换成 c: 写法：" + up);
            check(biomes.getTag(TagKey.create(Registries.BIOME, ResourceLocation.parse(up.substring(1)))).isPresent(),
                    "#forge:" + t + " 换成的 " + up + " 在 1.21.1 里没有");
        }
        Registry<Block> blocks = helper.getLevel().registryAccess().registryOrThrow(Registries.BLOCK);
        String[] forgeBlockTags = {"stone", "cobblestone", "sand", "gravel", "sandstone", "glass", "glass/silica",
                "glass/tinted", "netherrack", "obsidian", "ores", "ores/iron", "storage_blocks/iron", "chests",
                "needs_netherite_tool", "enderman_place_on_blacklist"};
        for (String t : forgeBlockTags) {
            String up = tags.upgradeTag("#forge:" + t);
            check(!up.startsWith("#forge:"), "#forge:" + t + " 没换：" + up);
            check(blocks.getTag(TagKey.create(Registries.BLOCK, ResourceLocation.parse(up.substring(1)))).isPresent(),
                    "#forge:" + t + " 换成的 " + up + " 在 1.21.1 里没有");
        }
        check(tags.upgradeTag("#forge:stained_glass").equals("#forge:stained_glass"), "1.21 没有对应的应原样保留");
        check(tags.upgradeTag("#minecraft:is_forest").equals("#minecraft:is_forest"), "不是 forge: 的应原样返回");
        helper.succeed();
    }

    // 新生成和读档两条路都要出带 PieceBeardifierModifier 的部件，否则 Forge 的 Beardifier 按原版默认给自存结构找平
    private static void piecesHaveLoaderBeardHint(GameTestHelper helper) {
        PlatformWorldgen wg = PlatformWorldgen.get();
        BoundingBox box = new BoundingBox(0, 60, 0, 15, 70, 15);
        StructurePiece made = wg.newPiece(PieceData.INVALID, box);
        check(made instanceof PieceBeardifierModifier, "newPiece 出来的部件应该实现 PieceBeardifierModifier");
        check(((PieceBeardifierModifier) made).getBeardifierBox().equals(box), "找平盒应该是部件自己的盒子");

        StructurePieceSerializationContext ctx = StructurePieceSerializationContext.fromLevel(helper.getLevel());
        CompoundTag tag = made.createTag(ctx);
        check(wg.readPiece(ctx, tag) instanceof PieceBeardifierModifier,
                "readPiece 出来的部件应该实现 PieceBeardifierModifier");
        check(wg.beardHint(made) != null, "自己的部件应该有找平声明");
        helper.succeed();
    }

    // 区块读档走的是部件类型注册时给的工厂，不是直接调 readPiece
    private static void registeredPieceTypeReadsLoaderPiece(GameTestHelper helper) {
        StructurePieceSerializationContext ctx = StructurePieceSerializationContext.fromLevel(helper.getLevel());
        CompoundTag tag = PlatformWorldgen.get().newPiece(PieceData.INVALID, new BoundingBox(0, 60, 0, 15, 70, 15))
                .createTag(ctx);
        check(SwRegistries.PIECE.get().load(ctx, tag) instanceof PieceBeardifierModifier,
                "部件类型的读档工厂应该出带 PieceBeardifierModifier 的部件（core/SwRegistries 要用 PlatformWorldgen.readPiece）");
        helper.succeed();
    }

    // 别的模组的部件只实现 Forge 的 PieceBeardifierModifier，地形贴合要能经 beardHint 读到它的找平声明
    private static void beardHintWrapsForgeModifier(GameTestHelper helper) {
        BoundingBox box = new BoundingBox(2, 70, 2, 10, 78, 10);
        StructurePiece piece = new ForeignPiece(box);
        BeardHint h = PlatformWorldgen.get().beardHint(piece);
        check(h != null, "实现 PieceBeardifierModifier 的部件应该有找平声明");
        check(h.getBeardifierBox().equals(box) && h.getTerrainAdjustment() == TerrainAdjustment.BEARD_THIN
                && h.getGroundLevelDelta() == 3, "找平声明应原样转过来");
        check(PlatformWorldgen.get().beardHint(new ForeignPlain(box)) == null, "没有找平声明的部件应返回 null");
        helper.succeed();
    }

    // 群系修改器只在 AFTER_EVERYTHING 阶段往最后一步加地物
    private static void biomeModifierOnlyAfterEverything(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Holder<PlacedFeature> f = server.registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                .getHolderOrThrow(TerrainFitFeature.PLACED);
        Holder<Biome> plains = server.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        TerrainFitBiomeModifier mod = new TerrainFitBiomeModifier(f);
        for (BiomeModifier.Phase phase : BiomeModifier.Phase.values()) {
            ModifiableBiomeInfo.BiomeInfo.Builder b = ModifiableBiomeInfo.BiomeInfo.Builder
                    .copyOf(plains.value().modifiableBiomeInfo().getOriginalBiomeInfo());
            int before = b.getGenerationSettings().getFeatures(GenerationStep.Decoration.TOP_LAYER_MODIFICATION).size();
            mod.modify(plains, phase, b);
            int after = b.getGenerationSettings().getFeatures(GenerationStep.Decoration.TOP_LAYER_MODIFICATION).size();
            int want = phase == BiomeModifier.Phase.AFTER_EVERYTHING ? before + 1 : before;
            check(after == want, phase + " 阶段地物数应为 " + want + "，实际 " + after);
        }
        helper.succeed();
    }

    private static class ForeignPlain extends StructurePiece {
        ForeignPlain(BoundingBox box) {
            super(SwRegistries.PIECE.get(), 0, box);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                                BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        }
    }

    private static final class ForeignPiece extends ForeignPlain implements PieceBeardifierModifier {
        ForeignPiece(BoundingBox box) {
            super(box);
        }

        @Override
        public BoundingBox getBeardifierBox() {
            return boundingBox;
        }

        @Override
        public TerrainAdjustment getTerrainAdjustment() {
            return TerrainAdjustment.BEARD_THIN;
        }

        @Override
        public int getGroundLevelDelta() {
            return 3;
        }
    }
}
