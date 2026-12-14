package pers.roinflam.structworkshop.service;

import javax.annotation.Nullable;

public interface ScreenOpener {
    void openLibrary(@Nullable String selectId);

    void openSave();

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
