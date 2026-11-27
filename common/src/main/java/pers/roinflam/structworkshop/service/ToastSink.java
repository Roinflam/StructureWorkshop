package pers.roinflam.structworkshop.service;

import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.data.ToastKind;

/** 客户端弹提示的出口。world 为真时，没开界面也要在世界里弹。 */
public interface ToastSink {
    void show(ToastKind kind, Component message, boolean world);

    ToastSink NOOP = (kind, message, world) -> {
    };
}
