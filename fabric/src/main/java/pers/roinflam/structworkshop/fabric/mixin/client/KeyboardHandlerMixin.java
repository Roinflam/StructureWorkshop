package pers.roinflam.structworkshop.fabric.mixin.client;

import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.structworkshop.fabric.client.FabricClientHooks;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardHandlerMixin {
    // Forge 在 keyPress 最后发 InputEvent.Key：界面吃掉的键、全屏 / 截图键在前面就返回了，不会走到这里。
    // 不能改成每刻查键：开着聊天框按回车发消息，下一刻界面已关、回车还没松，会被当成一次新的按键
    @Inject(method = "keyPress", at = @At("TAIL"))
    private void structworkshop$key(long window, int key, int scanCode, int action, int modifiers, CallbackInfo ci) {
        FabricClientHooks.onKey(key, action);
    }
}
