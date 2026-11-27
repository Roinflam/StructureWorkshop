package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 定位结果。序列化名是小写下划线。 */
public enum LocateStatus implements StringRepresentable {
    OK, NONE, DENIED, NOT_FOUND, BUSY;

    public static final Codec<LocateStatus> CODEC = StringRepresentable.fromEnum(LocateStatus::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
