package pers.roinflam.structworkshop.net;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PacketDef;
import pers.roinflam.structworkshop.platform.SwNet;

/**
 * 各处发包、查对端装没装的入口，实现在平台的 {@link SwNet}；包和序号在 {@link SwPackets}。
 * 包的 handle 只做委托、不引用 net.minecraft.client.*，专用服加载这些类也没事。
 */
public final class SwNetwork {
    public static final String PROTOCOL = SwIds.PROTOCOL;

    public static final int PACKET_COUNT = 60;

    private static boolean registered;

    private SwNetwork() {
    }

    /** 模组构造时调；Forge 要求频道在握手之前建好。重复调用只生效一次。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        if (SwPackets.ALL.size() != PACKET_COUNT) {
            throw new IllegalStateException("packet count " + SwPackets.ALL.size() + " != " + PACKET_COUNT);
        }
        SwNet.get().register(SwPackets.ALL);
    }

    /** 全部包类，按序号排列（测试核对「样本覆盖了所有包」用）。 */
    public static List<Class<?>> registeredPackets() {
        List<Class<?>> out = new ArrayList<>(SwPackets.ALL.size());
        for (PacketDef<?> def : SwPackets.ALL) {
            out.add(def.type());
        }
        return Collections.unmodifiableList(out);
    }

    /** 客户端 → 服务端。 */
    public static void toServer(Object message) {
        SwNet.get().toServer(message);
    }

    /**
     * 对方装没装本模组。没装的照样发也不会断线，但对方每收一个包记一行警告，所以发送入口先查这个。
     * 单人和局域网房主是内存连接，恒为真；没有连接的假玩家为假。
     */
    public static boolean remotePresent(ServerPlayer player) {
        return SwNet.get().remotePresent(player);
    }

    /** 服务端 → 单个玩家；对方没装就不发。 */
    public static void toPlayer(ServerPlayer player, Object message) {
        SwNet.get().toPlayer(player, message);
    }

    /** 服务端 → 一批玩家，发给其中装了本模组的人；能只编码一次的平台只编码一次。 */
    public static void toPlayers(Collection<ServerPlayer> players, Object message) {
        SwNet.get().toPlayers(players, message);
    }

    /**
     * 按 UTF-8 字节数限长地写字符串：先写字节数（varint）再写内容，超了抛 EncoderException。
     * 原版 writeUtf(s, n) 的 n 是字符数，客户端发长文本时用它会超出 32767 字节的包上限，见 {@link NetIo}。
     */
    public static void writeUtfBytes(FriendlyByteBuf buf, String s, int maxBytes) {
        NetIo.writeUtfBytes(buf, s, maxBytes);
    }

    /** 读 {@link #writeUtfBytes} 写的字符串；声明的字节数超过上限抛 DecoderException。 */
    public static String readUtfBytes(FriendlyByteBuf buf, int maxBytes) {
        return NetIo.readUtfBytes(buf, maxBytes);
    }
}
