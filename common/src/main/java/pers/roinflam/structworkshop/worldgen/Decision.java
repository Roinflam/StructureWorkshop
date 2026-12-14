package pers.roinflam.structworkshop.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;

// groundDelta = 基准 Y − origin.y（实际嵌入深度，可为负）。
// place 是判定通过的那一种放法单独拿出来的条目，多选时空气、融入地形、地基、清理跟着它走
public record Decision(GenEntry entry, BlockPos origin, Rotation rotation, Mirror mirror, BoundingBox box,
                       int groundY, int groundDelta, long placementSeed, BlockPos locatePos, StructureEntry place) {

    public PieceData pieceData() {
        StructureEntry src = place;
        return new PieceData(SwIds.PIECE_VERSION, entry.id, entry.hash, entry.size, origin, rotation, mirror,
                placementSeed, groundDelta, src.terrain(), src.blocks(), src.entities(), src.loot());
    }
}
