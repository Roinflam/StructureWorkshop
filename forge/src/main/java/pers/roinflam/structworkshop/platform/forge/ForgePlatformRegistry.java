package pers.roinflam.structworkshop.platform.forge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import pers.roinflam.structworkshop.core.StartupConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.PlatformRegistry;
import pers.roinflam.structworkshop.platform.Registered;

/** 每种注册表一个 DeferredRegister；入口拿到模组总线后调 {@link #attach}，之后新建的也当场挂上。 */
public final class ForgePlatformRegistry implements PlatformRegistry {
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
        synchronized (ForgePlatformRegistry.class) {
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

    /**
     * 服务器列表里的兼容标记。服务端不注册物品时报 IGNORESERVERONLY，没装的客户端就不会把它算成「服务端多出来的模组」；
     * 开关为 true 时没装的客户端本来就进不去，照旧报版本号。客户端这边除了版本相同，也认 IGNORESERVERONLY。
     * 要在模组构造时调（取当前模组容器）。
     */
    public static void registerDisplayTest() {
        String version = ModLoadingContext.get().getActiveContainer().getModInfo().getVersion().toString();
        String supplied = StartupConfig.registerWandItem() ? version : IExtensionPoint.DisplayTest.IGNORESERVERONLY;
        ModLoadingContext.get().registerExtensionPoint(IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(() -> supplied,
                        (remote, fromNetwork) -> version.equals(remote)
                                || IExtensionPoint.DisplayTest.IGNORESERVERONLY.equals(remote)));
    }

    @Override
    public CreativeModeTab.Builder creativeTabBuilder() {
        return CreativeModeTab.builder();
    }

    private record Entry<T>(RegistryObject<T> object) implements Registered<T> {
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
            return object.isPresent();
        }
    }
}
