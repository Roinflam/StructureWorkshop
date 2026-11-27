package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 选区操作。序列化名是小写下划线。 */
public enum SelOp implements StringRepresentable {
    EXPAND, CONTRACT, SHIFT, CLEAR;

    public static final Codec<SelOp> CODEC = StringRepresentable.fromEnum(SelOp::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
