package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum PlaceAir implements StringRepresentable {
    CLEAR, KEEP_FLUIDS, KEEP;

    public static final Codec<PlaceAir> CODEC = StringRepresentable.fromEnum(PlaceAir::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
