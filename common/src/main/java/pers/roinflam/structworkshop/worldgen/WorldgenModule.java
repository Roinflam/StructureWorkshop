package pers.roinflam.structworkshop.worldgen;

import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.core.SwServices;

/**
 * 世界生成模块入口：init 里只 set 自己的服务，各时机由 SwEntry 调下面的静态方法。
 * 不在 init 里调别的模块的服务（它们可能还没 set），要用的都放到运行期的时机里。
 */
public final class WorldgenModule {
    private WorldgenModule() {
    }

    public static void init() {
        WorldgenServiceImpl impl = WorldgenServiceImpl.INSTANCE;
        SwServices.setWorldgen(impl);
        SwServices.addLibraryListener(impl::onLibraryChanged);
    }

    public static void onAboutToStart(MinecraftServer server) {
        WorldgenServiceImpl.INSTANCE.onAboutToStart(server);
    }

    public static void onStopping(MinecraftServer server) {
        WorldgenServiceImpl.INSTANCE.onStopping();
    }

    public static void onStopped(MinecraftServer server) {
        WorldgenServiceImpl.INSTANCE.onStopped();
        RegrowthQueue.onServerStopped();
    }

    public static void onLevelLoad(ServerLevel level) {
        WorldgenServiceImpl.INSTANCE.onLevelLoad(level);
    }

    public static void onLevelUnload(ServerLevel level) {
        WorldgenServiceImpl.INSTANCE.onLevelUnload(level);
        RegrowthQueue.onLevelUnload(level);
    }

    // 邻区块长进结构里的树：区块转成完整区块时记下，邻居都完整了再清（RegrowthQueue）
    public static void onChunkLoad(ServerLevel level, ChunkAccess chunk, boolean isNew) {
        RegrowthQueue.onChunkLoad(level, chunk, isNew);
    }

    public static void onChunkUnload(ServerLevel level, ChunkAccess chunk) {
        RegrowthQueue.onChunkUnload(level, chunk);
    }

    public static void onTagsLoaded(RegistryAccess registries) {
        if (SwServer.get() != null) {
            WorldgenServiceImpl.INSTANCE.onTagsUpdated();
        }
    }

    public static void onServerTickEnd(MinecraftServer server) {
        PlaceJob.tickAll();
        RegrowthQueue.tick(server);
    }
}
