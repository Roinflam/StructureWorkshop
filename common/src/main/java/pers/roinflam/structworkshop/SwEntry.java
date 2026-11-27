package pers.roinflam.structworkshop;

import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.ChunkAccess;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.item.Wands;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.net.SwPeers;
import pers.roinflam.structworkshop.overrides.OverridesModule;
import pers.roinflam.structworkshop.overrides.content.ContentModule;
import pers.roinflam.structworkshop.platform.SwNet;
import pers.roinflam.structworkshop.terrainfit.TerrainFitModule;
import pers.roinflam.structworkshop.terrainfit.TerrainFitService;
import pers.roinflam.structworkshop.worldgen.LevelRegistry;
import pers.roinflam.structworkshop.worldgen.WorldgenModule;

/**
 * 服务端和通用的事件入口。平台入口收到自己的事件、取出原版对象调这里，这里只按固定先后转给各包。
 *
 * <p>列表里的先后就是功能的一部分（比如结构库要先读盘，世界生成才能建快照），和 1.20.1 Forge 版各监听的实际调用先后一致。
 * Forge / NeoForge 入口给列表里每一项单独挂一个监听（优先级照各段的说明），别的模组仍能插在中间；
 * 没有优先级的平台按列表顺序连调，用下面同名的方法。
 */
public final class SwEntry {
    /**
     * 结构库读盘；要赶在世界生成建第一份生成快照之前。Forge 上 HIGH。
     * 当前服务器在这一段最前面记下，和 Forge 的 ServerLifecycleHooks 覆盖同一段时间。
     */
    public static final List<Consumer<MinecraftServer>> ABOUT_TO_START_LIBRARY = List.of(
            server -> {
                SwServer.set(server);
                LibraryModule.onAboutToStart(server);
            });
    /** 改动表记基线、套用。Forge 上和结构库同是 HIGH，靠登记先后排在它后面。 */
    public static final List<Consumer<MinecraftServer>> ABOUT_TO_START_OVERRIDES_EARLY = List.of(
            OverridesModule::onAboutToStartEarly);
    /** 世界生成快照、地形贴合规则；出生区域在开服之前就生成，快照必须在这一段建好。Forge 上 NORMAL。 */
    public static final List<Consumer<MinecraftServer>> ABOUT_TO_START_WORLDGEN = List.of(
            WorldgenModule::onAboutToStart,
            TerrainFitModule::onAboutToStart);
    /** 顶替的模板、池；要等结构库和改动表都读完。Forge 上 LOW。 */
    public static final List<Consumer<MinecraftServer>> ABOUT_TO_START_CONTENT = List.of(
            ContentModule::onAboutToStart);
    /** 改动表晚段，想排在别的模组改完注册表之后。Forge 上 LOWEST。 */
    public static final List<Consumer<MinecraftServer>> ABOUT_TO_START_OVERRIDES_LATE = List.of(
            OverridesModule::onAboutToStartLate);

    public static final List<Consumer<MinecraftServer>> SERVER_STARTED = List.of(
            LibraryModule::onStarted,
            OverridesModule::onStarted,
            TerrainFitModule::onStarted);
    public static final List<Consumer<MinecraftServer>> SERVER_STOPPING = List.of(
            WorldgenModule::onStopping,
            LibraryModule::onStopping);
    /** 崩服时也要走到；各项都要能重复调。 */
    public static final List<Consumer<MinecraftServer>> SERVER_STOPPED = List.of(
            WorldgenModule::onStopped,
            LibraryModule::onStopped,
            OverridesModule::onStopped,
            ContentModule::onStopped,
            TerrainFitModule::onStopped,
            server -> {
                TerrainFitService.onStopped(server);
                SwPeers.clear();
                SwServer.clear(server);
            });
    public static final List<Consumer<MinecraftServer>> SERVER_TICK_END = List.of(
            WorldgenModule::onServerTickEnd,
            LibraryModule::onServerTickEnd,
            OverridesModule::onServerTickEnd,
            TerrainFitModule::onServerTickEnd,
            LevelRegistry::onServerTickEnd);

    public static final List<Consumer<ServerLevel>> LEVEL_LOAD = List.of(
            WorldgenModule::onLevelLoad,
            OverridesModule::onLevelLoad);
    /**
     * 新建世界找出生点之前。混合端上插件建世界是先找出生点、再把世界放进表里发 Load，
     * 等 Load 才登记的话出生点那一圈区块就判不了、改动表也来不及改；没有混合端的平台不用接。
     */
    public static final List<Consumer<ServerLevel>> LEVEL_SPAWN_POSITION = List.of(
            WorldgenModule::onLevelLoad,
            OverridesModule::onLevelLoad);
    public static final List<Consumer<ServerLevel>> LEVEL_UNLOAD = List.of(
            WorldgenModule::onLevelUnload,
            OverridesModule::onLevelUnload,
            TerrainFitModule::onLevelUnload);
    /** 只在服务端数据包载入（含 /reload）时调；客户端收到标签包那次不调（单人时两次都会发）。 */
    public static final List<Consumer<RegistryAccess>> TAGS_LOADED = List.of(
            WorldgenModule::onTagsLoaded,
            OverridesModule::onTagsLoaded,
            ContentModule::onTagsLoaded,
            TerrainFitModule::onTagsLoaded,
            TerrainFitService::onTagsLoaded);

    /** 玩家进服，还不知道对端有没有装本模组。 */
    public static final List<Consumer<ServerPlayer>> PLAYER_JOIN = List.of(
            Replies::onJoin);
    /** 确认对端装了本模组；每次进服最多一次。 */
    public static final List<Consumer<ServerPlayer>> PLAYER_PEER_READY = List.of(
            Replies::onPeerReady,
            LibraryModule::onPeerReady);
    public static final List<Consumer<ServerPlayer>> PLAYER_LOGOUT = List.of(
            Wands::onLogout,
            p -> {
                LibraryModule.onLogout(p);
                SwPeers.onLogout(p);
            });

    /** 本模组的任一份配置（通用或客户端）热改之后；在配置监视线程上调，各项自己转回主线程。 */
    public static final List<Runnable> CONFIG_RELOADED = List.of(
            LibraryModule::onConfigReloaded);
    /** 通用配置热改之后，排在 {@link #CONFIG_RELOADED} 后面。 */
    public static final List<Runnable> COMMON_CONFIG_RELOADED = List.of(
            TerrainFitModule::onCommonConfigReloaded,
            TerrainFitService::onCommonConfigReloaded);

    private SwEntry() {
    }

    /** 模组构造时调一次：各模块登记自己的服务。 */
    public static void init() {
        WorldgenModule.init();
        LibraryModule.init();
        OverridesModule.init();
    }

    /** 注册都完成之后、开服之前调一次。 */
    public static void commonSetup() {
        TerrainFitModule.onCommonSetup();
    }

    public static void aboutToStart(MinecraftServer server) {
        run(ABOUT_TO_START_LIBRARY, server);
        run(ABOUT_TO_START_OVERRIDES_EARLY, server);
        run(ABOUT_TO_START_WORLDGEN, server);
        run(ABOUT_TO_START_CONTENT, server);
        run(ABOUT_TO_START_OVERRIDES_LATE, server);
    }

    public static void serverStarted(MinecraftServer server) {
        run(SERVER_STARTED, server);
    }

    public static void serverStopping(MinecraftServer server) {
        run(SERVER_STOPPING, server);
    }

    public static void serverStopped(MinecraftServer server) {
        run(SERVER_STOPPED, server);
    }

    public static void serverTickEnd(MinecraftServer server) {
        run(SERVER_TICK_END, server);
    }

    public static void levelLoad(ServerLevel level) {
        run(LEVEL_LOAD, level);
    }

    public static void levelSpawnPosition(ServerLevel level) {
        run(LEVEL_SPAWN_POSITION, level);
    }

    public static void levelUnload(ServerLevel level) {
        run(LEVEL_UNLOAD, level);
    }

    public static void tagsLoaded(RegistryAccess registries) {
        run(TAGS_LOADED, registries);
    }

    public static void playerJoin(ServerPlayer player) {
        SwPeers.onJoin(player);
        run(PLAYER_JOIN, player);
    }

    /** 对端确认装了本模组时调；同一次进服重复调只认第一次。 */
    public static void playerPeerReady(ServerPlayer player) {
        if (SwPeers.onPeerReady(player)) {
            run(PLAYER_PEER_READY, player);
        }
    }

    /** 进服那一刻就判得出对端的平台（Forge、NeoForge）在 {@link #playerJoin} 之后接着调。 */
    public static void playerPeerReadyIfPresent(ServerPlayer player) {
        if (SwNet.get().remotePresent(player)) {
            playerPeerReady(player);
        }
    }

    public static void playerLogout(ServerPlayer player) {
        run(PLAYER_LOGOUT, player);
    }

    public static void configReloaded(boolean common) {
        CONFIG_RELOADED.forEach(Runnable::run);
        if (common) {
            COMMON_CONFIG_RELOADED.forEach(Runnable::run);
        }
    }

    /** 区块成了完整区块（加载或新生成）；isNew 为真是这次新生成的。 */
    public static void chunkLoad(ServerLevel level, ChunkAccess chunk, boolean isNew) {
        WorldgenModule.onChunkLoad(level, chunk, isNew);
    }

    public static void chunkUnload(ServerLevel level, ChunkAccess chunk) {
        WorldgenModule.onChunkUnload(level, chunk);
    }

    /** 原版命令注册完之后（要接手 /locate structure）。 */
    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        LibraryModule.onRegisterCommands(dispatcher, context);
    }

    public static void playerChangedDimension(ServerPlayer player) {
        LibraryModule.onChangeDim(player);
    }

    /** 玩家的 OP 等级要变了（可能还没生效）；离线玩家也可以调。 */
    public static void permissionsChanged(UUID player) {
        LibraryModule.onPermissionsChanged(player);
    }

    /**
     * 左键点方块，两端都调。start 为假的是按住、松开、中断这几种。返回 true 表示拦下（不挖、不交给原版）。
     */
    public static boolean leftClickBlock(Player player, InteractionHand hand, BlockPos pos, boolean start) {
        return Wands.onLeftClick(player, hand, pos, start);
    }

    /** 右键点方块，两端都调。返回 null 表示不管；不为 null 表示拦下，返回值交给原版当这次交互的结果。 */
    @Nullable
    public static InteractionResult rightClickBlock(Player player, InteractionHand hand, BlockPos pos) {
        return Wands.onRightClick(player, hand, pos);
    }

    /** 刷怪笼刷出的生物，在它加入世界之前调；拿不到刷怪笼方块的位置时 spawnerPos 为 null。 */
    public static void spawnerSpawned(Entity entity, @Nullable BlockPos spawnerPos) {
        LibraryModule.onSpawnerSpawned(entity, spawnerPos);
    }

    private static <T> void run(List<Consumer<T>> steps, T arg) {
        for (Consumer<T> step : steps) {
            step.accept(arg);
        }
    }
}
