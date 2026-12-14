package pers.roinflam.structworkshop.data;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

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
