package pers.roinflam.structworkshop.net.c2s;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.net.NetIo;

/**
 * 批量条：对多个结构应用同一份补丁（改稀有度、加标签）。
 * ids 每项按 UTF-8 字节数限长（结构 ID 只含 ASCII），256 项填满加上 8000 字节的补丁仍在 32767 字节以内。
 */
public record C2SBatchEdit(int reqId, List<String> ids, String changesJson) {
    public static final int MAX_IDS = 256, MAX_ID_BYTES = 64, MAX_JSON_BYTES = 8000;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        NetIo.writeUtfBytesList(buf, ids, MAX_IDS, MAX_ID_BYTES);
        NetIo.writeUtfBytes(buf, changesJson, MAX_JSON_BYTES);
    }

    public static C2SBatchEdit read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        List<String> ids = NetIo.readUtfBytesList(buf, MAX_IDS, MAX_ID_BYTES);
        return new C2SBatchEdit(reqId, ids, NetIo.readUtfBytes(buf, MAX_JSON_BYTES));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
