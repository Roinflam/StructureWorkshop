package pers.roinflam.structworkshop.platform.forge;

import io.netty.channel.Channel;
import javax.annotation.Nullable;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;

final class ForgeConnections {
    private ForgeConnections() {
    }

    @Nullable
    static Connection connection(ServerPlayer player) {
        return player.connection == null ? null : player.connection.connection;
    }

    @Nullable
    static Channel channel(Connection connection) {
        return connection.channel();
    }
}
