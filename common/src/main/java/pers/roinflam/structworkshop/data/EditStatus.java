package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 修改结果。序列化名是小写下划线。 */
public enum EditStatus implements StringRepresentable {
    OK, MERGED, CONFLICT, INVALID, DENIED, NOT_FOUND, READ_ONLY, BUSY;

    public static final Codec<EditStatus> CODEC = StringRepresentable.fromEnum(EditStatus::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
