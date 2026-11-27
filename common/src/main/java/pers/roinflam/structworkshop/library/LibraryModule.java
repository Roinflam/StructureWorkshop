package pers.roinflam.structworkshop.library;

import com.mojang.brigadier.CommandDispatcher;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 结构库模块入口：init 里只 set 自己的服务，各时机由 SwEntry 调下面的静态方法。
 * 运行时状态都在 {@link Library} 里，开服时建、关服时丢。
 */
public final class LibraryModule {
    private static volatile @Nullable Library current;

    private LibraryModule() {
    }

    public static void init() {
        SwServices.setLibrary(new LibraryServiceImpl());
        SwServices.setServerNet(new ServerNetHandlerImpl(LibraryModule::current));
    }

    /**
     * 刷怪笼刷出来的怪记一笔，抓取时跳过（{@link RegionCapturer#accept}）。Forge 的 spawn_type 只在原版本来就会调
     * finalizeSpawn 时才设（SpawnData 只有 id），带自定义 NBT 的刷怪笼刷出的怪没有它，所以自己记。
     */
    public static void onSpawnerSpawned(Entity entity, @Nullable BlockPos spawnerPos) {
        // 坐标是撤销试放时顺带收走这个刷怪笼刷出来的怪用的（PlaceJob.restore）
        Platform.get().markSpawnerMob(entity, spawnerPos);
    }

    /** 当前服务器的结构库；没有服务器时为 null。 */
    public static @Nullable Library current() {
        return current;
    }

    public static void onAboutToStart(MinecraftServer server) {
        Library old = current;
        if (old != null) {
            old.stopped();
        }
        Library lib = Library.forServer(server);
        current = lib;
        lib.start();
    }

    /**
     * 世界生成模块在开服前那一段（晚于这里）才读回本世界记下的固定点，
     * 开服完再出一遍摘要，「固定点是按旧参数选的址」这类按世界算的标记才对得上。没变化就什么都不发。
     */
    public static void onStarted(MinecraftServer server) {
        Library lib = current;
        if (lib != null) {
            lib.store().publish();
        }
    }

    public static void onStopping(MinecraftServer server) {
        VanillaLocateBridge.stop(server);
        Library lib = current;
        if (lib != null) {
            lib.stopping();
        }
    }

    /**
     * tick 里崩了的服务端不发 ServerStoppingEvent、直接走到这里，所以没搜完的定位在这里再取消一遍
     * （正常关服时 onStopping 已经做过，再做一遍什么都不变）。
     */
    public static void onStopped(MinecraftServer server) {
        VanillaLocateBridge.stop(server);
        Library lib = current;
        current = null;
        if (lib != null) {
            lib.stopped();
        }
    }

    /**
     * 确认对方装了：发登录信息和选区。没装的玩家不走这一步，Subscriptions 里没有他发过的权限位，
     * 每 40 tick 的比对会补发一次 Hello，在出口被丢掉，不影响什么。
     */
    public static void onPeerReady(ServerPlayer p) {
        Library lib = current;
        if (lib != null) {
            lib.subs().login(p);
            lib.selections().sync(p);
        }
    }

    public static void onLogout(ServerPlayer p) {
        Library lib = current;
        if (lib != null) {
            lib.logout(p);
        }
    }

    public static void onChangeDim(ServerPlayer p) {
        Library lib = current;
        if (lib != null) {
            lib.selections().sync(p);
        }
    }

    /**
     * Forge 在改 ops 表之前发这个事件，这时算权限位拿到的是旧值，所以只记下来、下一 tick 再算（设计 6.7）。
     */
    public static void onPermissionsChanged(UUID player) {
        Library lib = current;
        if (lib != null) {
            lib.subs().markDirty(player);
        }
    }

    public static void onRegisterCommands(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
        SwCommands.register(dispatcher, context);
        // 原版命令在这个时机之前已经注册完（Commands 构造函数最后才发事件），可以接手 /locate structure
        VanillaLocateBridge.install(dispatcher);
    }

    public static void onServerTickEnd(MinecraftServer server) {
        Library lib = current;
        if (lib != null) {
            lib.tick();
        }
    }

    /** 配置重载后上限可能变了，给在线玩家重发一次登录信息。 */
    public static void onConfigReloaded() {
        Library lib = current;
        MinecraftServer server = lib == null ? null : lib.server();
        if (server != null) {
            server.execute(() -> {
                lib.subs().resendHelloAll();
                lib.configReloaded();
            });
        }
    }
}
