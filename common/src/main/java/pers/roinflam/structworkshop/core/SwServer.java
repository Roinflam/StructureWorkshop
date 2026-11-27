package pers.roinflam.structworkshop.core;

import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;

/**
 * 当前在跑的服务器。开服前第一段设上，停服后最后一段清掉，覆盖的时段和 Forge 的
 * ServerLifecycleHooks.getCurrentServer() 一样：停服过程里（区块排空、各模块收尾）仍然拿得到。
 */
public final class SwServer {
    private static volatile @Nullable MinecraftServer current;

    private SwServer() {
    }

    public static @Nullable MinecraftServer get() {
        return current;
    }

    public static void set(MinecraftServer server) {
        current = server;
    }

    /** 只清自己设的那个：上一个服务器的收尾晚于下一个开服时（单人反复进出世界）不能把新的清掉。 */
    public static void clear(MinecraftServer server) {
        if (current == server) {
            current = null;
        }
    }
}
