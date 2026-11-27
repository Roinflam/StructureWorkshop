package pers.roinflam.structworkshop.platform.fabric;

import java.util.function.Supplier;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PlatformRegistry;
import pers.roinflam.structworkshop.platform.Registered;

/** Fabric 没有注册事件，调用时当场注册；所以只能在模组初始化阶段调。 */
public final class FabricPlatformRegistry implements PlatformRegistry {
    @Override
    @SuppressWarnings("unchecked")
    public <R, T extends R> Registered<T> register(ResourceKey<? extends Registry<R>> registry, String name,
                                                   Supplier<T> factory) {
        Registry<R> reg = (Registry<R>) BuiltInRegistries.REGISTRY.get(registry.location());
        if (reg == null) {
            throw new IllegalArgumentException("unknown registry " + registry.location());
        }
        ResourceLocation id = SwIds.id(name);
        T value = Registry.register(reg, id, factory.get());
        return new Entry<>(id, value);
    }

    @Override
    public CreativeModeTab.Builder creativeTabBuilder() {
        return FabricItemGroup.builder();
    }

    private record Entry<T>(ResourceLocation id, T value) implements Registered<T> {
        @Override
        public T get() {
            return value;
        }

        @Override
        public boolean isPresent() {
            return true;
        }
    }
}
