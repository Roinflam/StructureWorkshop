package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.net.NetIo;

public record C2SLookup(int reqId, LookupKind kind) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(kind);
    }

    public static C2SLookup read(FriendlyByteBuf buf) {
        return new C2SLookup(buf.readVarInt(), NetIo.readEnum(buf, LookupKind.class));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
