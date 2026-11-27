package pers.roinflam.structworkshop.client.selection;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.SelectionBox;
import pers.roinflam.structworkshop.net.s2c.S2CSelection;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.service.SelectionClient;

/**
 * 客户端这边的选区：服务端说了算，这里只存最近一次 S2CSelection 的结果，外加几样只给画面用的东西
 * （最近一次改动的时间、只设了一个点时准星指着的方块、本机成功保存过几次）。
 * 只在客户端主线程读写（网络包的 handle 在主线程，渲染也在主线程）。
 */
public final class ClientSelection implements SelectionClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ClientSelection INSTANCE = new ClientSelection();

    @Nullable
    private SelectionBox box;
    private long changedAt = Long.MIN_VALUE;
    /** 只设了一个点时，准星（含远距离）指着的方块；虚影盒画到这里。每 tick 更新一次。 */
    @Nullable
    private BlockPos ghostTarget;

    private int savedCount = -1;

    private ClientSelection() {
    }

    /** 两个点都没设时返回空；否则返回选区（可能只设了一个点）。 */
    @Override
    public @Nullable SelectionBox current() {
        SelectionBox b = box;
        if (b == null || (b.p1() == null && b.p2() == null)) {
            return null;
        }
        return b;
    }

    @Override
    public void onSelection(S2CSelection msg) {
        SelectionBox next = msg.toBox();
        if (!next.equals(box)) {
            box = next;
            changedAt = Util.getMillis();
        }
    }

    /** 选区最近一次变化的时间（Util.getMillis），从没变过是 Long.MIN_VALUE。 */
    public long changedAt() {
        return changedAt;
    }

    @Nullable
    public BlockPos ghostTarget() {
        return ghostTarget;
    }

    void setGhostTarget(@Nullable BlockPos pos) {
        ghostTarget = pos;
    }

    /** 断开连接时清空；选区本来就不跨连接保留（服务端在玩家退出时也清掉）。 */
    public void reset() {
        box = null;
        changedAt = Long.MIN_VALUE;
        ghostTarget = null;
    }

    // ---- 本机成功保存的次数：HUD 的按键提示在 AUTO 模式下保存过 3 次以后收成一行 ----

    /**
     * 保存成功了记一次。保存框收到 OK 的 S2CSaveResult 时调用；
     * 次数存在游戏目录的 structworkshop/client_state.properties，换存档、换服务器都算数。
     */
    @Override
    public void onSaveSucceeded() {
        int n = savedCount() + 1;
        savedCount = n;
        writeState(n);
    }

    public int savedCount() {
        if (savedCount < 0) {
            savedCount = readState();
        }
        return savedCount;
    }

    private static Path statePath() {
        return Platform.get().gameDir().resolve("structworkshop").resolve("client_state.properties");
    }

    private static int readState() {
        Path p = statePath();
        if (!Files.isRegularFile(p)) {
            return 0;
        }
        Properties props = new Properties();
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            props.load(r);
            return Math.max(0, Integer.parseInt(props.getProperty("saves", "0").trim()));
        } catch (IOException | NumberFormatException e) {
            LOGGER.warn("could not read {}", p, e);
            return 0;
        }
    }

    private static void writeState(int saves) {
        Path p = statePath();
        Properties props = new Properties();
        props.setProperty("saves", Integer.toString(saves));
        try {
            Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
                props.store(w, "Structure Workshop client state");
            }
        } catch (IOException e) {
            LOGGER.warn("could not write {}", p, e);
        }
    }
}
