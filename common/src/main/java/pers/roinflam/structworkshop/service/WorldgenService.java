package pers.roinflam.structworkshop.service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.data.CheckLine;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/** 世界生成、试放、撤销、定位、估算提供给别的模块的接口。实现是 worldgen 模块。 */
public interface WorldgenService {
    /** 世界生成线程调用：这个区块是不是某个结构的网格点。 */
    boolean isPlacementChunk(ChunkGeneratorStructureState state, int chunkX, int chunkZ);

    /** 世界生成线程调用：在起点区块里挑一个结构并算出放置参数。 */
    Optional<Structure.GenerationStub> findGenerationPoint(WorkshopStage stage, Structure.GenerationContext ctx);

    /** 世界生成线程调用：把 piece 落在本区块框里。 */
    void postProcess(WorkshopPiece piece, WorldGenLevel level, StructureManager structureManager,
                     ChunkGenerator generator, RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos,
                     BlockPos pivot);

    // 下面都在主线程调用，future 在主线程完成

    CompletableFuture<PlaceOutcome> place(ServerLevel level, @Nullable ServerPlayer actor, StructureEntry entry,
                                          BlockPos target, @Nullable Rotation rotation, @Nullable Mirror mirror,
                                          PlaceMode mode, boolean confirmNoUndo);

    CompletableFuture<PlaceOutcome> undo(ServerPlayer actor);

    CompletableFuture<List<LocateHit>> locate(ServerLevel level, StructureEntry entry, BlockPos from,
                                              int radiusBlocks, boolean verify, CancelToken cancel);

    CompletableFuture<EstimateResult> estimate(ServerLevel level, StructureEntry entry, BlockPos center,
                                               int windowBlocks, Consumer<EstimateResult> progress,
                                               CancelToken cancel);

    List<CheckLine> debugChunk(ServerLevel level, ChunkPos chunk);

    CompletableFuture<List<Component>> debugGenerate(ServerLevel level, StructureEntry entry, BlockPos from, int count);

    /**
     * 「重新选址」：清掉这个条目在本世界记下的固定坐标 / 环形落点，之后按当前参数重新找。
     * 已经生成过的那一个不会消失，调用方先向玩家确认。主线程调用。
     */
    void relocateFixed(String id);

    /** 这个条目有没有按旧参数（不是这个 revision）选好的固定 / 环形落点；列表据此挂提示。 */
    boolean fixedStale(String id, int revision);

    /** 通用配置热改后调用（主线程）：总开关、维度黑名单进的是生成快照，库没变也得重建。 */
    default void configReloaded() {
    }

    /** 这个世界可能出现的结构集换过了（主线程）：重抄键集合，候选缓存作废。 */
    default void refreshLevel(ServerLevel level) {
    }

    WorldgenService NOOP = new WorldgenService() {
        @Override
        public boolean isPlacementChunk(ChunkGeneratorStructureState state, int chunkX, int chunkZ) {
            return false;
        }

        @Override
        public Optional<Structure.GenerationStub> findGenerationPoint(WorkshopStage stage,
                                                                       Structure.GenerationContext ctx) {
            return Optional.empty();
        }

        @Override
        public void postProcess(WorkshopPiece piece, WorldGenLevel level, StructureManager structureManager,
                                ChunkGenerator generator, RandomSource random, BoundingBox chunkBox,
                                ChunkPos chunkPos, BlockPos pivot) {
        }

        @Override
        public CompletableFuture<PlaceOutcome> place(ServerLevel level, @Nullable ServerPlayer actor,
                                                     StructureEntry entry, BlockPos target,
                                                     @Nullable Rotation rotation, @Nullable Mirror mirror,
                                                     PlaceMode mode, boolean confirmNoUndo) {
            return CompletableFuture.completedFuture(new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false));
        }

        @Override
        public CompletableFuture<PlaceOutcome> undo(ServerPlayer actor) {
            return CompletableFuture.completedFuture(new PlaceOutcome(PlaceStatus.ERROR, List.of(), null, false));
        }

        @Override
        public CompletableFuture<List<LocateHit>> locate(ServerLevel level, StructureEntry entry, BlockPos from,
                                                         int radiusBlocks, boolean verify, CancelToken cancel) {
            return CompletableFuture.completedFuture(List.of());
        }

        @Override
        public CompletableFuture<EstimateResult> estimate(ServerLevel level, StructureEntry entry, BlockPos center,
                                                          int windowBlocks, Consumer<EstimateResult> progress,
                                                          CancelToken cancel) {
            return CompletableFuture.completedFuture(
                    new EstimateResult(1f, true, false, 0, 0, Map.of(), 0f, -1, List.of(), List.of()));
        }

        @Override
        public List<CheckLine> debugChunk(ServerLevel level, ChunkPos chunk) {
            return List.of();
        }

        @Override
        public CompletableFuture<List<Component>> debugGenerate(ServerLevel level, StructureEntry entry,
                                                                BlockPos from, int count) {
            return CompletableFuture.completedFuture(List.of());
        }

        @Override
        public void relocateFixed(String id) {
        }

        @Override
        public boolean fixedStale(String id, int revision) {
            return false;
        }
    };
}
