package pers.roinflam.structworkshop.library;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.PlacementMode;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TagUpgrade;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

// 内存状态只在服务端主线程上改；读盘、写盘、挪文件都排到 IoExecutor 上。每次改完调 publish() 编一份不可变快照整体换上去再通知订阅者，生成线程只读快照。
// 重载分两步：IO 线程扫描磁盘得到 ScanResult，主线程 apply 合进内存；扫描期间又改过的条目（代号 gen 变了）以内存为准跳过，免得读到还没落盘的旧文件把新改动冲掉。
public final class LibraryStore {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceKey<Level> OVERWORLD = Level.OVERWORLD;

    public static final class StoredItem {
        public final String id;
        @Nullable StructureEntry entry;
        JsonObject unknown = new JsonObject();
        int jsonLine = -1;
        boolean jsonPresent;
        boolean swtPresent;
        boolean swtBroken;
        String fileHash = "";
        List<String> missingBlocks = List.of();
        @Nullable ContainerScan.Listing containers;
        List<FieldError> readWarnings = List.of();
        List<FieldError> validation = List.of();
        int flags;
        long gen;

        StoredItem(String id) {
            this.id = id;
        }

        public @Nullable StructureEntry entry() {
            return entry;
        }

        public JsonObject unknown() {
            return unknown;
        }

        public int flags() {
            return flags;
        }

        public int jsonLine() {
            return jsonLine;
        }

        public String fileHash() {
            return fileHash;
        }

        public List<FieldError> problems() {
            List<FieldError> out = new ArrayList<>(readWarnings);
            out.addAll(validation);
            return out;
        }

        public boolean readOnly() {
            return entry == null || entry.format() > SwIds.ENTRY_FORMAT;
        }

        public boolean usable() {
            return entry != null && entry.enabled() && swtPresent && !swtBroken && !fileHash.isEmpty()
                    && fileHash.equals(entry.template().hash()) && !EntryValidator.hasErrors(validation);
        }
    }

    // 按 (路径, 大小, 修改时间) 缓存，重载时没动过的文件不再解压
    public record SwtProbe(long size, long mtime, @Nullable String hash, @Nullable String error, Vec3i dims,
                           int nonAir, int blockEntities, int entities, List<BlockPos> containers,
                           List<String> missing, int groundLayer, ContainerScan.Listing containerList) {
        public boolean ok() {
            return error == null && hash != null;
        }
    }

    public record Scanned(String id, @Nullable String originalName, boolean jsonPresent,
                          @Nullable EntryCodecs.ReadResult read, int jsonLine, boolean swtPresent,
                          @Nullable SwtProbe probe) {
    }

    public record ScanResult(List<Scanned> entries, Map<String, List<TemplateStore.Ref>> refs, Set<String> trashIds,
                             boolean full) {
    }

    // structures 为假时结构一个没变、快照还是上一份（只是分类表变了）
    public record Published(LibrarySnapshot snapshot, List<EntrySummary> upserted, List<String> removed,
                            List<RenamePair> renamed, boolean structures, boolean categories) {
    }

    public record ReloadStats(int total, int problems) {
    }

    private final FileLayout layout;
    private final IoExecutor io;
    private final Executor main;
    private final TemplateStore templates;
    private final ServerValidationContext.ContextFactory validation;
    private final Consumer<Published> onPublish;
    private @Nullable EditService edits;
    private @Nullable CategoryTable categories;

    private final Map<String, StoredItem> items = new TreeMap<>();
    private final Set<String> busy = new HashSet<>();
    private final Set<String> reserved = new HashSet<>();
    private final Set<String> newImports = new HashSet<>();
    private Set<String> trashIds = new HashSet<>();
    private final Map<Path, SwtProbe> probeCache = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger probeReads = new java.util.concurrent.atomic.AtomicInteger();
    private volatile LibrarySnapshot snapshot = LibrarySnapshot.EMPTY;
    private long version;
    private Map<String, EntrySummary> published = new HashMap<>();
    private final List<RenamePair> pendingRenames = new ArrayList<>();
    private long genCounter;

    public LibraryStore(FileLayout layout, IoExecutor io, Executor main, TemplateStore templates,
                        ServerValidationContext.ContextFactory validation, Consumer<Published> onPublish) {
        this.layout = layout;
        this.io = io;
        this.main = main;
        this.templates = templates;
        this.validation = validation;
        this.onPublish = onPublish;
    }

    // 每次发布前对账，表脏了即使结构没变也照样走到推送
    void attachCategories(CategoryTable categories) {
        this.categories = categories;
    }

    public @Nullable CategoryTable categories() {
        return categories;
    }

    void attachEdits(EditService edits) {
        this.edits = edits;
    }

    public FileLayout layout() {
        return layout;
    }

    public TemplateStore templates() {
        return templates;
    }

    public IoExecutor io() {
        return io;
    }

    public Executor main() {
        return main;
    }

    public ServerValidationContext.ContextFactory validation() {
        return validation;
    }

    public LibrarySnapshot snapshot() {
        return snapshot;
    }

    public @Nullable StoredItem get(String id) {
        return items.get(id);
    }

    public @Nullable StructureEntry entry(String id) {
        StoredItem it = items.get(id);
        return it == null ? null : it.entry;
    }

    public Collection<StoredItem> items() {
        return Collections.unmodifiableCollection(items.values());
    }

    public boolean contains(String id) {
        return items.containsKey(id);
    }

    public boolean isBusy(String id) {
        return busy.contains(id) || reserved.contains(id);
    }

    public void markBusy(String id) {
        busy.add(id);
    }

    public void clearBusy(String id) {
        busy.remove(id);
    }

    // 编号不复用回收站里的，恢复时少撞车；structures/ 里已有文件、还没重载进来的（手动拷进来的）也算占用
    public Set<String> usedIds() {
        Set<String> used = new HashSet<>(items.keySet());
        used.addAll(reserved);
        used.addAll(trashIds);
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(layout.structures())) {
            for (Path p : ds) {
                String n = p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                if (n.endsWith(".swt") || n.endsWith(".json")) {
                    used.add(n.substring(0, n.lastIndexOf('.')));
                }
            }
        } catch (IOException ignored) {
            // 目录还没建
        }
        return used;
    }

    // 磁盘上已经有同名文件（手动拷进来、还没重载）也算占用：
    // 新建、复制、恢复、导入、改 ID 写文件都是直接替换，不查这一下就会把它覆盖掉。
    boolean reserve(String id) {
        if (items.containsKey(id) || reserved.contains(id) || onDisk(id)) {
            return false;
        }
        reserved.add(id);
        return true;
    }

    boolean onDisk(String id) {
        return Files.exists(layout.swt(id)) || Files.exists(layout.json(id));
    }

    void release(String id) {
        reserved.remove(id);
    }

    void setTrashIds(Set<String> ids) {
        trashIds = new HashSet<>(ids);
    }

    void addTrashId(String id) {
        trashIds.add(id);
    }

    public @Nullable String findByName(String name, @Nullable String except) {
        String key = Ids.nameKey(name);
        if (key.isEmpty()) {
            return null;
        }
        for (StoredItem it : items.values()) {
            if (it.entry != null && !it.id.equals(except) && Ids.nameKey(it.entry.meta().name()).equals(key)) {
                return it.id;
            }
        }
        return null;
    }

    public void markNewImport(String id) {
        newImports.add(id);
    }

    public ScanResult scanAll() {
        Path dir = layout.structures();
        Map<String, boolean[]> found = new TreeMap<>();
        Map<String, String> original = new HashMap<>();
        try {
            Files.createDirectories(dir);
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
                for (Path p : ds) {
                    String name = p.getFileName().toString();
                    if (Files.isDirectory(p)) {
                        LOGGER.info("structworkshop: subfolder {} in structures/ is ignored (only one level is read)",
                                name);
                        continue;
                    }
                    int kind = name.endsWith(".json") ? 0 : name.endsWith(".swt") ? 1 : -1;
                    if (kind < 0) {
                        continue;
                    }
                    String base = name.substring(0, name.length() - (kind == 0 ? 5 : 4));
                    found.computeIfAbsent(base, k -> new boolean[2])[kind] = true;
                }
            }
        } catch (IOException e) {
            LOGGER.error("cannot list {}", dir, e);
        }
        // 不合规的文件名：清洗、去重、两个文件一起改名，原名留给 meta.name
        Set<String> taken = new HashSet<>();
        for (String base : found.keySet()) {
            if (Ids.valid(base)) {
                taken.add(base);
            }
        }
        Map<String, boolean[]> byId = new TreeMap<>();
        for (Map.Entry<String, boolean[]> e : found.entrySet()) {
            String base = e.getKey();
            if (Ids.valid(base)) {
                byId.put(base, e.getValue());
                continue;
            }
            String id = Ids.sanitize(base);
            if (taken.contains(id)) {
                String suffix = "_" + Ids.shortHash(base);
                id = (id.length() + suffix.length() > 64 ? id.substring(0, 64 - suffix.length()) : id) + suffix;
            }
            int n = 2;
            String candidate = id;
            while (taken.contains(candidate)) {
                candidate = id + "_" + n++;
            }
            id = candidate;
            try {
                if (e.getValue()[1]) {
                    IoExecutor.moveAtomic(dir.resolve(base + ".swt"), layout.swt(id));
                }
                if (e.getValue()[0]) {
                    IoExecutor.moveAtomic(dir.resolve(base + ".json"), layout.json(id));
                }
                LOGGER.info("structworkshop: renamed \"{}\" to \"{}\" (file names must match [a-z0-9_.-]{{1,64}}, not ending with a dot)",
                        base, id);
                taken.add(id);
                original.put(id, base);
                byId.put(id, e.getValue());
            } catch (IOException ex) {
                LOGGER.warn("structworkshop: cannot rename {}: {}", base, ex.toString());
            }
        }
        List<Scanned> out = new ArrayList<>();
        Map<String, List<TemplateStore.Ref>> refs = new HashMap<>();
        for (Map.Entry<String, boolean[]> e : byId.entrySet()) {
            Scanned s = scanFiles(e.getKey(), original.get(e.getKey()), e.getValue()[0], e.getValue()[1]);
            out.add(s);
            if (s.probe() != null && s.probe().ok()) {
                refs.computeIfAbsent(s.probe().hash(), k -> new ArrayList<>())
                        .add(new TemplateStore.Ref(layout.swt(s.id()), s.id(), 0));
            }
        }
        Set<String> trash = new HashSet<>();
        scanHistory(refs);
        scanTrash(refs, trash);
        return new ScanResult(out, refs, trash, true);
    }

    public ScanResult scanOne(String id) {
        boolean json = Files.isRegularFile(layout.json(id));
        boolean swt = Files.isRegularFile(layout.swt(id));
        List<Scanned> list = new ArrayList<>();
        if (json || swt) {
            list.add(scanFiles(id, null, json, swt));
        }
        return new ScanResult(list, Map.of(), Set.of(), false);
    }

    private Scanned scanFiles(String id, @Nullable String originalName, boolean json, boolean swt) {
        EntryCodecs.ReadResult read = null;
        int line = -1;
        if (json) {
            try {
                read = EntryCodecs.readJson(Files.readString(layout.json(id), StandardCharsets.UTF_8));
                StructureEntry up = TagUpgrade.entry(read.entry());
                if (up != read.entry()) {
                    read = new EntryCodecs.ReadResult(up, read.unknownTopLevel(), read.warnings());
                }
            } catch (EntryFormatException e) {
                line = Math.max(0, e.line());
                LOGGER.warn("structworkshop: {}.json is malformed (line {}): {}", id, e.line(), e.getMessage());
            } catch (IOException | RuntimeException e) {
                line = 0;
                LOGGER.warn("structworkshop: cannot read {}.json: {}", id, e.toString());
            }
        }
        SwtProbe probe = swt ? probe(layout.swt(id)) : null;
        return new Scanned(id, originalName, json, read, line, swt, probe);
    }

    private void scanHistory(Map<String, List<TemplateStore.Ref>> refs) {
        Path h = layout.history();
        if (!Files.isDirectory(h)) {
            return;
        }
        try (DirectoryStream<Path> ids = Files.newDirectoryStream(h)) {
            for (Path d : ids) {
                String sid = d.getFileName().toString();
                if (!Files.isDirectory(d) || !Ids.valid(sid)) {
                    continue;
                }
                try (DirectoryStream<Path> files = Files.newDirectoryStream(d, "*.swt")) {
                    for (Path f : files) {
                        String name = f.getFileName().toString();
                        String hash = name.substring(0, name.length() - 4);
                        if (Ids.HASH.matcher(hash).matches()) {
                            refs.computeIfAbsent(hash, k -> new ArrayList<>()).add(new TemplateStore.Ref(f, sid, 1));
                        }
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.warn("cannot list {}: {}", h, e.toString());
        }
    }

    private void scanTrash(Map<String, List<TemplateStore.Ref>> refs, Set<String> trashIds) {
        Path t = layout.trash();
        if (!Files.isDirectory(t)) {
            return;
        }
        try (DirectoryStream<Path> keys = Files.newDirectoryStream(t)) {
            for (Path d : keys) {
                String sid = Ids.trashKeyId(d.getFileName().toString());
                if (sid == null || !Files.isDirectory(d)) {
                    continue;
                }
                trashIds.add(sid);
                Path swt = d.resolve(sid + ".swt");
                if (!Files.isRegularFile(swt)) {
                    continue;
                }
                String hash = null;
                try {
                    hash = EntryCodecs.readJson(Files.readString(d.resolve(sid + ".json"), StandardCharsets.UTF_8))
                            .entry().template().hash();
                } catch (IOException | EntryFormatException | RuntimeException ignored) {
                    // JSON 坏了就退回读模板本身
                }
                if (hash == null || !Ids.HASH.matcher(hash).matches()) {
                    SwtProbe p = probe(swt);
                    hash = p.ok() ? p.hash() : null;
                }
                if (hash != null) {
                    refs.computeIfAbsent(hash, k -> new ArrayList<>()).add(new TemplateStore.Ref(swt, sid, 2));
                }
            }
        } catch (IOException e) {
            LOGGER.warn("cannot list {}: {}", t, e.toString());
        }
    }

    // 读出来的模板顺手放进内存缓存，之后预览、生成不用再读
    public SwtProbe probe(Path p) {
        long size = -1, mtime = -1;
        try {
            BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
            size = a.size();
            mtime = a.lastModifiedTime().toMillis();
        } catch (IOException ignored) {
            // 读不到属性就不走缓存
        }
        SwtProbe c = probeCache.get(p);
        if (c != null && c.size() == size && c.mtime() == mtime && size >= 0) {
            return c;
        }
        SwtProbe r;
        try {
            probeReads.incrementAndGet();
            SwTemplate t = SwTemplateIO.read(p);
            templates.put(t);
            r = probeOf(t, size, mtime);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("structworkshop: cannot read template {}", p, e);
            r = new SwtProbe(size, mtime, null, e.toString(), Vec3i.ZERO, 0, 0, 0, List.of(), List.of(), 0,
                    ContainerScan.Listing.EMPTY);
        }
        probeCache.put(p, r);
        return r;
    }

    public static SwtProbe probeOf(SwTemplate t, long size, long mtime) {
        return new SwtProbe(size, mtime, t.hash(), null, t.size(), (int) Math.min(Integer.MAX_VALUE, t.nonAirCount()),
                t.blockEntities().size(), t.entities().size(), ContainerScan.positions(t), t.meta().missingBlocks(),
                SmartAir.groundLayer(t), ContainerScan.list(t));
    }

    // 空气方式、嵌入层数由调用方给：抓取时定的，文件里看不出来
    public static StructureEntry.TemplateInfo infoOf(SwtProbe p, CaptureAir air, int groundLayer) {
        if (p.hash() == null) {
            throw new IllegalStateException("template unreadable: " + p.error());
        }
        return new StructureEntry.TemplateInfo(p.hash(), p.dims(), p.nonAir(),
                p.blockEntities(), p.entities(), air, groundLayer, p.containers(), p.missing());
    }

    public static StructureEntry withTemplatePruned(StructureEntry e, StructureEntry.TemplateInfo info) {
        StructureEntry next = e.withTemplate(info);
        StructureEntry.LootRules pruned = next.loot().pruned(info.containers());
        return pruned == next.loot() ? next : next.withLoot(pruned);
    }

    public static StructureEntry.TemplateInfo infoOf(SwTemplate t, CaptureAir air, int groundLayer) {
        return infoOf(probeOf(t, -1, -1), air, groundLayer);
    }

    void forgetProbe(Path p) {
        probeCache.remove(p);
    }

    public int probeReads() {
        return probeReads.get();
    }

    // 扫描、保存、导入时顺手算好的；清单还没算过时返回 null。主线程上调
    public @Nullable ContainerScan.Listing containersOf(String id) {
        StoredItem it = items.get(id);
        if (it == null || it.entry == null || !it.swtPresent || it.swtBroken || it.fileHash.isEmpty()) {
            return null;
        }
        return it.containers;
    }

    // 在 IO 线程上调，读一次模板文件（文件没动过就用探测缓存）；回主线程后由 acceptContainers 记下
    public @Nullable SwtProbe probeForContainers(String id) {
        SwtProbe p = probe(layout.swt(id));
        return p.ok() ? p : null;
    }

    // 模板在这期间又换过（哈希对不上）就不记，返回 false
    public boolean acceptContainers(String id, SwtProbe p) {
        StoredItem it = items.get(id);
        if (it == null || p.hash() == null || !p.hash().equals(it.fileHash)) {
            return false;
        }
        it.containers = p.containerList();
        return true;
    }

    public void forgetContainersForTest(String id) {
        StoredItem it = items.get(id);
        if (it != null) {
            it.containers = null;
            probeCache.remove(layout.swt(id));
        }
    }

    // 扫描完再比，判断扫描期间内存有没有被改过
    public Map<String, Long> gens() {
        Map<String, Long> m = new HashMap<>();
        items.forEach((k, v) -> m.put(k, v.gen));
        return m;
    }

    // 在 IO 线程上扫描并等它扫完（这时候没有别的写入）
    public ReloadStats loadInitial() {
        ScanResult scan = io.isDirect() ? scanAll() : io.supply(this::scanAll).join();
        ReloadStats stats = apply(scan, Map.of(), "");
        publish(true);
        return stats;
    }

    public void reloadAll(String by, Consumer<ReloadStats> done) {
        Map<String, Long> gens = gens();
        io.execute(() -> {
            ScanResult scan = scanAll();
            main.execute(() -> {
                ReloadStats stats = apply(scan, gens, by);
                publish(false);
                done.accept(stats);
            });
        });
    }

    public void reloadOne(String id, String by, Consumer<ReloadStats> done) {
        Map<String, Long> gens = gens();
        io.execute(() -> {
            ScanResult scan = scanOne(id);
            main.execute(() -> {
                if (scan.entries().isEmpty()) {
                    StoredItem it = items.get(id);
                    if (it != null && Objects.equals(gens.get(id), it.gen) && !busy.contains(id)) {
                        items.remove(id);
                    }
                }
                ReloadStats stats = apply(scan, gens, by);
                publish(false);
                done.accept(stats);
            });
        });
    }

    // gens 是扫描开始时各条目的代号（开服第一次为空表）。
    // 手动替换了 .swt（哈希和 JSON 不符）或手改了 .json 的条目 revision + 1 并写回，修改记录记成「全部路径」。
    public ReloadStats apply(ScanResult scan, Map<String, Long> gens, String by) {
        Set<String> seen = new HashSet<>();
        List<String> touched = new ArrayList<>();
        for (Scanned s : scan.entries()) {
            seen.add(s.id());
            StoredItem prev = items.get(s.id());
            if (prev != null && (busy.contains(s.id()) || (!gens.isEmpty() && !Objects.equals(gens.get(s.id()),
                    prev.gen)))) {
                continue;
            }
            if (prev == null && (busy.contains(s.id()) || reserved.contains(s.id()))) {
                continue;
            }
            StoredItem it = prev != null ? prev : new StoredItem(s.id());
            mergeScanned(it, s, prev != null && prev.entry != null ? prev.entry : null, by);
            if (prev == null) {
                items.put(s.id(), it);
            }
            touched.add(s.id());
        }
        if (scan.full()) {
            for (String id : new ArrayList<>(items.keySet())) {
                StoredItem it = items.get(id);
                if (!seen.contains(id) && !busy.contains(id) && (gens.isEmpty() || Objects.equals(gens.get(id),
                        it.gen))) {
                    items.remove(id);
                    if (edits != null) {
                        edits.forget(id);
                    }
                }
            }
            templates.setRefs(scan.refs());
            trashIds = new HashSet<>(scan.trashIds());
        } else {
            for (Scanned s : scan.entries()) {
                if (s.probe() != null && s.probe().ok()) {
                    templates.addRef(s.probe().hash(), new TemplateStore.Ref(layout.swt(s.id()), s.id(), 0));
                }
            }
        }
        revalidateAll();
        int problems = 0;
        for (StoredItem it : items.values()) {
            if (problemFlags(it.flags) || EntryValidator.hasErrors(it.validation)) {
                problems++;
            }
        }
        return new ReloadStats(items.size(), problems);
    }

    private static boolean problemFlags(int flags) {
        return (flags & (EntrySummary.TEMPLATE_MISSING | EntrySummary.TEMPLATE_BROKEN | EntrySummary.JSON_BROKEN
                | EntrySummary.NO_BIOME_MATCH | EntrySummary.MISSING_BLOCKS)) != 0;
    }

    private void mergeScanned(StoredItem it, Scanned s, @Nullable StructureEntry prevEntry, String by) {
        String id = s.id();
        it.jsonPresent = s.jsonPresent();
        it.swtPresent = s.swtPresent();
        SwtProbe probe = s.probe();
        it.swtBroken = probe != null && !probe.ok();
        it.fileHash = probe != null && probe.ok() ? probe.hash() : "";
        it.missingBlocks = probe != null && probe.ok() ? probe.missing() : List.of();
        it.containers = probe != null && probe.ok() ? probe.containerList() : null;
        if (s.read() != null) {
            it.jsonLine = -1;
            StructureEntry e = s.read().entry();
            it.readWarnings = s.read().warnings();
            it.unknown = s.read().unknownTopLevel();
            boolean write = false;
            boolean changed = false;
            if (!e.id().equals(id)) {
                e = e.withId(id);
                write = true;
            }
            if (s.originalName() != null && (e.meta().name().isBlank() || e.meta().name().equals(id))) {
                StructureEntry.Meta m = e.meta();
                e = e.withMeta(new StructureEntry.Meta(s.originalName(), m.description(), m.category(), m.tags(),
                        m.author(), m.notes(), m.created(), m.modified(), m.modifiedBy()));
                write = true;
            }
            if (probe != null && probe.ok() && !probe.hash().equals(e.template().hash())) {
                // 手动换了模板文件：以文件为准更新 template 段，坐标已经不是容器的单设去掉
                e = withTemplatePruned(e, infoOf(probe, e.template().airMode(), probe.groundLayer()));
                int dropped = s.read().entry().loot().overrides().size() - e.loot().overrides().size();
                if (dropped > 0) {
                    LOGGER.info("structworkshop: template of {} changed, dropped {} container setting(s) that no "
                            + "longer match a container", id, dropped);
                }
                changed = true;
            } else if (probe != null && probe.ok() && !probe.missing().equals(e.template().missingBlocks())) {
                // 模板没换，但认不认得某个方块跟着装的模组变了（或 JSON 被手改过）：缺失方块清单以模板为准
                StructureEntry.TemplateInfo t = e.template();
                e = e.withTemplate(new StructureEntry.TemplateInfo(t.hash(), t.size(), t.blocks(), t.blockEntities(),
                        t.entities(), t.airMode(), t.groundLayer(), t.containers(), probe.missing()));
                changed = true;
            }
            if (prevEntry != null && !sameContent(prevEntry, e)) {
                changed = true;
            }
            if (changed) {
                int rev = Math.max(e.revision(), prevEntry == null ? 0 : prevEntry.revision()) + 1;
                e = e.withRevision(rev);
                write = true;
                if (edits != null) {
                    edits.recordAll(id, rev, by);
                }
            }
            it.entry = e;
            if (write && e.format() <= SwIds.ENTRY_FORMAT) {
                writeJson(id, e, it.unknown);
            }
        } else if (s.jsonPresent()) {
            // 语法错：有上次读成功的版本就继续用它
            it.jsonLine = s.jsonLine();
            it.entry = prevEntry;
            it.readWarnings = List.of();
        } else {
            it.jsonLine = -1;
            it.readWarnings = List.of();
            if (probe != null && probe.ok()) {
                // 只有 .swt：生成默认参数（停用），丢个文件进来不会突然开始刷结构
                Instant now = Instant.now();
                String name = s.originalName() != null ? s.originalName() : id;
                StructureEntry e = StructureEntry.defaults(id, infoOf(probe, CaptureAir.SMART, probe.groundLayer()),
                        OVERWORLD, "", now);
                StructureEntry.Meta m = e.meta();
                e = e.withMeta(new StructureEntry.Meta(name, m.description(), m.category(), m.tags(), m.author(),
                        m.notes(), m.created(), m.modified(), ""));
                it.entry = e;
                it.unknown = new JsonObject();
                it.jsonPresent = true;
                newImports.add(id);
                writeJson(id, e, it.unknown);
                LOGGER.info("structworkshop: created default settings for {}.swt (disabled)", id);
            } else {
                it.entry = prevEntry;
            }
        }
        it.gen = ++genCounter;
    }

    static boolean sameContent(StructureEntry a, StructureEntry b) {
        return EntryCodecs.toTree(a.withRevision(0)).equals(EntryCodecs.toTree(b.withRevision(0)));
    }

    // 参数改动的唯一出口，EditService 调
    void replaceEntry(String id, StructureEntry e) {
        StoredItem it = items.get(id);
        if (it == null) {
            throw new IllegalStateException("no such entry " + id);
        }
        it.entry = e;
        it.jsonPresent = true;
        it.jsonLine = -1;
        it.readWarnings = List.of();
        it.gen = ++genCounter;
        newImports.remove(id);
        writeJson(id, e, it.unknown);
        revalidate(List.of(id));
    }

    void install(String id, StructureEntry e, JsonObject unknown, SwtProbe probe) {
        StoredItem it = items.computeIfAbsent(id, StoredItem::new);
        it.entry = e;
        it.unknown = unknown;
        it.jsonPresent = true;
        it.swtPresent = true;
        it.swtBroken = !probe.ok();
        it.fileHash = probe.ok() ? probe.hash() : "";
        it.missingBlocks = probe.ok() ? probe.missing() : List.of();
        it.containers = probe.ok() ? probe.containerList() : null;
        it.jsonLine = -1;
        it.readWarnings = List.of();
        it.gen = ++genCounter;
        reserved.remove(id);
        if (probe.ok()) {
            templates.addRef(probe.hash(), new TemplateStore.Ref(layout.swt(id), id, 0));
        }
        revalidate(List.of(id));
    }

    void removeItem(String id) {
        items.remove(id);
        newImports.remove(id);
        if (edits != null) {
            edits.forget(id);
        }
    }

    void renameItem(String from, String to, StructureEntry e) {
        StoredItem old = items.remove(from);
        StoredItem it = new StoredItem(to);
        if (old != null) {
            it.unknown = old.unknown;
            it.swtPresent = old.swtPresent;
            it.swtBroken = old.swtBroken;
            it.fileHash = old.fileHash;
            it.missingBlocks = old.missingBlocks;
        }
        it.entry = e;
        it.jsonPresent = true;
        it.gen = ++genCounter;
        items.put(to, it);
        if (newImports.remove(from)) {
            newImports.add(to);
        }
        pendingRenames.add(new RenamePair(from, to));
        if (!it.fileHash.isEmpty()) {
            templates.removeRefsTo(layout.swt(from));
            templates.addRef(it.fileHash, new TemplateStore.Ref(layout.swt(to), to, 0));
        }
        revalidate(List.of(to));
    }

    // 只更新文件侧状态，参数由 EditService 另外换
    void templateReplaced(String id, SwtProbe probe) {
        StoredItem it = items.get(id);
        if (it == null) {
            return;
        }
        it.swtPresent = true;
        it.swtBroken = !probe.ok();
        it.fileHash = probe.ok() ? probe.hash() : "";
        it.missingBlocks = probe.ok() ? probe.missing() : List.of();
        it.containers = probe.ok() ? probe.containerList() : null;
        it.gen = ++genCounter;
        if (probe.ok()) {
            templates.addRef(probe.hash(), new TemplateStore.Ref(layout.swt(id), id, 0));
        }
    }

    void writeJson(String id, StructureEntry e, JsonObject unknown) {
        String text = EntryCodecs.writeJson(e, unknown.deepCopy());
        Path target = layout.json(id);
        io.execute(() -> {
            try {
                IoExecutor.writeAtomic(target, text.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ex) {
                LOGGER.error("structworkshop: cannot write {}", target, ex);
            }
        });
    }

    public void revalidateAll() {
        revalidate(new ArrayList<>(items.keySet()));
    }

    public void revalidate(Collection<String> ids) {
        List<StructureEntry> all = new ArrayList<>();
        for (StoredItem it : items.values()) {
            if (it.entry != null) {
                all.add(it.entry);
            }
        }
        for (String id : ids) {
            StoredItem it = items.get(id);
            if (it == null) {
                continue;
            }
            if (it.entry != null) {
                List<StructureEntry> others = new ArrayList<>(all.size());
                for (StructureEntry e : all) {
                    if (!e.id().equals(id)) {
                        others.add(e);
                    }
                }
                try {
                    it.validation = List.copyOf(EntryValidator.validate(it.entry, validation.create(others)));
                } catch (RuntimeException ex) {
                    LOGGER.warn("structworkshop: validation of {} failed: {}", id, ex.toString());
                    it.validation = List.of();
                }
            } else {
                it.validation = List.of();
            }
            it.flags = flagsOf(it);
        }
    }

    private int flagsOf(StoredItem it) {
        int f = 0;
        if (!it.swtPresent) {
            f |= EntrySummary.TEMPLATE_MISSING;
        } else if (it.swtBroken) {
            f |= EntrySummary.TEMPLATE_BROKEN;
        }
        if (it.jsonLine >= 0) {
            f |= EntrySummary.JSON_BROKEN;
        }
        StructureEntry e = it.entry;
        if (e != null) {
            if (!e.naturalAllowed()) {
                f |= EntrySummary.TOO_BIG_NATURAL;
            }
            if (e.format() > SwIds.ENTRY_FORMAT) {
                f |= EntrySummary.NEWER_FORMAT;
            }
            if (newImports.contains(it.id) && !e.enabled()) {
                f |= EntrySummary.NEW_IMPORT;
            }
        }
        boolean warn = !it.readWarnings.isEmpty();
        for (FieldError fe : it.validation) {
            if ("valid.no_biome_match".equals(fe.key())) {
                f |= EntrySummary.NO_BIOME_MATCH;
            }
            if (fe.severity() == Severity.WARNING || fe.severity() == Severity.ERROR) {
                warn = true;
            }
        }
        if (warn) {
            f |= EntrySummary.HAS_WARNINGS;
        }
        if (!it.missingBlocks.isEmpty()) {
            f |= EntrySummary.MISSING_BLOCKS;
        }
        return f;
    }

    // 参数文件坏了又没有可用版本的，拿默认条目占位，只带标记
    public EntrySummary summary(StoredItem it) {
        StructureEntry e = it.entry != null ? it.entry : placeholder(it.id);
        int flags = it.flags;
        // 固定点记在世界生成那边（每个世界一份），不进 it.flags；每次出摘要时现问
        if (it.entry != null && e.placement().mode() != PlacementMode.GRID
                && SwServices.worldgen().fixedStale(e.id(), e.revision())) {
            flags |= EntrySummary.FIXED_STALE;
        }
        return EntrySummary.of(e, flags);
    }

    private static StructureEntry placeholder(String id) {
        return StructureEntry.defaults(id, StructureEntry.TemplateInfo.DEFAULT, OVERWORLD, "", Instant.EPOCH);
    }

    public List<EntrySummary> summaries() {
        List<EntrySummary> out = new ArrayList<>(items.size());
        for (StoredItem it : items.values()) {
            out.add(summary(it));
        }
        return out;
    }

    // force 用在开服第一次，哪怕库是空的也要发一份
    public void publish() {
        publish(false);
    }

    public void publish(boolean force) {
        if (categories != null) {
            List<StructureEntry> entries = new ArrayList<>(items.size());
            for (StoredItem it : items.values()) {
                if (it.entry != null) {
                    entries.add(it.entry);
                }
            }
            categories.reconcile(entries);
        }
        boolean catChanged = categories != null && categories.dirty();
        Map<String, EntrySummary> now = new LinkedHashMap<>();
        List<StructureEntry> usable = new ArrayList<>();
        Map<String, StructureEntry> all = new LinkedHashMap<>();
        for (StoredItem it : items.values()) {
            now.put(it.id, summary(it));
            if (it.entry != null) {
                all.put(it.id, it.entry);
                if (it.usable()) {
                    usable.add(it.entry);
                }
            }
        }
        List<EntrySummary> upserted = new ArrayList<>();
        for (Map.Entry<String, EntrySummary> e : now.entrySet()) {
            if (!e.getValue().equals(published.get(e.getKey()))) {
                upserted.add(e.getValue());
            }
        }
        List<String> removed = new ArrayList<>();
        Set<String> renamedFrom = new HashSet<>();
        for (RenamePair r : pendingRenames) {
            renamedFrom.add(r.from());
        }
        for (String id : published.keySet()) {
            if (!now.containsKey(id) && !renamedFrom.contains(id)) {
                removed.add(id);
            }
        }
        boolean usableChanged = !sameIds(usable, snapshot.usable()) || !usable.equals(snapshot.usable());
        boolean structChanged = force || !upserted.isEmpty() || !removed.isEmpty() || !pendingRenames.isEmpty()
                || usableChanged;
        if (!structChanged && !catChanged) {
            return;
        }
        if (!structChanged) {
            // 只动了分类表：快照、版本号都不换，世界生成也不用通知
            onPublish.accept(new Published(snapshot, List.of(), List.of(), List.of(), false, true));
            return;
        }
        version++;
        snapshot = new LibrarySnapshot(version, List.copyOf(usable), Collections.unmodifiableMap(all));
        published = now;
        List<RenamePair> renamed = List.copyOf(pendingRenames);
        pendingRenames.clear();
        onPublish.accept(new Published(snapshot, List.copyOf(upserted), List.copyOf(removed), renamed, true,
                catChanged));
    }

    private static boolean sameIds(List<StructureEntry> a, List<StructureEntry> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).id().equals(b.get(i).id())) {
                return false;
            }
        }
        return true;
    }

    public long version() {
        return version;
    }

    public void clear() {
        items.clear();
        busy.clear();
        reserved.clear();
        newImports.clear();
        pendingRenames.clear();
        published = new HashMap<>();
        snapshot = LibrarySnapshot.EMPTY;
    }

    static ResourceKey<Level> dimKey(ResourceLocation id) {
        return ResourceKey.create(Registries.DIMENSION, id);
    }
}
