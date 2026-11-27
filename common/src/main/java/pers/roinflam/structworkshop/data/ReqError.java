package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 请求失败原因。序列化名是小写下划线。 */
public enum ReqError implements StringRepresentable {
    BUSY, DENIED, ERROR;

    public static final Codec<ReqError> CODEC = StringRepresentable.fromEnum(ReqError::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
