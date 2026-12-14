package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum WaterRule implements StringRepresentable {
    LAND_ONLY, UNDERWATER, ANY;

    public static final Codec<WaterRule> CODEC = StringRepresentable.fromEnum(WaterRule::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
