package pers.roinflam.structworkshop.data;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** 定位结果的一个点；verified 为真表示已经生成出来，假表示按规则预测的。 */
public record LocateHit(BlockPos pos, int distance, boolean verified) {
    public void write(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeVarInt(distance);
        buf.writeBoolean(verified);
    }

    public static LocateHit read(FriendlyByteBuf buf) {
        return new LocateHit(buf.readBlockPos(), buf.readVarInt(), buf.readBoolean());
    }
}
