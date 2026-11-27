package pers.roinflam.structworkshop.service;

import javax.annotation.Nullable;

/** 打开结构工坊的界面（界面模块实现；服务端的 S2COpenScreen、选区杖的潜行右键都走它）。 */
public interface ScreenOpener {
    /** 打开结构库，selectId 不为空时选中那个结构。 */
    void openLibrary(@Nullable String selectId);

    /** 打开保存对话框。 */
    void openSave();

    /** 打开结构库并切到「游戏内结构」。 */
    default void openNatives() {
        openLibrary(null);
    }

    ScreenOpener NOOP = new ScreenOpener() {
        @Override
        public void openLibrary(@Nullable String selectId) {
        }

        @Override
        public void openSave() {
        }
    };
}
