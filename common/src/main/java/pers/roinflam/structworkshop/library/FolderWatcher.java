package pers.roinflam.structworkshop.library;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * storage.watchFolder（默认关）：监视 structures/，有改动后等 2 秒没有新改动再重载（设计 4.5）。
 * 监视线程只记「最后一次改动的时间」，重载本身由服务端 tick 发起，库的内存状态照旧只在主线程上改。
 */
public final class FolderWatcher {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final long QUIET_NANOS = 2_000_000_000L;

    private final @Nullable WatchService service;
    private volatile long lastEvent;
    private volatile boolean pending;
    private boolean reloading;

    private FolderWatcher(@Nullable WatchService service) {
        this.service = service;
    }

    public static FolderWatcher start(Path dir) {
        try {
            Files.createDirectories(dir);
            WatchService ws = dir.getFileSystem().newWatchService();
            dir.register(ws, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY,
                    StandardWatchEventKinds.ENTRY_DELETE);
            FolderWatcher w = new FolderWatcher(ws);
            Thread t = new Thread(w::loop, "structworkshop-watch");
            t.setDaemon(true);
            t.start();
            return w;
        } catch (IOException e) {
            LOGGER.warn("structworkshop: cannot watch {}: {}", dir, e.toString());
            return new FolderWatcher(null);
        }
    }

    private void loop() {
        try {
            while (true) {
                WatchKey key = service.take();
                boolean relevant = false;
                for (var ev : key.pollEvents()) {
                    String name = String.valueOf(ev.context());
                    if (name.endsWith(".json") || name.endsWith(".swt")) {
                        relevant = true;
                    }
                }
                if (relevant) {
                    lastEvent = System.nanoTime();
                    pending = true;
                }
                if (!key.reset()) {
                    return;
                }
            }
        } catch (InterruptedException | ClosedWatchServiceException e) {
            // 关服时关掉了
        }
    }

    /** 主线程每 tick 调：安静够 2 秒、上一次重载也做完了就再重载一次。 */
    void tick(LibraryStore store) {
        if (!pending || reloading || System.nanoTime() - lastEvent < QUIET_NANOS) {
            return;
        }
        pending = false;
        reloading = true;
        store.reloadAll("", stats -> {
            reloading = false;
            LOGGER.info("structworkshop: structures/ changed on disk, reloaded {} structures", stats.total());
        });
    }

    void close() {
        if (service != null) {
            try {
                service.close();
            } catch (IOException ignored) {
                // 关服时关不掉也无所谓，线程是守护线程
            }
        }
    }
}
