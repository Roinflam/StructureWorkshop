package pers.roinflam.structworkshop.service;

import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.net.s2c.S2CSelection;

/** 客户端的选区状态：选区杖模块实现，界面和别的模块用它取当前选区。 */
public interface SelectionClient {
    @Nullable SelectionBox current();

    void onSelection(S2CSelection msg);

    /** 保存框收到 OK 的保存结果时调一次（HUD 按保存次数收起按键提示）。 */
    default void onSaveSucceeded() {
    }

    SelectionClient NOOP = new SelectionClient() {
        @Override
        public @Nullable SelectionBox current() {
            return null;
        }

        @Override
        public void onSelection(S2CSelection msg) {
        }
    };
}
