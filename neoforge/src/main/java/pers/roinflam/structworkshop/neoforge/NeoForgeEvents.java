package pers.roinflam.structworkshop.neoforge;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import pers.roinflam.structworkshop.SwEntry;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgeConfigBackups;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgePermissions;
import pers.roinflam.structworkshop.terrainfit.TerrainFitBiomeModifier;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;

/**
 * 服务端和通用的 NeoForge 事件翻译成 {@link SwEntry} 的调用。SwEntry 的列表每一项单独挂一个监听，
 * 同一事件的各项按列表先后登记（同一优先级内先登记先调），整个模组在总线上的监听和改成入口之前一一对应。
 */
final class NeoForgeEvents {
    private NeoForgeEvents() {
    }

    static void register(IEventBus modBus) {
        IEventBus bus = NeoForge.EVENT_BUS;

        each(bus, EventPriority.HIGH, ServerAboutToStartEvent.class, SwEntry.ABOUT_TO_START_LIBRARY,
                ServerAboutToStartEvent::getServer);
        each(bus, EventPriority.HIGH, ServerAboutToStartEvent.class, SwEntry.ABOUT_TO_START_OVERRIDES_EARLY,
                ServerAboutToStartEvent::getServer);
        each(bus, EventPriority.NORMAL, ServerAboutToStartEvent.class, SwEntry.ABOUT_TO_START_WORLDGEN,
                ServerAboutToStartEvent::getServer);
        each(bus, EventPriority.LOW, ServerAboutToStartEvent.class, SwEntry.ABOUT_TO_START_CONTENT,
                ServerAboutToStartEvent::getServer);
        each(bus, EventPriority.LOWEST, ServerAboutToStartEvent.class, SwEntry.ABOUT_TO_START_OVERRIDES_LATE,
                ServerAboutToStartEvent::getServer);
        each(bus, ServerStartedEvent.class, SwEntry.SERVER_STARTED, ServerStartedEvent::getServer);
        each(bus, ServerStoppingEvent.class, SwEntry.SERVER_STOPPING, ServerStoppingEvent::getServer);
        each(bus, ServerStoppedEvent.class, SwEntry.SERVER_STOPPED, ServerStoppedEvent::getServer);
        each(bus, ServerTickEvent.Post.class, SwEntry.SERVER_TICK_END, ServerTickEvent.Post::getServer);
        bus.addListener(EventPriority.NORMAL, false, ServerStartedEvent.class,
                e -> NeoForgeConfigBackups.serverStarted(e.getServer()));
        bus.addListener(EventPriority.NORMAL, false, ServerStoppedEvent.class, e -> NeoForgeConfigBackups.serverStopped());
        bus.addListener(EventPriority.NORMAL, false, ServerTickEvent.Post.class, e -> NeoForgeConfigBackups.serverTick());

        each(bus, LevelEvent.Load.class, SwEntry.LEVEL_LOAD, NeoForgeEvents::serverLevel);
        each(bus, LevelEvent.CreateSpawnPosition.class, SwEntry.LEVEL_SPAWN_POSITION, NeoForgeEvents::serverLevel);
        each(bus, LevelEvent.Unload.class, SwEntry.LEVEL_UNLOAD, NeoForgeEvents::serverLevel);
        bus.addListener(EventPriority.NORMAL, false, ChunkEvent.Load.class, e -> {
            if (e.getLevel() instanceof ServerLevel level) {
                SwEntry.chunkLoad(level, e.getChunk(), e.isNewChunk());
            }
        });
        bus.addListener(EventPriority.NORMAL, false, ChunkEvent.Unload.class, e -> {
            if (e.getLevel() instanceof ServerLevel level) {
                SwEntry.chunkUnload(level, e.getChunk());
            }
        });
        each(bus, TagsUpdatedEvent.class, SwEntry.TAGS_LOADED,
                e -> e.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD ? e.getRegistryAccess() : null);
        bus.addListener(EventPriority.NORMAL, false, RegisterCommandsEvent.class,
                e -> SwEntry.registerCommands(e.getDispatcher(), e.getBuildContext()));

        // 进服两步各挂一个监听，和拆开之前的两个监听一一对应；进服时载荷已经协商完，知道对端有没有装
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                SwEntry.playerJoin(p);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                SwEntry.playerPeerReadyIfPresent(p);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerLoggedInEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                NeoForgeConfigBackups.playerJoin(p);
            }
        });
        each(bus, PlayerEvent.PlayerLoggedOutEvent.class, SwEntry.PLAYER_LOGOUT, NeoForgeEvents::serverPlayer);
        bus.addListener(EventPriority.NORMAL, false, PlayerEvent.PlayerChangedDimensionEvent.class, e -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                SwEntry.playerChangedDimension(p);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, PermissionsChangedEvent.class,
                e -> SwEntry.permissionsChanged(e.getEntity().getUUID()));
        bus.addListener(EventPriority.NORMAL, false, PermissionGatherEvent.Nodes.class,
                NeoForgePermissions::onGatherNodes);
        bus.addListener(EventPriority.NORMAL, false, PlayerInteractEvent.LeftClickBlock.class, e -> {
            boolean start = e.getAction() == PlayerInteractEvent.LeftClickBlock.Action.START;
            if (SwEntry.leftClickBlock(e.getEntity(), e.getHand(), e.getPos(), start)) {
                e.setCanceled(true);
            }
        });
        bus.addListener(EventPriority.NORMAL, false, PlayerInteractEvent.RightClickBlock.class, e -> {
            InteractionResult result = SwEntry.rightClickBlock(e.getEntity(), e.getHand(), e.getPos());
            if (result != null) {
                e.setCanceled(true);
                e.setCancellationResult(result);
            }
        });
        // 刷怪笼矿车给的是实体，没有坐标；试炼刷怪笼也算（1.20.1 没有它，撤销试放时一样该收走它刷的怪）
        bus.addListener(EventPriority.LOWEST, false, FinalizeSpawnEvent.class, e -> {
            if (e.getSpawner() != null) {
                BlockPos pos = e.getSpawner().left().map(BlockEntity::getBlockPos).orElse(null);
                SwEntry.spawnerSpawned(e.getEntity(), pos);
            }
        });

        // 模组总线：任一份配置都调的那几项先登记，只认通用配置的排在后面
        for (Runnable step : SwEntry.CONFIG_RELOADED) {
            modBus.addListener(EventPriority.NORMAL, false, ModConfigEvent.Reloading.class, e -> step.run());
        }
        for (Runnable step : SwEntry.COMMON_CONFIG_RELOADED) {
            modBus.addListener(EventPriority.NORMAL, false, ModConfigEvent.Reloading.class, e -> {
                if (e.getConfig().getSpec() == SwConfig.SPEC) {
                    step.run();
                }
            });
        }
        modBus.addListener(EventPriority.NORMAL, false, FMLCommonSetupEvent.class, e -> SwEntry.commonSetup());
        modBus.addListener(EventPriority.NORMAL, false, RegisterEvent.class, NeoForgeEvents::registerTerrainFit);
    }

    private static void registerTerrainFit(RegisterEvent e) {
        e.register(Registries.FEATURE, TerrainFitFeature.ID, TerrainFitFeature::new);
        e.register(NeoForgeRegistries.Keys.BIOME_MODIFIER_SERIALIZERS, TerrainFitFeature.ID,
                () -> TerrainFitBiomeModifier.CODEC);
    }

    private static ServerLevel serverLevel(LevelEvent e) {
        return e.getLevel() instanceof ServerLevel level ? level : null;
    }

    private static ServerPlayer serverPlayer(PlayerEvent e) {
        return e.getEntity() instanceof ServerPlayer p ? p : null;
    }

    private static <E extends Event, T> void each(IEventBus bus, Class<E> type, List<Consumer<T>> steps,
                                                   Function<E, T> arg) {
        each(bus, EventPriority.NORMAL, type, steps, arg);
    }

    /** arg 返回 null 表示这次事件不归入口管（比如 tick 开头、客户端的世界）。 */
    private static <E extends Event, T> void each(IEventBus bus, EventPriority priority, Class<E> type,
                                                   List<Consumer<T>> steps, Function<E, T> arg) {
        for (Consumer<T> step : steps) {
            bus.addListener(priority, false, type, e -> {
                T a = arg.apply(e);
                if (a != null) {
                    step.accept(a);
                }
            });
        }
    }
}
