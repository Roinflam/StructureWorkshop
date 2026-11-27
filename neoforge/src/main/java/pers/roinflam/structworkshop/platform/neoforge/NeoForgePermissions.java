package pers.roinflam.structworkshop.platform.neoforge;

import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionDynamicContext;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwPermissions;

/**
 * Forge 的权限节点。默认解析器就是 {@link SwPermissions#defaultAllowed}，离线查询一律不给；
 * 混合端（如 Mohist）把 PermissionAPI 接到 Bukkit 权限，那边配置里的 OP 等级不起作用、要给节点。
 */
public final class NeoForgePermissions {
    private static final PermissionNode<Boolean> VIEW = node(Perm.VIEW);
    private static final PermissionNode<Boolean> EDIT = node(Perm.EDIT);
    private static final PermissionNode<Boolean> PLACE = node(Perm.PLACE);
    private static final PermissionNode<Boolean> ADMIN = node(Perm.ADMIN);
    private static final Map<String, PermissionNode<Boolean>> BY_NAME = Map.of(
            SwPermissions.node(Perm.VIEW), VIEW, SwPermissions.node(Perm.EDIT), EDIT,
            SwPermissions.node(Perm.PLACE), PLACE, SwPermissions.node(Perm.ADMIN), ADMIN);

    private NeoForgePermissions() {
    }

    private static PermissionNode<Boolean> node(Perm perm) {
        String name = SwPermissions.name(perm);
        PermissionNode<Boolean> n = new PermissionNode<>(SwIds.MODID, name, PermissionTypes.BOOLEAN,
                (@Nullable ServerPlayer player, UUID id, PermissionDynamicContext<?>... ctx) ->
                        player != null && SwPermissions.defaultAllowed(player, perm));
        n.setInformation(Component.translatable("structworkshop.perm." + name),
                Component.translatable("structworkshop.perm." + name + ".desc"));
        return n;
    }

    public static void onGatherNodes(PermissionGatherEvent.Nodes e) {
        e.addNodes(VIEW, EDIT, PLACE, ADMIN);
    }

    // 节点自带默认解析器（同一套 OP 等级判断），fallback 在这里用不上
    static boolean has(ServerPlayer player, String node, boolean fallback) {
        return PermissionAPI.getPermission(player, nodeOf(node));
    }

    private static PermissionNode<Boolean> nodeOf(String node) {
        PermissionNode<Boolean> n = BY_NAME.get(node);
        if (n == null) {
            throw new IllegalArgumentException("unknown permission node " + node);
        }
        return n;
    }
}
