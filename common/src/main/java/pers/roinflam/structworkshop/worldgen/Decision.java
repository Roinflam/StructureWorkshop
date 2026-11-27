package pers.roinflam.structworkshop.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 一次判定通过的结果：放哪个结构、原点（变换后包围盒的最小角）、怎么转、地面在哪。
 * place 是判定通过的那一种放法单独拿出来的条目（多选时空气、融入地形、地基、清理跟着它走，设计 3.3a）。
 * groundDelta = 基准 Y − origin.y（实际嵌入深度，可为负）；locatePos 给定位和 /locate 一类的起点坐标用。
 */
public record Decision(GenEntry entry, BlockPos origin, Rotation rotation, Mirror mirror, BoundingBox box,
                       int groundY, int groundDelta, long placementSeed, BlockPos locatePos, StructureEntry place) {

    public PieceData pieceData() {
        StructureEntry src = place;
        return new PieceData(SwIds.PIECE_VERSION, entry.id, entry.hash, entry.size, origin, rotation, mirror,
                placementSeed, groundDelta, src.terrain(), src.blocks(), src.entities(), src.loot());
    }
}
