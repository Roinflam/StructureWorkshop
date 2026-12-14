package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum CategoryOp implements StringRepresentable {
    CREATE, RENAME, DELETE, MERGE, MOVE;

    public static final Codec<CategoryOp> CODEC = StringRepresentable.fromEnum(CategoryOp::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
