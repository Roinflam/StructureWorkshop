package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 开始上传：超过单包上限的补丁，或联机导入的模板文件。之后用 C2SUploadPart 按序号发分片。 */
public record C2SUploadBegin(int reqId, int uploadId, UploadKind kind, String fileName, int totalBytes,
                             String sha1) {
    public static final int MAX_FILE_NAME = 128, MAX_SHA1 = 40;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeVarInt(uploadId);
        buf.writeEnum(kind);
        buf.writeUtf(fileName, MAX_FILE_NAME);
        buf.writeVarInt(totalBytes);
        buf.writeUtf(sha1, MAX_SHA1);
    }

    public static C2SUploadBegin read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        int uploadId = buf.readVarInt();
        UploadKind kind = NetIo.readEnum(buf, UploadKind.class);
        String fileName = buf.readUtf(MAX_FILE_NAME);
        int totalBytes = buf.readVarInt();
        return new C2SUploadBegin(reqId, uploadId, kind, fileName, totalBytes, buf.readUtf(MAX_SHA1));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
