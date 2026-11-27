package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.net.s2c.S2CHello;
import pers.roinflam.structworkshop.platform.PacketDef;

/** {@link FabricSwNet} 的客户端一半；只在客户端加载（专用服上没有这些客户端类）。 */
final class FabricSwNetClient {
    private static final Logger LOGGER = LogUtils.getLogger();

    // 收到协议号一致的 S2CHello 才算服务端装了同一版；换连接时清掉
    private static volatile boolean helloOk;

    private FabricSwNetClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(FabricSwNet.CHANNEL, (client, handler, buf, sender) -> {
            PacketDef<?> def = FabricSwNet.lookup(buf.readUnsignedByte(), PacketDef.Flow.TO_CLIENT);
            if (def == null) {
                return;
            }
            if (def.type() == S2CHello.class) {
                String theirs = peekProtocol(buf);
                if (!SwIds.PROTOCOL.equals(theirs)) {
                    LOGGER.warn("structworkshop: server protocol {} differs from ours {}, disconnecting", theirs,
                            SwIds.PROTOCOL);
                    Component reason = Component.translatable("structworkshop.net.protocol_mismatch",
                            theirs == null ? "?" : theirs, SwIds.PROTOCOL);
                    client.execute(() -> handler.getConnection().disconnect(reason));
                    return;
                }
            }
            Object msg = def.reader().apply(buf);
            client.execute(() -> {
                if (def.type() == S2CHello.class) {
                    helloOk = true;
                }
                serve(def, msg);
            });
        });
        ClientPlayConnectionEvents.INIT.register((handler, client) -> helloOk = false);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> helloOk = false);
    }

    // 协议号是 S2CHello 的第一个字段；别的版本后面的字段可能对不上，只读这一个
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

    @SuppressWarnings("unchecked")
    private static <T> void serve(PacketDef<T> def, Object msg) {
        if (def.clientHandler() != null) {
            def.clientHandler().accept((T) msg);
        }
    }

    static void send(FriendlyByteBuf buf) {
        ClientPlayNetworking.send(FabricSwNet.CHANNEL, buf);
    }

    static boolean serverPresent() {
        return helloOk && ClientPlayNetworking.canSend(FabricSwNet.CHANNEL);
    }
}
