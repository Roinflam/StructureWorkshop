package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 候选点被拒的原因，只是名字；具体数字放在 CheckLine.detail 里。 */
public enum RejectReason implements StringRepresentable {
    DIMENSION, DISABLED, GRID, CHANCE, SPAWN_DISTANCE, AVOID, OVERLAP, BIOME, WATER, SLOPE, OUT_OF_WORLD,
    NO_FLOOR, NOT_SOLID, COVER, HEADROOM, TOO_BIG, TEMPLATE_MISSING, UNLOADED;

    public static final Codec<RejectReason> CODEC = StringRepresentable.fromEnum(RejectReason::values);

    /** 语言键，例如 structworkshop.reject.out_of_world。 */
    public String langKey() {
        return "structworkshop.reject." + getSerializedName();
    }

    /**
     * 逐条列检查结果时用的中性名字（「地面起伏」「群系」），例如 structworkshop.check.slope；
     * {@link #langKey()} 是没过时的说法（「地面起伏太大」），打勾的行用它会读成「✔ 找不到地面」。
     */
    public String checkKey() {
        return "structworkshop.check." + getSerializedName();
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
