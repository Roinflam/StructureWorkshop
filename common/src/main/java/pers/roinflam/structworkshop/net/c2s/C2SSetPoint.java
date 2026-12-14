package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PickMode;
import pers.roinflam.structworkshop.net.NetIo;

public record C2SSetPoint(int which, BlockPos pos, PickMode mode) {
    public void write(FriendlyByteBuf buf) {
        buf.writeByte(which);
        buf.writeBlockPos(pos);
        buf.writeEnum(mode);
    }

    public static C2SSetPoint read(FriendlyByteBuf buf) {
        int which = buf.readByte();
        BlockPos pos = buf.readBlockPos();
        return new C2SSetPoint(which, pos, NetIo.readEnum(buf, PickMode.class));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
