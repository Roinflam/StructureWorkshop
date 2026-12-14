package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

public record C2SPanel(boolean open) {
    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(open);
    }

    public static C2SPanel read(FriendlyByteBuf buf) {
        return new C2SPanel(buf.readBoolean());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
