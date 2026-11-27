package pers.roinflam.structworkshop.platform.neoforge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PlatformRegistry;
import pers.roinflam.structworkshop.platform.Registered;

/** 每种注册表一个 DeferredRegister；入口拿到模组总线后调 {@link #attach}，之后新建的也当场挂上。 */
public final class NeoForgePlatformRegistry implements PlatformRegistry {
    private static final Map<ResourceKey<?>, DeferredRegister<?>> REGISTERS = new LinkedHashMap<>();
    @Nullable
    private static IEventBus modBus;

    public static synchronized void attach(IEventBus bus) {
        if (modBus != null) {
            return;
        }
        modBus = bus;
        REGISTERS.values().forEach(r -> r.register(bus));
    }

    @Override
    @SuppressWarnings("unchecked")
    public <R, T extends R> Registered<T> register(ResourceKey<? extends Registry<R>> registry, String name,
                                                   Supplier<T> factory) {
        DeferredRegister<R> reg;
        synchronized (NeoForgePlatformRegistry.class) {
            reg = (DeferredRegister<R>) REGISTERS.computeIfAbsent(registry, k -> {
                DeferredRegister<R> created = DeferredRegister.create(registry, SwIds.MODID);
                if (modBus != null) {
                    created.register(modBus);
                }
                return created;
            });
        }
        return new Entry<>(reg.register(name, factory));
    }

    @Override
    public CreativeModeTab.Builder creativeTabBuilder() {
        return CreativeModeTab.builder();
    }

    private record Entry<R, T extends R>(DeferredHolder<R, T> object) implements Registered<T> {
        @Override
        public T get() {
            return object.get();
        }

        @Override
        public ResourceLocation id() {
            return object.getId();
        }

        @Override
        public boolean isPresent() {
            return object.isBound();
        }
    }
}
