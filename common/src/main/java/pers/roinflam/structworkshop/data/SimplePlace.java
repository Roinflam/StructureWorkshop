package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum SimplePlace implements StringRepresentable {
    SURFACE, SEABED, WATER_SURFACE, SKY, UNDERGROUND, CAVE;

    public static final Codec<SimplePlace> CODEC = StringRepresentable.fromEnum(SimplePlace::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
