package pers.roinflam.structworkshop.platform.neoforge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.language.IModFileInfo;
import pers.roinflam.structworkshop.core.SwIds;

final class NeoForgeEnvironment {
    private NeoForgeEnvironment() {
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
        return player.blockInteractionRange();
    }
}
