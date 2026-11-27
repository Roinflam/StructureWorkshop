package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 试放 / 撤销的结果。序列化名是小写下划线。 */
public enum PlaceStatus implements StringRepresentable {
    PLACED, CHECK_PASSED, CHECK_FAILED, NEED_CONFIRM_NO_UNDO, DENIED, NOT_FOUND, UNLOADED, TOO_FAR, BUSY, ERROR;

    public static final Codec<PlaceStatus> CODEC = StringRepresentable.fromEnum(PlaceStatus::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
