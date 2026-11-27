package pers.roinflam.structworkshop.forge.gametest;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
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
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;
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
import net.minecraftforge.common.world.PieceBeardifierModifier;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;

// 只在 Forge 上有意义的测试。排在通用测试后面，不挤动它们在测试场地里的摆位。
public final class ForgeWorldgenTests {
    private ForgeWorldgenTests() {
    }

    public static List<TestFunction> all() {
        return List.of(
                test("pieceshaveloaderbeardhint", ForgeWorldgenTests::piecesHaveLoaderBeardHint),
                test("registeredpiecetypereadsloaderpiece", ForgeWorldgenTests::registeredPieceTypeReadsLoaderPiece),
                test("beardhintwrapsforgemodifier", ForgeWorldgenTests::beardHintWrapsForgeModifier),
                test("biomemodifieronlyaftereverything", ForgeWorldgenTests::biomeModifierOnlyAfterEverything));
    }

    private static TestFunction test(String name, Consumer<GameTestHelper> body) {
        return new TestFunction("defaultBatch", "forgeworldgentests." + name, SwIds.MODID + ":empty", Rotation.NONE,
                100, 0L, true, 1, 1, body);
    }

    private static void check(boolean ok, String msg) {
        if (!ok) {
            throw new GameTestAssertException(msg);
        }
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
