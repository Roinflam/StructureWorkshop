package pers.roinflam.structworkshop.data;

import net.minecraft.network.FriendlyByteBuf;

/** 选择器里的一项：战利品表、结构集、导入文件、回收站条目或分类。 */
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
