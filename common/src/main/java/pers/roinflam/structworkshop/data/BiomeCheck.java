package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum BiomeCheck implements StringRepresentable {
    CENTER, CORNERS;

    public static final Codec<BiomeCheck> CODEC = StringRepresentable.fromEnum(BiomeCheck::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
