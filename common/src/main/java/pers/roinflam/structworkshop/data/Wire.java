package pers.roinflam.structworkshop.data;

import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 网络编码的小工具：带长度上限的列表、包围盒。
 * 上限在写端和读端都查，超了写端抛 EncoderException、读端抛 DecoderException，不会悄悄截断。
 */
public final class Wire {
    private Wire() {
    }

    // 1.21.1 原版删了 FriendlyByteBuf.Writer / Reader，换成自己的；签名和原来一样，调用处传的 lambda、方法引用不用动
    @FunctionalInterface
    public interface Writer<T> {
        void write(FriendlyByteBuf buf, T value);
    }

    @FunctionalInterface
    public interface Reader<T> {
        T read(FriendlyByteBuf buf);
    }

    public static <T> void writeList(FriendlyByteBuf buf, List<T> list, int max, Writer<T> writer) {
        if (list.size() > max) {
            throw new EncoderException("list too long: " + list.size() + " > " + max);
        }
        buf.writeVarInt(list.size());
        for (T t : list) {
            writer.write(buf, t);
        }
    }

    public static <T> List<T> readList(FriendlyByteBuf buf, int max, Reader<T> reader) {
        int n = buf.readVarInt();
        if (n < 0 || n > max) {
            throw new DecoderException("list too long: " + n + " > " + max);
        }
        List<T> out = new ArrayList<>(Math.min(n, 1024));
        for (int i = 0; i < n; i++) {
            out.add(reader.read(buf));
        }
        return List.copyOf(out);
    }

    public static void writeUtfList(FriendlyByteBuf buf, List<String> list, int maxItems, int maxChars) {
        writeList(buf, list, maxItems, (b, s) -> b.writeUtf(s, maxChars));
    }

    public static List<String> readUtfList(FriendlyByteBuf buf, int maxItems, int maxChars) {
        return readList(buf, maxItems, b -> b.readUtf(maxChars));
    }

    public static <K, V> void writeMap(FriendlyByteBuf buf, Map<K, V> map, int max, Writer<K> kw,
                                       Writer<V> vw) {
        if (map.size() > max) {
            throw new EncoderException("map too large: " + map.size() + " > " + max);
        }
        buf.writeVarInt(map.size());
        for (Map.Entry<K, V> e : map.entrySet()) {
            kw.write(buf, e.getKey());
            vw.write(buf, e.getValue());
        }
    }

    public static void writeBox(FriendlyByteBuf buf, BoundingBox box) {
        buf.writeVarInt(box.minX());
        buf.writeVarInt(box.minY());
        buf.writeVarInt(box.minZ());
        buf.writeVarInt(box.maxX());
        buf.writeVarInt(box.maxY());
        buf.writeVarInt(box.maxZ());
    }

    /**
     * 读枚举，序号越界抛 DecoderException。原版 readEnum 越界抛的是数组越界异常，
     * 和别的解码错误不是一类，读端统一走这里。写端照用原版 writeEnum。
     */
    public static <E extends Enum<E>> E readEnum(FriendlyByteBuf buf, Class<E> type) {
        int i = buf.readVarInt();
        E[] all = type.getEnumConstants();
        if (i < 0 || i >= all.length) {
            throw new DecoderException("bad " + type.getSimpleName() + " ordinal " + i);
        }
        return all[i];
    }

    /** 截到 max 个字符，给服务端发出去的显示用字符串（文件名、缺失方块原名）兜底，免得写端抛异常。 */
    public static String clip(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    public static int clampInt(long v) {
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, v));
    }

    public static BoundingBox readBox(FriendlyByteBuf buf) {
        int a = buf.readVarInt(), b = buf.readVarInt(), c = buf.readVarInt();
        int d = buf.readVarInt(), e = buf.readVarInt(), f = buf.readVarInt();
        return new BoundingBox(a, b, c, d, e, f);
    }
}
