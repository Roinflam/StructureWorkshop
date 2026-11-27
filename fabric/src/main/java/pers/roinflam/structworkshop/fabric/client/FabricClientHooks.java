package pers.roinflam.structworkshop.fabric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.InteractionHand;
import pers.roinflam.structworkshop.client.SwClientEntry;

import javax.annotation.Nullable;

/** 客户端 mixin 的落脚点：把参数整理成和 Forge 输入、界面事件一样的含义，再交给 {@link SwClientEntry}。 */
public final class FabricClientHooks {
    private FabricClientHooks() {
    }

    public static boolean onScroll(double rawDelta) {
        // 原版同一处的算法；Forge 的滚轮事件拿的就是这个值
        Options o = Minecraft.getInstance().options;
        double delta = (o.discreteMouseScroll().get() ? Math.signum(rawDelta) : rawDelta) * o.mouseWheelSensitivity().get();
        return SwClientEntry.scroll(delta);
    }

    public static boolean onMouseButton(int button, int action) {
        return SwClientEntry.mouseButton(button, action);
    }

    public static void onKey(int keyCode, int action) {
        SwClientEntry.key(keyCode, action);
    }

    public static boolean onScreenOpening(@Nullable Screen current, @Nullable Screen next) {
        // Forge 只在要打开一个界面时发，关界面（next 为 null）不发
        return next != null && SwClientEntry.screenOpening(current, next);
    }

    public static SwClientEntry.Intercept onInteraction(boolean attack, boolean useItem, InteractionHand hand) {
        SwClientEntry.Intercept r = SwClientEntry.interactionKey(attack, useItem, hand);
        return r == null ? SwClientEntry.Intercept.PASS : r;
    }
}
