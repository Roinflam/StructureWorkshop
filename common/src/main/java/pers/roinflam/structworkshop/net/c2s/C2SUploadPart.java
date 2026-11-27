package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.net.NetIo;

/** 上传分片；序号从 0 连续递增，总量不能超过 C2SUploadBegin 声明的字节数。 */
public record C2SUploadPart(int uploadId, int index, byte[] data) {
    /** 一片最多 30000 字节，整包才压得进 32767。 */
    public static final int MAX_DATA = 30000;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(uploadId);
        buf.writeVarInt(index);
        NetIo.writeBytes(buf, data, MAX_DATA);
    }

    public static C2SUploadPart read(FriendlyByteBuf buf) {
        int uploadId = buf.readVarInt();
        int index = buf.readVarInt();
        return new C2SUploadPart(uploadId, index, NetIo.readBytes(buf, MAX_DATA));
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
