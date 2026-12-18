package pers.roinflam.structworkshop.platform.forge;

import io.netty.channel.Channel;
import java.nio.file.Path;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;
import pers.roinflam.structworkshop.platform.ItemView;
import pers.roinflam.structworkshop.platform.Platform;

public final class ForgePlatform implements Platform {
    @Override
    public String name() {
        return "forge";
    }

    @Override
    public boolean isClient() {
        return ForgeEnvironment.isClient();
    }

    @Override
    public boolean isDedicatedServer() {
        return ForgeEnvironment.isDedicatedServer();
    }

    @Override
    public boolean isDevelopment() {
        return ForgeEnvironment.isDevelopment();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ForgeEnvironment.isModLoaded(modId);
    }

    @Override
    public Optional<String> modDisplayName(String modId) {
        return ForgeEnvironment.modDisplayName(modId);
    }

    @Override
    public Path gameDir() {
        return ForgeEnvironment.gameDir();
    }

    @Override
    public Path configDir() {
        return ForgeEnvironment.configDir();
    }

    @Override
    public Optional<Path> findOwnResource(String... path) {
        return ForgeEnvironment.findOwnResource(path);
    }

    @Override
    public boolean hasPermission(ServerPlayer player, String node, boolean fallback) {
        return ForgePermissions.has(player, node, fallback);
    }

    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return ForgeEnvironment.isFakePlayer(player);
    }

    @Override
    public double blockReach(Player player) {
        return ForgeEnvironment.blockReach(player);
    }

    @Override
    @Nullable
    public Connection connection(ServerPlayer player) {
        return ForgeConnections.connection(player);
    }

    @Override
    @Nullable
    public Channel channel(Connection connection) {
        return ForgeConnections.channel(connection);
    }

    @Override
    public void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos) {
        ForgeEntityMarks.markSpawnerMob(entity, spawnerPos);
    }

    @Override
    @Nullable
    public BlockPos spawnerPosOf(Entity entity) {
        return ForgeEntityMarks.spawnerPosOf(entity);
    }

    @Override
    public boolean isSpawnerMob(Mob mob) {
        return ForgeEntityMarks.isSpawnerMob(mob);
    }

    @Override
    @Nullable
    public ItemView itemView(BlockEntity blockEntity, @Nullable Direction side) {
        return ForgeItemViews.of(blockEntity, side);
    }

    @Override
    @Nullable
    public ItemView itemView(Entity entity) {
        return ForgeItemViews.of(entity);
    }

    @Override
    public boolean isOre(BlockState state) {
        return ForgeBlockTraits.isOre(state);
    }

    @Override
    public boolean isPlantable(BlockState state) {
        return ForgeBlockTraits.isPlantable(state);
    }

    @Override
    public Packet<?> explorersCompassPacket(Object message) throws ReflectiveOperationException {
        SimpleChannel channel = (SimpleChannel) Class.forName("com.chaosthedude.explorerscompass.ExplorersCompass")
                .getField("network").get(null);
        return channel.toVanillaPacket(message, NetworkDirection.PLAY_TO_CLIENT);
    }
}
