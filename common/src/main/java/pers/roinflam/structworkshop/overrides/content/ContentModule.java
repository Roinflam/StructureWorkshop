package pers.roinflam.structworkshop.overrides.content;

import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import pers.roinflam.structworkshop.core.SwServices;

/**
 * 内容编辑这一块自己的时机：开服同步顶替的模板，数据包重载时清清单缓存。
 * 开服那一步要等结构库和改动表都读完（SwEntry 里排在它们后面）。
 */
public final class ContentModule {
    private static boolean listening;

    private ContentModule() {
    }

    public static void onAboutToStart(MinecraftServer server) {
        TemplateIndex.clear();
        if (!listening) {
            listening = true;
            SwServices.overrides().addListener(TemplateSubstitution::onOverridesChanged);
        }
        TemplateSubstitution.syncAtStart(server);
        // 新加的小块要先由上面那步写进 generated/，池再引用它
        PoolEditor.applyAtStart(server);
    }

    public static void onTagsLoaded(RegistryAccess registries) {
        TemplateIndex.clear();
    }

    public static void onStopped(MinecraftServer server) {
        TemplateIndex.clear();
        TemplateSubstitution.serverStopped();
        PoolEditor.clear();
    }
}
