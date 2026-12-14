package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum TransferKind implements StringRepresentable {
    TEMPLATE, OUTLINE_ONLY, EXPORT_FILE;

    public static final Codec<TransferKind> CODEC = StringRepresentable.fromEnum(TransferKind::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
