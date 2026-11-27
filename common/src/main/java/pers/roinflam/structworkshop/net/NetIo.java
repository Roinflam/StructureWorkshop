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

/**
 * 网络包编解码用的小工具：按 UTF-8 字节数限长的字符串、带检查的枚举和字节数组。
 * 单独成类、不碰通道，所以编解码可以不启动 Forge 就单独测；{@link SwNetwork} 对外暴露的两个字符串方法转到这里。
 */
public final class NetIo {
    private NetIo() {
    }

    /**
     * 按 UTF-8 字节数限长的字符串：先写字节数（varint）再写内容。
     * 原版的 writeUtf(s, n) 里 n 是字符数，一个中文三个字节，30000 个字符能编出 9 万字节，
     * 客户端照发、专用服一解码就断开连接（单人内存通道不重新解码，测不出来）；所以客户端可能发长文本的地方都走这里。
     * 超了写端抛 EncoderException。
     */
    public static void writeUtfBytes(FriendlyByteBuf buf, String s, int maxBytes) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > maxBytes) {
            throw new EncoderException("string too big (" + bytes.length + " bytes encoded, max " + maxBytes + ")");
        }
        buf.writeVarInt(bytes.length);
        buf.writeBytes(bytes);
    }

    /** 读 {@link #writeUtfBytes} 写的字符串；声明的字节数超过上限或比剩下的数据还多，抛 DecoderException。 */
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

    /** 写可空的按字节限长字符串。 */
    public static void writeNullableUtfBytes(FriendlyByteBuf buf, String s, int maxBytes) {
        buf.writeNullable(s, (b, v) -> writeUtfBytes(b, v, maxBytes));
    }

    public static String readNullableUtfBytes(FriendlyByteBuf buf, int maxBytes) {
        return buf.readNullable(b -> readUtfBytes(b, maxBytes));
    }

    /** 列表超过 max 条时只取前 max 条（校验问题这类「多了截掉也没关系」的列表写出前用）。 */
    public static <T> List<T> capped(List<T> list, int max) {
        return list.size() > max ? list.subList(0, max) : list;
    }

    /**
     * 读枚举，序号越界抛 DecoderException。原版的 readEnum 越界会抛数组越界异常，
     * 在网络线程里不好收拾，包里的枚举字段统一走这个（实现在 {@link Wire#readEnum}，data 包的复合字段也用它）。
     */
    public static <E extends Enum<E>> E readEnum(FriendlyByteBuf buf, Class<E> type) {
        return Wire.readEnum(buf, type);
    }

    /**
     * 每一项按 UTF-8 字节数限长的字符串列表。结构 ID、回收站键这类只含 ASCII 的列表用它：
     * 字节数和字符数相同，正常客户端不受影响；而按字符数限长时，256 项填满中文会编出七万多字节，
     * 超过客户端发包的 32767 字节上限。
     */
    public static void writeUtfBytesList(FriendlyByteBuf buf, List<String> list, int maxItems, int maxBytes) {
        Wire.writeList(buf, list, maxItems, (b, s) -> writeUtfBytes(b, s, maxBytes));
    }

    public static List<String> readUtfBytesList(FriendlyByteBuf buf, int maxItems, int maxBytes) {
        return Wire.readList(buf, maxItems, b -> readUtfBytes(b, maxBytes));
    }

    /** 读限长的字节数组：声明的长度为负、超过上限或比剩下的数据还多，都抛 DecoderException。 */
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

    // 文字的线格式随游戏版本变（1.20.1 是 JSON 字符串，1.21.1 是 NBT），包里一律经这里写。
    // 游戏阶段的缓冲都带注册表；不带的（测试里直接 new 的）走不带注册表的编解码，翻译键和字面量编出来的字节一样。
    // 只有服务端发的包带文字，所以用不限大小的 TRUSTED 版，和原版的聊天包一样。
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

    /** 写限长的字节数组，超了抛 EncoderException。 */
    public static void writeBytes(FriendlyByteBuf buf, byte[] data, int max) {
        if (data.length > max) {
            throw new EncoderException("byte array too big (" + data.length + " > " + max + ")");
        }
        buf.writeByteArray(data);
    }
}
