package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum HeightMode implements StringRepresentable {
    SURFACE, WATER_SURFACE, SURFACE_OFFSET, UNDERGROUND, CAVE_FLOOR, ABSOLUTE;

    public static final Codec<HeightMode> CODEC = StringRepresentable.fromEnum(HeightMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
