package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 选择器查询的种类。序列化名是小写下划线。 */
public enum LookupKind implements StringRepresentable {
    LOOT_TABLES, STRUCTURE_SETS, IMPORT_FILES, TRASH, CATEGORIES;

    public static final Codec<LookupKind> CODEC = StringRepresentable.fromEnum(LookupKind::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
