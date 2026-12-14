package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum WaterlogMode implements StringRepresentable {
    AUTO, TEMPLATE, DRY;

    public static final Codec<WaterlogMode> CODEC = StringRepresentable.fromEnum(WaterlogMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
