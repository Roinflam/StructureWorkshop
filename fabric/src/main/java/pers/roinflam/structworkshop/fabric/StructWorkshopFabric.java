package pers.roinflam.structworkshop.fabric;

import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.fml.config.ModConfig;
import pers.roinflam.structworkshop.SwEntry;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.platform.fabric.FabricConfigBackups;
import pers.roinflam.structworkshop.platform.fabric.FabricPlatformConfig;
import pers.roinflam.structworkshop.terrainfit.TerrainFitFeature;

/** 先后照 Forge 入口的构造器：注册、配置、网络、各模块登记服务，再挂事件。 */
public final class StructWorkshopFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        SwRegistries.register();
        Registry.register(BuiltInRegistries.FEATURE, TerrainFitFeature.ID, new TerrainFitFeature());

        // 配置库登记时当场读文件，回调要先挂；客户端那份配置由客户端入口登记
        FabricConfigBackups.snapshot();
        NeoForgeModConfigEvents.reloading(SwIds.MODID).register(cfg -> SwEntry.configReloaded(cfg.getSpec() == SwConfig.SPEC));
        FabricPlatformConfig.setCommon(NeoForgeConfigRegistry.INSTANCE.register(SwIds.MODID, ModConfig.Type.COMMON, SwConfig.SPEC));

        SwNetwork.register();
        SwEntry.init();
        FabricEvents.register();
        SwEntry.commonSetup();
    }
}
