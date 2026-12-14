package pers.roinflam.structworkshop.net;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.platform.SwNet;

// join 时一律先当对方没装，确认装了才算 ready。有的平台进服那一刻还不知道对方装没装，要等对方登记频道，
// 登记可能来不止一次，所以 ready 每次进服只认第一次。
public final class SwPeers {
    private static final Set<UUID> READY = ConcurrentHashMap.newKeySet();

    private SwPeers() {
    }

    public static void onJoin(ServerPlayer player) {
        READY.remove(player.getUUID());
    }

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

    // 进服那一刻就能判对端的平台用这个，先 join、装了再 ready，顺序和分两步走时一致。
    public static void login(ServerPlayer player, Consumer<ServerPlayer> join, Consumer<ServerPlayer> ready) {
        onJoin(player);
        join.accept(player);
        if (SwNet.get().remotePresent(player) && onPeerReady(player)) {
            ready.accept(player);
        }
    }
}
