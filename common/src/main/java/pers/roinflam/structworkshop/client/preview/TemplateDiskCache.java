package pers.roinflam.structworkshop.client.preview;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.slf4j.Logger;

// 文件名就是哈希，内容就是服务端发来的原样 .swt，所以不同服务器之间可以共用。
// 很多系统（含 NTFS 默认设置）不更新文件的访问时间，所以每次命中都把修改时间改成现在，淘汰时按修改时间排；所有方法都做磁盘 IO，调用方放到 IO 线程上跑
public final class TemplateDiskCache {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern HASH = Pattern.compile("[0-9a-f]{16}");

    private final Path dir;

    public TemplateDiskCache(Path dir) {
        this.dir = dir;
    }

    public Path dir() {
        return dir;
    }

    public static boolean validHash(String hash) {
        return hash != null && HASH.matcher(hash).matches();
    }

    private Path file(String hash) {
        return dir.resolve(hash + ".swt");
    }

    @Nullable
    public byte[] read(String hash) {
        if (!validHash(hash)) {
            return null;
        }
        Path f = file(hash);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(f);
            touch(f);
            return bytes;
        } catch (IOException e) {
            LOGGER.warn("could not read cached template {}", f, e);
            return null;
        }
    }

    public void delete(String hash) {
        if (!validHash(hash)) {
            return;
        }
        try {
            Files.deleteIfExists(file(hash));
        } catch (IOException e) {
            LOGGER.warn("could not delete cached template {}", hash, e);
        }
    }

    // 先写临时文件再改名，写一半崩了不会留下坏文件；limitBytes ≤ 0 表示不存盘
    public void write(String hash, byte[] bytes, long limitBytes) {
        if (!validHash(hash) || limitBytes <= 0 || bytes.length > limitBytes) {
            return;
        }
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve(hash + ".swt.tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, file(hash), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOGGER.warn("could not write cached template {}", hash, e);
            return;
        }
        evict(limitBytes, hash);
    }

    public int evict(long limitBytes, @Nullable String keep) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        record Entry(Path path, long size, FileTime time) {
        }
        List<Entry> all = new ArrayList<>();
        long total = 0;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.swt")) {
            for (Path p : ds) {
                try {
                    long size = Files.size(p);
                    all.add(new Entry(p, size, Files.getLastModifiedTime(p)));
                    total += size;
                } catch (IOException e) {
                }
            }
        } catch (IOException e) {
            LOGGER.warn("could not list template cache {}", dir, e);
            return 0;
        }
        if (total <= limitBytes) {
            return 0;
        }
        all.sort(Comparator.comparing(Entry::time));
        String keepName = keep == null ? null : keep + ".swt";
        int removed = 0;
        for (Entry e : all) {
            if (total <= limitBytes) {
                break;
            }
            if (e.path().getFileName().toString().equals(keepName)) {
                continue;
            }
            try {
                Files.deleteIfExists(e.path());
                total -= e.size();
                removed++;
            } catch (IOException ex) {
                LOGGER.warn("could not evict {}", e.path(), ex);
            }
        }
        return removed;
    }

    private static void touch(Path f) {
        try {
            Files.setLastModifiedTime(f, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException e) {
            // 只是影响淘汰顺序，不要紧
        }
    }
}
