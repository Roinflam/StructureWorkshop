package pers.roinflam.structworkshop.platform.fabric;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import pers.roinflam.structworkshop.core.SwIds;

final class FabricEnvironment {
    private FabricEnvironment() {
    }

    static boolean isClient() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
    }

    static boolean isDedicatedServer() {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER;
    }

    static boolean isDevelopment() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    static boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    static Optional<String> modDisplayName(String modId) {
        return FabricLoader.getInstance().getModContainer(modId).map(c -> c.getMetadata().getName());
    }

    static Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    static Optional<Path> findOwnResource(String... path) {
        return FabricLoader.getInstance().getModContainer(SwIds.MODID)
                .flatMap(c -> c.findPath(String.join("/", path)))
                .filter(Files::exists);
    }

    // 别的模组的假玩家多半不继承 Fabric 的 FakePlayer，没有连接的也算
    static boolean isFakePlayer(ServerPlayer player) {
        return player instanceof FakePlayer || FabricConnections.connection(player) == null;
    }

    // 1.20.1 原版没有触及距离属性，照原版客户端的判定：创造 5 格，其余 4.5 格
    static double blockReach(Player player) {
        return player.getAbilities().instabuild ? 5.0 : 4.5;
    }
}
