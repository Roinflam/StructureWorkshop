package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum GroundReq implements StringRepresentable {
    FLAT, NORMAL, ANY;

    public static final Codec<GroundReq> CODEC = StringRepresentable.fromEnum(GroundReq::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
