package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum SampleMode implements StringRepresentable {
    AVERAGE, LOWEST, HIGHEST, CENTER;

    public static final Codec<SampleMode> CODEC = StringRepresentable.fromEnum(SampleMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
