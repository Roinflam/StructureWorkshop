package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 抓取时带哪些实体。序列化名是小写下划线。 */
public enum EntityFilter implements StringRepresentable {
    NONE, DECOR, NAMED_OR_LEASHED, ALL_NON_PLAYER;

    public static final Codec<EntityFilter> CODEC = StringRepresentable.fromEnum(EntityFilter::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
