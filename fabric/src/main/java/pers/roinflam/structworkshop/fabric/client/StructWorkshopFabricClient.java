package pers.roinflam.structworkshop.fabric.client;

import com.mojang.blaze3d.vertex.PoseStack;
import fuzs.forgeconfigapiport.api.config.v2.ForgeConfigRegistry;
import fuzs.forgeconfigapiport.api.config.v2.ModConfigEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.config.ModConfig;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwIds;

/** 客户端的 Fabric 回调翻译成 {@link SwClientEntry} 的调用；Fabric 没有可取消版本的那几个时机在 mixin 里，经 {@link FabricClientHooks} 转过来。 */
public final class StructWorkshopFabricClient implements ClientModInitializer {
    private static final ResourceLocation CHANNEL = new ResourceLocation(SwIds.MODID, "main");

    @Override
    public void onInitializeClient() {
        SwClientEntry.init();

        // 配置库登记时当场就读文件、发载入事件，监听必须先挂。客户端配置只在客户端登记，专用服不会多出一份客户端配置文件
        ModConfigEvents.loading(SwIds.MODID).register(config -> {
            if (config.getSpec() == SwClientConfig.SPEC) {
                SwClientEntry.configLoaded();
            }
        });
        ModConfigEvents.reloading(SwIds.MODID).register(config -> {
            if (config.getSpec() == SwClientConfig.SPEC) {
                SwClientEntry.configReloaded();
            }
        });
        ForgeConfigRegistry.INSTANCE.register(SwIds.MODID, ModConfig.Type.CLIENT, SwClientConfig.SPEC);

        SwClientEntry.registerKeyMappings();
        // 主入口先于客户端入口跑完，物品已经注册
        SwClientEntry.clientSetup();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            SwClientEntry.join();
            if (handler.getConnection().isMemoryConnection() || ClientPlayNetworking.canSend(CHANNEL)) {
                SwClientEntry.peerReady();
            }
        });
        // 服务端的频道登记包在 JOIN 之后才到，登记事件排在主线程上，晚于 JOIN；没装的服永远不会登记这个频道
        C2SPlayChannelEvents.REGISTER.register((handler, sender, client, channels) -> {
            if (channels.contains(CHANNEL)) {
                SwClientEntry.peerReady();
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SwClientEntry.logout());

        ClientTickEvents.START_CLIENT_TICK.register(client -> SwClientEntry.tickStart());
        ClientTickEvents.END_CLIENT_TICK.register(client -> SwClientEntry.tickEnd());

        // 每次 init（含改窗口大小）Fabric 都会给界面换一组新的事件，所以每次都要重挂
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
                ScreenEvents.beforeRender(screen).register((s, g, mouseX, mouseY, tickDelta) ->
                        SwClientEntry.beforeScreenRender()));

        WorldRenderEvents.END.register(context -> {
            PoseStack.Pose last = context.matrixStack().last();
            SwClientEntry.renderLevel(context.camera(), last.pose(), last.normal(), context.projectionMatrix());
        });

        // Fabric 的 HUD 回调在整个 HUD 最后，选区 HUD 压不到调试文字下面；它自己在 F3 开着时不画
        HudRenderCallback.EVENT.register((g, tickDelta) -> {
            SwClientEntry.renderSelectionHud(g, tickDelta, g.guiWidth(), g.guiHeight());
            SwClientEntry.renderHudPost(g, tickDelta);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> FabricClientCommands.register(dispatcher));
    }
}
