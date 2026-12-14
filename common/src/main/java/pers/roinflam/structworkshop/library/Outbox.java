package pers.roinflam.structworkshop.library;

import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.net.SwNetwork;

// 测试换成记录器，直接断言回了什么包，不用真的连一个客户端
@FunctionalInterface
public interface Outbox {
    void send(ServerPlayer player, Object message);

    Outbox NETWORK = SwNetwork::toPlayer;
}
