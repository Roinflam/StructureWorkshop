package pers.roinflam.structworkshop.client.selection;

import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.world.InteractionHand;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.platform.ClientPlatform;

/**
 * 选区杖客户端的模块入口：登记选区服务；按键、HUD、世界里的选区渲染、输入拦截和物品的「选区完整」属性
 * 由 SwClientEntry 在各自的时机调下面的静态方法。只登记，不调别的模块的服务（这时它们可能还没设好）。
 */
public final class SelectionClientModule {
    private SelectionClientModule() {
    }

    public static void init() {
        SwClientServices.setSelection(ClientSelection.INSTANCE);
    }

    public static void registerKeyMappings() {
        SwKeys.register();
    }

    public static void renderHud(GuiGraphics g, float partialTick, int screenWidth, int screenHeight) {
        SelectionHud.INSTANCE.render(g, partialTick, screenWidth, screenHeight);
    }

    public static void onClientTickStart() {
        WandInput.onClientTickStart();
    }

    public static void onClientTickEnd() {
        WandInput.onClientTickEnd();
    }

    public static SwClientEntry.Intercept onInteraction(boolean attack, boolean useItem, InteractionHand hand) {
        return WandInput.onInteraction(attack, useItem, hand);
    }

    public static boolean onScroll(double delta) {
        return WandInput.onScroll(delta);
    }

    public static void onAfterSky(Matrix4f pose, Matrix3f normal) {
        SelectionRenderer.onAfterSky(pose, normal);
    }

    public static void onAfterLevel(Camera camera, Matrix4f projection) {
        SelectionRenderer.onAfterLevel(camera, projection);
    }

    public static void onRenderLevel(Camera camera, @Nullable Matrix4f view, @Nullable Matrix3f normal,
                                     Matrix4f projection) {
        SelectionRenderer.onRenderLevel(camera, view, normal, projection);
    }

    public static void onLogout() {
        ClientSelection.INSTANCE.reset();
        WandInput.reset();
    }

    /**
     * 物品模型的 structworkshop:complete 属性：自己手里的杖、选区两个点都设好时为 1，模型据此换成线框发光的贴图。
     * 只看本机玩家，掉在地上、挂在展示框里的杖一律按 0。
     */
    public static void registerItemProperties() {
        ClampedItemPropertyFunction complete = (stack, level, entity, seed) -> {
            if (!(entity instanceof LocalPlayer) || entity != Minecraft.getInstance().player) {
                return 0f;
            }
            SelectionBox sel = ClientSelection.INSTANCE.current();
            return sel != null && sel.complete() ? 1f : 0f;
        };
        if (SwRegistries.WAND.isPresent()) {
            ClientPlatform.get().registerItemProperty(SwRegistries.WAND.get(), SwIds.id("complete"), complete);
        }
    }
}
