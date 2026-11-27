package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 提示的种类。序列化名是小写下划线。 */
public enum ToastKind implements StringRepresentable {
    INFO, OK, WARN, ERROR;

    public static final Codec<ToastKind> CODEC = StringRepresentable.fromEnum(ToastKind::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
