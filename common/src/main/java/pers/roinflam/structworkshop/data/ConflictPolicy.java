package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 保存时重名的处理。序列化名是小写下划线。 */
public enum ConflictPolicy implements StringRepresentable {
    ASK, OVERWRITE, RENAME;

    public static final Codec<ConflictPolicy> CODEC = StringRepresentable.fromEnum(ConflictPolicy::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
