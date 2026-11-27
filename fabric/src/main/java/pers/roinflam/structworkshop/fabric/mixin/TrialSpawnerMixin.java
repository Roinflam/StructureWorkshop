package pers.roinflam.structworkshop.fabric.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.trialspawner.TrialSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import pers.roinflam.structworkshop.fabric.FabricHooks;

// NeoForge 的 FinalizeSpawnEvent 连试炼刷怪笼一起发，这里补上同一个时机
@Mixin(TrialSpawner.class)
public abstract class TrialSpawnerMixin {
    @WrapOperation(method = "spawnMob", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;tryAddFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean structworkshop$spawned(ServerLevel level, Entity entity, Operation<Boolean> original,
                                           @Local(argsOnly = true) BlockPos pos) {
        FabricHooks.onTrialSpawnerSpawned(level, pos, entity);
        return original.call(level, entity);
    }
}
