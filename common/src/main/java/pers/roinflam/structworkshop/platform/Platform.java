package pers.roinflam.structworkshop.platform;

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

/** 运行环境、权限，以及加载器给实体、方块额外记的东西。服务端和客户端都能用。 */
public interface Platform {
    static Platform get() {
        return Services.PlatformHolder.INSTANCE;
    }

    // ---- 环境 ----

    /** "forge"、"neoforge"、"fabric"。 */
    String name();

    boolean isClient();

    boolean isDedicatedServer();

    boolean isDevelopment();

    boolean isModLoaded(String modId);

    /** 模组列表里的显示名；没有这个模组时为空。 */
    Optional<String> modDisplayName(String modId);

    Path gameDir();

    Path configDir();

    /** 本模组 jar 里的文件，按路径段给（如 "assets", "structworkshop", "lang", "en_us.json"）；没有时为空。 */
    Optional<Path> findOwnResource(String... path);

    // ---- 玩家 ----

    /** 节点全名如 "structworkshop.view"。fallback 是没装权限插件、插件也没设这个节点时的结果。 */
    boolean hasPermission(ServerPlayer player, String node, boolean fallback);

    boolean isFakePlayer(ServerPlayer player);

    double blockReach(Player player);

    /** 别的模组的假玩家常常没有连接，返回 null。 */
    @Nullable
    Connection connection(ServerPlayer player);

    /** 内存连接、假连接没有 netty 通道，返回 null。 */
    @Nullable
    Channel channel(Connection connection);

    // ---- 刷怪笼刷出的怪 ----

    /** spawnerPos 为 null 时只记「是刷怪笼刷的」。已发布的 Forge 版存在实体的 ForgeData 里，格式不能变。 */
    void markSpawnerMob(Entity entity, @Nullable BlockPos spawnerPos);

    /** 没记坐标时返回 null。 */
    @Nullable
    BlockPos spawnerPosOf(Entity entity);

    /** 加载器自己记的刷出方式和 {@link #markSpawnerMob} 的标记，有一个就算。 */
    boolean isSpawnerMob(Mob mob);

    // ---- 物品和方块 ----

    /** 方块实体的物品栏（不管 Container，调用方先自己判）；side 可为 null；拿不到返回 null。 */
    @Nullable
    ItemView itemView(BlockEntity blockEntity, @Nullable Direction side);

    /** 拿不到返回 null。 */
    @Nullable
    ItemView itemView(Entity entity);

    boolean isOre(BlockState state);

    /** 植物类方块：地形贴合补土时可以埋掉。 */
    boolean isPlantable(BlockState state);
}
