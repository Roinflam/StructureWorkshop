package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 群系判定点：只看中心 / 中心加四角。序列化名是小写下划线。 */
public enum BiomeCheck implements StringRepresentable {
    CENTER, CORNERS;

    public static final Codec<BiomeCheck> CODEC = StringRepresentable.fromEnum(BiomeCheck::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
