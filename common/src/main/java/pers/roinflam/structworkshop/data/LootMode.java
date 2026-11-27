package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 箱子战利品的处理。序列化名是小写下划线。 */
public enum LootMode implements StringRepresentable {
    KEEP, TABLE, EMPTY;

    public static final Codec<LootMode> CODEC = StringRepresentable.fromEnum(LootMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
