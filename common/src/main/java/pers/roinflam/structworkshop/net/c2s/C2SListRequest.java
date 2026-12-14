package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

public record C2SListRequest(int reqId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
    }

    public static C2SListRequest read(FriendlyByteBuf buf) {
        return new C2SListRequest(buf.readVarInt());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
