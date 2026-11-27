package pers.roinflam.structworkshop.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pers.roinflam.structworkshop.platform.BeardHint;

/**
 * Forge 的 PieceBeardifierModifier 在 Fabric 上的替身：实现了 BeardHint 的部件按自己给的盒子、融合方式和地面层偏移进刚体表，
 * 融合方式为 NONE 的不进表；别的部件照原版走。
 */
@Mixin(Beardifier.class)
public abstract class BeardifierMixin {
    // method_42694 是 forStructuresInChunk 里逐个起点的那个 lambda；Mojang 映射不给 lambda 起名，开发环境和正式环境都是这个中间名
    @WrapOperation(method = "method_42694", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/StructurePiece;isCloseToChunk(Lnet/minecraft/world/level/ChunkPos;I)Z"))
    private static boolean structworkshop$ownBeard(StructurePiece piece, ChunkPos pos, int dist, Operation<Boolean> original,
                                                   @Local(argsOnly = true, ordinal = 0) ObjectList<Beardifier.Rigid> rigids) {
        if (!(piece instanceof BeardHint hint)) {
            return original.call(piece, pos, dist);
        }
        if (original.call(piece, pos, dist)) {
            TerrainAdjustment adjustment = hint.getTerrainAdjustment();
            if (adjustment != TerrainAdjustment.NONE) {
                rigids.add(new Beardifier.Rigid(hint.getBeardifierBox(), adjustment, hint.getGroundLevelDelta()));
            }
        }
        return false;
    }
}
