package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.net.NetIo;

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

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
