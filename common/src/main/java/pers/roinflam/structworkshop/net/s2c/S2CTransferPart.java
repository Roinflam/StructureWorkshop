package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.net.NetIo;

/** 传输的一个分片，每片最多 131072 字节。 */
public record S2CTransferPart(int transferId, int index, byte[] data) {
    public static final int MAX_DATA = 131072;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(transferId);
        buf.writeVarInt(index);
        NetIo.writeBytes(buf, data, MAX_DATA);
    }

    public static S2CTransferPart read(FriendlyByteBuf buf) {
        int transferId = buf.readVarInt();
        int index = buf.readVarInt();
        return new S2CTransferPart(transferId, index, NetIo.readBytes(buf, MAX_DATA));
    }

    /** 客户端收到：直接交给接收接口。 */
    public void handle() {
        SwClientServices.templates().onPart(this);
    }
}
