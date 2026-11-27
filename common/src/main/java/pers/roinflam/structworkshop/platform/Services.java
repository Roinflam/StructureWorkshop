package pers.roinflam.structworkshop.platform;

import java.util.List;
import java.util.ServiceLoader;

/** 各加载器在 META-INF/services 里登记自己的实现；每个接口有且只有一个，多了少了都直接失败。 */
public final class Services {
    private Services() {
    }

    public static <T> T load(Class<T> type) {
        List<T> found = ServiceLoader.load(type, type.getClassLoader()).stream().map(ServiceLoader.Provider::get)
                .toList();
        if (found.size() != 1) {
            throw new IllegalStateException("expected one " + type.getName() + ", found " + found.size());
        }
        return found.get(0);
    }

    // 各自一个持有类：客户端接口只在客户端第一次取用时才加载实现
    static final class PlatformHolder {
        static final Platform INSTANCE = load(Platform.class);
    }

    static final class RegistryHolder {
        static final PlatformRegistry INSTANCE = load(PlatformRegistry.class);
    }

    static final class WorldgenHolder {
        static final PlatformWorldgen INSTANCE = load(PlatformWorldgen.class);
    }

    static final class BiomeTagsHolder {
        static final PlatformBiomeTags INSTANCE = load(PlatformBiomeTags.class);
    }

    static final class NetHolder {
        static final SwNet INSTANCE = load(SwNet.class);
    }

    static final class ConfigHolder {
        static final PlatformConfig INSTANCE = load(PlatformConfig.class);
    }

    static final class ClientHolder {
        static final ClientPlatform INSTANCE = load(ClientPlatform.class);
    }
}
