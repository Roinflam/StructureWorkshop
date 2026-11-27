package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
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
        // 处理体由 Fabric 排回客户端主线程
        ClientPlayNetworking.registerGlobalReceiver(FabricSwNet.S2C, (env, ctx) -> {
            PacketDef<?> def = env.def();
            if (def == null) {
                return;
            }
            if (env.badProtocol() != null) {
                LOGGER.warn("structworkshop: server protocol {} differs from ours {}, disconnecting", env.badProtocol(),
                        SwIds.PROTOCOL);
                ctx.responseSender().disconnect(Component.translatable("structworkshop.net.protocol_mismatch",
                        env.badProtocol(), SwIds.PROTOCOL));
                return;
            }
            if (def.type() == S2CHello.class) {
                helloOk = true;
            }
            serve(def, env.msg());
        });
        ClientPlayConnectionEvents.INIT.register((handler, client) -> helloOk = false);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> helloOk = false);
    }

    private static <T> void serve(PacketDef<T> def, Object msg) {
        if (def.clientHandler() != null) {
            def.clientHandler().accept(def.type().cast(msg));
        }
    }

    static void send(FabricSwNet.Envelope env) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener != null && (listener.getConnection().isMemoryConnection()
                || ClientPlayNetworking.canSend(FabricSwNet.C2S))) {
            ClientPlayNetworking.send(env);
        }
    }

    static boolean serverPresent() {
        return helloOk && ClientPlayNetworking.canSend(FabricSwNet.C2S);
    }
}
