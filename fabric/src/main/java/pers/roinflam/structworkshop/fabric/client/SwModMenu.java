package pers.roinflam.structworkshop.fabric.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import pers.roinflam.structworkshop.client.config.SwConfigScreen;

// Mod Menu 是可选依赖：没装时这个入口点不会被加载
public final class SwModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return SwConfigScreen::create;
    }
}
