package pers.roinflam.structworkshop.forge;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.brigadier.CommandDispatcher;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import net.minecraft.client.Camera;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.client.config.SwConfigScreen;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.platform.forge.ForgeClientPlatform;
import pers.roinflam.structworkshop.platform.forge.ForgeSwNet;

/** 客户端的 Forge 事件翻译成 {@link SwClientEntry} 的调用，只在客户端加载。列表每一项单独挂一个监听。 */
final class ForgeClientEvents {
    private ForgeClientEvents() {
    }

    static void register(IEventBus modBus) {
        SwClientEntry.init();
        IEventBus bus = MinecraftForge.EVENT_BUS;
        // 模组构造期间调，ModLoadingContext 按当前在构造的模组认
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> SwConfigScreen.create(parent)));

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
            ForgeClientPlatform.onRegisterKeys(e);
        });
        modBus.addListener(EventPriority.NORMAL, false, RegisterShadersEvent.class,
                ForgeClientPlatform::onRegisterShaders);
        modBus.addListener(EventPriority.NORMAL, false, RegisterClientReloadListenersEvent.class,
                ForgeClientPlatform::onRegisterReloadListeners);
        modBus.addListener(EventPriority.NORMAL, false, RegisterGuiOverlaysEvent.class,
                e -> e.registerBelow(VanillaGuiOverlay.DEBUG_TEXT.id(), "selection_hud",
                        (gui, g, partialTick, width, height) ->
                                SwClientEntry.renderSelectionHud(g, partialTick, width, height)));
        modBus.addListener(EventPriority.NORMAL, false, FMLClientSetupEvent.class,
                e -> e.enqueueWork(SwClientEntry::clientSetup));

        // Forge 登录时按握手数据就判得出服务端装没装（单人是内存连接），进服两步连着走
        bus.addListener(EventPriority.NORMAL, false, ClientPlayerNetworkEvent.LoggingIn.class, e -> {
            SwClientEntry.join();
            if (ForgeSwNet.remotePresent(e.getConnection())) {
                SwClientEntry.peerReady();
            }
        });
        for (Runnable step : SwClientEntry.LOGOUT) {
            bus.addListener(EventPriority.NORMAL, false, ClientPlayerNetworkEvent.LoggingOut.class, e -> step.run());
        }
        for (Runnable step : SwClientEntry.TICK_START) {
            bus.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, e -> {
                if (e.phase == TickEvent.Phase.START) {
                    step.run();
                }
            });
        }
        for (Runnable step : SwClientEntry.TICK_END) {
            bus.addListener(EventPriority.NORMAL, false, TickEvent.ClientTickEvent.class, e -> {
                if (e.phase == TickEvent.Phase.END) {
                    step.run();
                }
            });
        }
        for (Runnable step : SwClientEntry.BEFORE_SCREEN_RENDER) {
            bus.addListener(EventPriority.NORMAL, false, ScreenEvent.Render.Pre.class, e -> step.run());
        }
        for (BiConsumer<Matrix4f, Matrix3f> step : SwClientEntry.AFTER_SKY) {
            bus.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, e -> {
                if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
                    PoseStack.Pose last = e.getPoseStack().last();
                    step.accept(last.pose(), last.normal());
                }
            });
        }
        for (BiConsumer<Camera, Matrix4f> step : SwClientEntry.AFTER_LEVEL) {
            bus.addListener(EventPriority.NORMAL, false, RenderLevelStageEvent.class, e -> {
                if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
                    step.accept(e.getCamera(), e.getProjectionMatrix());
                }
            });
        }
        for (DoublePredicate step : SwClientEntry.SCROLL) {
            bus.addListener(EventPriority.NORMAL, false, InputEvent.MouseScrollingEvent.class, e -> {
                if (step.test(e.getScrollDelta())) {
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
                e -> SwClientEntry.renderHudPost(e.getGuiGraphics(), e.getPartialTick()));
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
