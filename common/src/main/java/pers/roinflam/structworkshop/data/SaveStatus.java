package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum SaveStatus implements StringRepresentable {
    OK, NAME_TAKEN, INVALID, DENIED, INCOMPLETE, WRONG_DIMENSION, TOO_BIG, UNLOADED, BUSY, IO_ERROR;

    public static final Codec<SaveStatus> CODEC = StringRepresentable.fromEnum(SaveStatus::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
