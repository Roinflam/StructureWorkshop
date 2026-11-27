package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 校验问题的严重程度。序列化名是小写下划线。 */
public enum Severity implements StringRepresentable {
    ERROR, WARNING;

    public static final Codec<Severity> CODEC = StringRepresentable.fromEnum(Severity::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
