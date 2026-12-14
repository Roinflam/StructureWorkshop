package pers.roinflam.structworkshop.net;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PacketDef;
import pers.roinflam.structworkshop.platform.SwNet;

// 包的 handle 只做委托、不引用 net.minecraft.client.*，专用服加载这些类也没事。
public final class SwNetwork {
    public static final String PROTOCOL = SwIds.PROTOCOL;

    public static final int PACKET_COUNT = 60;

    private static boolean registered;

    private SwNetwork() {
    }

    // 频道要在握手之前建好。
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        if (SwPackets.ALL.size() != PACKET_COUNT) {
            throw new IllegalStateException("packet count " + SwPackets.ALL.size() + " != " + PACKET_COUNT);
        }
        SwNet.get().register(SwPackets.ALL);
    }

    public static List<Class<?>> registeredPackets() {
        List<Class<?>> out = new ArrayList<>(SwPackets.ALL.size());
        for (PacketDef<?> def : SwPackets.ALL) {
            out.add(def.type());
        }
        return Collections.unmodifiableList(out);
    }

    public static void toServer(Object message) {
        SwNet.get().toServer(message);
    }

    // 没装的照样发也不会断线，但对方每收一个包记一行警告，所以发送入口先查这个。
    public static boolean remotePresent(ServerPlayer player) {
        return SwNet.get().remotePresent(player);
    }

    public static void toPlayer(ServerPlayer player, Object message) {
        SwNet.get().toPlayer(player, message);
    }

    public static void toPlayers(Collection<ServerPlayer> players, Object message) {
        SwNet.get().toPlayers(players, message);
    }

    public static void writeUtfBytes(FriendlyByteBuf buf, String s, int maxBytes) {
        NetIo.writeUtfBytes(buf, s, maxBytes);
    }

    public static String readUtfBytes(FriendlyByteBuf buf, int maxBytes) {
        return NetIo.readUtfBytes(buf, maxBytes);
    }
}
