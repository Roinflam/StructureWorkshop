package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.util.TriState;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;

/**
 * Fabric 没有自带的权限接口。装了 fabric-permissions-api（LuckPerms 等权限插件经它接进来）时问它，
 * 插件没设这个节点（DEFAULT）或没装时用 fallback，也就是配置里的 OP 等级那一套。
 * 不做成编译依赖：没装时它的类一个都不碰，装了也只在第一次查询时反射解析一次。
 */
final class FabricPermissions {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MOD_ID = "fabric-permissions-api-v0";
    private static final String API_CLASS = "me.lucko.fabric.api.permissions.v0.Permissions";

    @Nullable
    private static volatile MethodHandle query;
    private static volatile boolean resolved;

    private FabricPermissions() {
    }

    static boolean has(ServerPlayer player, String node, boolean fallback) {
        MethodHandle h = handle();
        if (h == null) {
            return fallback;
        }
        try {
            TriState v = (TriState) h.invokeExact((Entity) player, node);
            return v == TriState.DEFAULT ? fallback : v.get();
        } catch (Throwable t) {
            LOGGER.warn("structworkshop: permission query for {} failed, using defaults: {}", node, t.toString());
            return fallback;
        }
    }

    @Nullable
    private static MethodHandle handle() {
        if (resolved) {
            return query;
        }
        synchronized (FabricPermissions.class) {
            if (!resolved) {
                query = resolve();
                resolved = true;
            }
        }
        return query;
    }

    @Nullable
    private static MethodHandle resolve() {
        if (!FabricLoader.getInstance().isModLoaded(MOD_ID)) {
            return null;
        }
        try {
            Class<?> api = Class.forName(API_CLASS, true, FabricPermissions.class.getClassLoader());
            MethodHandle h = MethodHandles.publicLookup().findStatic(api, "getPermissionValue",
                    MethodType.methodType(TriState.class, Entity.class, String.class));
            LOGGER.info("structworkshop: permission nodes resolved through {}", MOD_ID);
            return h;
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("structworkshop: {} is installed but its API was not found, using OP levels: {}", MOD_ID,
                    e.toString());
            return null;
        }
    }
}
