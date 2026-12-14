package pers.roinflam.structworkshop.net;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import pers.roinflam.structworkshop.data.Wire;

// 不碰通道，编解码可以脱离游戏单测。
public final class NetIo {
    private NetIo() {
    }

    // 原版 writeUtf(s, n) 的 n 是字符数，一个中文三字节，30000 个字符能编出 9 万字节，专用服解码时直接断开连接（单人内存通道不重新解码，测不出来）。
    // client 可能发长文本的地方都走这里。
    public static void writeUtfBytes(FriendlyByteBuf buf, String s, int maxBytes) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > maxBytes) {
            throw new EncoderException("string too big (" + bytes.length + " bytes encoded, max " + maxBytes + ")");
        }
        buf.writeVarInt(bytes.length);
        buf.writeBytes(bytes);
    }

    public static String readUtfBytes(FriendlyByteBuf buf, int maxBytes) {
        int len = buf.readVarInt();
        if (len < 0 || len > maxBytes) {
            throw new DecoderException("string too big (" + len + " bytes declared, max " + maxBytes + ")");
        }
        if (len > buf.readableBytes()) {
            throw new DecoderException("string truncated (" + len + " bytes declared, " + buf.readableBytes()
                    + " left)");
        }
        byte[] bytes = new byte[len];
        buf.readBytes(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static void writeNullableUtfBytes(FriendlyByteBuf buf, String s, int maxBytes) {
        buf.writeNullable(s, (b, v) -> writeUtfBytes(b, v, maxBytes));
    }

    public static String readNullableUtfBytes(FriendlyByteBuf buf, int maxBytes) {
        return buf.readNullable(b -> readUtfBytes(b, maxBytes));
    }

    public static <T> List<T> capped(List<T> list, int max) {
        return list.size() > max ? list.subList(0, max) : list;
    }

    // 原版 readEnum 越界抛数组越界异常，网络线程里不好收拾，包里的枚举字段统一走这个。
    public static <E extends Enum<E>> E readEnum(FriendlyByteBuf buf, Class<E> type) {
        return Wire.readEnum(buf, type);
    }

    // 只含 ASCII 的列表用它，字节数等于字符数；按字符数限长的话，256 项中文能编出七万多字节，超过客户端发包的 32767 字节上限。
    public static void writeUtfBytesList(FriendlyByteBuf buf, List<String> list, int maxItems, int maxBytes) {
        Wire.writeList(buf, list, maxItems, (b, s) -> writeUtfBytes(b, s, maxBytes));
    }

    public static List<String> readUtfBytesList(FriendlyByteBuf buf, int maxItems, int maxBytes) {
        return Wire.readList(buf, maxItems, b -> readUtfBytes(b, maxBytes));
    }

    public static byte[] readBytes(FriendlyByteBuf buf, int max) {
        int len = buf.readVarInt();
        if (len < 0 || len > max) {
            throw new DecoderException("byte array too big (" + len + " declared, max " + max + ")");
        }
        if (len > buf.readableBytes()) {
            throw new DecoderException("byte array truncated (" + len + " declared, " + buf.readableBytes()
                    + " left)");
        }
        byte[] out = new byte[len];
        buf.readBytes(out);
        return out;
    }

    // 文字的线格式随游戏版本变（1.21.1 是 NBT），包里一律经这里写。
    // 测试里直接 new 的缓冲不带注册表，走无注册表的编解码；只有服务端发的包带文字，用不限大小的 TRUSTED 版，同原版聊天包。
    public static void writeComponent(FriendlyByteBuf buf, Component c) {
        if (buf instanceof RegistryFriendlyByteBuf rbuf) {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(rbuf, c);
        } else {
            ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.encode(buf, c);
        }
    }

    public static Component readComponent(FriendlyByteBuf buf) {
        if (buf instanceof RegistryFriendlyByteBuf rbuf) {
            return ComponentSerialization.TRUSTED_STREAM_CODEC.decode(rbuf);
        }
        return ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.decode(buf);
    }

    public static void writeBytes(FriendlyByteBuf buf, byte[] data, int max) {
        if (data.length > max) {
            throw new EncoderException("byte array too big (" + data.length + " > " + max + ")");
        }
        buf.writeByteArray(data);
    }
}
