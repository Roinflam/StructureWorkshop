package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;

/** 游戏内结构列表里一个命名空间和它显示的模组名。 */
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
