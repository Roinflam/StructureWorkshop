package pers.roinflam.structworkshop.library;

import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.net.SwNetwork;

/**
 * 服务端发给玩家的包都从这里出。正式运行走 {@link SwNetwork#toPlayer}；
 * 测试换成记录器，直接断言「回了什么包」，不用真的连一个客户端。
 */
@FunctionalInterface
public interface Outbox {
    void send(ServerPlayer player, Object message);

    Outbox NETWORK = SwNetwork::toPlayer;
}
