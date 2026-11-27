package pers.roinflam.structworkshop.forge;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import pers.roinflam.structworkshop.SwEntry;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.platform.forge.ForgePlatformRegistry;

@Mod(SwIds.MODID)
public final class StructWorkshopForge {
    public StructWorkshopForge() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ForgePlatformRegistry.attach(modBus);
        SwRegistries.register();
        ForgePlatformRegistry.registerDisplayTest();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, SwConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, SwClientConfig.SPEC);
        SwNetwork.register();
        SwEntry.init();
        ForgeEvents.register(modBus);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ForgeClientEvents.register(modBus));
    }
}
