package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 开始传一个文件：模板、只有轮廓的简化模板、或联机导出的文件。parts 为 0 表示不再有分片（OUTLINE_ONLY）。由预览模块的 TemplateClient 接收。 */
public record S2CTransferBegin(int transferId, int reqId, String hash, TransferKind kind, String fileName,
                               int totalBytes, int parts, int sizeX, int sizeY, int sizeZ) {
    public static final int MAX_HASH = 16, MAX_FILE_NAME = 128;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(transferId);
        buf.writeVarInt(reqId);
        buf.writeUtf(hash, MAX_HASH);
        buf.writeEnum(kind);
        buf.writeUtf(fileName, MAX_FILE_NAME);
        buf.writeVarInt(totalBytes);
        buf.writeVarInt(parts);
        buf.writeVarInt(sizeX);
        buf.writeVarInt(sizeY);
        buf.writeVarInt(sizeZ);
    }

    public static S2CTransferBegin read(FriendlyByteBuf buf) {
        int transferId = buf.readVarInt();
        int reqId = buf.readVarInt();
        String hash = buf.readUtf(MAX_HASH);
        TransferKind kind = NetIo.readEnum(buf, TransferKind.class);
        String fileName = buf.readUtf(MAX_FILE_NAME);
        int totalBytes = buf.readVarInt();
        int parts = buf.readVarInt();
        int sx = buf.readVarInt();
        int sy = buf.readVarInt();
        return new S2CTransferBegin(transferId, reqId, hash, kind, fileName, totalBytes, parts, sx, sy,
                buf.readVarInt());
    }

    /**
     * 客户端收到：一律交给模板接收方（预览模块），不经 ClientRequests。
     * 传输的状态（后面的分片、中止）只有接收方知道；要是被发起请求的回调截走，接收方就收不到开头，
     * 后面的分片全对不上。联机导出时 reqId 是 C2SEntryAction 的，那个回调还要等自己的结果包，也不能被它占掉。
     * 发起方要知道「开始传了」，由接收方按 reqId 对上自己的请求。
     */
    public void handle() {
        SwClientServices.templates().onBegin(this);
    }
}
