package pers.roinflam.structworkshop.platform;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/**
 * 登记表的一行。id 就是线上的包序号（一个字节），顺序和字节都不能变。
 * 处理体由平台保证跑在主线程；TO_SERVER 的包只有 serverHandler，TO_CLIENT 的只有 clientHandler，另一个为 null。
 */
public record PacketDef<T>(int id, String name, Class<T> type, Flow flow,
                           BiConsumer<T, FriendlyByteBuf> writer, Function<FriendlyByteBuf, T> reader,
                           @Nullable BiConsumer<T, ServerPlayer> serverHandler, @Nullable Consumer<T> clientHandler) {
    public enum Flow {
        TO_SERVER,
        TO_CLIENT
    }
}
