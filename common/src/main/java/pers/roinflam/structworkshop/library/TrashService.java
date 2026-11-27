package pers.roinflam.structworkshop.library;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntSupplier;
import java.util.regex.Matcher;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.StructureEntry;

/**
 * 回收站（设计 4.1、6.7）：删除 = 整对文件移到 trash/&lt;yyyyMMdd-HHmmss&gt;_&lt;id&gt;/，另写 deleted.json；
 * 恢复 = 移回 structures/（可换新 ID）；彻底删除 = 删目录。开服时清掉超期的回收站条目和多余的 history。
 * 内存改动在主线程，文件操作在 IO 线程；操作期间条目标成忙，别的改动先挡回去。
 */
public final class TrashService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter KEY_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** 回收站里的一项：键、原 ID、名称、谁删的、什么时候、还剩几天。 */
    public record TrashItem(String key, String id, String name, String by, long at, int daysLeft) {
    }

    /** 操作结果：成功时 id 是落地后的结构 ID（恢复时可能换了新的）；失败时 error 是语言键（不带前缀）。 */
    public record Result(boolean ok, String id, @Nullable String error, String... args) {
        static Result ok(String id) {
            return new Result(true, id, null);
        }

        static Result fail(String id, String error, String... args) {
            return new Result(false, id, error, args);
        }
    }

    private final LibraryStore store;
    private final IntSupplier keepDays;
    private final IntSupplier historyKeep;

    public TrashService(LibraryStore store, IntSupplier keepDays, IntSupplier historyKeep) {
        this.store = store;
        this.keepDays = keepDays;
        this.historyKeep = historyKeep;
    }

    private FileLayout layout() {
        return store.layout();
    }

    // ---- 删除 ----

    /** 删进回收站。revoke 为真时把这个模板在本世界标成撤销（还没放完的 piece 跳过）。 */
    public CompletableFuture<Result> delete(String id, String by, boolean revoke) {
        LibraryStore.StoredItem it = store.get(id);
        if (it == null) {
            return CompletableFuture.completedFuture(Result.fail(id, "msg.not_found", id));
        }
        if (store.isBusy(id)) {
            return CompletableFuture.completedFuture(Result.fail(id, "msg.busy"));
        }
        StructureEntry e = it.entry();
        String name = e != null ? e.meta().name() : id;
        String hash = it.fileHash();
        store.markBusy(id);
        CompletableFuture<Result> out = new CompletableFuture<>();
        String baseKey = LocalDateTime.now().format(KEY_TIME);
        store.io().execute(() -> {
            Path dir = null;
            try {
                dir = freeKeyDir(baseKey, id);
                Files.createDirectories(dir);
                Path swt = layout().swt(id);
                Path json = layout().json(id);
                if (Files.exists(swt)) {
                    IoExecutor.moveAtomic(swt, dir.resolve(id + ".swt"));
                }
                if (Files.exists(json)) {
                    IoExecutor.moveAtomic(json, dir.resolve(id + ".json"));
                }
                JsonObject meta = new JsonObject();
                meta.addProperty("id", id);
                meta.addProperty("name", name);
                meta.addProperty("by", by);
                meta.addProperty("at", Instant.now().toString());
                IoExecutor.writeAtomic(dir.resolve("deleted.json"),
                        (meta + "\n").getBytes(StandardCharsets.UTF_8));
                store.forgetProbe(swt);
            } catch (IOException | RuntimeException ex) {
                LOGGER.error("structworkshop: cannot move {} to trash", id, ex);
                Path failedDir = dir;
                store.main().execute(() -> {
                    store.clearBusy(id);
                    out.complete(Result.fail(id, "msg.io_error", String.valueOf(failedDir)));
                });
                return;
            }
            Path trashSwt = dir.resolve(id + ".swt");
            store.main().execute(() -> {
                store.clearBusy(id);
                store.removeItem(id);
                store.addTrashId(id);
                store.templates().removeRefsTo(layout().swt(id));
                if (!hash.isEmpty()) {
                    store.templates().addRef(hash, new TemplateStore.Ref(trashSwt, id, 2));
                    if (revoke) {
                        store.templates().revoke(hash, id);
                    }
                }
                store.publish();
                out.complete(Result.ok(id));
            });
        });
        return out;
    }

    private Path freeKeyDir(String baseKey, String id) {
        Path dir = layout().trash().resolve(baseKey + "_" + id);
        LocalDateTime t = LocalDateTime.parse(baseKey, KEY_TIME);
        while (Files.exists(dir)) {
            // 同一秒里删了两次同一个 ID（删了又建、又删）：时间往后挪一秒，键格式不变
            t = t.plusSeconds(1);
            dir = layout().trash().resolve(t.format(KEY_TIME) + "_" + id);
        }
        return dir;
    }

    // ---- 恢复 ----

    /** 恢复；newId 为空就用原 ID，原 ID 被占用时回 msg.id_taken，界面弹框让用户换一个。 */
    public CompletableFuture<Result> restore(String key, @Nullable String newId, String by) {
        String id = Ids.trashKeyId(key);
        if (id == null) {
            return CompletableFuture.completedFuture(Result.fail(key, "msg.bad_trash_key", key));
        }
        String target = newId == null || newId.isBlank() ? id : newId;
        if (!Ids.valid(target)) {
            return CompletableFuture.completedFuture(Result.fail(target, "valid.bad_id"));
        }
        if (!store.reserve(target)) {
            return CompletableFuture.completedFuture(Result.fail(target, "msg.id_taken", target));
        }
        CompletableFuture<Result> out = new CompletableFuture<>();
        Path dir = layout().trash().resolve(key);
        store.io().execute(() -> {
            LibraryStore.ScanResult scan;
            try {
                if (!Files.isDirectory(dir)) {
                    store.main().execute(() -> {
                        store.release(target);
                        out.complete(Result.fail(key, "msg.not_found", key));
                    });
                    return;
                }
                Path swt = dir.resolve(id + ".swt");
                Path json = dir.resolve(id + ".json");
                boolean moved = false;
                if (Files.exists(swt)) {
                    IoExecutor.moveAtomic(swt, layout().swt(target));
                    moved = true;
                }
                if (Files.exists(json)) {
                    IoExecutor.moveAtomic(json, layout().json(target));
                    moved = true;
                }
                if (!moved) {
                    // 目录里没有按键名找得到的文件（比如被手动改过名）：一个都没挪出来就别删目录，留着给人手动找回
                    LOGGER.warn("structworkshop: trash entry {} has no {}.swt / {}.json, kept as is", key, id, id);
                    store.main().execute(() -> {
                        store.release(target);
                        out.complete(Result.fail(key, "msg.not_found", key));
                    });
                    return;
                }
                IoExecutor.deleteTree(dir);
                scan = store.scanOne(target);
            } catch (IOException | RuntimeException ex) {
                LOGGER.error("structworkshop: cannot restore {}", key, ex);
                store.main().execute(() -> {
                    store.release(target);
                    out.complete(Result.fail(key, "msg.io_error", key));
                });
                return;
            }
            store.main().execute(() -> {
                store.release(target);
                store.templates().removeRefsTo(dir.resolve(id + ".swt"));
                store.apply(scan, Map.of(), by);
                LibraryStore.StoredItem it = store.get(target);
                if (it != null && it.entry() != null && !target.equals(id)) {
                    // 换了新 ID 恢复：文件里的 id 已由 apply 纠正并写回
                    LOGGER.info("structworkshop: restored {} as {}", id, target);
                }
                refreshTrashIds();
                store.publish();
                out.complete(it != null ? Result.ok(target) : Result.fail(key, "msg.not_found", key));
            });
        });
        return out;
    }

    // ---- 彻底删除 ----

    /** 彻底删除一项（key 非空）或清空回收站（key 为空）；返回删了几项。 */
    public CompletableFuture<Integer> purge(@Nullable String key) {
        CompletableFuture<Integer> out = new CompletableFuture<>();
        store.io().execute(() -> {
            List<Path> dirs = new ArrayList<>();
            if (key != null) {
                Path d = layout().trash().resolve(key);
                if (Ids.TRASH_KEY.matcher(key).matches() && Files.isDirectory(d)) {
                    dirs.add(d);
                }
            } else {
                for (TrashItem t : listNow()) {
                    dirs.add(layout().trash().resolve(t.key()));
                }
            }
            List<Path> gone = new ArrayList<>();
            for (Path d : dirs) {
                try {
                    String sid = Ids.trashKeyId(d.getFileName().toString());
                    IoExecutor.deleteTree(d);
                    gone.add(d.resolve(sid + ".swt"));
                } catch (IOException ex) {
                    LOGGER.warn("structworkshop: cannot purge {}: {}", d, ex.toString());
                }
            }
            store.main().execute(() -> {
                for (Path p : gone) {
                    store.templates().removeRefsTo(p);
                }
                refreshTrashIds();
                out.complete(gone.size());
            });
        });
        return out;
    }

    private void refreshTrashIds() {
        Set<String> ids = new HashSet<>();
        for (TrashItem t : listNow()) {
            ids.add(t.id());
        }
        store.setTrashIds(ids);
    }

    // ---- 列表 ----

    /** 读回收站目录（目录很小，主线程、IO 线程都可以直接调）。按删除时间新的在前。 */
    public List<TrashItem> listNow() {
        List<TrashItem> out = new ArrayList<>();
        Path t = layout().trash();
        if (!Files.isDirectory(t)) {
            return out;
        }
        long now = System.currentTimeMillis();
        int keep = keepDays.getAsInt();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(t)) {
            for (Path d : ds) {
                String key = d.getFileName().toString();
                Matcher m = Ids.TRASH_KEY.matcher(key);
                if (!Files.isDirectory(d) || !m.matches()) {
                    continue;
                }
                String id = m.group(2);
                String name = id, by = "";
                long at = keyTime(m.group(1));
                Path meta = d.resolve("deleted.json");
                if (Files.isRegularFile(meta)) {
                    try {
                        JsonElement el = JsonParser.parseString(Files.readString(meta, StandardCharsets.UTF_8));
                        if (el instanceof JsonObject o) {
                            name = o.has("name") ? o.get("name").getAsString() : name;
                            by = o.has("by") ? o.get("by").getAsString() : by;
                            if (o.has("at")) {
                                at = Instant.parse(o.get("at").getAsString()).toEpochMilli();
                            }
                        }
                    } catch (IOException | RuntimeException ignored) {
                        // deleted.json 坏了就用键里的时间
                    }
                } else {
                    Path json = d.resolve(id + ".json");
                    try {
                        name = EntryCodecs.readJson(Files.readString(json, StandardCharsets.UTF_8)).entry().meta().name();
                    } catch (Exception ignored) {
                        // 没有参数文件就用 ID 当名称
                    }
                }
                int left = (int) Math.max(0, keep - (now - at) / 86_400_000L);
                out.add(new TrashItem(key, id, name, by, at, left));
            }
        } catch (IOException e) {
            LOGGER.warn("cannot list {}: {}", t, e.toString());
        }
        out.sort(Comparator.comparingLong(TrashItem::at).reversed());
        return out;
    }

    private static long keyTime(String stamp) {
        try {
            return LocalDateTime.parse(stamp, KEY_TIME).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    // ---- 开服清理 ----

    /** 开服时（IO 线程）：回收站里超过 trashKeepDays 的删掉；history 里超出 historyKeep 份、又不是当前模板的删掉。 */
    public void cleanup() {
        long cutoff = System.currentTimeMillis() - keepDays.getAsInt() * 86_400_000L;
        for (TrashItem t : listNow()) {
            if (t.at() < cutoff) {
                try {
                    IoExecutor.deleteTree(layout().trash().resolve(t.key()));
                    LOGGER.info("structworkshop: purged expired trash entry {}", t.key());
                } catch (IOException e) {
                    LOGGER.warn("cannot purge {}: {}", t.key(), e.toString());
                }
            }
        }
        Path h = layout().history();
        if (!Files.isDirectory(h)) {
            return;
        }
        try (DirectoryStream<Path> ids = Files.newDirectoryStream(h)) {
            for (Path d : ids) {
                if (Files.isDirectory(d)) {
                    pruneHistory(d.getFileName().toString());
                }
            }
        } catch (IOException e) {
            LOGGER.warn("cannot list {}: {}", h, e.toString());
        }
    }

    /** 一个结构的 history 只留最新的 historyKeep 份（当前模板的哈希永远不删）。在 IO 线程上调。 */
    public void pruneHistory(String id) {
        pruneHistory(id, currentHash(id));
    }

    /**
     * 同上，current 由调用方给：换模板时参数文件里还是旧哈希（马上就要改成新的），
     * 拿它当「当前」会让刚挪进 history 的旧模板一直占着一份名额。
     */
    public void pruneHistory(String id, String current) {
        Path d = layout().history(id);
        if (!Files.isDirectory(d)) {
            return;
        }
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(d, "*.swt")) {
            ds.forEach(files::add);
        } catch (IOException e) {
            return;
        }
        files.sort(Comparator.comparingLong(TrashService::mtime).reversed());
        int keep = historyKeep.getAsInt();
        int kept = 0;
        for (Path f : files) {
            String hash = f.getFileName().toString().replace(".swt", "");
            if (hash.equals(current)) {
                continue;
            }
            if (kept < keep) {
                kept++;
                continue;
            }
            if (IoExecutor.deleteQuietly(f)) {
                store.templates().removeRefsTo(f);
            }
        }
    }

    private String currentHash(String id) {
        try {
            return EntryCodecs.readJson(Files.readString(layout().json(id), StandardCharsets.UTF_8)).entry().template()
                    .hash();
        } catch (Exception e) {
            return "";
        }
    }

    private static long mtime(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }
}
