package pers.roinflam.structworkshop.client.selection;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.SelOp;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 结构工坊的按键（分类「结构工坊」，只在游戏里生效）：J 打开结构库；扩展 / 收缩 / 平移 / 清除选区默认不绑，
 * 给不喜欢潜行 + 滚轮的人自己绑。方向都取视线方向，和滚轮一致。
 */
public final class SwKeys {
    private static final String CATEGORY = "key.categories.structworkshop";

    public static final KeyMapping OPEN_LIBRARY = ClientPlatform.get().newKeyMapping("key.structworkshop.open_library",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, CATEGORY);
    public static final KeyMapping EXPAND = unbound("key.structworkshop.expand");
    public static final KeyMapping CONTRACT = unbound("key.structworkshop.contract");
    public static final KeyMapping SHIFT = unbound("key.structworkshop.shift");
    public static final KeyMapping CLEAR = unbound("key.structworkshop.clear");

    private SwKeys() {
    }

    private static KeyMapping unbound(String name) {
        return ClientPlatform.get().newKeyMapping(name, InputConstants.UNKNOWN.getType(), InputConstants.UNKNOWN.getValue(),
                CATEGORY);
    }

    static void register() {
        ClientPlatform platform = ClientPlatform.get();
        platform.registerKeyMapping(OPEN_LIBRARY);
        platform.registerKeyMapping(EXPAND);
        platform.registerKeyMapping(CONTRACT);
        platform.registerKeyMapping(SHIFT);
        platform.registerKeyMapping(CLEAR);
    }

    /** 每 tick 末尾把这一 tick 攒下的按键点击处理掉（界面开着时按键不会记点击，不用另判）。 */
    static void handleClicks() {
        boolean present = RemoteMod.present();
        while (OPEN_LIBRARY.consumeClick()) {
            Minecraft mc = Minecraft.getInstance();
            // 服务端没装本模组时开了界面也只会一直等数据
            if (!present) {
                if (mc.player != null) {
                    mc.player.displayClientMessage(Component.translatable("structworkshop.msg.server_absent"), true);
                }
                continue;
            }
            SwClientServices.screens().openLibrary(null);
        }
        if (!present) {
            // 点击照样吃掉，不然换到装了的服会一下子补发
            while (EXPAND.consumeClick() || CONTRACT.consumeClick() || SHIFT.consumeClick() || CLEAR.consumeClick()) {
            }
            return;
        }
        while (EXPAND.consumeClick()) {
            WandInput.queueLookOp(SelOp.EXPAND, false);
        }
        while (CONTRACT.consumeClick()) {
            WandInput.queueLookOp(SelOp.CONTRACT, false);
        }
        while (SHIFT.consumeClick()) {
            WandInput.queueLookOp(SelOp.SHIFT, false);
        }
        while (CLEAR.consumeClick()) {
            WandInput.queueLookOp(SelOp.CLEAR, false);
        }
    }
}
