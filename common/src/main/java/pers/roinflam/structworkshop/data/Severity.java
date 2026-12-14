package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum Severity implements StringRepresentable {
    ERROR, WARNING;

    public static final Codec<Severity> CODEC = StringRepresentable.fromEnum(Severity::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
