package pers.roinflam.structworkshop.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BaseSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pers.roinflam.structworkshop.fabric.FabricHooks;

@Mixin(BaseSpawner.class)
public abstract class BaseSpawnerMixin {
    // Forge 在加入世界之前发 FinalizeSpawn，这里也在加入之前打标记，加入世界时的监听就能看到
    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;tryAddFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean structworkshop$spawned(ServerLevel level, Entity entity, Operation<Boolean> original,
                                           @Local(argsOnly = true) BlockPos pos) {
        FabricHooks.onSpawnerSpawned((BaseSpawner) (Object) this, level, pos, entity);
        return original.call(level, entity);
    }
}
