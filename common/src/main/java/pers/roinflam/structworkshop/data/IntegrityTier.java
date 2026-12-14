package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum IntegrityTier implements StringRepresentable {
    INTACT, WORN, WEATHERED, RUINED;

    public static final Codec<IntegrityTier> CODEC = StringRepresentable.fromEnum(IntegrityTier::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
