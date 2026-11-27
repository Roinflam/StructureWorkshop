package pers.roinflam.structworkshop.platform.neoforge;

import io.netty.channel.Channel;
import javax.annotation.Nullable;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;

final class NeoForgeConnections {
    private NeoForgeConnections() {
    }

    @Nullable
    static Connection connection(ServerPlayer player) {
        return player.connection == null ? null : player.connection.getConnection();
    }

    @Nullable
    static Channel channel(Connection connection) {
        return connection.channel();
    }
}
