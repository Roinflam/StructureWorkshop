package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import io.netty.channel.Channel;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PacketDef;
import pers.roinflam.structworkshop.platform.SwNet;

/**
 * 频道 structworkshop:main 上的原始缓冲，帧是「序号字节 + 包体」，和 Forge 的 SimpleChannel 逐字节相同。
 * Fabric 没有握手期的版本检查，协议号由客户端收到 S2CHello 时比对（{@link FabricSwNetClient}）。
 */
public final class FabricSwNet implements SwNet {
    public static final ResourceLocation CHANNEL = SwIds.id("main");
    private static final Logger LOGGER = LogUtils.getLogger();

    private static PacketDef<?>[] byId = new PacketDef<?>[0];
    private static final Map<Class<?>, PacketDef<?>> BY_TYPE = new HashMap<>();

    @Override
    public void register(List<PacketDef<?>> packets) {
        synchronized (FabricSwNet.class) {
            if (byId.length != 0) {
                throw new IllegalStateException("packets already registered");
            }
            PacketDef<?>[] table = new PacketDef<?>[packets.size()];
            for (int i = 0; i < packets.size(); i++) {
                PacketDef<?> def = packets.get(i);
                // 序号就是线上的判别字节，必须和登记顺序一一对上
                if (def.id() != i) {
                    throw new IllegalStateException("packet index out of order: " + def.name() + " at " + i);
                }
                table[i] = def;
                BY_TYPE.put(def.type(), def);
            }
            byId = table;
        }
        ServerPlayNetworking.registerGlobalReceiver(CHANNEL, (server, player, handler, buf, sender) -> {
            PacketDef<?> def = lookup(buf.readUnsignedByte(), PacketDef.Flow.TO_SERVER);
            if (def == null) {
                return;
            }
            // 缓冲在回调返回后就被释放，先在网络线程上解出来，处理体再回主线程
            Object msg = def.reader().apply(buf);
            server.execute(() -> serve(def, msg, player));
        });
        if (FabricEnvironment.isClient()) {
            FabricSwNetClient.register();
        }
    }

    @Nullable
    static PacketDef<?> lookup(int id, PacketDef.Flow flow) {
        PacketDef<?>[] table = byId;
        if (id >= table.length || table[id].flow() != flow) {
            LOGGER.warn("structworkshop: dropped packet with unknown index {} ({})", id, flow);
            return null;
        }
        return table[id];
    }

    @SuppressWarnings("unchecked")
    private static <T> void serve(PacketDef<T> def, Object msg, ServerPlayer player) {
        if (def.serverHandler() != null) {
            def.serverHandler().accept((T) msg, player);
        }
    }

    @SuppressWarnings("unchecked")
    static <T> FriendlyByteBuf encode(Object packet) {
        PacketDef<T> def = (PacketDef<T>) BY_TYPE.get(packet.getClass());
        if (def == null) {
            throw new IllegalArgumentException("unregistered packet " + packet.getClass().getName());
        }
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeByte(def.id());
        def.writer().accept((T) packet, buf);
        return buf;
    }

    static PacketDef<?>[] table() {
        return byId;
    }

    @Override
    public void toServer(Object packet) {
        FabricSwNetClient.send(encode(packet));
    }

    @Override
    public void toPlayer(ServerPlayer player, Object packet) {
        if (!remotePresent(player)) {
            return;
        }
        ServerPlayNetworking.send(player, CHANNEL, encode(packet));
    }

    @Override
    public void toPlayers(Collection<ServerPlayer> players, Object packet) {
        if (players.isEmpty()) {
            return;
        }
        // 原版的自定义载荷包写出时复制缓冲，同一个包对象可以发给多个人
        Packet<?> vanilla = ServerPlayNetworking.createS2CPacket(CHANNEL, encode(packet));
        for (ServerPlayer p : players) {
            if (remotePresent(p)) {
                p.connection.send(vanilla);
            }
        }
    }

    @Override
    public boolean remotePresent(ServerPlayer player) {
        Connection c = FabricConnections.connection(player);
        // 假玩家（别的模组的、GameTest 的）连接没有 netty 通道，Fabric 的频道表也查不到它
        if (c == null) {
            return false;
        }
        Channel ch = FabricConnections.channel(c);
        if (ch == null) {
            return false;
        }
        if (c.isMemoryConnection()) {
            return true;
        }
        return ServerPlayNetworking.canSend(player, CHANNEL);
    }

    @Override
    public boolean serverPresent() {
        return FabricEnvironment.isClient() && FabricSwNetClient.serverPresent();
    }

    /** 频道登记包里有没有我们的频道。 */
    public static boolean announces(List<ResourceLocation> channels) {
        return channels.contains(CHANNEL);
    }
}
