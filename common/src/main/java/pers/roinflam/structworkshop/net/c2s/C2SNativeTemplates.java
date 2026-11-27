package pers.roinflam.structworkshop.net.c2s;

import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.net.NetIo;

/** 列一个结构用到的模板，回 S2CNativeTemplates；structure 为空时按模板 ID 查找 query。 */
public record C2SNativeTemplates(int reqId, @Nullable ResourceLocation structure, String query, int page) {
    public static final int MAX_QUERY_BYTES = 256;

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeNullable(structure, FriendlyByteBuf::writeResourceLocation);
        NetIo.writeUtfBytes(buf, query, MAX_QUERY_BYTES);
        buf.writeVarInt(page);
    }

    public static C2SNativeTemplates read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        ResourceLocation structure = buf.readNullable(FriendlyByteBuf::readResourceLocation);
        String query = NetIo.readUtfBytes(buf, MAX_QUERY_BYTES);
        return new C2SNativeTemplates(reqId, structure, query, buf.readVarInt());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
