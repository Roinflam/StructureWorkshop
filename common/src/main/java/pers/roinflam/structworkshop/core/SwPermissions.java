package pers.roinflam.structworkshop.core;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.platform.Platform;

// 默认按配置里的 OP 等级判断，装了权限插件的服可以覆盖节点。
// 客户端收到的权限位只用来决定界面显隐，真正的判断一直在服务端。
public final class SwPermissions {
    private SwPermissions() {
    }

    public static String node(Perm perm) {
        return SwIds.MODID + "." + name(perm);
    }

    public static String name(Perm perm) {
        return switch (perm) {
            case VIEW -> "view";
            case EDIT -> "edit";
            case PLACE -> "place";
            case ADMIN -> "admin";
        };
    }

    public static boolean defaultAllowed(ServerPlayer player, Perm perm) {
        if (player.hasPermissions(level(perm))) {
            return true;
        }
        return SwConfig.PERM_ALLOW_SINGLEPLAYER_OWNER_WITHOUT_CHEATS.get()
                && player.server.isSingleplayerOwner(player.getGameProfile());
    }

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

    public static boolean has(CommandSourceStack source, Perm perm) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return has(player, perm);
        }
        return source.hasPermission(level(perm));
    }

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
