package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum PlacementMode implements StringRepresentable {
    GRID, FIXED, RINGS;

    public static final Codec<PlacementMode> CODEC = StringRepresentable.fromEnum(PlacementMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
