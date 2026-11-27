package pers.roinflam.structworkshop.net.s2c;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.net.NetIo;

/** 通用反馈提示；world 为真时，没开界面也在世界里弹。 */
public record S2CToast(ToastKind kind, Component message, boolean world) {
    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(kind);
        NetIo.writeComponent(buf, message);
        buf.writeBoolean(world);
    }

    public static S2CToast read(FriendlyByteBuf buf) {
        ToastKind kind = NetIo.readEnum(buf, ToastKind.class);
        Component message = NetIo.readComponent(buf);
        return new S2CToast(kind, message, buf.readBoolean());
    }

    /** 客户端收到：直接交给接收接口。 */
    public void handle() {
        SwClientServices.toasts().show(kind, message, world);
    }
}
