package pers.roinflam.structworkshop.library;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

final class CompassPackets {
    private CompassPackets() {
    }

    static Packet<?> toVanilla(Object msg) {
        return new ClientboundCustomPayloadPacket((CustomPacketPayload) msg);
    }
}
