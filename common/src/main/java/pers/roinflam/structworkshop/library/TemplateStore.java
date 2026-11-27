package pers.roinflam.structworkshop.library;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 模板查找（设计 4.3、5.6、5.7、5.8）：内存里按字节计的 LRU、这个世界的模板缓存
 * （&lt;存档&gt;/structworkshop/templates/&lt;hash&gt;.swt + index.json）、config 里按哈希找文件的索引，以及 pin / revoke。
 *
 * <p>任何线程都可能调进来（世界生成线程取模板、主线程发预览），所以全用并发容器；同一个哈希同时只读一次盘。
 * 查找顺序：内存 → 世界缓存 → structures/ 当前 → history/ → 回收站。读出来的模板一律核对哈希，对不上的文件跳过，
 * 这样整合包作者手动换了文件也不会拿错版本。
 */
public final class TemplateStore {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** config 里一个能按哈希找到的模板文件。order：0 当前、1 history、2 回收站，越小越先试。 */
    public record Ref(Path path, String sid, int order) {
    }

    /** index.json 里的一条：哪个结构的、第一次和最近一次用到的时间、是否撤销。 */
    public static final class WorldRec {
        volatile String sid;
        volatile long firstUsed;
        volatile long lastUsed;
        volatile boolean revoked;

        WorldRec(String sid, long firstUsed, long lastUsed, boolean revoked) {
            this.sid = sid;
            this.firstUsed = firstUsed;
            this.lastUsed = lastUsed;
            this.revoked = revoked;
        }
    }

    private final FileLayout layout;
    private final IoExecutor io;
    private final LongSupplier maxBytes;
    private final LinkedHashMap<String, SwTemplate> lru = new LinkedHashMap<>(16, 0.75f, true);
    private long lruBytes;
    private final ConcurrentHashMap<String, CompletableFuture<SwTemplate>> loading = new ConcurrentHashMap<>();
    private volatile Map<String, List<Ref>> refs = Map.of();
    private final ConcurrentHashMap<String, WorldRec> index = new ConcurrentHashMap<>();
    private final Set<String> pinned = ConcurrentHashMap.newKeySet();
    private volatile boolean indexDirty;

    public TemplateStore(FileLayout layout, IoExecutor io, LongSupplier maxBytes) {
        this.layout = layout;
        this.io = io;
        this.maxBytes = maxBytes;
    }

    // ---- 内存缓存 ----

    public synchronized @Nullable SwTemplate cached(String hash) {
        return lru.get(hash);
    }

    /** 刚写出或刚读出的模板放进缓存；比整个缓存还大的也留着（挤掉别的），不然巨型结构每个区块都要重读一遍文件。 */
    public void put(SwTemplate t) {
        if (t.hash().isEmpty()) {
            return;
        }
        long limit = maxBytes.getAsLong();
        synchronized (this) {
            SwTemplate old = lru.put(t.hash(), t);
            if (old != null) {
                lruBytes -= old.estimatedBytes();
            }
            lruBytes += t.estimatedBytes();
            Iterator<Map.Entry<String, SwTemplate>> it = lru.entrySet().iterator();
            while (lruBytes > limit && it.hasNext()) {
                Map.Entry<String, SwTemplate> e = it.next();
                if (e.getKey().equals(t.hash())) {
                    continue;
                }
                lruBytes -= e.getValue().estimatedBytes();
                it.remove();
            }
        }
    }

    public synchronized void clearMemory() {
        lru.clear();
        lruBytes = 0;
    }

    // ---- config 侧的哈希索引 ----

    /** 重新扫描库之后整体换上（主线程或 IO 线程都行）。 */
    public void setRefs(Map<String, List<Ref>> byHash) {
        Map<String, List<Ref>> copy = new ConcurrentHashMap<>();
        byHash.forEach((h, list) -> {
            List<Ref> sorted = new ArrayList<>(list);
            sorted.sort(Comparator.comparingInt(Ref::order));
            copy.put(h, List.copyOf(sorted));
        });
        refs = copy;
    }

    /** 新写出一个文件后补一条（保存、导入、恢复）；同一路径的旧记录换掉。 */
    public synchronized void addRef(String hash, Ref ref) {
        Map<String, List<Ref>> next = new ConcurrentHashMap<>(refs);
        List<Ref> list = new ArrayList<>(next.getOrDefault(hash, List.of()));
        list.removeIf(r -> r.path().equals(ref.path()));
        list.add(ref);
        list.sort(Comparator.comparingInt(Ref::order));
        next.put(hash, List.copyOf(list));
        refs = next;
    }

    /** 文件挪走或删掉之后去掉指向它的记录。 */
    public synchronized void removeRefsTo(Path path) {
        Map<String, List<Ref>> next = new ConcurrentHashMap<>();
        refs.forEach((h, list) -> {
            List<Ref> kept = new ArrayList<>();
            for (Ref r : list) {
                if (!r.path().equals(path)) {
                    kept.add(r);
                }
            }
            if (!kept.isEmpty()) {
                next.put(h, List.copyOf(kept));
            }
        });
        refs = next;
    }

    public List<Ref> refs(String hash) {
        return refs.getOrDefault(hash, List.of());
    }

    // ---- 查找 ----

    /**
     * 按哈希取模板；任何线程可调，缺时同步读盘。useWorld 为假时跳过世界缓存（没有世界、或只想看 config 里的）。
     * 找不到返回 null。
     */
    public @Nullable SwTemplate resolve(String hash, @Nullable String sid, boolean useWorld) {
        if (hash == null || !Ids.HASH.matcher(hash).matches()) {
            return null;
        }
        SwTemplate hit = cached(hash);
        if (hit != null) {
            if (useWorld) {
                touch(hash);
            }
            return hit;
        }
        CompletableFuture<SwTemplate> mine = new CompletableFuture<>();
        CompletableFuture<SwTemplate> existing = loading.putIfAbsent(hash, mine);
        if (existing != null) {
            return existing.join();
        }
        SwTemplate t = null;
        try {
            t = load(hash, sid, useWorld);
            if (t != null) {
                put(t);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("cannot load template {}: {}", hash, e.toString());
        } finally {
            mine.complete(t);
            loading.remove(hash, mine);
        }
        return t;
    }

    private @Nullable SwTemplate load(String hash, @Nullable String sid, boolean useWorld) {
        for (Path p : candidates(hash, sid, useWorld)) {
            if (!Files.isRegularFile(p)) {
                continue;
            }
            try {
                SwTemplate t = SwTemplateIO.read(p);
                if (hash.equals(t.hash())) {
                    if (useWorld && isWorldFile(p)) {
                        touch(hash);
                    }
                    return t;
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("cannot read template file {}: {}", p, e.toString());
            }
        }
        return null;
    }

    /** 读模板文件的原始字节（gzip），核对过哈希；给传输和导出用。在 IO 线程上调。 */
    public @Nullable byte[] readBytes(String hash, @Nullable String sid, boolean useWorld) {
        if (hash == null || !Ids.HASH.matcher(hash).matches()) {
            return null;
        }
        for (Path p : candidates(hash, sid, useWorld)) {
            if (!Files.isRegularFile(p)) {
                continue;
            }
            try {
                byte[] bytes = Files.readAllBytes(p);
                if (hash.equals(SwTemplateIO.hashOf(bytes))) {
                    return bytes;
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("cannot read template file {}: {}", p, e.toString());
            }
        }
        return null;
    }

    private List<Path> candidates(String hash, @Nullable String sid, boolean useWorld) {
        LinkedHashSet<Path> out = new LinkedHashSet<>();
        Path wt = layout.worldTemplates();
        if (useWorld && wt != null) {
            out.add(wt.resolve(hash + ".swt"));
        }
        List<Ref> known = refs(hash);
        for (Ref r : known) {
            if (r.order() == 0) {
                out.add(r.path());
            }
        }
        if (sid != null && Ids.valid(sid)) {
            out.add(layout.historyFile(sid, hash));
        }
        for (Ref r : known) {
            if (r.order() != 0) {
                out.add(r.path());
            }
        }
        if (sid != null && Ids.valid(sid) && known.isEmpty()) {
            // 索引还没建好（开服第一轮扫描之前）时，按 ID 猜一下当前文件
            out.add(layout.swt(sid));
        }
        return new ArrayList<>(out);
    }

    private boolean isWorldFile(Path p) {
        Path wt = layout.worldTemplates();
        return wt != null && p.startsWith(wt);
    }

    // ---- 世界缓存 ----

    /** 开服时读 index.json（主线程，文件很小）。 */
    public void loadIndex() {
        index.clear();
        pinned.clear();
        Path file = layout.worldIndex();
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!(root instanceof JsonObject obj)) {
                return;
            }
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                if (!Ids.HASH.matcher(e.getKey()).matches() || !(e.getValue() instanceof JsonObject rec)) {
                    continue;
                }
                index.put(e.getKey(), new WorldRec(str(rec, "sid"), time(rec, "firstUsed"), time(rec, "lastUsed"),
                        rec.has("revoked") && rec.get("revoked").getAsBoolean()));
                pinned.add(e.getKey());
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("cannot read {}: {}", file, e.toString());
        }
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    private static long time(JsonObject o, String k) {
        try {
            return o.has(k) ? Instant.parse(o.get(k).getAsString()).toEpochMilli() : 0L;
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    /** 有改动才写；在主线程调用，真正的写排到 IO 线程上。 */
    public void flushIndex() {
        Path file = layout.worldIndex();
        if (!indexDirty || file == null) {
            return;
        }
        indexDirty = false;
        JsonObject root = new JsonObject();
        new TreeMap<>(index).forEach((h, r) -> {
            JsonObject o = new JsonObject();
            o.addProperty("sid", r.sid);
            o.addProperty("firstUsed", Instant.ofEpochMilli(r.firstUsed).toString());
            o.addProperty("lastUsed", Instant.ofEpochMilli(r.lastUsed).toString());
            o.addProperty("revoked", r.revoked);
            root.add(h, o);
        });
        byte[] bytes = (root + "\n").getBytes(StandardCharsets.UTF_8);
        io.execute(() -> {
            try {
                IoExecutor.writeAtomic(file, bytes);
            } catch (IOException e) {
                LOGGER.warn("cannot write {}: {}", file, e.toString());
            }
        });
    }

    private void touch(String hash) {
        WorldRec r = index.get(hash);
        if (r != null) {
            long now = System.currentTimeMillis();
            // 只在跨过一小时时才记脏，免得世界生成每取一次模板就重写一遍 index.json
            if (now - r.lastUsed > 3_600_000L) {
                r.lastUsed = now;
                indexDirty = true;
            }
        }
    }

    /**
     * 起点刚定下时由世界生成线程调用：把这个哈希的模板字节原样复制进世界缓存，每个世界每个哈希只复制一次。
     * 复制在 IO 线程上做，不阻塞生成。
     */
    public void pin(String hash) {
        Path wt = layout.worldTemplates();
        if (wt == null || hash == null || !Ids.HASH.matcher(hash).matches()) {
            return;
        }
        if (!pinned.add(hash)) {
            touch(hash);
            return;
        }
        io.execute(() -> copyIntoWorld(hash, wt));
    }

    private void copyIntoWorld(String hash, Path wt) {
        Path target = wt.resolve(hash + ".swt");
        long now = System.currentTimeMillis();
        String sid = "";
        List<Ref> known = refs(hash);
        if (!known.isEmpty()) {
            sid = known.get(0).sid();
        }
        if (!Files.isRegularFile(target)) {
            byte[] bytes = null;
            for (Ref r : known) {
                try {
                    byte[] b = Files.readAllBytes(r.path());
                    if (hash.equals(SwTemplateIO.hashOf(b))) {
                        bytes = b;
                        sid = r.sid();
                        break;
                    }
                } catch (IOException | RuntimeException ignored) {
                    // 换下一个候选
                }
            }
            if (bytes == null) {
                LOGGER.warn("template {} not found in config, world cache not written", hash);
                pinned.remove(hash);
                return;
            }
            try {
                IoExecutor.writeAtomic(target, bytes);
            } catch (IOException e) {
                LOGGER.warn("cannot write world template {}: {}", target, e.toString());
                pinned.remove(hash);
                return;
            }
        }
        String fsid = sid;
        index.compute(hash, (h, old) -> old == null ? new WorldRec(fsid, now, now, false) : old);
        indexDirty = true;
    }

    public boolean isRevoked(String hash) {
        WorldRec r = index.get(hash);
        return r != null && r.revoked;
    }

    /** 删除结构时选了「撤销本世界中还没放完的」：标 revoked，生成侧跳过对应 piece。 */
    public void revoke(String hash, String sid) {
        if (layout.worldTemplates() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        index.compute(hash, (h, old) -> {
            WorldRec r = old != null ? old : new WorldRec(sid, now, now, false);
            r.revoked = true;
            return r;
        });
        indexDirty = true;
    }

    /** /sw cache prune &lt;天&gt;：删掉世界缓存里这么多天没用过的模板，返回删了几个。在 IO 线程上调。 */
    public int prune(int days) {
        Path wt = layout.worldTemplates();
        if (wt == null) {
            return 0;
        }
        long cutoff = System.currentTimeMillis() - days * 86_400_000L;
        int n = 0;
        for (Map.Entry<String, WorldRec> e : new ArrayList<>(index.entrySet())) {
            if (e.getValue().lastUsed < cutoff) {
                if (IoExecutor.deleteQuietly(wt.resolve(e.getKey() + ".swt"))) {
                    n++;
                }
                index.remove(e.getKey());
                pinned.remove(e.getKey());
                synchronized (this) {
                    SwTemplate old = lru.remove(e.getKey());
                    if (old != null) {
                        lruBytes -= old.estimatedBytes();
                    }
                }
            }
        }
        indexDirty = true;
        return n;
    }

    public int worldCacheSize() {
        return index.size();
    }
}
