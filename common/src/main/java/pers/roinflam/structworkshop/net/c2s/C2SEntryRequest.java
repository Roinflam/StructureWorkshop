package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

public record C2SEntryRequest(int reqId, String id) {
    public static final int MAX_ID = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
    }

    public static C2SEntryRequest read(FriendlyByteBuf buf) {
        return new C2SEntryRequest(buf.readVarInt(), buf.readUtf(MAX_ID));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
