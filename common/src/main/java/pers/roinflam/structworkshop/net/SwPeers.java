package pers.roinflam.structworkshop.net;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.platform.SwNet;

/**
 * 玩家进服分两步：join 时一律先当对方没装（给连接挂换字处理器这类事，什么包都不发）；确认对方装了才算 ready
 * （拔掉换字处理器、发 S2CHello 和选区）。有的平台进服那一刻还不知道对方装没装，要等对方登记频道，
 * 登记可能来不止一次，所以 ready 每次进服只认第一次。
 */
public final class SwPeers {
    private static final Set<UUID> READY = ConcurrentHashMap.newKeySet();

    private SwPeers() {
    }

    /** 新连接进来，清掉上一次进服留下的状态。 */
    public static void onJoin(ServerPlayer player) {
        READY.remove(player.getUUID());
    }

    /** 确认对方装了；这次进服里第一次调返回真，之后都是假。 */
    public static boolean onPeerReady(ServerPlayer player) {
        return READY.add(player.getUUID());
    }

    public static boolean isReady(ServerPlayer player) {
        return READY.contains(player.getUUID());
    }

    public static void onLogout(ServerPlayer player) {
        READY.remove(player.getUUID());
    }

    public static void clear() {
        READY.clear();
    }

    /**
     * 进服那一刻就能判对端的平台（Forge、NeoForge）用这个：先走 join 那一步，装了的接着走 ready 那一步，
     * 和两步合在一起时的先后一样。
     */
    public static void login(ServerPlayer player, Consumer<ServerPlayer> join, Consumer<ServerPlayer> ready) {
        onJoin(player);
        join.accept(player);
        if (SwNet.get().remotePresent(player) && onPeerReady(player)) {
            ready.accept(player);
        }
    }
}
