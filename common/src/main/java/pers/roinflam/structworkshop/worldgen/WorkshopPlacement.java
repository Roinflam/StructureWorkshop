package pers.roinflam.structworkshop.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.core.SwServices;

/**
 * 自定义放置类型：每个保存的结构有自己的网格，判定委托给 WorldgenService。
 * 只覆写 isPlacementChunk，基类 isStructureChunk 里的 frequency 和 exclusion 判定保留
 * （别的模组对不认识的放置类型只改 frequency，保留基类逻辑它们的「整体停用」才有效）。
 * 直接继承 StructurePlacement 而不是 RandomSpreadStructurePlacement：原版 locate 只认后者按单一
 * spacing 走网格，继承它会让 /locate 按错误的网格扫。
 */
public final class WorkshopPlacement extends StructurePlacement {
    public static final MapCodec<WorkshopPlacement> CODEC =
            RecordCodecBuilder.mapCodec(i -> placementCodec(i).apply(i, WorkshopPlacement::new));

    public WorkshopPlacement(Vec3i locateOffset, FrequencyReductionMethod method, float frequency, int salt,
                             Optional<ExclusionZone> zone) {
        super(locateOffset, method, frequency, salt, zone);
    }

    @Override
    protected boolean isPlacementChunk(ChunkGeneratorStructureState state, int chunkX, int chunkZ) {
        return SwServices.worldgen().isPlacementChunk(state, chunkX, chunkZ);
    }

    @Override
    public StructurePlacementType<?> type() {
        return SwRegistries.PLACEMENT.get();
    }
}
