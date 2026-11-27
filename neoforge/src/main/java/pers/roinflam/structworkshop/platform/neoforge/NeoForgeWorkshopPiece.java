package pers.roinflam.structworkshop.platform.neoforge;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

// Forge 的 Beardifier 只认 PieceBeardifierModifier；三个方法父类已经按 BeardHint 写好，同名同签名直接满足。
// 新生成和读档都必须出这个类（经 PlatformWorldgen），否则自存结构脚下的找平退回原版默认。
public final class NeoForgeWorkshopPiece extends WorkshopPiece implements PieceBeardifierModifier {
    public NeoForgeWorkshopPiece(PieceData data, BoundingBox box) {
        super(data, box);
    }

    public NeoForgeWorkshopPiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(ctx, tag);
    }
}
