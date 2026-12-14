package pers.roinflam.structworkshop.service;

import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.data.ToastKind;

public interface ToastSink {
    void show(ToastKind kind, Component message, boolean world);

    ToastSink NOOP = (kind, message, world) -> {
    };
}
