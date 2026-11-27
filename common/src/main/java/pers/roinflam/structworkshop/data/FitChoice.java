package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 游戏内结构的地形贴合：跟随默认、开、关。序号直接上网络，只往末尾加。 */
public enum FitChoice implements StringRepresentable {
    DEFAULT, ON, OFF;

    public static final Codec<FitChoice> CODEC = StringRepresentable.fromEnum(FitChoice::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
