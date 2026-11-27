package pers.roinflam.structworkshop.core;

import pers.roinflam.structworkshop.service.LibraryClient;
import pers.roinflam.structworkshop.service.ScreenOpener;
import pers.roinflam.structworkshop.service.SelectionClient;
import pers.roinflam.structworkshop.service.TemplateClient;
import pers.roinflam.structworkshop.service.ToastSink;

/**
 * 客户端各模块的服务持有者，网络包的 handle 通过它把回包交给对应模块。
 * 只用公共类型，不引用任何 net.minecraft.client.*，专用服加载这个类也没事。
 */
public final class SwClientServices {
    private static volatile SelectionClient selection = SelectionClient.NOOP;
    private static volatile LibraryClient library = LibraryClient.NOOP;
    private static volatile ScreenOpener screens = ScreenOpener.NOOP;
    private static volatile TemplateClient templates = TemplateClient.NOOP;
    private static volatile ToastSink toasts = ToastSink.NOOP;

    private SwClientServices() {
    }

    public static SelectionClient selection() {
        return selection;
    }

    public static void setSelection(SelectionClient s) {
        selection = s;
    }

    public static LibraryClient library() {
        return library;
    }

    public static void setLibrary(LibraryClient s) {
        library = s;
    }

    public static ScreenOpener screens() {
        return screens;
    }

    public static void setScreens(ScreenOpener s) {
        screens = s;
    }

    public static TemplateClient templates() {
        return templates;
    }

    public static void setTemplates(TemplateClient s) {
        templates = s;
    }

    public static ToastSink toasts() {
        return toasts;
    }

    public static void setToasts(ToastSink s) {
        toasts = s;
    }
}
