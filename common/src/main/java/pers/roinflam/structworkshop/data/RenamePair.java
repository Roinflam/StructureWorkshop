package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;

/** 改名映射：旧 ID → 新 ID。 */
public record RenamePair(String from, String to) {
    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(from, 64);
        buf.writeUtf(to, 64);
    }

    public static RenamePair read(FriendlyByteBuf buf) {
        return new RenamePair(buf.readUtf(64), buf.readUtf(64));
    }
}
