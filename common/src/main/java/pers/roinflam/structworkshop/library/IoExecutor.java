package pers.roinflam.structworkshop.library;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import org.slf4j.Logger;

// 写入顺序就是提交顺序，不会两个线程同时改同一对文件。
// 测试里用 direct()：任务当场在调用线程上跑完，流程变成同步的，好断言。
public final class IoExecutor {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final @Nullable ExecutorService pool;

    private IoExecutor(@Nullable ExecutorService pool) {
        this.pool = pool;
    }

    // 线程是守护线程，进程退出不被它拖住
    public static IoExecutor create() {
        return new IoExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "structworkshop-io");
            t.setDaemon(true);
            return t;
        }));
    }

    public static IoExecutor direct() {
        return new IoExecutor(null);
    }

    public boolean isDirect() {
        return pool == null;
    }

    public void execute(Runnable task) {
        if (pool == null) {
            runLogged(task);
            return;
        }
        try {
            pool.execute(() -> runLogged(task));
        } catch (RejectedExecutionException e) {
            // 关服后还有零星的提交（例如世界生成线程最后一次 pin），直接在当前线程做完，别丢
            runLogged(task);
        }
    }

    public <T> CompletableFuture<T> submit(IoSupplier<T> task) {
        CompletableFuture<T> f = new CompletableFuture<>();
        execute(() -> {
            try {
                f.complete(task.get());
            } catch (Throwable t) {
                f.completeExceptionally(t);
            }
        });
        return f;
    }

    private static void runLogged(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException e) {
            LOGGER.error("structworkshop io task failed", e);
        }
    }

    public void shutdown() {
        if (pool == null) {
            return;
        }
        pool.shutdown();
        try {
            if (!pool.awaitTermination(30, TimeUnit.SECONDS)) {
                LOGGER.warn("structworkshop io executor did not finish within 30 s");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @FunctionalInterface
    public interface IoSupplier<T> {
        T get() throws Exception;
    }

    public static void writeAtomic(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        moveAtomic(tmp, target);
    }

    public static void moveAtomic(Path from, Path to) throws IOException {
        Files.createDirectories(to.getParent());
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException exc) throws IOException {
                try {
                    Files.deleteIfExists(d);
                } catch (DirectoryNotEmptyException ignored) {
                    // 别的线程刚好往里写了东西，留着下次再清
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static boolean deleteQuietly(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (NoSuchFileException e) {
            return false;
        } catch (IOException e) {
            LOGGER.warn("cannot delete {}: {}", file, e.toString());
            return false;
        }
    }

    public <T> CompletableFuture<T> supply(Supplier<T> task) {
        return submit(task::get);
    }
}
