package pers.roinflam.structworkshop.net.c2s;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 改一项游戏内结构的设置，回 S2CNativeEditResult。changesJson 是「路径 → 新值」的对象，null 值 = 恢复默认。 */
public record C2SNativeEdit(int reqId, NativeKind kind, ResourceLocation id, long baseRev, boolean force,
                            String changesJson) {
    // 按字节限长：客户端包上限 32767 字节
    public static final int MAX_CHANGES_BYTES = 30000;
    /** kind 为 GLOBAL 时 id 固定用它。 */
    public static final ResourceLocation GLOBAL_ID = SwIds.id("global");

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeEnum(kind);
        buf.writeResourceLocation(id);
        buf.writeVarLong(baseRev);
        buf.writeBoolean(force);
        NetIo.writeUtfBytes(buf, changesJson, MAX_CHANGES_BYTES);
    }

    public static C2SNativeEdit read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        NativeKind kind = NetIo.readEnum(buf, NativeKind.class);
        ResourceLocation id = buf.readResourceLocation();
        long baseRev = buf.readVarLong();
        boolean force = buf.readBoolean();
        return new C2SNativeEdit(reqId, kind, id, baseRev, force, NetIo.readUtfBytes(buf, MAX_CHANGES_BYTES));
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
