package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum Phase implements StringRepresentable {
    CAPTURE, PLACE, UNDO, LOCATE, ESTIMATE, IMPORT, EXPORT;

    public static final Codec<Phase> CODEC = StringRepresentable.fromEnum(Phase::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
