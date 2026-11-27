package pers.roinflam.structworkshop.platform.neoforge;

import io.netty.handler.codec.DecoderException;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import pers.roinflam.structworkshop.client.RemoteMod;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PacketDef;
import pers.roinflam.structworkshop.platform.SwNet;

/**
 * 两个载荷 structworkshop:c2s / structworkshop:s2c，载荷体是「序号字节 + 包体」，和 1.20.1 的 SimpleChannel 帧一样。
 * 一个方向一个 id：同一个 id 登记两个方向时 NeoForge 和 Fabric 处理得不一样，没验过。
 */
public final class NeoForgeSwNet implements SwNet {
    public static final CustomPacketPayload.Type<Envelope> C2S = new CustomPacketPayload.Type<>(SwIds.id("c2s"));
    public static final CustomPacketPayload.Type<Envelope> S2C = new CustomPacketPayload.Type<>(SwIds.id("s2c"));

    private static final int MAX_INDEX = 256;
    private static final PacketDef<?>[] TO_SERVER = new PacketDef<?>[MAX_INDEX];
    private static final PacketDef<?>[] TO_CLIENT = new PacketDef<?>[MAX_INDEX];
    private static final Map<Class<?>, PacketDef<?>> BY_TYPE = new IdentityHashMap<>();

    private static int registered;

    /** 线上的包对象。单人内存连接不编解码，处理体直接拿到这个对象。 */
    public record Envelope(PacketDef<?> def, Object msg) implements CustomPacketPayload {
        @Override
        public Type<Envelope> type() {
            return def.flow() == PacketDef.Flow.TO_SERVER ? C2S : S2C;
        }
    }

    @Override
    public void register(List<PacketDef<?>> packets) {
        synchronized (NeoForgeSwNet.class) {
            if (registered != 0) {
                throw new IllegalStateException("packets already registered");
            }
            for (PacketDef<?> def : packets) {
                // 序号就是线上的判别字节，必须和表里的顺序一一对上
                if (def.id() != registered || def.id() >= MAX_INDEX) {
                    throw new IllegalStateException("packet index out of order: " + def.name() + " at " + registered);
                }
                (def.flow() == PacketDef.Flow.TO_SERVER ? TO_SERVER : TO_CLIENT)[def.id()] = def;
                BY_TYPE.put(def.type(), def);
                registered++;
            }
        }
        modBus().addListener(RegisterPayloadHandlersEvent.class, NeoForgeSwNet::onRegisterPayloads);
    }

    // SwNetwork.register() 在模组构造器里调，这时活动容器就是本模组；取不到再按 id 找
    private static IEventBus modBus() {
        ModContainer active = ModLoadingContext.get().getActiveContainer();
        if (active != null && SwIds.MODID.equals(active.getModId()) && active.getEventBus() != null) {
            return active.getEventBus();
        }
        return ModList.get().getModContainerById(SwIds.MODID)
                .map(ModContainer::getEventBus)
                .orElseThrow(() -> new IllegalStateException("mod event bus not available"));
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // optional：没装本模组的一端照样能进（D.5）；双方都装了而版本串不同时 NeoForge 照样拒连
        PayloadRegistrar registrar = event.registrar(SwIds.PROTOCOL).optional();
        registrar.playToServer(C2S, codec(TO_SERVER), (env, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sender) {
                serve(env.def(), env.msg(), sender);
            }
        });
        registrar.playToClient(S2C, codec(TO_CLIENT), (env, ctx) -> receive(env.def(), env.msg()));
    }

    private static StreamCodec<RegistryFriendlyByteBuf, Envelope> codec(PacketDef<?>[] table) {
        return StreamCodec.of((buf, env) -> {
            buf.writeByte(env.def().id());
            write(env.def(), env.msg(), buf);
        }, buf -> {
            int index = buf.readUnsignedByte();
            PacketDef<?> def = table[index];
            if (def == null) {
                throw new DecoderException("unknown structworkshop packet index " + index);
            }
            return new Envelope(def, def.reader().apply(buf));
        });
    }

    private static <T> void write(PacketDef<T> def, Object msg, FriendlyByteBuf buf) {
        def.writer().accept(def.type().cast(msg), buf);
    }

    private static <T> void serve(PacketDef<T> def, Object msg, ServerPlayer sender) {
        if (def.serverHandler() != null) {
            def.serverHandler().accept(def.type().cast(msg), sender);
        }
    }

    private static <T> void receive(PacketDef<T> def, Object msg) {
        if (def.clientHandler() != null) {
            def.clientHandler().accept(def.type().cast(msg));
        }
    }

    private static Envelope wrap(Object packet, PacketDef.Flow flow) {
        PacketDef<?> def = BY_TYPE.get(packet.getClass());
        if (def == null || def.flow() != flow) {
            throw new IllegalArgumentException("not a registered " + flow + " packet: " + packet.getClass().getName());
        }
        return new Envelope(def, packet);
    }

    @Override
    public void toServer(Object packet) {
        Client.send(wrap(packet, PacketDef.Flow.TO_SERVER));
    }

    @Override
    public void toPlayer(ServerPlayer player, Object packet) {
        if (remotePresent(player)) {
            player.connection.send(wrap(packet, PacketDef.Flow.TO_CLIENT));
        }
    }

    // 1.21.1 的包在各连接的管线里各自编码，做不到只编码一次；这里只共用一个包对象
    @Override
    public void toPlayers(Collection<ServerPlayer> players, Object packet) {
        if (players.isEmpty()) {
            return;
        }
        Packet<?> vanilla = new ClientboundCustomPayloadPacket(wrap(packet, PacketDef.Flow.TO_CLIENT));
        for (ServerPlayer p : players) {
            if (remotePresent(p)) {
                p.connection.send(vanilla);
            }
        }
    }

    @Override
    public boolean remotePresent(ServerPlayer player) {
        Connection c = NeoForgeConnections.connection(player);
        // 假玩家（别的模组的、GameTest 的）连接没有 netty 通道
        if (c == null || NeoForgeConnections.channel(c) == null) {
            return false;
        }
        return remotePresent(c);
    }

    /**
     * 连接另一端有没有本模组的载荷；客户端查服务端也走这里。协商在配置阶段就做完了，进游戏阶段时查是准的。
     * 对方没有这个载荷时 NeoForge 发包会直接抛异常，所以发之前必须先查。
     */
    public static boolean remotePresent(Connection c) {
        if (c.isMemoryConnection()) {
            return true;
        }
        return NetworkRegistry.hasChannel(c, ConnectionProtocol.PLAY, C2S.id())
                && NetworkRegistry.hasChannel(c, ConnectionProtocol.PLAY, S2C.id());
    }

    @Override
    public boolean serverPresent() {
        return RemoteMod.present();
    }

    // 引用了客户端类，单独放一个类，专用服加载 NeoForgeSwNet 时不会碰到它
    private static final class Client {
        static void send(Envelope env) {
            ClientPacketListener listener = Minecraft.getInstance().getConnection();
            if (listener != null && remotePresent(listener.getConnection())) {
                listener.send(env);
            }
        }
    }
}
