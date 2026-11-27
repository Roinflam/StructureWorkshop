package pers.roinflam.structworkshop.net.c2s;

import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.SwServices;

/**
 * 要一份游戏内结构的预览：template 不为空时只看这一个模板，否则按 structure 现算整座；
 * variant 是第几种生成结果。回复走模板传输（S2CTransferBegin），算不出来回 S2CRequestFailed。
 */
public record C2SNativePreview(int reqId, ResourceLocation structure, @Nullable ResourceLocation template,
                               int variant) {
    public static final int MAX_VARIANT = 1023;

    public C2SNativePreview {
        variant = Math.max(0, Math.min(MAX_VARIANT, variant));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(reqId);
        buf.writeResourceLocation(structure);
        buf.writeNullable(template, FriendlyByteBuf::writeResourceLocation);
        buf.writeVarInt(variant);
    }

    public static C2SNativePreview read(FriendlyByteBuf buf) {
        int reqId = buf.readVarInt();
        ResourceLocation structure = buf.readResourceLocation();
        ResourceLocation template = buf.readNullable(FriendlyByteBuf::readResourceLocation);
        return new C2SNativePreview(reqId, structure, template, buf.readVarInt());
    }

    public void handle(ServerPlayer sender) {
        SwServices.serverNet().handle(sender, this);
    }
}
