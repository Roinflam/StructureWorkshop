package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 列表 / 菜单操作。序列化名是小写下划线。 */
public enum EntryAction implements StringRepresentable {
    ENABLE, DISABLE, DUPLICATE, RENAME_ID, DELETE, RESTORE, PURGE, RESEED, RELOAD_FILE, SET_CATEGORY, IMPORT_FILE, EXPORT_NBT, EXPORT_SCHEM, RELOCATE_FIXED;

    public static final Codec<EntryAction> CODEC = StringRepresentable.fromEnum(EntryAction::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
