package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum LootMode implements StringRepresentable {
    KEEP, TABLE, EMPTY;

    public static final Codec<LootMode> CODEC = StringRepresentable.fromEnum(LootMode::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
