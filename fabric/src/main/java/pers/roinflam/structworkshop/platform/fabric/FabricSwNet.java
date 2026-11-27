package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.net.s2c.S2CHello;
import pers.roinflam.structworkshop.platform.PacketDef;
import pers.roinflam.structworkshop.platform.SwNet;

/**
 * 两个载荷 structworkshop:c2s / structworkshop:s2c，载荷体是「序号字节 + 包体」，和 NeoForge 1.21.1 逐字节相同。
 * Fabric 没有握手期的版本检查，协议号由客户端收到 S2CHello 时比对（{@link FabricSwNetClient}）。
 */
public final class FabricSwNet implements SwNet {
    public static final CustomPacketPayload.Type<Envelope> C2S = new CustomPacketPayload.Type<>(SwIds.id("c2s"));
    public static final CustomPacketPayload.Type<Envelope> S2C = new CustomPacketPayload.Type<>(SwIds.id("s2c"));
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final int MAX_INDEX = 256;
    private static final PacketDef<?>[] TO_SERVER = new PacketDef<?>[MAX_INDEX];
    private static final PacketDef<?>[] TO_CLIENT = new PacketDef<?>[MAX_INDEX];
    private static final Map<Class<?>, PacketDef<?>> BY_TYPE = new IdentityHashMap<>();
    private static int registered;

    /**
     * 线上的包对象；单人内存连接不编解码，处理体直接拿到这个对象。def 为 null 是不认识的序号（记过警告、整包丢掉），
     * badProtocol 不为 null 是协议号不一致的 S2CHello（只读了协议号）。
     */
    public record Envelope(Type<Envelope> type, @Nullable PacketDef<?> def, @Nullable Object msg,
                           @Nullable String badProtocol) implements CustomPacketPayload {
    }

    @Override
    public void register(List<PacketDef<?>> packets) {
        synchronized (FabricSwNet.class) {
            if (registered != 0) {
                throw new IllegalStateException("packets already registered");
            }
            for (PacketDef<?> def : packets) {
                // 序号就是线上的判别字节，必须和登记顺序一一对上
                if (def.id() != registered || def.id() >= MAX_INDEX) {
                    throw new IllegalStateException("packet index out of order: " + def.name() + " at " + registered);
                }
                (def.flow() == PacketDef.Flow.TO_SERVER ? TO_SERVER : TO_CLIENT)[def.id()] = def;
                BY_TYPE.put(def.type(), def);
                registered++;
            }
        }
        PayloadTypeRegistry.playC2S().register(C2S, codec(C2S, TO_SERVER));
        PayloadTypeRegistry.playS2C().register(S2C, codec(S2C, TO_CLIENT));
        // 载荷的处理体由 Fabric 排回主线程
        ServerPlayNetworking.registerGlobalReceiver(C2S, (env, ctx) -> {
            if (env.def() != null) {
                serve(env.def(), env.msg(), ctx.player());
            }
        });
        if (FabricEnvironment.isClient()) {
            FabricSwNetClient.register();
        }
    }

    private static StreamCodec<RegistryFriendlyByteBuf, Envelope> codec(CustomPacketPayload.Type<Envelope> type,
                                                                       PacketDef<?>[] table) {
        return StreamCodec.of((buf, env) -> {
            buf.writeByte(env.def().id());
            write(env.def(), env.msg(), buf);
        }, buf -> {
            int index = buf.readUnsignedByte();
            PacketDef<?> def = table[index];
            if (def == null) {
                LOGGER.warn("structworkshop: dropped packet with unknown index {} ({})", index, type.id());
                buf.skipBytes(buf.readableBytes());
                return new Envelope(type, null, null, null);
            }
            if (def.type() == S2CHello.class) {
                String theirs = peekProtocol(buf);
                if (!SwIds.PROTOCOL.equals(theirs)) {
                    // 别的版本后面的字段可能对不上，不往下解，剩下的字节丢掉免得原版报包长不对
                    buf.skipBytes(buf.readableBytes());
                    return new Envelope(type, def, null, theirs == null ? "?" : theirs);
                }
            }
            return new Envelope(type, def, def.reader().apply(buf), null);
        });
    }

    // 协议号是 S2CHello 的第一个字段
    @Nullable
    private static String peekProtocol(FriendlyByteBuf buf) {
        int at = buf.readerIndex();
        try {
            return buf.readUtf(S2CHello.MAX_PROTOCOL);
        } catch (RuntimeException e) {
            return null;
        } finally {
            buf.readerIndex(at);
        }
    }

    private static <T> void write(PacketDef<T> def, Object msg, FriendlyByteBuf buf) {
        def.writer().accept(def.type().cast(msg), buf);
    }

    private static <T> void serve(PacketDef<T> def, Object msg, ServerPlayer sender) {
        if (def.serverHandler() != null) {
            def.serverHandler().accept(def.type().cast(msg), sender);
        }
    }

    static Envelope wrap(Object packet, PacketDef.Flow flow) {
        PacketDef<?> def = BY_TYPE.get(packet.getClass());
        if (def == null || def.flow() != flow) {
            throw new IllegalArgumentException("not a registered " + flow + " packet: " + packet.getClass().getName());
        }
        return new Envelope(flow == PacketDef.Flow.TO_SERVER ? C2S : S2C, def, packet, null);
    }

    @Override
    public void toServer(Object packet) {
        FabricSwNetClient.send(wrap(packet, PacketDef.Flow.TO_SERVER));
    }

    @Override
    public void toPlayer(ServerPlayer player, Object packet) {
        if (remotePresent(player)) {
            ServerPlayNetworking.send(player, wrap(packet, PacketDef.Flow.TO_CLIENT));
        }
    }

    // 1.21.1 的包在各连接的管线里各自编码，做不到只编码一次；这里只共用一个包对象
    @Override
    public void toPlayers(Collection<ServerPlayer> players, Object packet) {
        if (players.isEmpty()) {
            return;
        }
        Packet<?> vanilla = ServerPlayNetworking.createS2CPacket(wrap(packet, PacketDef.Flow.TO_CLIENT));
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
        if (c == null || FabricConnections.channel(c) == null) {
            return false;
        }
        if (c.isMemoryConnection()) {
            return true;
        }
        return ServerPlayNetworking.canSend(player, S2C);
    }

    @Override
    public boolean serverPresent() {
        return FabricEnvironment.isClient() && FabricSwNetClient.serverPresent();
    }

    /** 客户端的频道登记里有没有我们收包的载荷。 */
    public static boolean announces(List<ResourceLocation> channels) {
        return channels.contains(S2C.id());
    }
}
