package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 补地基方式。序列化名是小写下划线。 */
public enum FoundationMode implements StringRepresentable {
    NONE, TERRAIN, STRUCTURE, BLOCK;

    public static final Codec<FoundationMode> CODEC = StringRepresentable.fromEnum(FoundationMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
