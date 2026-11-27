package pers.roinflam.structworkshop.terrainfit;

import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import org.slf4j.Logger;

/**
 * 开服后查一次地物到底挂没挂上（DESIGN 19.10）。只影响显示和 /sw terrain status，不改总开关。
 */
public final class TerrainFitSelfCheck {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final byte OK = 0, NOT_REGISTERED = 1, NOT_IN_BIOMES = 2, NO_DECORATION = 3;

    public record Result(boolean available, byte reasonCode) {
        static final Result PASSED = new Result(true, OK);
    }

    private static volatile Result result = Result.PASSED;

    private TerrainFitSelfCheck() {
    }

    public static Result result() {
        return result;
    }

    static void run(MinecraftServer server) {
        Result r = check(server);
        result = r;
        if (!r.available()) {
            LOGGER.warn("Terrain fitting is not active in the overworld: {}", switch (r.reasonCode()) {
                case NOT_REGISTERED -> "placed feature structworkshop:terrain_fit is missing (removed by a data pack?)";
                case NOT_IN_BIOMES -> "no biome runs the feature (biome modifier overridden or removed, "
                        + "or a flat world without decorations)";
                default -> "the overworld generator does not run vanilla decoration";
            });
        }
    }

    static void reset() {
        result = Result.PASSED;
    }

    public static Result check(MinecraftServer server) {
        if (server.registryAccess().registryOrThrow(Registries.PLACED_FEATURE)
                .getHolder(TerrainFitFeature.PLACED).isEmpty()) {
            return new Result(false, NOT_REGISTERED);
        }
        ServerLevel ow = server.overworld();
        ChunkGenerator gen = ow.getChunkSource().getGenerator();
        // 混合端上插件指定的 Bukkit 生成器包成 CustomChunkGenerator，默认不跑原版装饰
        if (ow.isDebug() || gen.getClass().getName().contains("CustomChunkGenerator")) {
            return new Result(false, NO_DECORATION);
        }
        int step = GenerationStep.Decoration.TOP_LAYER_MODIFICATION.ordinal();
        for (Holder<Biome> b : gen.getBiomeSource().possibleBiomes()) {
            List<HolderSet<PlacedFeature>> f = gen.getBiomeGenerationSettings(b).features();
            if (f.size() > step && f.get(step).stream().anyMatch(h -> h.is(TerrainFitFeature.PLACED))) {
                return Result.PASSED;
            }
        }
        return new Result(false, NOT_IN_BIOMES);
    }
}
