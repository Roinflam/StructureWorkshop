package pers.roinflam.structworkshop.net.c2s;

import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.net.NetIo;

public record C2SEstimate(int reqId, String id, int baseRevision, @Nullable String changesJson, int window,
                          boolean aroundPlayer) {
    public static final int MAX_ID = 64;
    public static final int MAX_JSON_BYTES = 30000;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
        buf.writeVarInt(baseRevision);
        NetIo.writeNullableUtfBytes(buf, changesJson, MAX_JSON_BYTES);
        buf.writeVarInt(window);
        buf.writeBoolean(aroundPlayer);
    }

    public static C2SEstimate read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        String id = buf.readUtf(MAX_ID);
        int baseRevision = buf.readVarInt();
        String json = NetIo.readNullableUtfBytes(buf, MAX_JSON_BYTES);
        int window = buf.readVarInt();
        return new C2SEstimate(reqId, id, baseRevision, json, window, buf.readBoolean());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
