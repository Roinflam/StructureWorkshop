package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 分布方式：网格 / 固定坐标 / 环形。序列化名是小写下划线。 */
public enum PlacementMode implements StringRepresentable {
    GRID, FIXED, RINGS;

    public static final Codec<PlacementMode> CODEC = StringRepresentable.fromEnum(PlacementMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
