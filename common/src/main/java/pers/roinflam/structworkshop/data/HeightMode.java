package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 高度模式（见设计 3.3）。序列化名是小写下划线。 */
public enum HeightMode implements StringRepresentable {
    SURFACE, WATER_SURFACE, SURFACE_OFFSET, UNDERGROUND, CAVE_FLOOR, ABSOLUTE;

    public static final Codec<HeightMode> CODEC = StringRepresentable.fromEnum(HeightMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
