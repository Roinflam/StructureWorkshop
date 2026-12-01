package pers.roinflam.structworkshop.neoforge;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ConfigTracker;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import pers.roinflam.structworkshop.SwEntry;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgeConfigBackups;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgePlatformConfig;
import pers.roinflam.structworkshop.platform.neoforge.NeoForgePlatformRegistry;

/**
 * NeoForge 1.21.1 没有 DisplayTest 了，服务器列表也不再比模组版本；没装本模组的客户端能不能进，
 * 只看载荷协商（两个载荷都是可选的）和有没有要同步的注册项（registerWandItem）。
 */
@Mod(SwIds.MODID)
public final class StructWorkshopNeoForge {
    public StructWorkshopNeoForge(IEventBus modBus, ModContainer container) {
        NeoForgePlatformRegistry.attach(modBus);
        SwRegistries.register();
        NeoForgeConfigBackups.snapshot();
        // 直接经 ConfigTracker 登记，拿到 ModConfig 给 /sw reload 重读用（ModContainer.registerConfig 不返回它）
        NeoForgePlatformConfig.setCommon(
                ConfigTracker.INSTANCE.registerConfig(ModConfig.Type.COMMON, SwConfig.SPEC, container));
        container.registerConfig(ModConfig.Type.CLIENT, SwClientConfig.SPEC);
        SwNetwork.register();
        SwEntry.init();
        NeoForgeEvents.register(modBus);
        // 不拆成 dist = CLIENT 的第二个 @Mod 类：两个入口类谁先构造 FML 不保证，客户端这段要排在 SwEntry.init 之后
        if (FMLEnvironment.dist == Dist.CLIENT) {
            NeoForgeClientEvents.register(modBus, container);
        }
    }
}
