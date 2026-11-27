package pers.roinflam.structworkshop.terrainfit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraftforge.common.world.BiomeModifier;
import net.minecraftforge.common.world.ModifiableBiomeInfo;

/**
 * 给所有群系的最后一步末尾加上地形贴合。不用 forge:add_features：它在 ADD 阶段追加，
 * 别的修改器在后面把同一步里的地物加进别的群系时先后会反过来，FeatureSorter 判成环直接崩服；
 * AFTER_EVERYTHING 阶段追加一定排在所有 ADD 阶段的地物后面。
 */
public record TerrainFitBiomeModifier(Holder<PlacedFeature> feature) implements BiomeModifier {
    public static final Codec<TerrainFitBiomeModifier> CODEC = RecordCodecBuilder.create(i -> i.group(
            PlacedFeature.CODEC.fieldOf("feature").forGetter(TerrainFitBiomeModifier::feature)
    ).apply(i, TerrainFitBiomeModifier::new));

    @Override
    public void modify(Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (phase == Phase.AFTER_EVERYTHING) {
            builder.getGenerationSettings().addFeature(GenerationStep.Decoration.TOP_LAYER_MODIFICATION, feature);
        }
    }

    @Override
    public Codec<? extends BiomeModifier> codec() {
        return CODEC;
    }
}
