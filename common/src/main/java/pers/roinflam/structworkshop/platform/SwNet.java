package pers.roinflam.structworkshop.platform;

import java.util.Collection;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;

/** 频道 structworkshop:main，协议 "4"。包对象就是登记表里 type 的实例。 */
public interface SwNet {
    static SwNet get() {
        return Services.NetHolder.INSTANCE;
    }

    void register(List<PacketDef<?>> packets);

    void toServer(Object packet);

    void toPlayer(ServerPlayer player, Object packet);

    /** 发给其中装了本模组的人；能只编码一次的平台只编码一次（NeoForge 1.21.1 各连接各自编码）。 */
    void toPlayers(Collection<ServerPlayer> players, Object packet);

    /** 这个玩家的客户端装没装本模组；内存连接恒为真，没有连接的假玩家为假。 */
    boolean remotePresent(ServerPlayer player);

    boolean serverPresent();
}
