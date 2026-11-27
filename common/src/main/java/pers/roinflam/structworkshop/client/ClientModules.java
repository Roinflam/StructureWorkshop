package pers.roinflam.structworkshop.client;

import pers.roinflam.structworkshop.client.preview.PreviewModule;
import pers.roinflam.structworkshop.client.selection.SelectionClientModule;
import pers.roinflam.structworkshop.client.ui.kit.UiKitModule;
import pers.roinflam.structworkshop.client.ui.screen.ScreensModule;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;

/**
 * 客户端各模块的 init，只在客户端调（经 SwClientEntry.init）。
 * 各模块的 init 只登记自己的服务和资源，不互相调用；事件时机由 SwClientEntry 转过来。
 */
public final class ClientModules {
    private ClientModules() {
    }

    public static void init() {
        UiKitModule.init();
        PreviewModule.init();
        SelectionClientModule.init();
        ScreensModule.init();
    }

    // 登出时清掉登录信息和还在等回包的请求，免得下一次进服拿到上一次的状态
    public static void onLogout() {
        ClientSession.reset();
        ClientRequests.reset();
    }
}
