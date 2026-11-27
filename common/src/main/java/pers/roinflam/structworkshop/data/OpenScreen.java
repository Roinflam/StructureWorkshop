package pers.roinflam.structworkshop.data;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** 服务端让客户端打开的界面。序列化名是小写下划线。 */
public enum OpenScreen implements StringRepresentable {
    LIBRARY, SAVE, NATIVE;

    public static final Codec<OpenScreen> CODEC = StringRepresentable.fromEnum(OpenScreen::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
