package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum RejectReason implements StringRepresentable {
    DIMENSION, DISABLED, GRID, CHANCE, SPAWN_DISTANCE, AVOID, OVERLAP, BIOME, WATER, SLOPE, OUT_OF_WORLD,
    NO_FLOOR, NOT_SOLID, COVER, HEADROOM, TOO_BIG, TEMPLATE_MISSING, UNLOADED;

    public static final Codec<RejectReason> CODEC = StringRepresentable.fromEnum(RejectReason::values);

    public String langKey() {
        return "structworkshop.reject." + getSerializedName();
    }

    // langKey() 是没通过时的说法（「地面起伏太大」），打勾的行用它会读成「✔ 找不到地面」，所以另给中性名字（「地面起伏」「群系」）
    public String checkKey() {
        return "structworkshop.check." + getSerializedName();
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
