package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 简易页「贴合地形」三选一。序列化名是小写下划线。 */
public enum SimpleFit implements StringRepresentable {
    AUTO, BURY, AS_IS;

    public static final Codec<SimpleFit> CODEC = StringRepresentable.fromEnum(SimpleFit::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
