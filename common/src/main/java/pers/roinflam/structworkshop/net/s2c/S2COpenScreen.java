package pers.roinflam.structworkshop.net.s2c;

import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.OpenScreen;
import pers.roinflam.structworkshop.net.NetIo;

/** 服务端让客户端打开界面（/sw panel）；打开结构库时 selectId 不为空就选中那个结构。 */
public record S2COpenScreen(OpenScreen screen, @Nullable String selectId) {
    public static final int MAX_ID = 64;

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(screen);
        buf.writeNullable(selectId, (b, s) -> b.writeUtf(s, MAX_ID));
    }

    public static S2COpenScreen read(FriendlyByteBuf buf) {
        OpenScreen screen = NetIo.readEnum(buf, OpenScreen.class);
        return new S2COpenScreen(screen, buf.readNullable(b -> b.readUtf(MAX_ID)));
    }

    /** 客户端收到：交给界面模块打开对应的界面。 */
    public void handle() {
        switch (screen) {
            case LIBRARY -> SwClientServices.screens().openLibrary(selectId);
            case SAVE -> SwClientServices.screens().openSave();
            case NATIVE -> SwClientServices.screens().openNatives();
        }
    }
}
