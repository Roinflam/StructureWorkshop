package pers.roinflam.structworkshop.fabric.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pers.roinflam.structworkshop.fabric.client.FabricClientHooks;
import pers.roinflam.structworkshop.client.SwClientEntry.Intercept;

import javax.annotation.Nullable;

/**
 * 攻击 / 使用三处都对准 Forge 发 InteractionKeyMappingTriggered 的位置，不能挪到方法开头：
 * continueAttack 每个客户端刻都会进（没按键也进），开头拦会每刻设一次选区点，还会吞掉停止挖掘。
 * 拦下时挥不挥手由处理方定，这里照 Forge 自己补。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    // 原版先对旧界面调 removed() 再换上新界面，只能在开头拦；关界面（参数为 null）不发
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void structworkshop$opening(@Nullable Screen next, CallbackInfo ci) {
        if (FabricClientHooks.onScreenOpening(structworkshop$self().screen, next)) {
            ci.cancel();
        }
    }

    // 判准星类型之前：冷却、手忙、物品可用这几道检查都过了
    @Inject(method = "startAttack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/HitResult;getType()Lnet/minecraft/world/phys/HitResult$Type;"), cancellable = true)
    private void structworkshop$startAttack(CallbackInfoReturnable<Boolean> cir) {
        Intercept r = FabricClientHooks.onInteraction(true, false, InteractionHand.MAIN_HAND);
        if (r != Intercept.PASS) {
            if (r == Intercept.CANCEL_AND_SWING) {
                structworkshop$self().player.swing(InteractionHand.MAIN_HAND);
            }
            cir.setReturnValue(false);
        }
    }

    // 逐只手循环里、取手上物品之前
    @Inject(method = "startUseItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getItemInHand(Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private void structworkshop$startUseItem(CallbackInfo ci, @Local InteractionHand hand) {
        Intercept r = FabricClientHooks.onInteraction(false, true, hand);
        if (r != Intercept.PASS) {
            if (r == Intercept.CANCEL_AND_SWING) {
                structworkshop$self().player.swing(hand);
            }
            ci.cancel();
        }
    }

    // 左键按着、冷却到了、没在用物品、准星对着非空气方块，才走到这里
    @Inject(method = "continueAttack", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/BlockHitResult;getDirection()Lnet/minecraft/core/Direction;"), cancellable = true)
    private void structworkshop$continueAttack(boolean leftDown, CallbackInfo ci, @Local BlockHitResult hit, @Local BlockPos pos) {
        Intercept r = FabricClientHooks.onInteraction(true, false, InteractionHand.MAIN_HAND);
        if (r != Intercept.PASS) {
            if (r == Intercept.CANCEL_AND_SWING) {
                Minecraft mc = structworkshop$self();
                mc.particleEngine.crack(pos, hit.getDirection());
                mc.player.swing(InteractionHand.MAIN_HAND);
            }
            ci.cancel();
        }
    }

    @Unique
    private Minecraft structworkshop$self() {
        return (Minecraft) (Object) this;
    }
}
