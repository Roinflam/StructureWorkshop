package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/** 要游戏内结构的列表，回一个或几个 S2CNativeList。 */
public record C2SNativeList(int reqId) {
    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
    }

    public static C2SNativeList read(FriendlyByteBuf buf) {
        return new C2SNativeList(buf.readVarInt());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
