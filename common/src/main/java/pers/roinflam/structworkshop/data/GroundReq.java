package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 简易页「地面要求」。序列化名是小写下划线。 */
public enum GroundReq implements StringRepresentable {
    FLAT, NORMAL, ANY;

    public static final Codec<GroundReq> CODEC = StringRepresentable.fromEnum(GroundReq::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
