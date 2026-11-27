package pers.roinflam.structworkshop.terrainfit;

import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.core.SwServices;

/** 地形贴合的各个时机，由 SwEntry 调；地物和群系修改器的注册在各平台入口里。 */
public final class TerrainFitModule {
    private TerrainFitModule() {
    }

    public static void onCommonSetup() {
        SwServices.setTerrainFit(new TerrainFitService());
    }

    // 配置文件监视线程发的，不在主线程上；没有服务器时什么都不做，开服时会建
    public static void onCommonConfigReloaded() {
        MinecraftServer server = SwServer.get();
        if (server != null) {
            server.execute(() -> FitRules.rebuild(server));
        }
    }

    // 出生区域在 ServerStartingEvent 之前就生成完了，快照得在这里建
    public static void onAboutToStart(MinecraftServer server) {
        FitRules.rebuild(server);
    }

    public static void onStarted(MinecraftServer server) {
        TerrainFitSelfCheck.run(server);
    }

    public static void onTagsLoaded(RegistryAccess registries) {
        MinecraftServer server = SwServer.get();
        if (server != null) {
            FitRules.rebuild(server);
            if (server.isReady()) {
                TerrainFitSelfCheck.run(server);
            }
        }
    }

    public static void onServerTickEnd(MinecraftServer server) {
        TerrainFitStats.tick(FitRules.current());
    }

    // 资源世界这类运行中卸载重建的维度，键名不变、种子会变
    public static void onLevelUnload(ServerLevel level) {
        HoverCache.clear();
        SurfaceCache.clear();
    }

    public static void onStopped(MinecraftServer server) {
        FitRules.clear();
        HoverCache.clear();
        SurfaceCache.clear();
        TerrainFitStats.reset();
        TerrainFitSelfCheck.reset();
    }
}
