package pers.roinflam.structworkshop.client.ui.screen;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.service.ScreenOpener;

/**
 * 结构库、保存框等界面的模块入口：登记库客户端服务（回包落脚处）和界面打开器，登出时清掉草稿和缓存。
 */
public final class ScreensModule {
    private ScreensModule() {
    }

    public static void init() {
        SwClientServices.setLibrary(LibraryClientState.get());
        SwClientServices.setScreens(new Opener());
        pers.roinflam.structworkshop.client.ui.kit.SwDropdown.themedPopup(
                pers.roinflam.structworkshop.client.ui.screen.widget.MenuPopover::forDropdown);
        // 权限位变了（被 op / deop、局域网开了作弊）：开着的界面跟着刷新只读状态和按钮
        ClientSession.addListener(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof StructureLibraryScreen s) {
                s.onSessionChanged();
            } else if (mc.screen instanceof SaveStructureScreen s) {
                s.onSessionChanged();
            }
        });
    }

    public static void onLogout() {
        LibraryClientState.get().reset();
    }

    private static final class Opener implements ScreenOpener {
        @Override
        public void openLibrary(@Nullable String selectId) {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.screen instanceof StructureLibraryScreen s) {
                    if (selectId != null) {
                        s.select(selectId);
                    }
                    return;
                }
                mc.setScreen(new StructureLibraryScreen(selectId));
            });
        }

        @Override
        public void openNatives() {
            NativeClientState.get().requestNativeSource();
            openLibrary(null);
        }

        @Override
        public void openSave() {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> mc.setScreen(SaveStructureScreen.forNew(mc.screen)));
        }
    }
}
