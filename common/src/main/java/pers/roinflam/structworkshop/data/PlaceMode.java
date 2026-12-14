package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum PlaceMode implements StringRepresentable {
    RULES, FORCE, CHECK, RAW;

    public static final Codec<PlaceMode> CODEC = StringRepresentable.fromEnum(PlaceMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
