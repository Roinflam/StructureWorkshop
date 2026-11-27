package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 回 C2SNativeDetail：rev 是改动表的修订号，编辑时原样带回去做冲突检查。 */
public record S2CNativeDetail(int reqId, NativeKind kind, ResourceLocation id, long rev, String json) {
    public static final int MAX_JSON_CHARS = 262144;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(kind);
        buf.writeResourceLocation(id);
        buf.writeVarLong(rev);
        buf.writeUtf(json, MAX_JSON_CHARS);
    }

    public static S2CNativeDetail read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        NativeKind kind = NetIo.readEnum(buf, NativeKind.class);
        ResourceLocation id = buf.readResourceLocation();
        long rev = buf.readVarLong();
        return new S2CNativeDetail(reqId, kind, id, rev, buf.readUtf(MAX_JSON_CHARS));
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onNativeDetail(this);
        }
    }
}
