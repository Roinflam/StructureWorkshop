package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.net.NetIo;

// 表本身的变化另由 S2CCategories 推送，排在这个包前面。
public record S2CCategoryResult(int reqId, CategoryStatus status, String key, int moved, int failed) {
    public static final int MAX_CHARS = 32;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(status);
        buf.writeUtf(key, MAX_CHARS);
        buf.writeVarInt(moved);
        buf.writeVarInt(failed);
    }

    public static S2CCategoryResult read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        CategoryStatus status = NetIo.readEnum(buf, CategoryStatus.class);
        String key = buf.readUtf(MAX_CHARS);
        int moved = buf.readVarInt();
        return new S2CCategoryResult(reqId, status, key, moved, buf.readVarInt());
    }

    public void handle() {
        if (!ClientRequests.dispatch(reqId, this)) {
            SwClientServices.library().onCategoryResult(this);
        }
    }
}
