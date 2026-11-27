package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 上传的用途。序列化名是小写下划线。 */
public enum UploadKind implements StringRepresentable {
    EDIT, TEMPLATE_FILE;

    public static final Codec<UploadKind> CODEC = StringRepresentable.fromEnum(UploadKind::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
