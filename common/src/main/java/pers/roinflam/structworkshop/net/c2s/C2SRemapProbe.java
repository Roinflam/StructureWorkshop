package pers.roinflam.structworkshop.net.c2s;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

public record C2SRemapProbe(int reqId, RemapSource source, List<String> names) {
    public static final int MAX_NAMES = 32, MAX_NAME_BYTES = 768;

    public C2SRemapProbe {
        names = List.copyOf(names);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(source);
        Wire.writeList(buf, names, MAX_NAMES, (b, s) -> NetIo.writeUtfBytes(b, s, MAX_NAME_BYTES));
    }

    public static C2SRemapProbe read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        RemapSource source = NetIo.readEnum(buf, RemapSource.class);
        return new C2SRemapProbe(reqId, source, Wire.readList(buf, MAX_NAMES,
                b -> NetIo.readUtfBytes(b, MAX_NAME_BYTES)));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
