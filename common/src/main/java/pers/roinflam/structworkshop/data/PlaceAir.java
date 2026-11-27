package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 模板里空气的处理。序列化名是小写下划线。 */
public enum PlaceAir implements StringRepresentable {
    CLEAR, KEEP_FLUIDS, KEEP;

    public static final Codec<PlaceAir> CODEC = StringRepresentable.fromEnum(PlaceAir::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
