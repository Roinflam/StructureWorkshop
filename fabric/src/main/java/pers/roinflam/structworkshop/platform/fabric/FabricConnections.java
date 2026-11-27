package pers.roinflam.structworkshop.platform.fabric;

import io.netty.channel.Channel;
import javax.annotation.Nullable;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.fabric.mixin.ConnectionAccessor;
import pers.roinflam.structworkshop.fabric.mixin.ServerCommonPacketListenerImplAccessor;

final class FabricConnections {
    private FabricConnections() {
    }

    @Nullable
    static Connection connection(ServerPlayer player) {
        return player.connection == null ? null
                : ((ServerCommonPacketListenerImplAccessor) player.connection).structworkshop$connection();
    }

    @Nullable
    static Channel channel(Connection connection) {
        return ((ConnectionAccessor) connection).structworkshop$channel();
    }
}
