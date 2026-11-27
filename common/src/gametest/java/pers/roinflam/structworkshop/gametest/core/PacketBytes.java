package pers.roinflam.structworkshop.gametest.core;

import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.net.SwPackets;
import pers.roinflam.structworkshop.platform.PacketDef;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * 线格式对照：{@link CoreCodecTests} 的样本逐个编码，和协议 4 那版导出的字节（packets-baseline.txt，
 * 每行「包名 字节数 SHA-256 [4 KB 以内的十六进制]」）逐行比；再经登记表的读写各走一遍，确认表里接的就是这些方法。
 * 字节对不上，旧客户端和新服务端之间就会解错包。样本或协议有意改动时，重导这份文件。
 * 1.21.1 这份是 1.21.1 自己导的：带文字的 S2C 包里文字组件从 JSON 字符串改成了 NBT 编码，和 1.20.1 本来就不互通，
 * 别的包逐字节和 1.20.1 那份一样。
 */
final class PacketBytes {
    private static final String BASELINE = "packets-baseline.txt";

    private PacketBytes() {
    }

    static void checkAgainstBaseline() throws IOException {
        List<String> samples = CoreCodecTests.packetSampleBytes();
        List<String> baseline = readBaseline();
        List<String> now = new ArrayList<>(samples.size());
        for (String line : samples) {
            now.add(describe(line));
        }
        for (int i = 0; i < Math.min(now.size(), baseline.size()); i++) {
            if (!now.get(i).equals(baseline.get(i))) {
                throw new GameTestAssertException("第 " + (i + 1) + " 个样本的字节和基准不同\n基准 "
                        + abbreviate(baseline.get(i)) + "\n现在 " + abbreviate(now.get(i)));
            }
        }
        if (now.size() != baseline.size()) {
            throw new GameTestAssertException("样本数 " + now.size() + "，基准 " + baseline.size());
        }

        Map<String, PacketDef<?>> byName = new HashMap<>();
        for (PacketDef<?> def : SwPackets.ALL) {
            byName.put(def.type().getSimpleName(), def);
        }
        for (String line : samples) {
            int sp = line.indexOf(' ');
            String name = line.substring(0, sp);
            PacketDef<?> def = byName.get(name);
            if (def == null) {
                throw new GameTestAssertException("登记表里没有 " + name);
            }
            byte[] bytes = HexFormat.of().parseHex(line.substring(sp + 1));
            byte[] again = viaTable(def, bytes);
            if (!Arrays.equals(bytes, again)) {
                throw new GameTestAssertException(name + "：经登记表读出再写回，字节变了");
            }
        }
    }

    private static <T> byte[] viaTable(PacketDef<T> def, byte[] bytes) {
        FriendlyByteBuf in = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        T packet = def.reader().apply(in);
        if (in.readableBytes() != 0) {
            throw new GameTestAssertException(def.type().getSimpleName() + "：经登记表读完还剩 " + in.readableBytes()
                    + " 字节");
        }
        if (SwPackets.of(packet) != def) {
            throw new GameTestAssertException(def.type().getSimpleName() + "：按包对象查到的不是这一行");
        }
        FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer());
        def.writer().accept(packet, out);
        byte[] result = new byte[out.readableBytes()];
        out.readBytes(result);
        out.release();
        return result;
    }

    // 和 Baselines 导出时的格式一致
    private static String describe(String sampleLine) {
        int sp = sampleLine.indexOf(' ');
        String hex = sampleLine.substring(sp + 1);
        byte[] bytes = HexFormat.of().parseHex(hex);
        String head;
        try {
            head = sampleLine.substring(0, sp) + " " + bytes.length + " "
                    + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        return bytes.length <= 4096 ? head + " " + hex : head;
    }

    private static List<String> readBaseline() throws IOException {
        InputStream in = PacketBytes.class.getResourceAsStream(BASELINE);
        if (in == null) {
            throw new GameTestAssertException("找不到 " + BASELINE);
        }
        List<String> out = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isEmpty()) {
                    out.add(line);
                }
            }
        }
        return out;
    }

    private static String abbreviate(String s) {
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }
}
