package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum PickMode implements StringRepresentable {
    CLICK, FAR, FEET;

    public static final Codec<PickMode> CODEC = StringRepresentable.fromEnum(PickMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
