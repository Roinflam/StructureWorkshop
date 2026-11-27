package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 清理头顶的方式。序列化名是小写下划线。 */
public enum ClearMode implements StringRepresentable {
    NONE, VEGETATION, ALL;

    public static final Codec<ClearMode> CODEC = StringRepresentable.fromEnum(ClearMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
