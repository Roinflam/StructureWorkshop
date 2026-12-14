package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;

public record NsLabel(String ns, String label) {
    public static final int MAX = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(ns, MAX);
        buf.writeUtf(label, MAX);
    }

    public static NsLabel read(FriendlyByteBuf buf) {
        String ns = buf.readUtf(MAX);
        return new NsLabel(ns, buf.readUtf(MAX));
    }
}
