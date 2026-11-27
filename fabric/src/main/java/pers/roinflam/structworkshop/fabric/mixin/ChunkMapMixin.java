package pers.roinflam.structworkshop.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pers.roinflam.structworkshop.fabric.FabricHooks;

/**
 * Forge 的 ChunkEvent.Load 带「是不是新区块」，Fabric API 1.20.1 的 CHUNK_LOAD 没有，而且每次转换都发。
 * 这里照 Forge 的位置（方块实体、计划刻登记完之后，只在第一次进世界时）发一次，新旧按 Forge 的判法：不是从存档读出的完整区块就算新。
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    // method_17227 是 protoChunkToFullChunk 里把原始区块转成完整区块的 lambda，Mojang 映射不给它起名
    @WrapOperation(method = "method_17227", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;registerTickContainerInLevel(Lnet/minecraft/server/level/ServerLevel;)V"))
    private void structworkshop$fullChunk(LevelChunk chunk, ServerLevel level, Operation<Void> original,
                                          @Local(argsOnly = true) ChunkAccess proto) {
        original.call(chunk, level);
        FabricHooks.onChunkLoaded(level, chunk, !(proto instanceof ImposterProtoChunk));
    }
}
