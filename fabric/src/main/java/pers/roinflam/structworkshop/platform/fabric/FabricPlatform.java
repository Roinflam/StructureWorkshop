package pers.roinflam.structworkshop.platform.fabric;

import io.netty.channel.Channel;
import java.nio.file.Path;
import java.util.Optional;
import javax.annotation.Nullable;
import net.fabricmc.fabric.api.tag.convention.v1.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.StemGrownBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import pers.roinflam.structworkshop.platform.ItemView;
import pers.roinflam.structworkshop.platform.Platform;

public final class FabricPlatform implements Platform {
    @Override
    public String name() {
        return "fabric";
    }

    @Override
    public boolean isClient() {
        return FabricEnvironment.isClient();
    }

    @Override
    public boolean isDedicatedServer() {
        return FabricEnvironment.isDedicatedServer();
    }

    @Override
    public boolean isDevelopment() {
        return FabricEnvironment.isDevelopment();
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricEnvironment.isModLoaded(modId);
    }

    @Override
    public Optional<String> modDisplayName(String modId) {
        return FabricEnvironment.modDisplayName(modId);
    }

    @Override
    public Path gameDir() {
        return FabricEnvironment.gameDir();
    }

    @Override
    public Path configDir() {
        return FabricEnvironment.configDir();
    }

    @Override
    public Optional<Path> findOwnResource(String... path) {
        return FabricEnvironment.findOwnResource(path);
    }

    @Override
    public boolean hasPermission(ServerPlayer player, String node, boolean fallback) {
        return FabricPermissions.has(player, node, fallback);
    }

    @Override
    public boolean isFakePlayer(ServerPlayer player) {
        return FabricEnvironment.isFakePlayer(player);
    }

    @Override
    public double blockReach(Player player) {
        return FabricEnvironment.blockReach(player);
    }

    @Override
    @Nullable
    public Connection connection(ServerPlayer player) {
        return FabricConnections.connection(player);
    }

    @Override
    @Nullable
    public Channel channel(Connection connection) {
        return FabricConnections.channel(connection);
    }

    @Override
    public void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos) {
        FabricEntityMarks.markSpawnerMob(entity, spawnerPos);
    }

    @Override
    @Nullable
    public BlockPos spawnerPosOf(Entity entity) {
        return FabricEntityMarks.spawnerPosOf(entity);
    }

    @Override
    public boolean isSpawnerMob(Mob mob) {
        return FabricEntityMarks.isSpawnerMob(mob);
    }

    @Override
    @Nullable
    public ItemView itemView(BlockEntity blockEntity, @Nullable Direction side) {
        return FabricItemViews.of(blockEntity, side);
    }

    @Override
    @Nullable
    public ItemView itemView(Entity entity) {
        return FabricItemViews.of(entity);
    }

    @Override
    public boolean isOre(BlockState state) {
        return state.is(ConventionalBlockTags.ORES);
    }

    // Forge 里实现 IPlantable 的就是这七个原版类；别的模组自己实现 IPlantable 的方块在 Fabric 上认不出
    @Override
    public boolean isPlantable(BlockState state) {
        Block b = state.getBlock();
        return b instanceof BushBlock || b instanceof CactusBlock || b instanceof SugarCaneBlock
                || b instanceof BambooStalkBlock || b instanceof CropBlock || b instanceof StemGrownBlock
                || b instanceof FarmBlock;
    }

    // Fabric 版的 SyncPacket 本身就是缓冲
    @Override
    public Packet<?> explorersCompassPacket(Object message) throws ReflectiveOperationException {
        return new ClientboundCustomPayloadPacket(
                (ResourceLocation) message.getClass().getField("ID").get(null), (FriendlyByteBuf) message);
    }
}
