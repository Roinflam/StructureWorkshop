package pers.roinflam.structworkshop.platform.neoforge;

import io.netty.channel.Channel;
import java.nio.file.Path;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.platform.ItemView;
import pers.roinflam.structworkshop.platform.Platform;

/** 只转发：每组方法的实现在各自的类里，改实现不用碰这里。 */
public final class NeoForgePlatform implements Platform {
    @Override
    public String name() {
        return "neoforge";
    }

    @Override
    public boolean isClient() {
        return NeoForgeEnvironment.isClient();
    }

    @Override
    public boolean isDedicatedServer() {
        return NeoForgeEnvironment.isDedicatedServer();
    }

    @Override
    public boolean isDevelopment() {
        return NeoForgeEnvironment.isDevelopment();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return NeoForgeEnvironment.isModLoaded(modId);
    }

    @Override
    public Optional<String> modDisplayName(String modId) {
        return NeoForgeEnvironment.modDisplayName(modId);
    }

    @Override
    public Path gameDir() {
        return NeoForgeEnvironment.gameDir();
    }

    @Override
    public Path configDir() {
        return NeoForgeEnvironment.configDir();
    }

    @Override
    public Optional<Path> findOwnResource(String... path) {
        return NeoForgeEnvironment.findOwnResource(path);
    }

    @Override
    public boolean hasPermission(ServerPlayer player, String node, boolean fallback) {
        return NeoForgePermissions.has(player, node, fallback);
    }

    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return NeoForgeEnvironment.isFakePlayer(player);
    }

    @Override
    public double blockReach(Player player) {
        return NeoForgeEnvironment.blockReach(player);
    }

    @Override
    @Nullable
    public Connection connection(ServerPlayer player) {
        return NeoForgeConnections.connection(player);
    }

    @Override
    @Nullable
    public Channel channel(Connection connection) {
        return NeoForgeConnections.channel(connection);
    }

    @Override
    public void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos) {
        NeoForgeEntityMarks.markSpawnerMob(entity, spawnerPos);
    }

    @Override
    @Nullable
    public BlockPos spawnerPosOf(Entity entity) {
        return NeoForgeEntityMarks.spawnerPosOf(entity);
    }

    @Override
    public boolean isSpawnerMob(Mob mob) {
        return NeoForgeEntityMarks.isSpawnerMob(mob);
    }

    @Override
    @Nullable
    public ItemView itemView(BlockEntity blockEntity, @Nullable Direction side) {
        return NeoForgeItemViews.of(blockEntity, side);
    }

    @Override
    @Nullable
    public ItemView itemView(Entity entity) {
        return NeoForgeItemViews.of(entity);
    }

    @Override
    public boolean isOre(BlockState state) {
        return NeoForgeBlockTraits.isOre(state);
    }

    @Override
    public boolean isPlantable(BlockState state) {
        return NeoForgeBlockTraits.isPlantable(state);
    }
}
