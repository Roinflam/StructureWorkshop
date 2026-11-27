package pers.roinflam.structworkshop.client.selection;

import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.Util;

/**
 * 探测有没有开着光影包（Oculus / Iris 的公开接口 IrisApi，用反射找，没装就当没开）。
 * 结果缓存一秒，HUD 每帧问也不费事。
 */
final class ShaderProbe {
    private static final String API = "net.irisshaders.iris.api.v0.IrisApi";
    private static final long CACHE_MS = 1000L;

    private static boolean resolved;
    @Nullable
    private static Object api;
    @Nullable
    private static Method inUse;
    private static boolean cached;
    private static long cachedAt = Long.MIN_VALUE;

    private ShaderProbe() {
    }

    static boolean shaderPackInUse() {
        long now = Util.getMillis();
        if (cachedAt != Long.MIN_VALUE && now - cachedAt < CACHE_MS) {
            return cached;
        }
        cachedAt = now;
        cached = query();
        return cached;
    }

    private static boolean query() {
        if (!resolved) {
            resolved = true;
            try {
                Class<?> c = Class.forName(API);
                api = c.getMethod("getInstance").invoke(null);
                inUse = c.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | LinkageError | RuntimeException absent) {
                api = null;
                inUse = null;
            }
        }
        if (api == null || inUse == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(inUse.invoke(api));
        } catch (ReflectiveOperationException | RuntimeException e) {
            // 接口变了就别再试
            api = null;
            return false;
        }
    }
}
