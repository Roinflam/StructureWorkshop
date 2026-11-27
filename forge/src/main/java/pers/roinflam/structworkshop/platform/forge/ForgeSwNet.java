package pers.roinflam.structworkshop.platform.forge;

import java.util.Collection;
import java.util.List;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.ConnectionData;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PacketDef;
import pers.roinflam.structworkshop.platform.SwNet;

/** 一个 SimpleChannel，线上是「序号字节 + 包体」，和登记表接上之前逐字节相同。 */
public final class ForgeSwNet implements SwNet {
    private static final String PROTOCOL = SwIds.PROTOCOL;
    private static final ResourceLocation CHANNEL_ID = SwIds.id("main");

    // 客户端这一侧放行没装本模组的服务端：客户端更新先发下去的那段时间，玩家还得进得了没换的服。
    // 服务端这一侧放行没装本模组的客户端，进得了服、只是没有界面；选区杖注册表那一处由启动开关管。
    // 服务端这一侧不收 ACCEPTVANILLA，一直是这样；放开会改变原版客户端能不能进，先不动。
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(CHANNEL_ID, () -> PROTOCOL,
            v -> PROTOCOL.equals(v) || NetworkRegistry.ABSENT.version().equals(v)
                    || NetworkRegistry.ACCEPTVANILLA.equals(v),
            v -> PROTOCOL.equals(v) || NetworkRegistry.ABSENT.version().equals(v));

    private static int registered;

    @Override
    public void register(List<PacketDef<?>> packets) {
        synchronized (ForgeSwNet.class) {
            if (registered != 0) {
                throw new IllegalStateException("packets already registered");
            }
            for (PacketDef<?> def : packets) {
                add(def);
            }
        }
    }

    private static <T> void add(PacketDef<T> def) {
        // SimpleChannel 的判别字节就是登记的序号，必须和表里的 id 一一对上
        if (def.id() != registered) {
            throw new IllegalStateException("packet index out of order: " + def.name() + " at " + registered);
        }
        boolean toServer = def.flow() == PacketDef.Flow.TO_SERVER;
        CHANNEL.messageBuilder(def.type(), def.id(),
                        toServer ? NetworkDirection.PLAY_TO_SERVER : NetworkDirection.PLAY_TO_CLIENT)
                .encoder(def.writer())
                .decoder(def.reader())
                .consumerMainThread((msg, ctx) -> {
                    if (toServer) {
                        ServerPlayer sender = ctx.get().getSender();
                        if (sender != null && def.serverHandler() != null) {
                            def.serverHandler().accept(msg, sender);
                        }
                    } else if (def.clientHandler() != null) {
                        def.clientHandler().accept(msg);
                    }
                    ctx.get().setPacketHandled(true);
                })
                .add();
        registered++;
    }

    @Override
    public void toServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    @Override
    public void toPlayer(ServerPlayer player, Object packet) {
        if (!remotePresent(player)) {
            return;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    @Override
    public void toPlayers(Collection<ServerPlayer> players, Object packet) {
        if (players.isEmpty()) {
            return;
        }
        Packet<?> vanilla = CHANNEL.toVanillaPacket(packet, NetworkDirection.PLAY_TO_CLIENT);
        for (ServerPlayer p : players) {
            if (remotePresent(p)) {
                p.connection.send(vanilla);
            }
        }
    }

    @Override
    public boolean remotePresent(ServerPlayer player) {
        Connection c = ForgeConnections.connection(player);
        // 假玩家（别的模组的、GameTest 的）连接没有 netty 通道，Forge 查通道会空指针
        if (c == null || ForgeConnections.channel(c) == null) {
            return false;
        }
        return remotePresent(c);
    }

    /** 连接另一端有没有本模组的频道；客户端查服务端也走这里。 */
    public static boolean remotePresent(Connection c) {
        if (c.isMemoryConnection()) {
            return true;
        }
        // 不用 CHANNEL.isRemotePresent：它还认 minecraft:register 频道表，而 Forge 客户端会把服务端发来的频道表
        // 连同自己的整表发回，没装本模组的客户端也会被认成装了。有握手数据时只认握手里对方自己报的频道。
        ConnectionData data = NetworkHooks.getConnectionData(c);
        if (data != null) {
            return data.getChannels().containsKey(CHANNEL_ID);
        }
        return CHANNEL.isRemotePresent(c);
    }

    @Override
    public boolean serverPresent() {
        return RemoteMod.present();
    }
}
