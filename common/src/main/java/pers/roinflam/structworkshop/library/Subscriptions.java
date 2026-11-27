package pers.roinflam.structworkshop.library;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.Limits;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.net.s2c.S2CCategories;
import pers.roinflam.structworkshop.net.s2c.S2CHello;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;

/**
 * 开着结构库界面的玩家（订阅变更推送）和每个人的权限位（设计 6.7）。
 *
 * <p>权限位的刷新不能只靠 PermissionsChangedEvent：Forge 在改 ops 表之前发它，当场算是旧值；
 * 局域网开作弊、权限插件改节点则根本不发。所以每 40 tick 给在线玩家重算一次，和上次发出去的比，
 * 变了就重发 S2CHello；失去 view 的退订、取消他的传输和长任务。事件里只把人记进「下一 tick 重算」。
 */
public final class Subscriptions {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int RECHECK_TICKS = 40;

    private final Library lib;
    private final Set<UUID> panel = new HashSet<>();
    private final Map<UUID, Integer> sentBits = new HashMap<>();
    private final Set<UUID> dirty = new HashSet<>();

    Subscriptions(Library lib) {
        this.lib = lib;
    }

    public boolean subscribed(UUID player) {
        return panel.contains(player);
    }

    /** 在线且还有 view 的订阅者，新 List，不动 panel。 */
    public List<ServerPlayer> subscribers() {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : panel) {
            ServerPlayer p = lib.player(id);
            if (p != null && SwPermissions.has(p, Perm.VIEW)) {
                out.add(p);
            }
        }
        return out;
    }

    public void setOpen(ServerPlayer player, boolean open) {
        if (open) {
            panel.add(player.getUUID());
        } else {
            panel.remove(player.getUUID());
        }
    }

    public void forget(UUID player) {
        panel.remove(player);
        sentBits.remove(player);
        dirty.remove(player);
    }

    public void clear() {
        panel.clear();
        sentBits.clear();
        dirty.clear();
    }

    public void markDirty(UUID player) {
        dirty.add(player);
    }

    /** 登录：发登录信息（协议、上限、权限位、是不是专用服）。 */
    public void login(ServerPlayer player) {
        sendHello(player, SwPermissions.bits(player));
    }

    public void resendHelloAll() {
        for (ServerPlayer p : new ArrayList<>(lib.onlinePlayers())) {
            sendHello(p, SwPermissions.bits(p));
        }
    }

    private void sendHello(ServerPlayer player, int bits) {
        sentBits.put(player.getUUID(), bits);
        boolean dedicated = lib.server != null && lib.server.isDedicatedServer();
        lib.out.send(player, new S2CHello(SwIds.PROTOCOL, Limits.fromConfig(), bits, dedicated));
    }

    /** 每 tick：先处理事件记下的人，再每 40 tick 全员比一遍。 */
    public void tick(int ticks) {
        if (!dirty.isEmpty()) {
            for (UUID id : new ArrayList<>(dirty)) {
                ServerPlayer p = lib.player(id);
                if (p != null) {
                    refresh(p);
                }
            }
            dirty.clear();
        }
        if (ticks % RECHECK_TICKS == 0) {
            for (ServerPlayer p : new ArrayList<>(lib.onlinePlayers())) {
                refresh(p);
            }
        }
    }

    /** 重算一个人的权限位；变了就重发登录信息，失去 view / edit 时收掉他手上的东西。 */
    public void refresh(ServerPlayer player) {
        int bits = SwPermissions.bits(player);
        Integer old = sentBits.get(player.getUUID());
        if (old != null && old == bits) {
            return;
        }
        sendHello(player, bits);
        UUID id = player.getUUID();
        if ((bits & Perm.VIEW.bit()) == 0) {
            panel.remove(id);
            lib.transfers.forget(id);
            lib.cancelTasks(id);
        }
        if ((bits & Perm.EDIT.bit()) == 0) {
            lib.capturer.cancel(id);
        }
    }

    /**
     * 库变化时推给订阅者；推之前再查一次 view，没有了就退订。分类表变了的先发表、再发结构变动（设计 15.2「同步」），
     * 给一个人发表出异常只记日志，不挡后面的包和别的人。
     */
    void broadcast(LibraryStore.Published p) {
        if (panel.isEmpty()) {
            return;
        }
        S2CCategories table = p.categories() ? categoriesPacket() : null;
        List<S2CLibraryChanged> packets = p.structures()
                ? split(p.snapshot().version(), p.upserted(), p.removed(), p.renamed()) : List.of();
        for (UUID id : new ArrayList<>(panel)) {
            ServerPlayer player = lib.player(id);
            if (player == null) {
                panel.remove(id);
                continue;
            }
            if (!SwPermissions.has(player, Perm.VIEW)) {
                panel.remove(id);
                continue;
            }
            if (table != null) {
                sendQuietly(player, table);
            }
            for (S2CLibraryChanged pkt : packets) {
                lib.out.send(player, pkt);
            }
        }
    }

    /** 单独给一个人发一份分类表（订阅时；有 edit 没 view 的人打开保存框时）。 */
    public void sendCategories(ServerPlayer player) {
        sendQuietly(player, categoriesPacket());
    }

    private void sendQuietly(ServerPlayer player, S2CCategories table) {
        try {
            lib.out.send(player, table);
        } catch (RuntimeException e) {
            LOGGER.error("structworkshop: cannot send the category list to {}", player.getGameProfile().getName(), e);
        }
    }

    /**
     * 现在的分类表做成包。正常进表的名字都合规，这里再滤一遍超长的、超出条数的（防手改文件），滤掉的记日志。
     */
    S2CCategories categoriesPacket() {
        CategoryTable t = lib.categories;
        List<String> custom = new ArrayList<>();
        int dropped = 0;
        for (String k : t.custom()) {
            if (k.length() > S2CCategories.MAX_CHARS || custom.size() >= S2CCategories.MAX_CUSTOM) {
                dropped++;
            } else {
                custom.add(k);
            }
        }
        if (dropped > 0) {
            LOGGER.warn("structworkshop: {} category names not sent (too long or too many)", dropped);
        }
        List<S2CCategories.Renamed> renamed = new ArrayList<>();
        for (CategoryTable.Renamed r : t.renamed()) {
            if (r.from().length() <= S2CCategories.MAX_CHARS && r.to().length() <= S2CCategories.MAX_CHARS
                    && renamed.size() < S2CCategories.MAX_RENAMED) {
                renamed.add(new S2CCategories.Renamed(r.from(), r.to()));
            }
        }
        boolean presets = SwConfig.LIBRARY_PRESET_CATEGORIES.get();
        t.presetsSent(presets);
        return new S2CCategories(presets, List.copyOf(custom), List.copyOf(renamed));
    }

    /** 按包的条数上限切成几个包，改名映射放在第一个里。 */
    static List<S2CLibraryChanged> split(long revision, List<EntrySummary> upserted, List<String> removed,
                                         List<RenamePair> renamed) {
        List<S2CLibraryChanged> out = new ArrayList<>();
        int u = 0, r = 0, n = 0;
        do {
            List<EntrySummary> us = upserted.subList(u, Math.min(upserted.size(), u + S2CLibraryChanged.MAX_UPSERTED));
            List<String> rs = removed.subList(r, Math.min(removed.size(), r + S2CLibraryChanged.MAX_REMOVED));
            List<RenamePair> ns = renamed.subList(n, Math.min(renamed.size(), n + S2CLibraryChanged.MAX_RENAMED));
            out.add(new S2CLibraryChanged(revision, List.copyOf(us), List.copyOf(rs), List.copyOf(ns)));
            u += us.size();
            r += rs.size();
            n += ns.size();
        } while (u < upserted.size() || r < removed.size() || n < renamed.size());
        return out;
    }

    /** 测试用：上次发出去的权限位。 */
    public @Nullable Integer sentBits(UUID player) {
        return sentBits.get(player);
    }
}
