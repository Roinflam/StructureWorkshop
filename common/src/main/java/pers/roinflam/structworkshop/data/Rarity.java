package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum Rarity implements StringRepresentable {
    VERY_COMMON(12, 4),
    COMMON(20, 8),
    NORMAL(32, 8),
    UNCOMMON(48, 16),
    RARE(80, 20),
    LEGENDARY(128, 40);

    public static final Codec<Rarity> CODEC = StringRepresentable.fromEnum(Rarity::values);

    private final int spacing;
    private final int separation;

    Rarity(int spacing, int separation) {
        this.spacing = spacing;
        this.separation = separation;
    }

    public int spacing() {
        return spacing;
    }

    public int separation() {
        return separation;
    }

    // 按对数距离比取最近的一档，所以 12 和 20 之间、80 和 128 之间的比例感一致。chance 非正当作极小值。
    public static Rarity ofEffective(int spacing, float chance) {
        double c = chance > 0.0001f ? chance : 0.0001;
        double eff = Math.max(1, spacing) / Math.sqrt(c);
        Rarity best = NORMAL;
        double bestDist = Double.MAX_VALUE;
        for (Rarity r : values()) {
            double d = Math.abs(Math.log(eff / r.spacing));
            if (d < bestDist) {
                bestDist = d;
                best = r;
            }
        }
        return best;
    }

    public String langKey() {
        return "structworkshop.rarity." + getSerializedName();
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
