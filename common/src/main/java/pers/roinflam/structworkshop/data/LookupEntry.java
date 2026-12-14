package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;

public record LookupEntry(String id, int count, String label) {
    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(id, 256);
        buf.writeVarInt(count);
        buf.writeUtf(label, 128);
    }

    public static LookupEntry read(FriendlyByteBuf buf) {
        return new LookupEntry(buf.readUtf(256), buf.readVarInt(), buf.readUtf(128));
    }
}
