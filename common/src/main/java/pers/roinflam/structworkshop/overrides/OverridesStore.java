package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.FitChoice;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.PlacementKind;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.WorkshopStage;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.BiomeMode;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Biomes;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Global;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolAdd;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.Rings;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.SetRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.StructureRecord;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.TemplateRecord;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.service.OverridesApi;

/**
 * overrides.json 在内存里的那张表。只在服务端主线程上改，改完编一份不可变快照 volatile 换上，再排到 IO 线程写盘。
 * 修订号不落盘：开服时全是 0，每条记录、每个路径变了就取全表计数器的新值，删掉的记录也留着自己的号。
 */
public final class OverridesStore implements OverridesApi {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int SUBSTITUTES_PER_STAGE = 32;
    // submitInternal 里写模板顶替记录用的路径前缀：templates.<模板ID> → {"entry", "hash"}，null 删掉
    public static final String TEMPLATES_PREFIX = "templates.";

    /** 运行中哪些改动要重启后才生效；默认按路径表和基线里的摆放种类判，套用那一层会换成更细的。 */
    @FunctionalInterface
    public interface RestartPolicy {
        boolean restart(NativeKind kind, ResourceLocation id, String path);
    }

    private final Path file;
    private final Path broken;
    private final Path backup;
    private final IoExecutor io;

    private Global global = Global.DEFAULT;
    private final Map<ResourceLocation, SetRecord> sets = new TreeMap<>();
    private final Map<ResourceLocation, StructureRecord> structures = new TreeMap<>();
    private final Map<ResourceLocation, TemplateRecord> templates = new TreeMap<>();
    private final Map<ResourceLocation, PoolRecord> pools = new TreeMap<>();
    // 原结构 → 承载结构，落盘
    private final Map<ResourceLocation, ResourceLocation> carriers = new TreeMap<>();

    private long counter;
    private final Map<String, Long> recordRevs = new HashMap<>();
    private final Map<String, Long> pathRevs = new HashMap<>();
    // 这次运行里改过、要等重启的路径：kind|id → 路径
    private final Map<String, Set<String>> pendingRestart = new HashMap<>();

    private volatile OverridesSnapshot data = OverridesSnapshot.EMPTY;
    private volatile OverridesSnapshot published = OverridesSnapshot.EMPTY;
    private volatile boolean available = true;
    private BaselineData baseline = BaselineData.EMPTY;
    // 基线到了才分新的承载编号：之前分的话，基线里已经没有的结构也会占号，和早先按基线筛过的编号对不上
    private boolean baselineSet;
    private RestartPolicy restartPolicy = this::defaultRestart;
    private volatile Predicate<ResourceLocation> lockedSets = id -> false;
    private Function<String, StructureEntry> entries = OverridesStore::libraryEntry;

    private final List<String> loadWarnings = new ArrayList<>();
    private boolean loadedBroken;
    private boolean brokenNoticePending;
    // 开服时文件在却读不出来（被占用、没权限、编码不对），不是内容坏
    private boolean readFailed;
    // 读不出来又没能复制留底：在 /sw reload 读成功之前一律不写文件，免得拿空表盖掉原文件
    private boolean writeBlocked;
    private @Nullable Path brokenCopy;

    public OverridesStore(Path file, Path broken, Path backup, IoExecutor io) {
        this.file = file;
        this.broken = broken;
        this.backup = backup;
        this.io = io;
    }

    private static @Nullable StructureEntry libraryEntry(String id) {
        LibrarySnapshot s = SwServices.library().snapshot();
        return s.all().get(id);
    }


    /**
     * 开服时当场读完。内容坏了改名成 .broken，按空表开服；读不出来就复制一份 .broken 留底再按空表开服，
     * 连复制都不行就不再写这个文件。
     */
    public void load() {
        readFailed = false;
        writeBlocked = false;
        brokenCopy = null;
        ReadAttempt r = readText();
        if (r.error() != null) {
            loadWarnings.clear();
            clearTables();
            loadWarnings.add("cannot read file: " + r.error().getMessage());
            readFailed = true;
            brokenNoticePending = true;
            brokenCopy = onIo(this::copyBroken);
            if (brokenCopy == null) {
                writeBlocked = true;
                LOGGER.error("structworkshop: cannot read {} and cannot copy it aside either; starting without changes "
                        + "and NOT writing the file until /sw reload reads it successfully", file, r.error());
            } else {
                LOGGER.error("structworkshop: cannot read {}, copied it to {} and starting without changes", file,
                        brokenCopy.getFileName(), r.error());
            }
        } else {
            applyText(r.text());
        }
        publish(false);
    }

    private record ReadAttempt(@Nullable String text, @Nullable Exception error) {
    }

    private ReadAttempt readText() {
        try {
            return new ReadAttempt(io.isDirect() ? readFile() : io.supply(() -> {
                try {
                    return readFile();
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }).join(), null);
        } catch (Exception e) {
            Throwable t = e;
            while ((t instanceof RuntimeException) && t.getCause() != null) {
                t = t.getCause();
            }
            return new ReadAttempt(null, t instanceof Exception ex ? ex : e);
        }
    }

    private void applyText(@Nullable String text) {
        loadWarnings.clear();
        clearTables();
        if (text != null) {
            OverrideCodec.ReadResult r = OverrideCodec.read(text);
            loadWarnings.addAll(r.warnings());
            if (r.broken()) {
                loadedBroken = true;
                brokenNoticePending = true;
                brokenCopy = onIo(this::moveBroken);
                if (brokenCopy == null) {
                    writeBlocked = true;
                    LOGGER.error("structworkshop: {} is broken ({}) and cannot be moved aside; starting without "
                            + "changes and NOT writing the file until /sw reload", file, r.warnings());
                } else {
                    LOGGER.error("structworkshop: {} is broken ({}), moved to {} and starting without changes", file,
                            r.warnings(), brokenCopy.getFileName());
                }
            } else {
                OverridesSnapshot s = r.data();
                global = s.global();
                sets.putAll(s.sets());
                structures.putAll(s.structures());
                templates.putAll(s.templates());
                pools.putAll(s.pools());
                carriers.putAll(s.carriers());
                for (String w : r.warnings()) {
                    LOGGER.warn("structworkshop: overrides.json: {}", w);
                }
            }
        }
    }

    private @Nullable String readFile() throws IOException {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    private @Nullable Path moveBroken() {
        Path to = freeBrokenPath();
        try {
            Files.move(file, to);
            return to;
        } catch (IOException e) {
            LOGGER.error("structworkshop: cannot rename {} to {}", file, to, e);
            return null;
        }
    }

    private @Nullable Path copyBroken() {
        Path to = freeBrokenPath();
        try {
            Files.copy(file, to);
            return to;
        } catch (IOException e) {
            LOGGER.error("structworkshop: cannot copy {} to {}", file, to, e);
            return null;
        }
    }

    // 已经有 .broken 的不覆盖（那可能是上一回出事时留下的唯一原件），往后接 .1、.2……
    private Path freeBrokenPath() {
        Path p = broken;
        for (int i = 1; Files.exists(p) && i < 1000; i++) {
            p = broken.resolveSibling(broken.getFileName() + "." + i);
        }
        return p;
    }

    private <T> T onIo(java.util.function.Supplier<T> task) {
        return io.isDirect() ? task.get() : io.supply(task).join();
    }

    /**
     * 手改文件后 /sw reload：照开服的办法重读，修订号接着往上走，变了的记录都换新号。
     * 文件读不出来时什么都不动（内存里的表照旧生效），返回原因；读成功返回 null。
     */
    public @Nullable String reload() {
        ReadAttempt r = readText();
        if (r.error() != null) {
            LOGGER.error("structworkshop: /sw reload cannot read {}, keeping the changes already in effect", file,
                    r.error());
            return String.valueOf(r.error().getMessage());
        }
        readFailed = false;
        writeBlocked = false;
        brokenCopy = null;
        Map<String, JsonObject> before = flatAll();
        applyText(r.text());
        Map<String, JsonObject> after = flatAll();
        Set<String> keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        for (String k : keys) {
            JsonObject a = before.getOrDefault(k, new JsonObject());
            JsonObject b = after.getOrDefault(k, new JsonObject());
            if (a.equals(b)) {
                continue;
            }
            Set<String> paths = new LinkedHashSet<>();
            for (String p : union(a.keySet(), b.keySet())) {
                if (!Objects.equals(a.get(p), b.get(p))) {
                    paths.add(p);
                }
            }
            bump(k, paths);
            int bar = k.indexOf('|');
            NativeKind kind = NativeKind.valueOf(k.substring(0, bar));
            ResourceLocation id = ResourceLocation.tryParse(k.substring(bar + 1));
            if (id != null) {
                for (String p : paths) {
                    if (restartPolicy.restart(kind, id, p)) {
                        pendingRestart.computeIfAbsent(k, x -> new LinkedHashSet<>()).add(p);
                    }
                }
            }
        }
        publish(false);
        return null;
    }

    public void stopped() {
        io.shutdown();
    }

    private void clearTables() {
        global = Global.DEFAULT;
        sets.clear();
        structures.clear();
        templates.clear();
        pools.clear();
        carriers.clear();
        loadedBroken = false;
    }


    public void setBaseline(BaselineData b) {
        baseline = b == null ? BaselineData.EMPTY : b;
        baselineSet = true;
        publish(false);
    }

    public BaselineData baseline() {
        return baseline;
    }

    /** natives.enabled 关着或自检不可用时为 false：改动表照常读进来给界面看，但不对外发、不收提交。 */
    public void setAvailable(boolean v) {
        if (available != v) {
            available = v;
            publish(false);
        }
    }

    public boolean available() {
        return available;
    }

    public void setRestartPolicy(@Nullable RestartPolicy p) {
        restartPolicy = p == null ? this::defaultRestart : p;
    }

    /** 摆放参数由别的模组接管的集：玩家改这些集的摆放和权重直接拒绝（改了也到不了生成）。 */
    public void setLockedSets(@Nullable Predicate<ResourceLocation> p) {
        lockedSets = p == null ? id -> false : p;
    }

    /** 测试里不经过结构库找顶替用的条目。 */
    public void setEntryLookup(Function<String, StructureEntry> lookup) {
        entries = lookup;
    }

    /** 结构库变了：顶替用的条目可能删了或换了时机，重算顶替规则，变了才重发。 */
    public void libraryChanged() {
        if (structures.values().stream().noneMatch(r -> r.replacedBy() != null)) {
            return;
        }
        boolean assigned = baselineSet && assignCarriers();
        if (assigned || !computeSubstitutes().equals(data.substitutes())) {
            counter++;
            publish(assigned);
        }
    }


    /** 表里的全部内容（不管可不可用），给清单和详情看。 */
    public OverridesSnapshot data() {
        return data;
    }

    public long revision() {
        return data.revision();
    }

    public long recordRev(NativeKind kind, ResourceLocation id) {
        return recordRevs.getOrDefault(key(kind, id), 0L);
    }

    public List<String> loadWarnings() {
        return List.copyOf(loadWarnings);
    }

    public boolean loadedBroken() {
        return loadedBroken;
    }

    public boolean readFailed() {
        return readFailed;
    }

    /** 为 true 时改动一律不收：原文件读不出来、也没能留底，写盘会把它盖掉。 */
    public boolean writeBlocked() {
        return writeBlocked;
    }

    /** 这次开服留底的 .broken 文件名（可能带序号），没有为 null。 */
    public @Nullable String brokenFileName() {
        return brokenCopy == null ? null : brokenCopy.getFileName().toString();
    }

    /** 文件坏了这件事只提示一次：第一个来问的拿到 true。 */
    public boolean takeBrokenNotice() {
        boolean v = brokenNoticePending;
        brokenNoticePending = false;
        return v;
    }

    public Set<String> pendingRestart(NativeKind kind, ResourceLocation id) {
        Set<String> s = pendingRestart.get(key(kind, id));
        return s == null ? Set.of() : Set.copyOf(s);
    }

    public boolean anyPendingRestart() {
        return pendingRestart.values().stream().anyMatch(s -> !s.isEmpty());
    }

    /** 这条记录现在的扁平样子（路径 → 值），和 C2SNativeEdit.changesJson 同一种写法。没有记录是空对象。 */
    public JsonObject recordJson(NativeKind kind, ResourceLocation id) {
        return switch (kind) {
            case SET -> Flat.of(sets.getOrDefault(id, SetRecord.EMPTY));
            case STRUCTURE -> Flat.of(structures.getOrDefault(id, StructureRecord.EMPTY));
            case GLOBAL -> Flat.of(global);
            case POOL -> Flat.of(pools.getOrDefault(id, PoolRecord.EMPTY));
        };
    }


    @Override
    public FitChoice terrainFit(ResourceLocation structureId) {
        return published.terrainFit(structureId);
    }

    @Override
    public OverridesSnapshot snapshot() {
        return published;
    }

    @Override
    public float setScale(ResourceLocation setId) {
        return published.setScale(setId);
    }

    @Override
    public float ownScale(float entryScale) {
        return published.ownScale(entryScale);
    }

    @Override
    public boolean ringsScaled() {
        return published.global().rings();
    }

    @Override
    public @Nullable SubRule substituteRule(Holder<Structure> carrier) {
        return carrier.unwrapKey().map(k -> published.substitute(k.location())).orElse(null);
    }


    @Override
    public EditResult submit(@Nullable ServerPlayer by, NativeKind kind, ResourceLocation id, long baseRev,
                             boolean force, JsonObject changes) {
        if (!available || writeBlocked) {
            return EditResult.UNAVAILABLE;
        }
        Perm need = kind == NativeKind.GLOBAL ? Perm.ADMIN : Perm.EDIT;
        if (by != null && !SwPermissions.has(by, need)) {
            return EditResult.of(NativeEditStatus.DENIED);
        }
        return edit(kind, id, baseRev, force, changes, true);
    }

    @Override
    public EditResult submitInternal(NativeKind kind, ResourceLocation id, JsonObject changes) {
        if (writeBlocked) {
            return EditResult.UNAVAILABLE;
        }
        return edit(kind, id, 0L, true, changes, false);
    }

    private EditResult edit(NativeKind kind, ResourceLocation id, long baseRev, boolean force, JsonObject changes,
                            boolean fromPlayer) {
        if (kind == NativeKind.GLOBAL && !id.equals(C2SNativeEdit.GLOBAL_ID)) {
            return EditResult.of(NativeEditStatus.NOT_FOUND);
        }
        if (fromPlayer && !known(kind, id) && !hasRecord(kind, id)) {
            return EditResult.of(NativeEditStatus.NOT_FOUND);
        }
        JsonObject ch = changes;
        if (!fromPlayer && ch.keySet().stream().anyMatch(p -> p.startsWith(TEMPLATES_PREFIX))) {
            ch = ch.deepCopy();
            for (String p : List.copyOf(ch.keySet())) {
                if (p.startsWith(TEMPLATES_PREFIX)) {
                    putTemplate(p.substring(TEMPLATES_PREFIX.length()), ch.remove(p));
                }
            }
            if (ch.size() == 0) {
                return EditResult.ok(counter, List.of());
            }
        }
        List<FieldError> errors = new ArrayList<>(OverridePaths.validate(kind, ch));
        JsonObject current = recordJson(kind, id);
        JsonObject next = Flat.apply(current, ch);
        if (errors.isEmpty()) {
            errors.addAll(contextErrors(kind, id, ch, next, fromPlayer));
        }
        if (!errors.isEmpty()) {
            return new EditResult(NativeEditStatus.INVALID, recordRev(kind, id), errors, List.of(), null, List.of());
        }
        String k = key(kind, id);
        long rev = recordRevs.getOrDefault(k, 0L);
        boolean merged = false;
        if (!force && baseRev != rev) {
            if (baseRev > rev) {
                return new EditResult(NativeEditStatus.CONFLICT, rev, List.of(), List.copyOf(ch.keySet()), current,
                        List.of());
            }
            List<String> conflicts = new ArrayList<>();
            for (String p : ch.keySet()) {
                if (changedSince(k, p, baseRev)) {
                    conflicts.add(p);
                }
            }
            if (!conflicts.isEmpty()) {
                return new EditResult(NativeEditStatus.CONFLICT, rev, List.of(), conflicts, current, List.of());
            }
            merged = true;
        }
        Set<String> touched = new LinkedHashSet<>();
        for (String p : ch.keySet()) {
            JsonElement a = current.get(p);
            JsonElement b = next.get(p);
            if (!Objects.equals(a, b)) {
                touched.add(p);
            }
        }
        if (ch.has(OverridePaths.WEIGHTS)) {
            for (String p : union(current.keySet(), next.keySet())) {
                if (p.startsWith(OverridePaths.WEIGHTS + ".") && !Objects.equals(current.get(p), next.get(p))) {
                    touched.add(p);
                }
            }
        }
        List<String> restart = new ArrayList<>();
        if (!touched.isEmpty()) {
            store(kind, id, next);
            long newRev = bump(k, touched);
            rev = newRev;
            for (String p : touched) {
                if (restartPolicy.restart(kind, id, p)) {
                    restart.add(p);
                    pendingRestart.computeIfAbsent(k, x -> new LinkedHashSet<>()).add(p);
                }
            }
            publish(true);
        }
        EditResult ok = EditResult.ok(rev, restart);
        return merged ? new EditResult(NativeEditStatus.MERGED, ok.newRev(), List.of(), List.of(), null, restart) : ok;
    }

    private static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> s = new LinkedHashSet<>(a);
        s.addAll(b);
        return s;
    }

    // weights 整张换和 weights.<ID> 单个改互相算撞
    private boolean changedSince(String recordKey, String path, long baseRev) {
        String prefix = recordKey + "|";
        for (Map.Entry<String, Long> e : pathRevs.entrySet()) {
            if (e.getValue() <= baseRev || !e.getKey().startsWith(prefix)) {
                continue;
            }
            String p = e.getKey().substring(prefix.length());
            if (p.equals(path) || p.startsWith(path + ".") || path.startsWith(p + ".")) {
                return true;
            }
        }
        return false;
    }

    private long bump(String recordKey, Set<String> paths) {
        long rev = ++counter;
        recordRevs.put(recordKey, rev);
        for (String p : paths) {
            pathRevs.put(recordKey + "|" + p, rev);
        }
        return rev;
    }

    private boolean known(NativeKind kind, ResourceLocation id) {
        return switch (kind) {
            case SET -> baseline.sets().containsKey(id);
            case STRUCTURE -> baseline.structures().containsKey(id);
            case GLOBAL -> true;
            // 模板池不进基线（E9 自己认），这里只管路径合不合法
            case POOL -> true;
        };
    }

    private boolean hasRecord(NativeKind kind, ResourceLocation id) {
        return switch (kind) {
            case SET -> sets.containsKey(id);
            case STRUCTURE -> structures.containsKey(id);
            case GLOBAL -> true;
            case POOL -> pools.containsKey(id);
        };
    }

    /** 要看基线才判得了的：间隔小于有效间距、权重的结构在不在集里、路径对这种摆放有没有意义、摆放类型不许换、顶替用的条目在不在。 */
    private List<FieldError> contextErrors(NativeKind kind, ResourceLocation id, JsonObject ch, JsonObject next,
                                           boolean fromPlayer) {
        List<FieldError> out = new ArrayList<>();
        if (kind == NativeKind.SET) {
            BaselineData.SetBase b = baseline.sets().get(id);
            if (b == null) {
                return out;
            }
            if (fromPlayer && lockedSets.test(id)) {
                for (String p : ch.keySet()) {
                    if (!ch.get(p).isJsonNull()) {
                        out.add(FieldError.error(p, "valid.native.taken_over", id.toString()));
                    }
                }
                return out;
            }
            for (String p : ch.keySet()) {
                if (ch.get(p).isJsonNull()) {
                    continue;
                }
                if (!applicable(b, p)) {
                    out.add(FieldError.error(p, "valid.native.not_applicable", p));
                }
                if (p.startsWith(OverridePaths.WEIGHTS + ".")) {
                    ResourceLocation s = ResourceLocation.tryParse(p.substring(OverridePaths.WEIGHTS.length() + 1));
                    if (s != null && b.members().stream().noneMatch(m -> m.structure().equals(s))) {
                        out.add(FieldError.error(p, "valid.native.not_member", s.toString(), id.toString()));
                    }
                }
            }
            if (ch.has("spacing") || ch.has("separation")) {
                int spacing = intOr(next, "spacing", b.spacing());
                int separation = intOr(next, "separation", b.separation());
                if (separation >= spacing) {
                    out.add(FieldError.error("separation", "valid.spacing_gt_separation"));
                }
            }
            JsonElement pl = next.get("placement");
            if (ch.has("placement") && pl != null && pl.isJsonObject()) {
                JsonElement type = pl.getAsJsonObject().get("type");
                if (type != null && !b.placementType().equals(ResourceLocation.tryParse(type.getAsString()))) {
                    out.add(FieldError.error("placement.type", "valid.native.type_changed", b.placementType().toString()));
                }
            }
        } else if (kind == NativeKind.STRUCTURE) {
            JsonElement rb = ch.get("replacedBy");
            if (rb != null && !rb.isJsonNull()) {
                StructureEntry e = entries.apply(rb.getAsString());
                if (e == null) {
                    out.add(FieldError.error("replacedBy", "valid.native.no_entry", rb.getAsString()));
                } else if (!substituteFits(id, e.terrain().stage())) {
                    out.add(FieldError.error("replacedBy", "valid.native.substitute_full",
                            Integer.toString(SUBSTITUTES_PER_STAGE)));
                }
            }
        }
        return out;
    }

    private static int intOr(JsonObject o, String k, int def) {
        JsonElement v = o.get(k);
        return v == null || v.isJsonNull() ? def : v.getAsInt();
    }

    /** 17.4 表里「对哪种摆放有效」那一列。 */
    public static boolean applicable(BaselineData.SetBase b, String path) {
        PlacementKind k = b.kind();
        boolean random = k == PlacementKind.RANDOM_SPREAD || k == PlacementKind.RANDOM_SPREAD_OWN;
        boolean otherSpacing = k == PlacementKind.OTHER && hasTopLevelInt(b, "spacing");
        if (path.startsWith("rings.")) {
            return k == PlacementKind.RINGS;
        }
        return switch (path) {
            case "spacing", "separation", "scale" -> random || otherSpacing;
            case "spread" -> random;
            case "placement" -> k == PlacementKind.RANDOM_SPREAD_OWN || k == PlacementKind.OTHER;
            default -> true;
        };
    }

    public static boolean hasTopLevelInt(BaselineData.SetBase b, String key) {
        return hasTopLevelInt(b.placementJson(), key);
    }

    public static boolean hasTopLevelInt(JsonObject json, String key) {
        JsonElement v = json.get(key);
        return v != null && OverridePaths.isNumber(v) && v.getAsDouble() == Math.rint(v.getAsDouble());
    }

    private boolean defaultRestart(NativeKind kind, ResourceLocation id, String path) {
        if (OverridePaths.restart(kind, path)) {
            return true;
        }
        if (kind == NativeKind.SET) {
            BaselineData.SetBase b = baseline.sets().get(id);
            if (b != null && (b.kind() == PlacementKind.RANDOM_SPREAD_OWN || b.kind() == PlacementKind.OTHER)) {
                return path.equals("spacing") || path.equals("separation") || path.equals("scale");
            }
        }
        if (kind == NativeKind.GLOBAL && path.equals("spacing.scale")) {
            // 有重启后才生效的集时，整体倍率的改动对它们也算等重启
            return baseline.sets().values().stream().anyMatch(b -> b.kind() == PlacementKind.RANDOM_SPREAD_OWN
                    || (b.kind() == PlacementKind.OTHER && hasTopLevelInt(b, "spacing")));
        }
        return false;
    }


    /** 整条恢复默认（详情头菜单、命令、删掉一条没找到的记录）。返回这条记录原来有没有东西。 */
    public boolean resetRecord(NativeKind kind, ResourceLocation id) {
        if (writeBlocked) {
            return false;
        }
        JsonObject before = recordJson(kind, id);
        boolean had = switch (kind) {
            case SET -> sets.remove(id) != null;
            case STRUCTURE -> structures.remove(id) != null;
            case GLOBAL -> {
                boolean changed = !global.equals(Global.DEFAULT);
                global = Global.DEFAULT;
                yield changed;
            }
            case POOL -> pools.remove(id) != null;
        };
        if (had) {
            String k = key(kind, id);
            bump(k, before.keySet());
            for (String p : before.keySet()) {
                if (restartPolicy.restart(kind, id, p)) {
                    pendingRestart.computeIfAbsent(k, x -> new LinkedHashSet<>()).add(p);
                }
            }
            publish(true);
        }
        return had;
    }

    /** 全部恢复默认：先把文件另存成 .bak（覆盖旧备份），再清空整张表。 */
    public void resetAll() {
        if (writeBlocked) {
            return;
        }
        Map<String, JsonObject> before = flatAll();
        String old = OverrideCodec.write(data);
        io.execute(() -> {
            try {
                if (Files.exists(file)) {
                    Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    IoExecutor.writeAtomic(backup, old.getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                LOGGER.error("structworkshop: cannot back up {} to {}", file, backup, e);
            }
        });
        clearTables();
        for (Map.Entry<String, JsonObject> e : before.entrySet()) {
            String k = e.getKey();
            bump(k, e.getValue().keySet());
            // 和 resetRecord 一样记下要重启才回原样的项（环距、模板池等），状态和详情才会提示
            int bar = k.indexOf('|');
            ResourceLocation id = ResourceLocation.tryParse(k.substring(bar + 1));
            if (id == null) {
                continue;
            }
            NativeKind kind = NativeKind.valueOf(k.substring(0, bar));
            for (String p : e.getValue().keySet()) {
                if (restartPolicy.restart(kind, id, p)) {
                    pendingRestart.computeIfAbsent(k, x -> new LinkedHashSet<>()).add(p);
                }
            }
        }
        publish(true);
    }

    private void putTemplate(String templateId, @Nullable JsonElement v) {
        ResourceLocation id = ResourceLocation.tryParse(templateId);
        if (id == null) {
            LOGGER.warn("structworkshop: bad template id {} in internal submit", templateId);
            return;
        }
        TemplateRecord r = null;
        if (v != null && v.isJsonObject() && v.getAsJsonObject().has("entry") && v.getAsJsonObject().has("hash")) {
            r = new TemplateRecord(v.getAsJsonObject().get("entry").getAsString(),
                    v.getAsJsonObject().get("hash").getAsString());
        }
        putTemplate(id, r);
    }

    /** 模板记录只经内容那一条线写，不走路径白名单。r 为 null 表示删掉。 */
    public void putTemplate(ResourceLocation template, @Nullable TemplateRecord r) {
        TemplateRecord old = r == null ? templates.remove(template) : templates.put(template, r);
        if (!Objects.equals(old, r)) {
            bump("TEMPLATE|" + template, Set.of("entry", "hash"));
            publish(true);
        }
    }


    private void store(NativeKind kind, ResourceLocation id, JsonObject flat) {
        switch (kind) {
            case SET -> {
                SetRecord r = Flat.toSet(flat);
                if (r.isEmpty()) {
                    sets.remove(id);
                } else {
                    sets.put(id, r);
                }
            }
            case STRUCTURE -> {
                StructureRecord r = Flat.toStructure(flat);
                if (r.isEmpty()) {
                    structures.remove(id);
                } else {
                    structures.put(id, r);
                }
            }
            case GLOBAL -> global = Flat.toGlobal(flat);
            case POOL -> {
                PoolRecord r = Flat.toPool(flat);
                if (r.isEmpty()) {
                    pools.remove(id);
                } else {
                    pools.put(id, r);
                }
            }
        }
    }

    private void publish(boolean save) {
        if (baselineSet && assignCarriers()) {
            save = true;
        }
        OverridesSnapshot s = new OverridesSnapshot(counter, global, sets, structures, templates, pools,
                computeSubstitutes(), carriers);
        data = s;
        published = available ? s : new OverridesSnapshot(counter, Global.DEFAULT, Map.of(), Map.of(), Map.of(),
                Map.of(), Map.of());
        if (save && writeBlocked) {
            LOGGER.error("structworkshop: not writing {}: it could not be read at startup and was not backed up", file);
        } else if (save) {
            byte[] bytes = OverrideCodec.write(s).getBytes(StandardCharsets.UTF_8);
            io.execute(() -> {
                try {
                    IoExecutor.writeAtomic(file, bytes);
                } catch (IOException e) {
                    LOGGER.error("structworkshop: cannot write {}", file, e);
                }
            });
        }
        SwServices.fireOverridesChanged(published);
    }

    /**
     * 原结构 → 承载结构一经分配就不变：已经生成的顶替建筑在区块里记的是承载结构的 ID，换了号 /locate 就找不到或认错。
     * 记录没了、不再顶替时收回；顶替者换了生成时机的换到那一组重分。关掉的、条目暂时不在、基线里暂时没有的照样占着号。
     * 新分的按原结构 ID 字典序拿这一组里最小的空号；早先没存过这张表的文件，这样分出来和原来现算的编号一样。
     */
    private boolean assignCarriers() {
        boolean changed = false;
        for (java.util.Iterator<Map.Entry<ResourceLocation, ResourceLocation>> it = carriers.entrySet().iterator();
             it.hasNext(); ) {
            Map.Entry<ResourceLocation, ResourceLocation> e = it.next();
            StructureRecord r = structures.get(e.getKey());
            StructureEntry entry = r == null || r.replacedBy() == null ? null : entries.apply(r.replacedBy());
            if (r == null || r.replacedBy() == null
                    || (entry != null && entry.terrain().stage() != carrierStage(e.getValue()))) {
                it.remove();
                changed = true;
            }
        }
        for (Map.Entry<ResourceLocation, StructureRecord> e : structures.entrySet()) {
            if (carriers.containsKey(e.getKey())) {
                continue;
            }
            WorkshopStage stage = activeStage(e.getKey(), e.getValue());
            if (stage == null) {
                continue;
            }
            int n = freeSlot(stage);
            if (n < 0) {
                LOGGER.warn("structworkshop: more than {} {} substitutes, {} is not replaced", SUBSTITUTES_PER_STAGE,
                        stage.getSerializedName(), e.getKey());
                continue;
            }
            carriers.put(e.getKey(), carrierId(stage, n));
            changed = true;
        }
        return changed;
    }

    // 这条顶替眼下该不该生效：没关、基线里有、顶替用的条目在库里。生效时返回顶替者的生成时机
    private @Nullable WorkshopStage activeStage(ResourceLocation id, StructureRecord r) {
        if (r.replacedBy() == null || Boolean.FALSE.equals(r.enabled())) {
            return null;
        }
        if (!baseline.structures().isEmpty() && !baseline.structures().containsKey(id)) {
            return null;
        }
        StructureEntry entry = entries.apply(r.replacedBy());
        return entry == null ? null : entry.terrain().stage();
    }

    private int freeSlot(WorkshopStage stage) {
        boolean[] used = new boolean[SUBSTITUTES_PER_STAGE];
        for (ResourceLocation c : carriers.values()) {
            int i = carrierIndex(c);
            if (i >= 0 && carrierStage(c) == stage) {
                used[i] = true;
            }
        }
        for (int i = 0; i < used.length; i++) {
            if (!used[i]) {
                return i;
            }
        }
        return -1;
    }

    /** 眼下生效的顶替：承载结构 → 规则。只出已经分到号的。 */
    private Map<ResourceLocation, SubRule> computeSubstitutes() {
        Map<ResourceLocation, SubRule> out = new LinkedHashMap<>();
        for (Map.Entry<ResourceLocation, ResourceLocation> e : carriers.entrySet()) {
            StructureRecord r = structures.get(e.getKey());
            WorkshopStage stage = r == null ? null : activeStage(e.getKey(), r);
            if (stage != null && stage == carrierStage(e.getValue())) {
                out.put(e.getValue(), new SubRule(e.getKey(), r.replacedBy(), stage));
            }
        }
        return out;
    }

    private boolean substituteFits(ResourceLocation id, WorkshopStage stage) {
        ResourceLocation own = carriers.get(id);
        return (own != null && carrierStage(own) == stage) || freeSlot(stage) >= 0;
    }

    public Map<ResourceLocation, ResourceLocation> carriers() {
        return Map.copyOf(carriers);
    }

    /** carrierId 的反查：不是承载结构 ID 返回 null。 */
    public static @Nullable WorkshopStage carrierStage(ResourceLocation carrier) {
        for (WorkshopStage s : WorkshopStage.values()) {
            String prefix = "substitute_" + s.getSerializedName() + "_";
            if (carrier.getNamespace().equals(SwIds.MODID) && carrier.getPath().startsWith(prefix)
                    && carrier.getPath().length() == prefix.length() + 2 && carrierIndex(carrier) >= 0) {
                return s;
            }
        }
        return null;
    }

    private static int carrierIndex(ResourceLocation carrier) {
        String p = carrier.getPath();
        int us = p.lastIndexOf('_');
        if (us < 0 || p.length() - us != 3) {
            return -1;
        }
        try {
            int i = Integer.parseInt(p.substring(us + 1));
            return i >= 0 && i < SUBSTITUTES_PER_STAGE ? i : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static ResourceLocation carrierId(WorkshopStage stage, int index) {
        return SwIds.id(String.format(java.util.Locale.ROOT, "substitute_%s_%02d", stage.getSerializedName(), index));
    }

    private Map<String, JsonObject> flatAll() {
        Map<String, JsonObject> m = new LinkedHashMap<>();
        m.put(key(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID), Flat.of(global));
        sets.forEach((id, r) -> m.put(key(NativeKind.SET, id), Flat.of(r)));
        structures.forEach((id, r) -> m.put(key(NativeKind.STRUCTURE, id), Flat.of(r)));
        pools.forEach((id, r) -> m.put(key(NativeKind.POOL, id), Flat.of(r)));
        return m;
    }

    private static String key(NativeKind kind, ResourceLocation id) {
        return kind.name() + "|" + id;
    }

    /**
     * 记录和扁平的「路径 → 值」互转。默认值不出现在扁平表里；施加改动时 null 表示把这一项删掉（回到默认），
     * 整个 weights 对象表示把权重整张换掉。
     */
    public static final class Flat {
        private Flat() {
        }

        public static JsonObject of(SetRecord r) {
            JsonObject o = new JsonObject();
            put(o, "spacing", r.spacing());
            put(o, "separation", r.separation());
            if (r.spread() != null) {
                o.addProperty("spread", r.spread().getSerializedName());
            }
            put(o, "salt", r.salt());
            put(o, "frequency", r.frequency());
            put(o, "scale", r.scale());
            new TreeMap<>(stringKeys(r.weights())).forEach((k, v) -> o.addProperty(OverridePaths.WEIGHTS + "." + k, v));
            if (r.rings() != null) {
                put(o, "rings.distance", r.rings().distance());
                put(o, "rings.spread", r.rings().spread());
                put(o, "rings.count", r.rings().count());
            }
            if (r.placement() != null) {
                o.add("placement", r.placement().deepCopy());
            }
            return o;
        }

        public static JsonObject of(StructureRecord r) {
            JsonObject o = new JsonObject();
            if (r.enabled() != null) {
                o.addProperty("enabled", r.enabled());
            }
            if (r.biomes() != null && !r.biomes().isDefault()) {
                if (r.biomes().mode() != BiomeMode.ADJUST) {
                    o.addProperty("biomes.mode", r.biomes().mode().getSerializedName());
                }
                if (!r.biomes().add().isEmpty()) {
                    o.add("biomes.add", strings(r.biomes().add()));
                }
                if (!r.biomes().remove().isEmpty()) {
                    o.add("biomes.remove", strings(r.biomes().remove()));
                }
            }
            if (!r.dimensionsExclude().isEmpty()) {
                o.add("dimensions.exclude", ids(r.dimensionsExclude()));
            }
            if (r.terrainFit() != FitChoice.DEFAULT) {
                o.addProperty("terrainFit", r.terrainFit().getSerializedName());
            }
            if (r.replacedBy() != null) {
                o.addProperty("replacedBy", r.replacedBy());
            }
            return o;
        }

        public static JsonObject of(Global g) {
            JsonObject o = new JsonObject();
            Global d = Global.DEFAULT;
            if (g.scale() != d.scale()) {
                o.addProperty("spacing.scale", g.scale());
            }
            if (g.own() != d.own()) {
                o.addProperty("spacing.own", g.own());
            }
            if (g.rings() != d.rings()) {
                o.addProperty("spacing.rings", g.rings());
            }
            if (g.approximate() != d.approximate()) {
                o.addProperty("spacing.approximate", g.approximate());
            }
            return o;
        }

        public static JsonObject of(PoolRecord r) {
            JsonObject o = new JsonObject();
            new TreeMap<>(stringKeys(r.weights())).forEach((k, v) -> o.addProperty(OverridePaths.WEIGHTS + "." + k, v));
            if (!r.remove().isEmpty()) {
                o.add("remove", ids(r.remove()));
            }
            if (!r.add().isEmpty()) {
                JsonArray a = new JsonArray();
                for (PoolAdd p : r.add()) {
                    JsonObject x = new JsonObject();
                    x.addProperty("template", p.template().toString());
                    x.addProperty("like", p.like().toString());
                    x.addProperty("weight", p.weight());
                    a.add(x);
                }
                o.add("add", a);
            }
            return o;
        }

        /** 在 current 上施加 changes，返回新的扁平表；不改两个参数。 */
        public static JsonObject apply(JsonObject current, JsonObject changes) {
            JsonObject o = current.deepCopy();
            for (Map.Entry<String, JsonElement> e : changes.entrySet()) {
                String p = e.getKey();
                JsonElement v = e.getValue();
                if (p.equals(OverridePaths.WEIGHTS)) {
                    for (String k : List.copyOf(o.keySet())) {
                        if (k.startsWith(OverridePaths.WEIGHTS + ".")) {
                            o.remove(k);
                        }
                    }
                    if (v != null && v.isJsonObject()) {
                        v.getAsJsonObject().entrySet().forEach(w -> o.add(OverridePaths.WEIGHTS + "." + w.getKey(),
                                w.getValue()));
                    }
                    continue;
                }
                if (v == null || v.isJsonNull()) {
                    o.remove(p);
                } else {
                    o.add(p, normalize(p, v));
                }
            }
            // 回到默认值的项不留在表里，整条回到默认时记录会被删掉
            if (o.has("enabled") && o.get("enabled").getAsBoolean()) {
                o.remove("enabled");
            }
            if (o.has("biomes.mode") && o.get("biomes.mode").getAsString().equals("adjust")) {
                o.remove("biomes.mode");
            }
            if (o.has("terrainFit") && o.get("terrainFit").getAsString().equals("default")) {
                o.remove("terrainFit");
            }
            for (String k : List.of("biomes.add", "biomes.remove", "dimensions.exclude", "remove", "add")) {
                if (o.has(k) && o.get(k).isJsonArray() && o.getAsJsonArray(k).isEmpty()) {
                    o.remove(k);
                }
            }
            Global d = Global.DEFAULT;
            removeIf(o, "spacing.scale", d.scale());
            removeIf(o, "spacing.own", d.own());
            removeIf(o, "spacing.rings", d.rings());
            removeIf(o, "spacing.approximate", d.approximate());
            return o;
        }

        private static JsonElement normalize(String path, JsonElement v) {
            if (path.equals("frequency") && OverridePaths.isNumber(v)) {
                return new com.google.gson.JsonPrimitive(OverridePaths.roundFrequency(v.getAsFloat()));
            }
            if (path.equals("spacing.scale") && OverridePaths.isNumber(v)) {
                return new com.google.gson.JsonPrimitive(OverridePaths.roundGlobalScale(v.getAsFloat()));
            }
            if (path.equals("scale") && OverridePaths.isNumber(v)) {
                return new com.google.gson.JsonPrimitive(Math.round(v.getAsFloat() * 100f) / 100f);
            }
            if (OverridePaths.isNumber(v) && (path.equals("spacing") || path.equals("separation")
                    || path.equals("salt") || path.startsWith("rings.") || path.startsWith(OverridePaths.WEIGHTS + "."))) {
                return new com.google.gson.JsonPrimitive(v.getAsInt());
            }
            return v.deepCopy();
        }

        private static void removeIf(JsonObject o, String k, Object def) {
            JsonElement v = o.get(k);
            if (v == null) {
                return;
            }
            boolean same = def instanceof Boolean b ? OverridePaths.isBool(v) && v.getAsBoolean() == b
                    : OverridePaths.isNumber(v) && v.getAsFloat() == (Float) def;
            if (same) {
                o.remove(k);
            }
        }

        public static SetRecord toSet(JsonObject o) {
            Map<ResourceLocation, Integer> weights = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                if (e.getKey().startsWith(OverridePaths.WEIGHTS + ".")) {
                    ResourceLocation id = ResourceLocation.tryParse(e.getKey().substring(OverridePaths.WEIGHTS.length() + 1));
                    if (id != null) {
                        weights.put(id, e.getValue().getAsInt());
                    }
                }
            }
            Rings rings = new Rings(intOrNull(o, "rings.distance"), intOrNull(o, "rings.spread"),
                    intOrNull(o, "rings.count"));
            JsonElement spread = o.get("spread");
            JsonElement placement = o.get("placement");
            return new SetRecord(intOrNull(o, "spacing"), intOrNull(o, "separation"),
                    spread == null ? null : spread.getAsString().equals("triangular")
                            ? RandomSpreadType.TRIANGULAR : RandomSpreadType.LINEAR,
                    intOrNull(o, "salt"), floatOrNull(o, "frequency"), floatOrNull(o, "scale"), weights,
                    rings.isEmpty() ? null : rings,
                    placement != null && placement.isJsonObject() ? placement.getAsJsonObject() : null);
        }

        public static StructureRecord toStructure(JsonObject o) {
            JsonElement enabled = o.get("enabled");
            JsonElement mode = o.get("biomes.mode");
            Biomes biomes = new Biomes(mode != null && mode.getAsString().equals("replace") ? BiomeMode.REPLACE
                    : BiomeMode.ADJUST, stringList(o.get("biomes.add")), stringList(o.get("biomes.remove")));
            JsonElement fit = o.get("terrainFit");
            JsonElement rb = o.get("replacedBy");
            List<ResourceLocation> exclude = new ArrayList<>();
            for (String s : stringList(o.get("dimensions.exclude"))) {
                ResourceLocation id = ResourceLocation.tryParse(s);
                if (id != null && !exclude.contains(id)) {
                    exclude.add(id);
                }
            }
            return new StructureRecord(enabled == null ? null : enabled.getAsBoolean(),
                    biomes.isDefault() ? null : biomes, exclude,
                    fit == null ? FitChoice.DEFAULT : switch (fit.getAsString()) {
                        case "on" -> FitChoice.ON;
                        case "off" -> FitChoice.OFF;
                        default -> FitChoice.DEFAULT;
                    }, rb == null ? null : rb.getAsString());
        }

        public static Global toGlobal(JsonObject o) {
            Global d = Global.DEFAULT;
            Float scale = floatOrNull(o, "spacing.scale");
            JsonElement own = o.get("spacing.own");
            JsonElement rings = o.get("spacing.rings");
            JsonElement approx = o.get("spacing.approximate");
            return new Global(scale == null ? d.scale() : scale, own == null ? d.own() : own.getAsBoolean(),
                    rings == null ? d.rings() : rings.getAsBoolean(),
                    approx == null ? d.approximate() : approx.getAsBoolean());
        }

        public static PoolRecord toPool(JsonObject o) {
            Map<ResourceLocation, Integer> weights = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                if (e.getKey().startsWith(OverridePaths.WEIGHTS + ".")) {
                    ResourceLocation id = ResourceLocation.tryParse(e.getKey().substring(OverridePaths.WEIGHTS.length() + 1));
                    if (id != null) {
                        weights.put(id, e.getValue().getAsInt());
                    }
                }
            }
            List<ResourceLocation> remove = new ArrayList<>();
            for (String s : stringList(o.get("remove"))) {
                ResourceLocation id = ResourceLocation.tryParse(s);
                if (id != null) {
                    remove.add(id);
                }
            }
            List<PoolAdd> add = new ArrayList<>();
            JsonElement a = o.get("add");
            if (a != null && a.isJsonArray()) {
                for (JsonElement x : a.getAsJsonArray()) {
                    JsonObject p = x.getAsJsonObject();
                    add.add(new PoolAdd(ResourceLocation.parse(p.get("template").getAsString()),
                            ResourceLocation.parse(p.get("like").getAsString()), p.get("weight").getAsInt()));
                }
            }
            return new PoolRecord(weights, remove, add);
        }

        private static void put(JsonObject o, String k, @Nullable Number v) {
            if (v != null) {
                o.addProperty(k, v);
            }
        }

        private static @Nullable Integer intOrNull(JsonObject o, String k) {
            JsonElement v = o.get(k);
            return v == null || v.isJsonNull() ? null : v.getAsInt();
        }

        private static @Nullable Float floatOrNull(JsonObject o, String k) {
            JsonElement v = o.get(k);
            return v == null || v.isJsonNull() ? null : v.getAsFloat();
        }

        private static List<String> stringList(@Nullable JsonElement v) {
            List<String> out = new ArrayList<>();
            if (v != null && v.isJsonArray()) {
                for (JsonElement x : v.getAsJsonArray()) {
                    String s = x.getAsString();
                    if (!out.contains(s)) {
                        out.add(s);
                    }
                }
            }
            return out;
        }

        private static Map<String, Integer> stringKeys(Map<ResourceLocation, Integer> m) {
            Map<String, Integer> out = new HashMap<>();
            m.forEach((k, v) -> out.put(k.toString(), v));
            return out;
        }

        private static JsonArray strings(List<String> list) {
            JsonArray a = new JsonArray();
            list.forEach(a::add);
            return a;
        }

        private static JsonArray ids(List<ResourceLocation> list) {
            JsonArray a = new JsonArray();
            list.forEach(id -> a.add(id.toString()));
            return a;
        }
    }
}
