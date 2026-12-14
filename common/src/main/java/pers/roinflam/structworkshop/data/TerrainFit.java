package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum TerrainFit implements StringRepresentable {
    ON, OFF;

    public static final Codec<TerrainFit> CODEC = StringRepresentable.fromEnum(TerrainFit::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
