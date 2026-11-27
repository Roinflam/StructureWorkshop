package pers.roinflam.structworkshop.fabric.mixin.client;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pers.roinflam.structworkshop.fabric.client.FabricClientHooks;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    // 和 Forge 发 MouseScrollingEvent 的位置一样：没开界面、滚动攒够一格之后，切快捷栏 / 调飞行速度之前
    @Inject(method = "onScroll", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"), cancellable = true)
    private void structworkshop$scroll(long window, double xOffset, double yOffset, CallbackInfo ci) {
        if (FabricClientHooks.onScroll(yOffset)) {
            ci.cancel();
        }
    }

    // 和 Forge 发 MouseButton.Pre 的位置一样：记下按着哪个键之后、交给界面或世界之前；拿到的键号已经过 macOS 的 Ctrl+左键换算
    @Inject(method = "onPress", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;getOverlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0),
            cancellable = true)
    private void structworkshop$press(long window, int button, int action, int modifiers, CallbackInfo ci) {
        if (FabricClientHooks.onMouseButton(button, action)) {
            ci.cancel();
        }
    }
}
