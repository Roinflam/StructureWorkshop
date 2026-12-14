package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum CategoryStatus implements StringRepresentable {
    OK, EXISTS, PARTIAL, INVALID, FULL, NOT_FOUND, DENIED;

    public static final Codec<CategoryStatus> CODEC = StringRepresentable.fromEnum(CategoryStatus::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
