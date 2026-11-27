package pers.roinflam.structworkshop.net.c2s;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PlaceMode;
import pers.roinflam.structworkshop.net.NetIo;

/** 试放。changesJson 是未应用的草稿补丁（和 C2SEntryEdit 同格式，不含 template.*），为空表示用已存参数；rotation / mirror 为空表示按规则随机。 */
public record C2STestPlace(int reqId, String id, int baseRevision, @Nullable String changesJson, BlockPos pos,
                           @Nullable Rotation rotation, @Nullable Mirror mirror, PlaceMode mode,
                           boolean confirmNoUndo) {
    public static final int MAX_ID = 64;
    public static final int MAX_JSON_BYTES = 30000;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeUtf(id, MAX_ID);
        buf.writeVarInt(baseRevision);
        NetIo.writeNullableUtfBytes(buf, changesJson, MAX_JSON_BYTES);
        buf.writeBlockPos(pos);
        buf.writeNullable(rotation, FriendlyByteBuf::writeEnum);
        buf.writeNullable(mirror, FriendlyByteBuf::writeEnum);
        buf.writeEnum(mode);
        buf.writeBoolean(confirmNoUndo);
    }

    public static C2STestPlace read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        String id = buf.readUtf(MAX_ID);
        int baseRevision = buf.readVarInt();
        String json = NetIo.readNullableUtfBytes(buf, MAX_JSON_BYTES);
        BlockPos pos = buf.readBlockPos();
        Rotation rotation = buf.readNullable(b -> NetIo.readEnum(b, Rotation.class));
        Mirror mirror = buf.readNullable(b -> NetIo.readEnum(b, Mirror.class));
        PlaceMode mode = NetIo.readEnum(buf, PlaceMode.class);
        return new C2STestPlace(reqId, id, baseRevision, json, pos, rotation, mirror, mode, buf.readBoolean());
    }

    /** 服务端收到：交给 library 模块的处理器，权限、限流这些检查都在那边统一做。 */
    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
