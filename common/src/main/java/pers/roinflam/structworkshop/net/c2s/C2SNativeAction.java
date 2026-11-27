package pers.roinflam.structworkshop.net.c2s;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.Wire;
import pers.roinflam.structworkshop.net.NetIo;

/** 对一批游戏内结构做一个动作，回 S2CNativeActionResult；arg 的含义随动作，confirm 是用户已经确认过。 */
public record C2SNativeAction(int reqId, NativeAction action, NativeKind kind, List<ResourceLocation> ids,
                              String arg, boolean confirm) {
    public static final int MAX_IDS = 256, MAX_ARG_BYTES = 1024;

    public C2SNativeAction {
        ids = List.copyOf(ids);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(action);
        buf.writeEnum(kind);
        Wire.writeList(buf, ids, MAX_IDS, FriendlyByteBuf::writeResourceLocation);
        NetIo.writeUtfBytes(buf, arg, MAX_ARG_BYTES);
        buf.writeBoolean(confirm);
    }

    public static C2SNativeAction read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        NativeAction action = NetIo.readEnum(buf, NativeAction.class);
        NativeKind kind = NetIo.readEnum(buf, NativeKind.class);
        List<ResourceLocation> ids = Wire.readList(buf, MAX_IDS, FriendlyByteBuf::readResourceLocation);
        String arg = NetIo.readUtfBytes(buf, MAX_ARG_BYTES);
        return new C2SNativeAction(reqId, action, kind, ids, arg, buf.readBoolean());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
