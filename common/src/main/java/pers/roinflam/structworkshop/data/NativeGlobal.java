package pers.roinflam.structworkshop.data;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 间距统一倍率的全局设置。own：自己存的结构也乘；rings：环形也乘（重启后生效，ringsPending 是改了还没重启）；
 * approximate：不认识间距字段的摆放用概率近似；sameKindMods 是装着的同类模组，倍率卡片上提示两边会叠加。
 */
public record NativeGlobal(float scale, boolean own, boolean rings, boolean approximate, boolean ringsPending,
                           List<String> sameKindMods) {
    public static final int MAX_MODS = 8, MAX_MOD_CHARS = 64;
    public static final NativeGlobal DEFAULT = new NativeGlobal(1f, true, false, false, false, List.of());

    public NativeGlobal {
        sameKindMods = List.copyOf(sameKindMods);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeFloat(scale);
        buf.writeBoolean(own);
        buf.writeBoolean(rings);
        buf.writeBoolean(approximate);
        buf.writeBoolean(ringsPending);
        Wire.writeUtfList(buf, sameKindMods, MAX_MODS, MAX_MOD_CHARS);
    }

    public static NativeGlobal read(FriendlyByteBuf buf) {
        float scale = buf.readFloat();
        boolean own = buf.readBoolean();
        boolean rings = buf.readBoolean();
        boolean approximate = buf.readBoolean();
        boolean ringsPending = buf.readBoolean();
        return new NativeGlobal(scale, own, rings, approximate, ringsPending,
                Wire.readUtfList(buf, MAX_MODS, MAX_MOD_CHARS));
    }
}
