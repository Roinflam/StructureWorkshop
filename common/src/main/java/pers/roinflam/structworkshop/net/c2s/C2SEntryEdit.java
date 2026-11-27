package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.net.NetIo;

/** 应用对一个结构的修改。changesJson 是路径到值的 JSON 补丁；太大时先分片上传，uploadId 不为 0 就取已传完的那份。 */
public record C2SEntryEdit(int reqId, String id, int baseRevision, boolean force, String changesJson,
                           int uploadId) {
    public static final int MAX_ID = 64;
    public static final int MAX_JSON_BYTES = 30000;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
        buf.writeVarInt(baseRevision);
        buf.writeBoolean(force);
        NetIo.writeUtfBytes(buf, changesJson, MAX_JSON_BYTES);
        buf.writeVarInt(uploadId);
    }

    public static C2SEntryEdit read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        String id = buf.readUtf(MAX_ID);
        int baseRevision = buf.readVarInt();
        boolean force = buf.readBoolean();
        String json = NetIo.readUtfBytes(buf, MAX_JSON_BYTES);
        return new C2SEntryEdit(reqId, id, baseRevision, force, json, buf.readVarInt());
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
