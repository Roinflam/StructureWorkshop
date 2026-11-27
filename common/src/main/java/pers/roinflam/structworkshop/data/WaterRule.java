package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 水的条件。序列化名是小写下划线。 */
public enum WaterRule implements StringRepresentable {
    LAND_ONLY, UNDERWATER, ANY;

    public static final Codec<WaterRule> CODEC = StringRepresentable.fromEnum(WaterRule::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
