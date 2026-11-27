package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 分类表操作的结果（设计 15.2「操作」）。序列化名是小写下划线。 */
public enum CategoryStatus implements StringRepresentable {
    OK, EXISTS, PARTIAL, INVALID, FULL, NOT_FOUND, DENIED;

    public static final Codec<CategoryStatus> CODEC = StringRepresentable.fromEnum(CategoryStatus::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
