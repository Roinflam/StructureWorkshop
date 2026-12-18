package pers.roinflam.structworkshop.fabric;

import com.mojang.logging.LogUtils;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.S2CPlayChannelEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.level.levelgen.GenerationStep;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.SwEntry;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.fabric.FabricConfigBackups;
import pers.roinflam.structworkshop.platform.fabric.FabricPlatformWorldgen;
import pers.roinflam.structworkshop.platform.fabric.FabricSwNet;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;

// Fabric 没有优先级，多模块的时机用 SwEntry 里按列表顺序连调的汇总方法。
// 不接的：找出生点前（只为混合端补漏）、OP 等级变化（Fabric 没有这个事件，靠每 40 刻重算兜底）
final class FabricEvents {
    private static final Logger LOGGER = LogUtils.getLogger();

    // 上一个服务器停服时抛了异常就收不到 SERVER_STOPPED，下次开服先替它收尾（SERVER_STOPPED 的各项都能重复调）
    @Nullable
    private static MinecraftServer unstopped;

    private FabricEvents() {
    }

    static void register() {
        // 地形贴合的地物挂在每个群系最后一步的最后：同一阶段按 id 排先后，取 zzz_ 尽量排在别的模组后面
        BiomeModifications.create(SwIds.id("zzz_terrain_fit")).add(ModificationPhase.POST_PROCESSING,
                BiomeSelectors.all(), ctx -> ctx.getGenerationSettings()
                        .addFeature(GenerationStep.Decoration.TOP_LAYER_MODIFICATION, TerrainFitFeature.PLACED));

        // SERVER_STARTING 在建世界之前，和 Forge 的 ServerAboutToStartEvent 同一个时机
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            if (unstopped != null) {
                LOGGER.warn("structworkshop: previous server did not stop cleanly, cleaning up now");
                SwEntry.serverStopped(unstopped);
            }
            unstopped = server;
            FabricPlatformWorldgen.widenHostBiomes(server);
            SwEntry.aboutToStart(server);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            SwEntry.serverStarted(server);
            FabricConfigBackups.serverStarted(server);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(SwEntry::serverStopping);
        // 收尾只能放在 STOPPED：STOPPING 时区块还在排空，先清了结构库和生成快照，排空时生成完的区块会缺结构
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            unstopped = null;
            SwEntry.serverStopped(server);
            FabricConfigBackups.serverStopped();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            SwEntry.serverTickEnd(server);
            FabricConfigBackups.serverTick();
        });

        ServerWorldEvents.LOAD.register((server, level) -> SwEntry.levelLoad(level));
        ServerWorldEvents.UNLOAD.register((server, level) -> SwEntry.levelUnload(level));
        // 新生成的区块先发 LOAD 再发 GENERATE，同一个区块会依次收到 isNew 为假、为真两次；
        // 收的一方（RegrowthQueue）为假时只认已在待办里的，所以和只收一次为真的结果一样
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> SwEntry.chunkLoad(level, chunk, false));
        ServerChunkEvents.CHUNK_GENERATE.register((level, chunk) -> SwEntry.chunkLoad(level, chunk, true));
        ServerChunkEvents.CHUNK_UNLOAD.register(SwEntry::chunkUnload);
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
            if (!client) {
                SwEntry.tagsLoaded(registries);
            }
        });
        // Structurify 在这个事件里按结构当时的群系记默认值，之后 biomes() 一律返回它记下的那份；承载结构到 SERVER_STARTING
        // 才放宽，它记下的就是空表，自存结构一座都不会生成。所以排在它前面先放宽
        ResourceLocation beforeOthers = SwIds.id("widen_hosts");
        CommonLifecycleEvents.TAGS_LOADED.addPhaseOrdering(beforeOthers, Event.DEFAULT_PHASE);
        CommonLifecycleEvents.TAGS_LOADED.register(beforeOthers, (registries, client) -> {
            if (!client && FabricLoader.getInstance().isModLoaded("structurify")) {
                FabricPlatformWorldgen.widenHostBiomes(registries);
            }
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) ->
                SwEntry.registerCommands(dispatcher, context));

        // 1.21.1 的频道登记在配置阶段就做完了，进服时多半当场判得出、走完两步；登记事件之后还会再来一次，
        // peerReady 只认第一次。单人房主是内存连接，同样当场走完
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            SwEntry.playerJoin(handler.player);
            SwEntry.playerPeerReadyIfPresent(handler.player);
            FabricConfigBackups.playerJoin(handler.player);
        });
        S2CPlayChannelEvents.REGISTER.register((handler, sender, server, channels) -> {
            if (!FabricSwNet.announces(channels)) {
                return;
            }
            ServerPlayer player = handler.player;
            // 登记包在网络线程上处理；排回主线程，排在进服那一步之后
            server.execute(() -> {
                if (!player.hasDisconnected() && server.getPlayerList().getPlayer(player.getUUID()) == player) {
                    SwEntry.playerPeerReady(player);
                }
            });
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SwEntry.playerLogout(handler.player));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(
                (player, origin, destination) -> SwEntry.playerChangedDimension(player));

        // 两端都调。客户端拦下时回 SUCCESS：不在本地挖，但照 Forge 的样子把开始挖的包发给服务端，由服务端那次选点
        AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
                SwEntry.leftClickBlock(player, hand, pos, true) ? InteractionResult.SUCCESS : InteractionResult.PASS);
        // Fabric 的 PASS 是「不管」，入口返回的 PASS 是「拦下」，换成 FAIL（不发包、不再试用手上的物品）
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            InteractionResult r = SwEntry.rightClickBlock(player, hand, hit.getBlockPos());
            if (r == null) {
                return InteractionResult.PASS;
            }
            return r == InteractionResult.PASS ? InteractionResult.FAIL : r;
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            SwEntry.useItem(player, hand);
            return InteractionResultHolder.pass(player.getItemInHand(hand));
        });
        FabricHooks.spawnerSpawned = SwEntry::spawnerSpawned;
    }
}
