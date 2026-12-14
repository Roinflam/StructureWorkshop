package pers.roinflam.structworkshop.net.c2s;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.net.NetIo;

// ids 每项按字节数限长（结构 ID 和回收站键只含 ASCII），256 项填满也不会超过客户端发包的 32767 字节上限。
public record C2SEntryAction(int reqId, EntryAction action, List<String> ids, String arg) {
    public static final int MAX_IDS = 256, MAX_ID_BYTES = 96, MAX_ARG_BYTES = 1024;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(action);
        NetIo.writeUtfBytesList(buf, ids, MAX_IDS, MAX_ID_BYTES);
        NetIo.writeUtfBytes(buf, arg, MAX_ARG_BYTES);
    }

    public static C2SEntryAction read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        EntryAction action = NetIo.readEnum(buf, EntryAction.class);
        List<String> ids = NetIo.readUtfBytesList(buf, MAX_IDS, MAX_ID_BYTES);
        return new C2SEntryAction(reqId, action, ids, NetIo.readUtfBytes(buf, MAX_ARG_BYTES));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
