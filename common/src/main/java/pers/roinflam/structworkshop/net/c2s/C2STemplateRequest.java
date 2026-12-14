package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.TemplatePurpose;
import pers.roinflam.structworkshop.net.NetIo;

public record C2STemplateRequest(int reqId, String id, String hash, TemplatePurpose purpose) {
    public static final int MAX_ID = 64, MAX_HASH = 16;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
        buf.writeUtf(hash, MAX_HASH);
        buf.writeEnum(purpose);
    }

    public static C2STemplateRequest read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        String id = buf.readUtf(MAX_ID);
        String hash = buf.readUtf(MAX_HASH);
        return new C2STemplateRequest(reqId, id, hash, NetIo.readEnum(buf, TemplatePurpose.class));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
