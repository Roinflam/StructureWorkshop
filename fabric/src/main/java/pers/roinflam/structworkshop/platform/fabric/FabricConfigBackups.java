package pers.roinflam.structworkshop.platform.fabric;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwPermissions;

/**
 * 内嵌的配置库读不了配置文件时，会把整份文件改回默认值（个别值不合规格时只改这几个值），改之前只留一份
 * {@code <文件名>-1.toml.bak}，日志里一行，/sw reload 也看不出来（读到的已经是改过的文件）。这里盯着本模组的这份备份：
 * 开服、/sw reload 和每隔几秒各看一次，比上次看到的新，就拿备份和现在的文件逐项比，有值被改掉的记 WARN、告诉在线的管理员；
 * 没人在线时留着，管理员进服再说。
 */
public final class FabricConfigBackups {
    private static final Logger LOGGER = LogUtils.getLogger();
    // 配置库的备份名：-1 最新，再备份时依次挪到 -2 … -5
    private static final String NEWEST = "-1.toml.bak";
    private static final int CHECK_TICKS = 100;
    private static final int MAX_KEYS_SHOWN = 6;
    private static final int MAX_NOTICES = 8;

    private static final Map<Path, String> seen = new HashMap<>();
    private static final List<Notice> notices = new ArrayList<>();
    @Nullable
    private static MinecraftServer server;
    private static int ticks;

    private record Notice(Component text, Set<UUID> told) {
    }

    private FabricConfigBackups() {
    }

    /** 登记配置之前调：登记时当场读文件，这一次读坏了留下的备份也要算新的。 */
    public static synchronized void snapshot() {
        seen.clear();
        for (Path bak : backups()) {
            String fp = fingerprint(bak);
            if (fp != null) {
                seen.put(bak, fp);
            }
        }
    }

    public static synchronized void serverStarted(MinecraftServer s) {
        server = s;
        ticks = 0;
        check();
    }

    public static synchronized void serverStopped() {
        server = null;
        notices.clear();
    }

    public static void serverTick() {
        if (++ticks >= CHECK_TICKS) {
            ticks = 0;
            check();
        }
    }

    public static synchronized void playerJoin(ServerPlayer player) {
        if (notices.isEmpty() || !SwPermissions.has(player, Perm.ADMIN)) {
            return;
        }
        for (Notice n : notices) {
            if (n.told().add(player.getUUID())) {
                Replies.toPlayer(player, n.text(), false);
            }
        }
    }

    /** /sw reload 自己补正时备份的那份：结果里已经报了「已补正」，不再当成被重置。 */
    public static synchronized void accept(Path configFile) {
        String name = configFile.getFileName().toString();
        if (!name.endsWith(".toml")) {
            return;
        }
        Path bak = configFile.resolveSibling(name.substring(0, name.length() - ".toml".length()) + NEWEST);
        String fp = fingerprint(bak);
        if (fp != null) {
            seen.put(bak, fp);
        }
    }

    /** 主线程上调。 */
    public static synchronized void check() {
        for (Path bak : backups()) {
            String fp = fingerprint(bak);
            if (fp == null || fp.equals(seen.get(bak))) {
                continue;
            }
            seen.put(bak, fp);
            Component text = describe(bak);
            if (text == null) {
                continue;
            }
            Notice n = new Notice(text, new HashSet<>());
            if (notices.size() >= MAX_NOTICES) {
                notices.remove(0);
            }
            notices.add(n);
            if (server != null) {
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    if (SwPermissions.has(p, Perm.ADMIN) && n.told().add(p.getUUID())) {
                        Replies.toPlayer(p, text, false);
                    }
                }
            }
        }
    }

    @Nullable
    private static Component describe(Path bak) {
        String bakName = bak.getFileName().toString();
        String file = bakName.substring(0, bakName.length() - NEWEST.length()) + ".toml";
        String shown = shown(bak);
        Map<String, Object> before = read(bak);
        if (before == null) {
            LOGGER.warn("structworkshop: {} could not be parsed and was reset to defaults by the config library; "
                    + "the previous file was kept as {}", file, shown);
            return Component.translatable("structworkshop.config.reset_whole", file, shown);
        }
        Map<String, Object> now = read(bak.resolveSibling(file));
        if (now == null) {
            return null;
        }
        List<String> lost = new ArrayList<>();
        for (Map.Entry<String, Object> e : before.entrySet()) {
            if (now.containsKey(e.getKey()) && !Objects.equals(e.getValue(), now.get(e.getKey()))) {
                lost.add(e.getKey());
            }
        }
        // 只补了缺的键（比如升级后多了新设置）时备份里的值都还在，不用告诉谁
        if (lost.isEmpty()) {
            LOGGER.info("structworkshop: {} was rewritten by the config library without changing any value "
                    + "(backup {})", file, shown);
            return null;
        }
        LOGGER.warn("structworkshop: {} value(s) in {} were corrected by the config library: {}; "
                + "the previous file was kept as {}", lost.size(), file, lost, shown);
        String keys = String.join(", ", lost.subList(0, Math.min(lost.size(), MAX_KEYS_SHOWN)))
                + (lost.size() > MAX_KEYS_SHOWN ? ", ..." : "");
        return Component.translatable("structworkshop.config.reset_values", file, lost.size(), keys, shown);
    }

    /** 每个键的值，键是「节.键」；读不了返回 null。 */
    @Nullable
    private static Map<String, Object> read(Path toml) {
        try (Reader r = Files.newBufferedReader(toml, StandardCharsets.UTF_8)) {
            Map<String, Object> out = new LinkedHashMap<>();
            walk(TomlFormat.instance().createParser().parse(r), "", out);
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static void walk(UnmodifiableConfig c, String prefix, Map<String, Object> out) {
        for (UnmodifiableConfig.Entry e : c.entrySet()) {
            Object v = e.getValue();
            if (v instanceof UnmodifiableConfig sub) {
                walk(sub, prefix + e.getKey() + ".", out);
            } else {
                out.put(prefix + e.getKey(), v);
            }
        }
    }

    private static List<Path> backups() {
        List<Path> out = new ArrayList<>();
        Path dir = FabricLoader.getInstance().getConfigDir();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, SwIds.MODID + "-*" + NEWEST)) {
            ds.forEach(out::add);
        } catch (IOException | RuntimeException e) {
            LOGGER.debug("structworkshop: cannot list config backups", e);
        }
        return out;
    }

    // 只看文件属性，每 100 刻不用读一遍文件。复制出来的备份保留原文件的修改时间（Windows 上建立时间还可能沿用
    // 刚挪走的同名旧文件的），但原文件每次被改写修改时间都会变，所以新备份三项里总有一项不同
    @Nullable
    private static String fingerprint(Path p) {
        try {
            BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
            return a.creationTime().toMillis() + ":" + a.lastModifiedTime().toMillis() + ":" + a.size();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String shown(Path p) {
        Path game = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
        Path abs = p.toAbsolutePath().normalize();
        Path rel = abs.startsWith(game) ? game.relativize(abs) : abs;
        return rel.toString().replace(File.separatorChar, '/');
    }
}
