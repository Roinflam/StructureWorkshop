package pers.roinflam.structworkshop.overrides.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.TemplateState;
import pers.roinflam.structworkshop.library.Exporters;
import pers.roinflam.structworkshop.library.FileLayout;
import pers.roinflam.structworkshop.library.Ids;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.overrides.EditResult;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.TemplateRecord;
import pers.roinflam.structworkshop.service.OverridesApi;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 按模板顶替：库里的一份转成原版 .nbt，存一份字节到 config 下（跟整合包走），再写进存档 generated/，
 * 然后让模板管理器丢掉缓存。generated/ 是管理器的第一个来源，压过数据包和模组 jar。
 * <p>
 * 存档里另记一份清单（generated-owned.json）：generated/ 里哪些文件是这里写的。不在清单里的同名文件是玩家自己用
 * 结构方块存的，不覆盖也不删。
 */
public final class TemplateSubstitution {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public static final int MANIFEST_FORMAT = 1;
    private static final int MAX_DIFF_LINES = 24;

    private static final Map<ResourceLocation, TemplateState> STATES = new ConcurrentHashMap<>();
    // 下面几个只在服务端主线程上碰
    private static Map<ResourceLocation, String> owned = new HashMap<>();
    private static @Nullable Path ownedFor;
    private static final Set<ResourceLocation> PENDING = new HashSet<>();
    private static boolean selfSubmit;

    private TemplateSubstitution() {
    }

    // ---- 比对 ----

    public enum JigsawIssue { MISSING, CHANGED, EXTRA }

    public record JigsawProblem(JigsawIssue issue, @Nullable TemplateReader.Jigsaw was,
                                @Nullable TemplateReader.Jigsaw now) {
    }

    public record Diff(Vec3i originalSize, Vec3i size, List<JigsawProblem> jigsaws, int missingMarkers,
                       int restoredLoot, CompoundTag fixed) {
        public boolean sizeMismatch() {
            return !originalSize.equals(size);
        }

        public boolean rejected() {
            return sizeMismatch() || !jigsaws.isEmpty();
        }
    }

    /**
     * 两份都要是当前版本的 NBT。fixed 是 candidate 的拷贝：被打开过的战利品箱换回原来的方块实体，
     * 实体的 Brain 清掉（村民的记忆是绝对坐标，会指向拿来改的那个地方）。
     */
    public static Diff compare(CompoundTag original, CompoundTag candidate) {
        CompoundTag fixed = candidate.copy();
        TemplateReader.Summary a = TemplateReader.summarize(original);
        TemplateReader.Summary b = TemplateReader.summarize(fixed);
        List<JigsawProblem> problems = jigsawProblems(a.jigsaws(), b.jigsaws());
        Set<String> markersNow = new HashSet<>();
        for (TemplateReader.Marker m : b.markers()) {
            markersNow.add(m.pos().asLong() + "|" + m.metadata());
        }
        int missing = 0;
        for (TemplateReader.Marker m : a.markers()) {
            if (!markersNow.contains(m.pos().asLong() + "|" + m.metadata())) {
                missing++;
            }
        }
        int restored = restoreLoot(original, fixed);
        stripBrains(fixed);
        return new Diff(a.size(), b.size(), problems, missing, restored, fixed);
    }

    /** final_state 可以改，其余（位置、朝向、name、target、pool、joint）都要一样。 */
    public static List<JigsawProblem> jigsawProblems(List<TemplateReader.Jigsaw> was,
                                                     List<TemplateReader.Jigsaw> now) {
        Map<BlockPos, TemplateReader.Jigsaw> a = byPos(was);
        Map<BlockPos, TemplateReader.Jigsaw> b = byPos(now);
        List<JigsawProblem> out = new ArrayList<>();
        for (Map.Entry<BlockPos, TemplateReader.Jigsaw> e : a.entrySet()) {
            TemplateReader.Jigsaw n = b.get(e.getKey());
            if (n == null) {
                out.add(new JigsawProblem(JigsawIssue.MISSING, e.getValue(), null));
            } else if (!n.equals(e.getValue())) {
                out.add(new JigsawProblem(JigsawIssue.CHANGED, e.getValue(), n));
            }
        }
        for (Map.Entry<BlockPos, TemplateReader.Jigsaw> e : b.entrySet()) {
            if (!a.containsKey(e.getKey())) {
                out.add(new JigsawProblem(JigsawIssue.EXTRA, null, e.getValue()));
            }
        }
        return out;
    }

    private static Map<BlockPos, TemplateReader.Jigsaw> byPos(List<TemplateReader.Jigsaw> list) {
        Map<BlockPos, TemplateReader.Jigsaw> m = new TreeMap<>();
        for (TemplateReader.Jigsaw j : list) {
            m.put(j.pos(), j);
        }
        return m;
    }

    /** 原模板这格的容器带战利品表、现在同一种方块却没有了（拿来改时被打开过），换回原来的方块实体。 */
    static int restoreLoot(CompoundTag original, CompoundTag fixed) {
        Map<BlockPos, TemplateReader.Cell> was = TemplateReader.cells(original);
        ListTag palette = TemplateReader.palette(fixed);
        ListTag blocks = fixed.getList("blocks", Tag.TAG_COMPOUND);
        int n = 0;
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            BlockPos p = TemplateReader.pos(b);
            TemplateReader.Cell o = p == null ? null : was.get(p);
            if (o == null || o.nbt() == null || !o.nbt().contains("LootTable", Tag.TAG_STRING)) {
                continue;
            }
            int s = b.getInt("state");
            if (s < 0 || s >= palette.size() || !palette.getCompound(s).getString("Name").equals(o.block())) {
                continue;
            }
            if (b.contains("nbt", Tag.TAG_COMPOUND) && b.getCompound("nbt").contains("LootTable", Tag.TAG_STRING)) {
                continue;
            }
            b.put("nbt", o.nbt().copy());
            n++;
        }
        return n;
    }

    static void stripBrains(CompoundTag tag) {
        ListTag ents = tag.getList("entities", Tag.TAG_COMPOUND);
        for (int i = 0; i < ents.size(); i++) {
            CompoundTag e = ents.getCompound(i);
            if (e.contains("nbt", Tag.TAG_COMPOUND)) {
                e.getCompound("nbt").remove("Brain");
            }
        }
    }

    public static List<Component> describe(Diff d) {
        List<Component> lines = new ArrayList<>();
        if (d.sizeMismatch()) {
            lines.add(ContentResult.tr("size_mismatch", dims(d.originalSize()), dims(d.size())));
        }
        lines.addAll(describeJigsaws(d.jigsaws()));
        return lines;
    }

    public static List<Component> describeJigsaws(List<JigsawProblem> problems) {
        List<Component> lines = new ArrayList<>();
        if (problems.isEmpty()) {
            return lines;
        }
        lines.add(ContentResult.tr("jigsaw_mismatch", problems.size()));
        for (JigsawProblem p : problems) {
            if (lines.size() > MAX_DIFF_LINES) {
                lines.add(ContentResult.tr("more_lines", problems.size() - MAX_DIFF_LINES));
                break;
            }
            switch (p.issue()) {
                case MISSING -> lines.add(ContentResult.tr("jigsaw_missing", pos(p.was().pos()), p.was().describe()));
                case CHANGED -> lines.add(ContentResult.tr("jigsaw_changed", pos(p.was().pos()), p.was().describe(),
                        p.now().describe()));
                case EXTRA -> lines.add(ContentResult.tr("jigsaw_extra", pos(p.now().pos()), p.now().describe()));
            }
        }
        return lines;
    }

    static String dims(Vec3i v) {
        return v.getX() + "×" + v.getY() + "×" + v.getZ();
    }

    private static String pos(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }

    // ---- 清单文件 ----

    public static Map<ResourceLocation, String> readManifest(@Nullable Path p) {
        Map<ResourceLocation, String> out = new LinkedHashMap<>();
        if (p == null || !Files.isRegularFile(p)) {
            return out;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
            JsonObject files = root.isJsonObject() && root.getAsJsonObject().has("files")
                    && root.getAsJsonObject().get("files").isJsonObject()
                    ? root.getAsJsonObject().getAsJsonObject("files") : new JsonObject();
            for (Map.Entry<String, JsonElement> e : files.entrySet()) {
                ResourceLocation id = ResourceLocation.tryParse(e.getKey());
                if (id != null && e.getValue().isJsonPrimitive()
                        && Ids.HASH.matcher(e.getValue().getAsString()).matches()) {
                    out.put(id, e.getValue().getAsString());
                }
            }
        } catch (IOException | RuntimeException e) {
            // 清单坏了只能当空的：不认识的文件之后都当玩家自己的，不会被删
            LOGGER.warn("structworkshop: cannot read {}: {}", p, e.toString());
        }
        return out;
    }

    public static void writeManifest(Path p, Map<ResourceLocation, String> files) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("format", MANIFEST_FORMAT);
        JsonObject f = new JsonObject();
        for (Map.Entry<ResourceLocation, String> e : new TreeMap<>(files).entrySet()) {
            f.addProperty(e.getKey().toString(), e.getValue());
        }
        root.add("files", f);
        IoExecutor.writeAtomic(p, (GSON.toJson(root) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    // ---- 同步 ----

    public record SyncReport(Map<ResourceLocation, String> owned, Map<ResourceLocation, TemplateState> states,
                             Set<ResourceLocation> changed, int pruned) {
    }

    /**
     * 让存档 generated/ 和顶替表一致，同步写完再返回。只认 config 下存的那份字节，不拿库里当前的内容顶上，
     * 所以几个存档拿到的内容一样。pruneBytes 时顺手删掉表里已经没人指向的字节文件。
     */
    public static SyncReport syncFiles(Path generatedDir, FileLayout layout, Path manifest,
                                       Map<ResourceLocation, TemplateRecord> table, boolean pruneBytes) {
        Map<ResourceLocation, String> own = readManifest(manifest);
        Map<ResourceLocation, String> before = new HashMap<>(own);
        Map<ResourceLocation, TemplateState> states = new HashMap<>();
        Set<ResourceLocation> changed = new HashSet<>();
        for (Map.Entry<ResourceLocation, TemplateRecord> e : table.entrySet()) {
            ResourceLocation id = e.getKey();
            String hash = e.getValue().hash();
            Path f = TemplateReader.generatedFile(generatedDir, id);
            if (f == null || !Ids.HASH.matcher(hash).matches()) {
                states.put(id, TemplateState.SOURCE_MISSING);
                continue;
            }
            String have = own.get(id);
            boolean exists = Files.exists(f);
            if (exists && have == null) {
                states.put(id, TemplateState.BLOCKED);
                continue;
            }
            if (exists && hash.equals(have)) {
                states.put(id, TemplateState.REPLACED);
                continue;
            }
            Path src = layout.nativeTemplate(hash);
            try {
                if (!Files.isRegularFile(src)) {
                    if (exists) {
                        Files.deleteIfExists(f);
                        changed.add(id);
                    }
                    own.remove(id);
                    states.put(id, TemplateState.SOURCE_MISSING);
                    continue;
                }
                IoExecutor.writeAtomic(f, Files.readAllBytes(src));
                own.put(id, hash);
                changed.add(id);
                states.put(id, TemplateState.REPLACED);
            } catch (IOException e2) {
                LOGGER.warn("structworkshop: cannot sync template {}: {}", id, e2.toString());
                states.put(id, TemplateState.SOURCE_MISSING);
            }
        }
        for (ResourceLocation id : new ArrayList<>(own.keySet())) {
            if (table.containsKey(id)) {
                continue;
            }
            Path f = TemplateReader.generatedFile(generatedDir, id);
            if (f != null) {
                IoExecutor.deleteQuietly(f);
            }
            own.remove(id);
            changed.add(id);
        }
        if (!own.equals(before) || !Files.exists(manifest)) {
            try {
                writeManifest(manifest, own);
            } catch (IOException e) {
                LOGGER.warn("structworkshop: cannot write {}: {}", manifest, e.toString());
            }
        }
        int pruned = pruneBytes ? prune(layout, table) : 0;
        return new SyncReport(Map.copyOf(own), Map.copyOf(states), Set.copyOf(changed), pruned);
    }

    private static int prune(FileLayout layout, Map<ResourceLocation, TemplateRecord> table) {
        Set<String> keep = new HashSet<>();
        for (TemplateRecord r : table.values()) {
            keep.add(r.hash());
        }
        int n = 0;
        if (!Files.isDirectory(layout.nativeTemplates())) {
            return 0;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(layout.nativeTemplates(), "*.nbt")) {
            for (Path p : ds) {
                String name = p.getFileName().toString();
                String hash = name.substring(0, name.length() - 4);
                if (Ids.HASH.matcher(hash).matches() && !keep.contains(hash) && IoExecutor.deleteQuietly(p)) {
                    n++;
                }
            }
        } catch (IOException e) {
            LOGGER.warn("structworkshop: cannot list {}: {}", layout.nativeTemplates(), e.toString());
        }
        return n;
    }

    /** ServerAboutToStartEvent：模板缓存还是空的，世界也还没开始生成。 */
    public static void syncAtStart(MinecraftServer server) {
        resync(server, true);
    }

    static void resync(MinecraftServer server, boolean startup) {
        Library lib = LibraryModule.current();
        OverridesApi api = SwServices.overrides();
        if (lib == null || api == OverridesApi.NOOP) {
            // 改动表还没装上时快照是空的，照空表同步会把顶替全删掉
            return;
        }
        Path manifest = lib.layout().generatedOwned();
        if (manifest == null) {
            return;
        }
        OverridesSnapshot snap = api.snapshot();
        Map<ResourceLocation, TemplateRecord> table = SwConfig.NATIVES_ENABLED.get() ? snap.templates() : Map.of();
        // 表整个空了可能是 overrides.json 坏了被当成空表，这时不删 config 下存的字节，修好文件还能回来
        SyncReport r = syncFiles(TemplateReader.generatedDir(server), lib.layout(), manifest, table,
                startup && !snap.templates().isEmpty());
        owned = new HashMap<>(r.owned());
        ownedFor = manifest;
        STATES.clear();
        STATES.putAll(r.states());
        for (ResourceLocation id : r.changed()) {
            server.getStructureManager().remove(id);
            TemplateIndex.forget(id);
        }
        if (!r.changed().isEmpty() || r.pruned() > 0) {
            LOGGER.info("structworkshop: template replacements synced, {} changed, {} unused files removed",
                    r.changed().size(), r.pruned());
        }
    }

    /** 改动表换了快照（/sw reload、手改文件）：表里的顶替和存档里的对不上就重新同步。 */
    public static void onOverridesChanged(OverridesSnapshot snap) {
        if (selfSubmit) {
            return;
        }
        MinecraftServer server = SwServer.get();
        if (server == null || !server.isSameThread() || ownedFor == null) {
            return;
        }
        Map<ResourceLocation, TemplateRecord> table = SwConfig.NATIVES_ENABLED.get() ? snap.templates() : Map.of();
        Map<ResourceLocation, String> want = new HashMap<>();
        for (Map.Entry<ResourceLocation, TemplateRecord> e : table.entrySet()) {
            TemplateState st = STATES.get(e.getKey());
            if (st != TemplateState.BLOCKED && st != TemplateState.SOURCE_MISSING) {
                want.put(e.getKey(), e.getValue().hash());
            }
        }
        if (want.equals(owned) && STATES.keySet().equals(table.keySet())) {
            return;
        }
        resync(server, false);
    }

    public static TemplateState state(ResourceLocation id) {
        return STATES.getOrDefault(id, TemplateState.ORIGINAL);
    }

    public static void serverStopped() {
        STATES.clear();
        owned = new HashMap<>();
        ownedFor = null;
        PENDING.clear();
    }

    private static void ensureOwned(Path manifest) {
        if (!manifest.equals(ownedFor)) {
            owned = new HashMap<>(readManifest(manifest));
            ownedFor = manifest;
        }
    }

    // ---- 顶替 / 撤销 ----

    /** 在 IO 线程上看一眼要写进去的那份：不合格就给出拒绝的结果，合格就给出修过的 NBT 和提示。 */
    @FunctionalInterface
    public interface Checker {
        Checked check(CompoundTag candidate) throws IOException;
    }

    public record Checked(@Nullable ContentResult reject, @Nullable CompoundTag fixed, List<Component> notes) {
        public static Checked reject(ContentResult r) {
            return new Checked(r, null, List.of());
        }
    }

    /** 顶替原版或别的模组的一个模板；比对见 {@link #compare}。 */
    public static CompletableFuture<ContentResult> apply(Library lib, MinecraftServer server, ResourceLocation id,
                                                         String entryId, boolean confirm) {
        return install(lib, server, id, entryId, cand -> {
            CompoundTag orig = TemplateReader.readResource(server.getResourceManager(), id);
            if (orig == null) {
                return Checked.reject(ContentResult.fail(NativeActionStatus.NOT_FOUND, "no_original", id.toString()));
            }
            Diff d = compare(TemplateReader.upgrade(orig), cand);
            if (d.rejected()) {
                return Checked.reject(new ContentResult(NativeActionStatus.MISMATCH, entryId, describe(d), 0, 1));
            }
            if (d.missingMarkers() > 0 && !confirm) {
                return Checked.reject(new ContentResult(NativeActionStatus.NEED_CONFIRM, entryId,
                        List.of(ContentResult.tr("markers_missing", d.missingMarkers())), 0, 0));
            }
            List<Component> notes = new ArrayList<>();
            if (d.restoredLoot() > 0) {
                notes.add(ContentResult.tr("loot_restored", d.restoredLoot()));
            }
            if (d.missingMarkers() > 0) {
                notes.add(ContentResult.tr("markers_dropped", d.missingMarkers()));
            }
            int refs = TemplateIndex.poolRefs(server).getOrDefault(id, 0);
            if (refs > 1) {
                notes.add(ContentResult.tr("shared_template", refs));
            }
            return new Checked(null, d.fixed(), notes);
        });
    }

    /**
     * 写进存档并记进顶替表。顺序：先存 config 下的字节、写 generated/（都是临时文件再改名，写到一半被生成线程
     * 读到会退回原模板并一直缓存着），回主线程再让管理器丢缓存、记表。
     */
    public static CompletableFuture<ContentResult> install(Library lib, MinecraftServer server, ResourceLocation id,
                                                           String entryId, Checker checker) {
        LibraryStore.StoredItem it = lib.store().get(entryId);
        if (it == null || it.entry() == null) {
            return done(ContentResult.fail(NativeActionStatus.NOT_FOUND, "entry_missing", entryId));
        }
        String hash = it.fileHash();
        if (hash.isEmpty()) {
            return done(ContentResult.fail(NativeActionStatus.ERROR, "template_missing", entryId));
        }
        OverridesApi api = SwServices.overrides();
        Path manifest = lib.layout().generatedOwned();
        if (api == OverridesApi.NOOP || manifest == null) {
            return done(ContentResult.fail(NativeActionStatus.UNAVAILABLE, "unavailable"));
        }
        Path file = TemplateReader.generatedFile(TemplateReader.generatedDir(server), id);
        if (file == null) {
            return done(ContentResult.fail(NativeActionStatus.INVALID, "bad_template_id", id.toString()));
        }
        ensureOwned(manifest);
        if (Files.exists(file) && !owned.containsKey(id)) {
            return done(ContentResult.fail(NativeActionStatus.BLOCKED, "blocked_by_world", id.toString()));
        }
        if (PENDING.contains(id) || lib.store().isBusy(entryId)) {
            return done(ContentResult.fail(NativeActionStatus.BLOCKED, "busy"));
        }
        PENDING.add(id);
        FileLayout layout = lib.layout();
        record Prepared(@Nullable ContentResult reject, String hash, List<Component> notes) {
        }
        CompletableFuture<ContentResult> out = new CompletableFuture<>();
        lib.io().submit(() -> {
            SwTemplate t = lib.templates().resolve(hash, entryId, false);
            if (t == null) {
                return new Prepared(ContentResult.fail(NativeActionStatus.ERROR, "template_missing", entryId), "",
                        List.of());
            }
            Checked c = checker.check(Exporters.toNbt(t));
            if (c.reject() != null) {
                return new Prepared(c.reject(), "", List.of());
            }
            byte[] bytes = Exporters.gzip(c.fixed());
            String h = SwTemplateIO.hashOf(bytes);
            Path keep = layout.nativeTemplate(h);
            if (!Files.isRegularFile(keep)) {
                IoExecutor.writeAtomic(keep, bytes);
            }
            IoExecutor.writeAtomic(file, bytes);
            return new Prepared(null, h, c.notes());
        }).whenCompleteAsync((p, err) -> {
            PENDING.remove(id);
            if (err != null) {
                LOGGER.warn("structworkshop: cannot replace template {}: {}", id, err.toString());
                out.complete(AdoptService.readFailure(id, err));
                return;
            }
            if (p.reject() != null) {
                out.complete(p.reject());
                return;
            }
            String prev = owned.put(id, p.hash());
            server.getStructureManager().remove(id);
            JsonObject rec = new JsonObject();
            rec.addProperty("entry", entryId);
            rec.addProperty("hash", p.hash());
            EditResult er = submitTemplate(api, id, rec);
            if (er.status() != NativeEditStatus.OK && er.status() != NativeEditStatus.MERGED) {
                // 表没记上：存档里刚写的也撤回去，不然下次开服同步时它成了「不在表里」被删，现在却生效着
                if (prev == null) {
                    owned.remove(id);
                } else {
                    owned.put(id, prev);
                }
                Map<ResourceLocation, String> copy = Map.copyOf(owned);
                lib.io().execute(() -> {
                    try {
                        if (prev == null) {
                            Files.deleteIfExists(file);
                        } else if (Files.isRegularFile(layout.nativeTemplate(prev))) {
                            IoExecutor.writeAtomic(file, Files.readAllBytes(layout.nativeTemplate(prev)));
                        }
                    } catch (IOException e) {
                        LOGGER.warn("structworkshop: cannot roll back {}: {}", file, e.toString());
                    }
                    lib.main().execute(() -> server.getStructureManager().remove(id));
                });
                saveManifest(lib, manifest, copy);
                out.complete(ContentResult.fail(NativeActionStatus.ERROR, "record_failed", er.status().name()));
                return;
            }
            saveManifest(lib, manifest, Map.copyOf(owned));
            STATES.put(id, TemplateState.REPLACED);
            TemplateIndex.forget(id);
            List<Component> lines = new ArrayList<>();
            lines.add(ContentResult.tr("applied", id.toString(), entryId));
            lines.addAll(p.notes());
            out.complete(ContentResult.ok(entryId, lines));
        }, lib.main());
        return out;
    }

    public static CompletableFuture<ContentResult> revert(Library lib, MinecraftServer server, ResourceLocation id) {
        OverridesApi api = SwServices.overrides();
        Path manifest = lib.layout().generatedOwned();
        if (api == OverridesApi.NOOP || manifest == null) {
            return done(ContentResult.fail(NativeActionStatus.UNAVAILABLE, "unavailable"));
        }
        ensureOwned(manifest);
        TemplateRecord rec = api.snapshot().templates().get(id);
        String mine = owned.get(id);
        if (rec == null && mine == null) {
            return done(ContentResult.fail(NativeActionStatus.NOT_FOUND, "not_replaced", id.toString()));
        }
        if (PENDING.contains(id)) {
            return done(ContentResult.fail(NativeActionStatus.BLOCKED, "busy"));
        }
        Path file = TemplateReader.generatedFile(TemplateReader.generatedDir(server), id);
        PENDING.add(id);
        owned.remove(id);
        Map<ResourceLocation, String> copy = Map.copyOf(owned);
        CompletableFuture<ContentResult> out = new CompletableFuture<>();
        lib.io().submit(() -> {
            if (mine != null && file != null) {
                Files.deleteIfExists(file);
            }
            writeManifest(manifest, copy);
            return Boolean.TRUE;
        }).whenCompleteAsync((ok, err) -> {
            PENDING.remove(id);
            server.getStructureManager().remove(id);
            TemplateIndex.forget(id);
            STATES.remove(id);
            if (err != null) {
                LOGGER.warn("structworkshop: cannot revert template {}: {}", id, err.toString());
            }
            if (rec != null) {
                EditResult er = submitTemplate(api, id, null);
                if (er.status() != NativeEditStatus.OK && er.status() != NativeEditStatus.MERGED) {
                    out.complete(ContentResult.fail(NativeActionStatus.ERROR, "record_failed", er.status().name()));
                    return;
                }
            }
            out.complete(err != null ? ContentResult.fail(NativeActionStatus.ERROR, "io_error")
                    : ContentResult.ok(rec == null ? "" : rec.entry(),
                    List.of(ContentResult.tr("reverted", id.toString()))));
        }, lib.main());
        return out;
    }

    /** 顶替表的记录只经 submitInternal 写：GLOBAL 那条记录上的扁平路径 templates.&lt;模板ID&gt;，值 null = 删掉。 */
    static EditResult submitTemplate(OverridesApi api, ResourceLocation id, @Nullable JsonObject rec) {
        JsonObject changes = new JsonObject();
        changes.add("templates." + id, rec == null ? com.google.gson.JsonNull.INSTANCE : rec);
        selfSubmit = true;
        try {
            return api.submitInternal(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID, changes);
        } finally {
            selfSubmit = false;
        }
    }

    private static void saveManifest(Library lib, Path manifest, Map<ResourceLocation, String> copy) {
        lib.io().execute(() -> {
            try {
                writeManifest(manifest, copy);
            } catch (IOException e) {
                LOGGER.warn("structworkshop: cannot write {}: {}", manifest, e.toString());
            }
        });
    }

    static CompletableFuture<ContentResult> done(ContentResult r) {
        return CompletableFuture.completedFuture(r);
    }

    /** 测试用：当前存档里记着的顶替（模板 ID → 哈希）。 */
    public static Map<ResourceLocation, String> ownedForTest() {
        return Map.copyOf(owned);
    }
}
