package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum OverwriteMode implements StringRepresentable {
    ALL, SOFT;

    public static final Codec<OverwriteMode> CODEC = StringRepresentable.fromEnum(OverwriteMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
