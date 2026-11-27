package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 分类表的五种操作（设计 15.2「操作」）。序列化名是小写下划线。 */
public enum CategoryOp implements StringRepresentable {
    CREATE, RENAME, DELETE, MERGE, MOVE;

    public static final Codec<CategoryOp> CODEC = StringRepresentable.fromEnum(CategoryOp::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
