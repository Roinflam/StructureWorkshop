package pers.roinflam.structworkshop.platform;

import java.util.function.Supplier;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;

/** 本模组命名空间下的注册。要不要注册（比如选区杖）由 common 判断后决定调不调。 */
public interface PlatformRegistry {
    static PlatformRegistry get() {
        return Services.RegistryHolder.INSTANCE;
    }

    /** 模组构造 / 初始化阶段调；Forge 系延到注册事件里才建对象，Fabric 当场注册。 */
    <R, T extends R> Registered<T> register(ResourceKey<? extends Registry<R>> registry, String name,
                                            Supplier<T> factory);

    /** 创造栏的 builder（原版只有带行列的那个，排位各加载器自己管）。 */
    CreativeModeTab.Builder creativeTabBuilder();
}
