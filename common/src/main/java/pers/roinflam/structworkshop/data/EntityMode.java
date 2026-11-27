package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 实体的处理。序列化名是小写下划线。 */
public enum EntityMode implements StringRepresentable {
    NONE, KEEP, REFRESH;

    public static final Codec<EntityMode> CODEC = StringRepresentable.fromEnum(EntityMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
