package pers.roinflam.structworkshop.platform.forge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.forgespi.language.IModFileInfo;
import pers.roinflam.structworkshop.core.SwIds;

final class ForgeEnvironment {
    private ForgeEnvironment() {
    }

    static boolean isClient() {
        return FMLEnvironment.dist.isClient();
    }

    static boolean isDedicatedServer() {
        return FMLEnvironment.dist.isDedicatedServer();
    }

    static boolean isDevelopment() {
        return !FMLEnvironment.production;
    }

    static boolean isModLoaded(String modId) {
        ModList ml = ModList.get();
        return ml != null && ml.isLoaded(modId);
    }

    static Optional<String> modDisplayName(String modId) {
        ModList ml = ModList.get();
        return ml == null ? Optional.empty()
                : ml.getModContainerById(modId).map(c -> c.getModInfo().getDisplayName());
    }

    static Path gameDir() {
        return FMLPaths.GAMEDIR.get();
    }

    static Path configDir() {
        return FMLPaths.CONFIGDIR.get();
    }

    static Optional<Path> findOwnResource(String... path) {
        ModList ml = ModList.get();
        IModFileInfo info = ml == null ? null : ml.getModFileById(SwIds.MODID);
        if (info == null) {
            return Optional.empty();
        }
        Path p = info.getFile().findResource(path);
        return Files.exists(p) ? Optional.of(p) : Optional.empty();
    }

    static boolean isFakePlayer(ServerPlayer player) {
        return player instanceof FakePlayer;
    }

    static double blockReach(Player player) {
        return player.getBlockReach();
    }
}
