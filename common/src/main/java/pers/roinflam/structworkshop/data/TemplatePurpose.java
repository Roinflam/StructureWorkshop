package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 请求模板的用途。序列化名是小写下划线。 */
public enum TemplatePurpose implements StringRepresentable {
    PREVIEW, DOWNLOAD;

    public static final Codec<TemplatePurpose> CODEC = StringRepresentable.fromEnum(TemplatePurpose::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
