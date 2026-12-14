package pers.roinflam.structworkshop.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.platform.BeardHint;

// 读档遇到坏数据不抛异常（构造异常会让整个 piece 被丢掉），而是记成 INVALID，postProcess 什么都不做。
// 别直接 new：生成和读档都经 PlatformWorldgen，加载器要的是带自己找平接口的子类
public class WorkshopPiece extends StructurePiece implements BeardHint {
    private static final BoundingBox EMPTY_BOX = new BoundingBox(0, 0, 0, 0, 0, 0);

    private final PieceData data;

    public WorkshopPiece(PieceData data) {
        this(data, data.valid() ? data.box() : EMPTY_BOX);
    }

    // box 是这一块管的范围，data 仍是整个结构的放置参数
    public WorkshopPiece(PieceData data, BoundingBox box) {
        super(SwRegistries.PIECE.get(), 0, box);
        this.data = data;
    }

    public WorkshopPiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(SwRegistries.PIECE.get(), tag.getInt("GD"), readBox(tag));
        this.data = tag.contains("SW", 10) ? PieceData.load(tag.getCompound("SW")) : PieceData.INVALID;
    }

    private static BoundingBox readBox(CompoundTag tag) {
        if (!tag.contains("BB")) {
            return EMPTY_BOX;
        }
        return BoundingBox.CODEC.parse(NbtOps.INSTANCE, tag.get("BB")).result().orElse(EMPTY_BOX);
    }

    public PieceData data() {
        return data;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        tag.put("SW", data.save());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        if (data.valid()) {
            SwServices.worldgen().postProcess(this, level, structureManager, generator, random, chunkBox, chunkPos,
                    pivot);
        }
    }

    @Override
    public BoundingBox getBeardifierBox() {
        return boundingBox;
    }

    @Override
    public TerrainAdjustment getTerrainAdjustment() {
        return data.valid() ? data.terrain().adapt() : TerrainAdjustment.NONE;
    }

    // 不是模板里记的 groundLayer
    @Override
    public int getGroundLevelDelta() {
        return data.groundDelta();
    }
}
