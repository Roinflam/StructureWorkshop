package pers.roinflam.structworkshop.core;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.platform.Platform;

/**
 * 四个权限节点（structworkshop.view / edit / place / admin）。默认按配置里的 OP 等级判断，
 * 装了权限插件的服可以覆盖节点。客户端收到的权限位只用来决定界面显隐，真正的判断一直在服务端。
 * 节点怎么登记、怎么查由各加载器的 Platform.hasPermission 管。
 */
public final class SwPermissions {
    private SwPermissions() {
    }

    /** 节点全名，如 structworkshop.view。 */
    public static String node(Perm perm) {
        return SwIds.MODID + "." + name(perm);
    }

    /** 节点短名（语言键 structworkshop.perm.&lt;短名&gt; 也用它）。 */
    public static String name(Perm perm) {
        return switch (perm) {
            case VIEW -> "view";
            case EDIT -> "edit";
            case PLACE -> "place";
            case ADMIN -> "admin";
        };
    }

    /** 配置里的 OP 等级；单人房主在允许时视为有权限（设计 6.7）。 */
    public static boolean defaultAllowed(ServerPlayer player, Perm perm) {
        if (player.hasPermissions(level(perm))) {
            return true;
        }
        return SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get()
                && player.server.isSingleplayerOwner(player.getGameProfile());
    }

    /** 这种权限在配置里要求的 OP 等级。 */
    public static int level(Perm perm) {
        return switch (perm) {
            case VIEW -> SwConfig.PERM_VIEW.get();
            case EDIT -> SwConfig.PERM_EDIT.get();
            case PLACE -> SwConfig.PERM_PLACE.get();
            case ADMIN -> SwConfig.PERM_ADMIN.get();
        };
    }

    public static boolean has(ServerPlayer player, Perm perm) {
        return Platform.get().hasPermission(player, node(perm), defaultAllowed(player, perm));
    }

    /** 玩家走节点，控制台 / 命令方块这类没有玩家的来源按 OP 等级。 */
    public static boolean has(CommandSourceStack source, Perm perm) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return has(player, perm);
        }
        return source.hasPermission(level(perm));
    }

    /** 该玩家拥有的权限位（{@link Perm#bit()} 的或）。 */
    public static int bits(ServerPlayer player) {
        int bits = 0;
        for (Perm p : Perm.values()) {
            if (has(player, p)) {
                bits |= p.bit();
            }
        }
        return bits;
    }
}
