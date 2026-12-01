package pers.roinflam.structworkshop.neoforge;

import com.mojang.brigadier.CommandDispatcher;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import net.minecraft.commands.CommandSourceStack;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.client.config.SwConfigScreen;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgeClientPlatform;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgeSwNet;

/** 客户端的 NeoForge 事件翻译成 {@link SwClientEntry} 的调用，只在客户端加载。列表每一项单独挂一个监听。 */
final class NeoForgeClientEvents {
    private NeoForgeClientEvents() {
    }

    static void register(IEventBus modBus, ModContainer container) {
        SwClientEntry.init();
        IEventBus bus = NeoForge.EVENT_BUS;
        container.registerExtensionPoint(IConfigScreenFactory.class, (c, parent) -> SwConfigScreen.create(parent));

        for (Runnable step : SwClientEntry.CONFIG_LOADED) {
            modBus.addListener(EventPriority.NORMAL, false, ModConfigEvent.Loading.class, e -> {
                if (e.getConfig().getSpec() == SwClientConfig.SPEC) {
                    step.run();
                }
            });
        }
        for (Runnable step : SwClientEntry.CONFIG_RELOADED) {
            modBus.addListener(EventPriority.NORMAL, false, ModConfigEvent.Reloading.class, e -> {
                if (e.getConfig().getSpec() == SwClientConfig.SPEC) {
                    step.run();
                }
            });
        }
        modBus.addListener(EventPriority.NORMAL, false, RegisterKeyMappingsEvent.class, e -> {
            SwClientEntry.registerKeyMappings();
            NeoForgeClientPlatform.onRegisterKeys(e);
        });
        modBus.addListener(EventPriority.NORMAL, false, RegisterShadersEvent.class,
                NeoForgeClientPlatform::onRegisterShaders);
        modBus.addListener(EventPriority.NORMAL, false, RegisterClientReloadListenersEvent.class,
                NeoForgeClientPlatform::onRegisterReloadListeners);
        modBus.addListener(EventPriority.NORMAL, false, RegisterGuiLayersEvent.class,
                e -> e.registerBelow(VanillaGuiLayers.DEBUG_OVERLAY, SwIds.id("selection_hud"),
                        (g, delta) -> SwClientEntry.renderSelectionHud(g, delta.getGameTimeDeltaPartialTick(false),
                                g.guiWidth(), g.guiHeight())));
        modBus.addListener(EventPriority.NORMAL, false, FMLClientSetupEvent.class,
                e -> e.enqueueWork(SwClientEntry::clientSetup));

        // 进服时载荷已经协商完，判得出服务端装没装（单人是内存连接），进服两步连着走
        bus.addListener(EventPriority.NORMAL, false, ClientPlayerNetworkEvent.LoggingIn.class, e -> {
            SwClientEntry.join();
            if (NeoForgeSwNet.remotePresent(e.getConnection())) {
                SwClientEntry.peerReady();
            }
        });
        for (Runnable step : SwClientEntry.LOGOUT) {
            bus.addListener(EventPriority.NORMAL, false, ClientPlayerNetworkEvent.LoggingOut.class, e -> step.run());
        }
        for (Runnable step : SwClientEntry.TICK_START) {
            bus.addListener(EventPriority.NORMAL, false, ClientTickEvent.Pre.class, e -> step.run());
        }
        for (Runnable step : SwClientEntry.TICK_END) {
            bus.addListener(EventPriority.NORMAL, false, ClientTickEvent.Post.class, e -> step.run());
        }
        for (Runnable step : SwClientEntry.BEFORE_SCREEN_RENDER) {
            bus.addListener(EventPriority.NORMAL, false, ScreenEvent.Render.Pre.class, e -> step.run());
        }
        // 1.21.1 这两个阶段的 PoseStack 都是 null，视图矩阵只能在 AFTER_LEVEL 取（纯相机旋转），一段式交给入口
        bus.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, e -> {
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                SwClientEntry.renderLevel(e.getCamera(), e.getModelViewMatrix(), null, e.getProjectionMatrix());
            }
        });
        for (DoublePredicate step : SwClientEntry.SCROLL) {
            bus.addListener(EventPriority.NORMAL, false, InputEvent.MouseScrollingEvent.class, e -> {
                if (step.test(e.getScrollDeltaY())) {
                    e.setCanceled(true);
                }
            });
        }
        bus.addListener(EventPriority.NORMAL, false, InputEvent.MouseButton.Pre.class, e -> {
            if (SwClientEntry.mouseButton(e.getButton(), e.getAction())) {
                e.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, InputEvent.Key.class,
                e -> SwClientEntry.key(e.getKey(), e.getAction()));
        bus.addListener(EventPriority.NORMAL, false, ScreenEvent.Opening.class, e -> {
            if (SwClientEntry.screenOpening(e.getCurrentScreen(), e.getNewScreen())) {
                e.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, RenderGuiEvent.Post.class,
                e -> SwClientEntry.renderHudPost(e.getGuiGraphics(), e.getPartialTick().getGameTimeDeltaPartialTick(false)));
        bus.addListener(EventPriority.NORMAL, false, InputEvent.InteractionKeyMappingTriggered.class, e -> {
            SwClientEntry.Intercept r = SwClientEntry.interactionKey(e.isAttack(), e.isUseItem(), e.getHand());
            if (r != SwClientEntry.Intercept.PASS) {
                e.setCanceled(true);
                e.setSwingHand(r == SwClientEntry.Intercept.CANCEL_AND_SWING);
            }
        });
        for (Consumer<CommandDispatcher<CommandSourceStack>> step : SwClientEntry.CLIENT_COMMANDS) {
            bus.addListener(EventPriority.NORMAL, false, RegisterClientCommandsEvent.class,
                    e -> step.accept(e.getDispatcher()));
        }
    }
}
