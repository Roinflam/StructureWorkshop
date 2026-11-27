package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 抓取时空气的保存方式。序列化名是小写下划线。 */
public enum CaptureAir implements StringRepresentable {
    SMART, ALL, NONE;

    public static final Codec<CaptureAir> CODEC = StringRepresentable.fromEnum(CaptureAir::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
