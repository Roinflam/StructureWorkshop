package pers.roinflam.structworkshop.platform;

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

public interface Platform {
    static Platform get() {
        return Services.PlatformHolder.INSTANCE;
    }

    String name();

    boolean isClient();

    boolean isDedicatedServer();

    boolean isDevelopment();

    boolean isModLoaded(String modId);

    Optional<String> modDisplayName(String modId);

    Path gameDir();

    Path configDir();

    Optional<Path> findOwnResource(String... path);

    // fallback 是没装权限插件、插件也没设这个节点时的结果。
    boolean hasPermission(ServerPlayer player, String node, boolean fallback);

    boolean isFakePlayer(ServerPlayer player);

    double blockReach(Player player);

    /** 别的模组的假玩家常常没有连接，返回 null。 */
    @Nullable
    Connection connection(ServerPlayer player);

    /** 内存连接、假连接没有 netty 通道，返回 null。 */
    @Nullable
    Channel channel(Connection connection);

    // spawnerPos 为 null 时只记「是刷怪笼刷的」。Forge 版存在实体的 ForgeData 里，格式不能变。
    void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos);

    @Nullable
    BlockPos spawnerPosOf(Entity entity);

    // 加载器自己记的刷出方式和 markSpawnerMob 的标记，有一个就算。
    boolean isSpawnerMob(Mob mob);

    /** 方块实体的物品栏（不管 Container，调用方先自己判）；side 可为 null；拿不到返回 null。 */
    @Nullable
    ItemView itemView(BlockEntity blockEntity, @Nullable Direction side);

    @Nullable
    ItemView itemView(Entity entity);

    boolean isOre(BlockState state);

    /** 植物类方块：地形贴合补土时可以埋掉。 */
    boolean isPlantable(BlockState state);

    /** 把探险家指南针自己的清单包变成能直接发的包；两个加载器版编码不同。 */
    Packet<?> explorersCompassPacket(Object message) throws ReflectiveOperationException;
}
