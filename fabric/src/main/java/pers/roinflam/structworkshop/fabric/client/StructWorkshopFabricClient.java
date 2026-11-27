package pers.roinflam.structworkshop.fabric.client;

import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.neoforged.fml.config.ModConfig;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.fabric.FabricSwNet;

/** 客户端的 Fabric 回调翻译成 {@link SwClientEntry} 的调用；Fabric 没有可取消版本的那几个时机在 mixin 里，经 {@link FabricClientHooks} 转过来。 */
public final class StructWorkshopFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SwClientEntry.init();

        // 配置库登记时当场就读文件、发载入事件，监听必须先挂。客户端配置只在客户端登记，专用服不会多出一份客户端配置文件
        NeoForgeModConfigEvents.loading(SwIds.MODID).register(config -> {
            if (config.getSpec() == SwClientConfig.SPEC) {
                SwClientEntry.configLoaded();
            }
        });
        NeoForgeModConfigEvents.reloading(SwIds.MODID).register(config -> {
            if (config.getSpec() == SwClientConfig.SPEC) {
                SwClientEntry.configReloaded();
            }
        });
        NeoForgeConfigRegistry.INSTANCE.register(SwIds.MODID, ModConfig.Type.CLIENT, SwClientConfig.SPEC);

        SwClientEntry.registerKeyMappings();
        // 主入口先于客户端入口跑完，物品已经注册
        SwClientEntry.clientSetup();

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            SwClientEntry.join();
            if (handler.getConnection().isMemoryConnection() || ClientPlayNetworking.canSend(FabricSwNet.C2S)) {
                SwClientEntry.peerReady();
            }
        });
        // 1.21.1 的频道登记挪进了配置阶段，JOIN 时多半已经判得出；登记事件之后照样还会再来一次，peerReady 只认第一次。
        // 没装的服永远不会登记这个载荷
        C2SPlayChannelEvents.REGISTER.register((handler, sender, client, channels) -> {
            if (channels.contains(FabricSwNet.C2S.id())) {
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

        // 1.21.1 这一步的 matrixStack() 是 null，视图矩阵取 positionMatrix()，和 NeoForge 的 getModelViewMatrix() 是同一个
        WorldRenderEvents.END.register(context ->
                SwClientEntry.renderLevel(context.camera(), context.positionMatrix(), null, context.projectionMatrix()));

        // Fabric 的 HUD 回调在整个 HUD 最后，选区 HUD 压不到调试文字下面；它自己在 F3 开着时不画
        HudRenderCallback.EVENT.register((g, counter) -> {
            float tickDelta = counter.getGameTimeDeltaPartialTick(false);
            SwClientEntry.renderSelectionHud(g, tickDelta, g.guiWidth(), g.guiHeight());
            SwClientEntry.renderHudPost(g, tickDelta);
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> FabricClientCommands.register(dispatcher));
    }
}
