package pers.roinflam.structworkshop.library;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.data.CaptureAir;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.MissingKind;
import pers.roinflam.structworkshop.data.ProbeItem;
import pers.roinflam.structworkshop.data.RemapItem;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.template.PaletteRemap;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 导入导出的流程（设计 4.4 最后一行、6.6、15.4）：导入只在有人点了 / 敲了命令时才转，转完生成一对文件（停用），
 * 原文件移进 import/imported/；创世神文件夹里的只读、不挪。导出写到 export/，发起人不是本机房主时再把文件传给他。
 */
public final class ImportExport {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 导入框里创世神文件夹的文件带这个前缀，和 import/ 里的区分开。 */
    public static final String WORLDEDIT_PREFIX = "worldedit/";

    private final Library lib;

    ImportExport(Library lib) {
        this.lib = lib;
    }

    private FileLayout layout() {
        return lib.layout;
    }

    /** 导入框列出的文件：import/ 下的 .nbt / .schem，加上 config/worldedit/schematics 下的 .schem（只读）。 */
    public List<LookupEntry> listFiles() {
        List<LookupEntry> out = new ArrayList<>();
        list(layout().importDir(), "", "import", out);
        list(layout().worldEditSchematics(), WORLDEDIT_PREFIX, "WorldEdit", out);
        return out;
    }

    private static void list(Path dir, String prefix, String label, List<LookupEntry> out) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            List<Path> files = new ArrayList<>();
            ds.forEach(files::add);
            files.sort(null);
            for (Path p : files) {
                String n = p.getFileName().toString();
                if (Files.isRegularFile(p) && kind(n) != null) {
                    long kb = Math.max(1, Files.size(p) / 1024);
                    out.add(new LookupEntry(prefix + n, (int) Math.min(Integer.MAX_VALUE, kb), label));
                }
            }
        } catch (IOException e) {
            LOGGER.warn("cannot list {}: {}", dir, e.toString());
        }
    }

    /** "nbt" / "schem"；别的扩展名返回 null。 */
    static @Nullable String kind(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".nbt") ? "nbt" : n.endsWith(".schem") ? "schem" : null;
    }

    /** 把导入框传来的名字解析成文件；不许带路径分隔符，免得跳出这两个文件夹。 */
    @Nullable Path resolve(String arg) {
        boolean we = arg.startsWith(WORLDEDIT_PREFIX);
        String name = we ? arg.substring(WORLDEDIT_PREFIX.length()) : arg;
        if (name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) {
            return null;
        }
        Path base = we ? layout().worldEditSchematics() : layout().importDir();
        Path p;
        try {
            p = base.resolve(name).normalize();
        } catch (InvalidPathException e) {
            return null;
        }
        return p.startsWith(base) ? p : null;
    }

    /**
     * 导入一个文件；wantedId 为空时由文件名清洗出来，重了自动加后缀。rules 是缺失方块的处理规则（设计 15.4），
     * 导入器读出模板后先按它处理再写文件；空表就是全部保留。规则里有目标不合规的，整个请求不做，回
     * {@code msg.remap_bad_target}（参数：缺失方块 ID、目标 ID、原因的语言键）。这里不把规则记进记忆表。
     *
     * <p>成功时 args 依次是：去掉的命令方块数、换成了几种、清空了几种、还剩几种缺失方块。
     */
    public CompletableFuture<EntryOps.Result> importFile(String arg, @Nullable String wantedId,
                                                         Map<String, RemapRule> rules, String by) {
        return importFile(arg, wantedId, rules, by, null);
    }

    /** sink 非空时，成功后在主线程上先拿到处理结果（整批应用要按种数合计）。 */
    private CompletableFuture<EntryOps.Result> importFile(String arg, @Nullable String wantedId,
                                                          Map<String, RemapRule> rules, String by,
                                                          @Nullable Consumer<PaletteRemap.Result> sink) {
        Path file = resolve(arg);
        String kind = file == null ? null : kind(file.getFileName().toString());
        if (file == null || kind == null) {
            return CompletableFuture.completedFuture(EntryOps.Result.fail(arg, "msg.import_bad_file", arg));
        }
        boolean strip = SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
        ImportRules.Bad bad = ImportRules.checkAll(rules, strip);
        if (bad != null) {
            return CompletableFuture.completedFuture(badTarget(arg, bad));
        }
        Map<Block, CompoundTag> seeds = PaletteRemap.containerSeeds(rules.values());
        boolean fromWorldEdit = arg.startsWith(WORLDEDIT_PREFIX);
        String fileName = file.getFileName().toString();
        String base = fileName.substring(0, fileName.lastIndexOf('.'));
        LibraryStore store = lib.store;
        String id;
        if (wantedId != null && !wantedId.isBlank()) {
            id = wantedId.trim();
            if (!Ids.valid(id)) {
                return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "valid.bad_id", id));
            }
            if (store.usedIds().contains(id)) {
                return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "msg.id_taken", id));
            }
        } else {
            id = Ids.valid(base) ? base : Ids.sanitize(base);
            if (store.usedIds().contains(id)) {
                id = Ids.suggest(id, store.usedIds());
            }
        }
        if (!store.reserve(id)) {
            return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "msg.id_taken", id));
        }
        String fid = id;
        Map<String, RemapRule> frozen = Map.copyOf(rules);
        CompletableFuture<EntryOps.Result> out = new CompletableFuture<>();
        lib.io.execute(() -> {
            NbtImporter.Imported imp;
            PaletteRemap.Result remap;
            StructureEntry[] holder = new StructureEntry[1];
            EntryOps.Written w;
            try {
                imp = kind.equals("nbt") ? NbtImporter.read(file, strip, by) : SchemImporter.read(file, strip, by);
                remap = PaletteRemap.apply(imp.template(), frozen, seeds);
                Instant now = Instant.now();
                w = lib.ops.writePair(fid, remap.out(), false, written -> {
                    StructureEntry e = StructureEntry.defaults(fid, LibraryStore.infoOf(written.probe(),
                            CaptureAir.ALL, written.probe().groundLayer()), Level.OVERWORLD, by, now);
                    StructureEntry.Meta m = e.meta();
                    holder[0] = e.withMeta(new StructureEntry.Meta(base, m.description(), m.category(), m.tags(),
                            by, m.notes(), now, now, by));
                    return holder[0];
                });
                if (!fromWorldEdit) {
                    IoExecutor.moveAtomic(file, freeTarget(layout().imported(), fileName));
                }
            } catch (NbtImporter.ImportException e) {
                lib.main.execute(() -> {
                    store.release(fid);
                    out.complete(new EntryOps.Result(false, fid, e.key, List.of(e.args), null));
                });
                return;
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: cannot import {}: {}", file, e.toString());
                lib.main.execute(() -> {
                    store.release(fid);
                    out.complete(EntryOps.Result.fail(fid, "msg.import_bad_file", fileName));
                });
                return;
            }
            int stripped = imp.strippedCommandBlocks();
            PaletteRemap.Result r = remap;
            lib.main.execute(() -> {
                StructureEntry e = holder[0];
                store.install(fid, e, new JsonObject(), w.probe());
                store.markNewImport(fid);
                store.revalidate(List.of(fid));
                lib.edits.recordAll(fid, e.revision(), by);
                store.publish();
                if (sink != null) {
                    sink.accept(r);
                }
                out.complete(new EntryOps.Result(true, fid, null, List.of(String.valueOf(stripped),
                        String.valueOf(r.replacedKinds()), String.valueOf(r.voidedKinds()),
                        String.valueOf(r.keptKinds())), e));
            });
        });
        return out;
    }

    private static EntryOps.Result badTarget(String name, ImportRules.Bad bad) {
        return EntryOps.Result.fail(name, "msg.remap_bad_target", bad.name(), bad.target(), bad.key());
    }

    /** 测试用：处理库里的结构时，在 IO 线程上算好新模板、写文件之前调一次（模拟这期间模板被别人换掉）。 */
    private volatile @Nullable Runnable beforeRemapWrite;

    public void setBeforeRemapWriteForTest(@Nullable Runnable r) {
        beforeRemapWrite = r;
    }

    /**
     * 按规则处理库里一个结构的缺失方块（设计 15.4「在哪做、怎么做」第 2 条）。和「更新模板」一样先占位：
     * 只读的回 {@code msg.read_only}，正被占着的回 {@code msg.remap_busy}；记下这时的模板哈希，占位后排到 IO 线程上处理。
     * IO 线程上写文件之前再读一次磁盘上的模板哈希，和记下的不一样（处理期间有人换了模板文件）就丢掉这次结果、
     * 不写文件，回 {@code msg.remap_busy} 并按文件重读这个结构；回主线程提交前再核一次内存里的哈希。
     *
     * <p>有变化时照「更新模板」的路子写回：旧模板进 {@code history/<id>/}，template 段按新模板重算（空气方式、
     * 嵌入层数沿用原来的，它们是抓取时定的），坐标已经不是容器的单设去掉，经 {@link EditService#commit} 记修改
     * （revision + 1，路径按前后差异算）。一条规则都没生效时什么都不写，结果照样是成功、各计数为 0。
     *
     * <p>成功时 args 依次是：换成了几种、清空了几种、还剩几种缺失方块、去掉了几条容器单设；entry 是提交后的参数
     * （没有变化时为 null）。这里不把规则记进记忆表。
     */
    public CompletableFuture<EntryOps.Result> remapEntry(String id, Map<String, RemapRule> rules, String by) {
        return remapEntry(id, rules, by, null);
    }

    private CompletableFuture<EntryOps.Result> remapEntry(String id, Map<String, RemapRule> rules, String by,
                                                          @Nullable Consumer<PaletteRemap.Result> sink) {
        LibraryStore store = lib.store;
        LibraryStore.StoredItem it = store.get(id);
        if (it == null || it.entry() == null) {
            return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "msg.not_found", id));
        }
        if (it.readOnly()) {
            return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "msg.read_only", id));
        }
        if (store.isBusy(id)) {
            return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "msg.remap_busy", id));
        }
        String hash = it.fileHash();
        if (hash.isEmpty()) {
            return CompletableFuture.completedFuture(EntryOps.Result.fail(id, "msg.template_missing", id));
        }
        ImportRules.Bad bad = ImportRules.checkAll(rules, SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get());
        if (bad != null) {
            return CompletableFuture.completedFuture(badTarget(id, bad));
        }
        Map<Block, CompoundTag> seeds = PaletteRemap.containerSeeds(rules.values());
        Map<String, RemapRule> frozen = Map.copyOf(rules);
        store.markBusy(id);
        CompletableFuture<EntryOps.Result> out = new CompletableFuture<>();
        lib.io.execute(() -> {
            PaletteRemap.Result r;
            EntryOps.Written w;
            try {
                SwTemplate t = lib.templates.resolve(hash, id, false);
                if (t == null) {
                    throw new IOException("template " + hash + " not found");
                }
                r = PaletteRemap.apply(t, frozen, seeds);
                if (!r.changed(t)) {
                    lib.main.execute(() -> {
                        store.clearBusy(id);
                        out.complete(new EntryOps.Result(true, id, null, List.of("0", "0",
                                String.valueOf(r.keptKinds()), "0"), null));
                    });
                    return;
                }
                Runnable hook = beforeRemapWrite;
                if (hook != null) {
                    hook.run();
                }
                Path swt = layout().swt(id);
                String onDisk = Files.isRegularFile(swt) ? SwTemplateIO.hashOf(Files.readAllBytes(swt)) : "";
                if (!hash.equals(onDisk)) {
                    LOGGER.info("structworkshop: template of {} changed while remapping missing blocks; result dropped",
                            id);
                    lib.main.execute(() -> {
                        store.clearBusy(id);
                        store.reloadOne(id, by, s -> { });
                        out.complete(EntryOps.Result.fail(id, "msg.remap_busy", id));
                    });
                    return;
                }
                w = lib.ops.writePair(id, r.out(), true, written -> null);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: cannot remap missing blocks of {}: {}", id, e.toString());
                lib.main.execute(() -> {
                    store.clearBusy(id);
                    out.complete(EntryOps.Result.fail(id, "msg.io_error", id));
                });
                return;
            }
            PaletteRemap.Result fr = r;
            lib.main.execute(() -> {
                store.clearBusy(id);
                LibraryStore.StoredItem now = store.get(id);
                if (now == null || !hash.equals(now.fileHash())) {
                    // 占位期间不该有人换模板；真碰上了以文件为准重读，不在旧参数上提交
                    LOGGER.warn("structworkshop: {} changed in memory while remapping; reloading it from disk", id);
                    store.reloadOne(id, by, s -> { });
                    out.complete(EntryOps.Result.fail(id, "msg.remap_busy", id));
                    return;
                }
                store.templateReplaced(id, w.probe());
                int[] dropped = new int[1];
                StructureEntry e = lib.edits.commit(id, cur -> {
                    StructureEntry.TemplateInfo info = LibraryStore.infoOf(w.probe(), cur.template().airMode(),
                            cur.template().groundLayer());
                    StructureEntry next = LibraryStore.withTemplatePruned(cur, info);
                    dropped[0] = cur.loot().overrides().size() - next.loot().overrides().size();
                    return next;
                }, by);
                store.publish();
                if (sink != null) {
                    sink.accept(fr);
                }
                out.complete(new EntryOps.Result(true, id, null, List.of(String.valueOf(fr.replacedKinds()),
                        String.valueOf(fr.voidedKinds()), String.valueOf(fr.keptKinds()),
                        String.valueOf(dropped[0])), e));
            });
        });
        return out;
    }

    // ---- 一批的探测和应用（设计 15.4「网络流程」） ----

    /** 测试用：探测时在 IO 线程上、应用时在主线程上，每轮到一项先调一次（模拟这时又来了请求或取消）。 */
    private volatile @Nullable Consumer<String> beforeBatchItem;

    public void setBeforeBatchItemForTest(@Nullable Consumer<String> c) {
        beforeBatchItem = c;
    }

    /** 每轮到一项时报一次：第几项（从 0 起）和名字。探测时在 IO 线程上调，应用时在主线程上调。 */
    @FunctionalInterface
    public interface BatchProgress {
        void at(int index, String name);
    }

    /** 探测结果：items 和 names 一一对应；kinds 按格数从多到少，最多 {@code S2CRemapProbe.MAX_KINDS} 种。 */
    public record Probed(List<ProbeItem> items, List<MissingKind> kinds, int moreKinds) {
    }

    /**
     * 探测一批文件或结构里的缺失方块：逐个只读调色板和方块数据数格数（{@link MissingProbe}，不建模板、不进模板缓存），
     * 一个读不出只是它那条带错误键。合并表里每种都填上记住的规则（目标现在不能用的当没有）。names 由调用方去重。
     * token 取消后剩下的不再读，结果照样完成（调用方自己决定发不发）。
     */
    public CompletableFuture<Probed> probe(RemapSource source, List<String> names, CancelToken token,
                                           BatchProgress progress) {
        boolean strip = SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get();
        Map<String, RemapRule> remembered = lib.importRules.effective(strip);
        // 主线程上先把名字解析成文件，IO 线程上只读文件
        List<Path> files = new ArrayList<>(names.size());
        List<String> kinds = new ArrayList<>(names.size());
        List<String> errors = new ArrayList<>(names.size());
        for (String name : names) {
            Path f = null;
            String kind = null;
            String err = null;
            if (source == RemapSource.IMPORT_FILES) {
                f = resolve(name);
                kind = f == null ? null : kind(f.getFileName().toString());
                if (f == null || kind == null) {
                    err = "msg.import_bad_file";
                }
            } else {
                LibraryStore.StoredItem it = Ids.valid(name) ? lib.store.get(name) : null;
                if (it == null || it.entry() == null) {
                    err = "msg.not_found";
                } else if (it.fileHash().isEmpty()) {
                    err = "msg.template_missing";
                } else {
                    f = layout().swt(name);
                }
            }
            files.add(f);
            kinds.add(kind);
            errors.add(err);
        }
        CompletableFuture<Probed> out = new CompletableFuture<>();
        lib.io.execute(() -> {
            // IO 执行器只记日志不管 future：漏出来的异常不接住，调用方的占位就一直不放
            try {
                List<ProbeItem> items = new ArrayList<>();
                Map<String, long[]> merged = new LinkedHashMap<>();
                for (int i = 0; i < names.size(); i++) {
                    String name = names.get(i);
                    if (token.cancelled()) {
                        items.add(ProbeItem.failed(name, "msg.cancelled"));
                        continue;
                    }
                    Consumer<String> hook = beforeBatchItem;
                    if (hook != null) {
                        hook.accept(name);
                    }
                    progress.at(i, name);
                    if (errors.get(i) != null) {
                        items.add(ProbeItem.failed(name, errors.get(i)));
                        continue;
                    }
                    MissingProbe.Count c;
                    try {
                        c = source == RemapSource.IMPORT_FILES ? MissingProbe.importFile(files.get(i), kinds.get(i), strip)
                                : MissingProbe.swt(files.get(i));
                    } catch (NbtImporter.ImportException e) {
                        items.add(ProbeItem.failed(name, e.key));
                        continue;
                    } catch (IOException | RuntimeException e) {
                        LOGGER.warn("structworkshop: cannot probe {}: {}", name, e.toString());
                        items.add(ProbeItem.failed(name, source == RemapSource.IMPORT_FILES ? "msg.import_bad_file"
                                : "msg.template_missing"));
                        continue;
                    }
                    long missingBlocks = 0;
                    for (Map.Entry<String, Long> e : c.missing().entrySet()) {
                        missingBlocks += e.getValue();
                        long[] m = merged.computeIfAbsent(e.getKey(), k -> new long[2]);
                        m[0] += e.getValue();
                        m[1]++;
                    }
                    items.add(ProbeItem.of(name, c.sizeX(), c.sizeY(), c.sizeZ(), c.nonAir(), c.missing().size(),
                            missingBlocks));
                }
                List<Map.Entry<String, long[]>> all = new ArrayList<>(merged.entrySet());
                all.sort((a, b) -> a.getValue()[0] != b.getValue()[0] ? Long.compare(b.getValue()[0], a.getValue()[0])
                        : a.getKey().compareTo(b.getKey()));
                List<MissingKind> list = new ArrayList<>();
                int more = 0;
                for (Map.Entry<String, long[]> e : all) {
                    // 原名超过规则键上限的没法写规则，和排不下的一样算「没列出、保留原样」
                    if (list.size() >= S2CRemapProbe.MAX_KINDS || e.getKey().length() > MissingKind.MAX_NAME) {
                        more++;
                        continue;
                    }
                    list.add(MissingKind.of(e.getKey(), e.getValue()[0], (int) e.getValue()[1],
                            remembered.get(e.getKey())));
                }
                Probed p = new Probed(List.copyOf(items), List.copyOf(list), more);
                lib.main.execute(() -> out.complete(p));
            } catch (RuntimeException e) {
                lib.main.execute(() -> out.completeExceptionally(e));
            }
        });
        return out;
    }

    /**
     * 应用结果：items 和 names 一一对应；replaced / voided 是成功的那几项里实际换掉、清空的缺失方块原名（合起来去重）；
     * attempted 是真正开始做的项数（取消后剩下的不算）。
     */
    public record Applied(List<RemapItem> items, Set<String> replaced, Set<String> voided, int attempted) {
    }

    /**
     * 按同一张规则表逐个导入（{@link #importFile}）或处理（{@link #remapEntry}），一个做完再做下一个，一个失败不影响别的。
     * token 取消后还没轮到的不做，记成 {@code msg.cancelled}。规则由调用方先校验过；这里不记进记忆表、不发包。
     * 只能在主线程上调。
     */
    public CompletableFuture<Applied> applyBatch(RemapSource source, List<String> names, Map<String, RemapRule> rules,
                                                 String by, CancelToken token, BatchProgress progress) {
        CompletableFuture<Applied> out = new CompletableFuture<>();
        List<RemapItem> items = new ArrayList<>();
        Set<String> replaced = new HashSet<>();
        Set<String> voided = new HashSet<>();
        int[] at = {0, 0};
        Runnable[] step = new Runnable[1];
        // 后面几项是在上一项 future 的回调里接着跑的，异常会被 CompletableFuture 吞掉、out 永远不完成，
        // 调用方的占位也就一直不放：哪一步抛了都让 out 以异常结束
        step[0] = () -> {
            try {
                while (at[0] < names.size() && token.cancelled()) {
                    items.add(RemapItem.of(names.get(at[0]++), false, "", "msg.cancelled", List.of(), 0));
                }
                if (at[0] >= names.size()) {
                    out.complete(new Applied(List.copyOf(items), Set.copyOf(replaced), Set.copyOf(voided), at[1]));
                    return;
                }
                int i = at[0]++;
                String name = names.get(i);
                Consumer<String> hook = beforeBatchItem;
                if (hook != null) {
                    hook.accept(name);
                }
                progress.at(i, name);
                at[1]++;
                PaletteRemap.Result[] got = new PaletteRemap.Result[1];
                CompletableFuture<EntryOps.Result> f = source == RemapSource.IMPORT_FILES
                        ? importFile(name, null, rules, by, r -> got[0] = r)
                        : Ids.valid(name) ? remapEntry(name, rules, by, r -> got[0] = r)
                        : CompletableFuture.completedFuture(EntryOps.Result.fail(name, "msg.not_found", name));
                f.whenComplete((r, err) -> {
                    try {
                        if (r == null) {
                            LOGGER.warn("structworkshop: remapping {} failed", name, err);
                            items.add(RemapItem.of(name, false, "", "msg.io_error", List.of(name), 0));
                        } else {
                            int stripped = 0;
                            if (r.ok() && source == RemapSource.IMPORT_FILES && !r.args().isEmpty()) {
                                stripped = Integer.parseInt(r.args().get(0));
                            }
                            items.add(RemapItem.of(name, r.ok(), r.id() == null ? "" : r.id(),
                                    r.error() == null ? "" : r.error(), r.args(), stripped));
                            if (r.ok() && got[0] != null) {
                                replaced.addAll(got[0].replaced());
                                voided.addAll(got[0].voided());
                            }
                        }
                    } catch (RuntimeException e) {
                        out.completeExceptionally(e);
                        return;
                    }
                    step[0].run();
                });
            } catch (RuntimeException e) {
                out.completeExceptionally(e);
            }
        };
        step[0].run();
        return out;
    }

    private static Path freeTarget(Path dir, String name) {
        Path p = dir.resolve(name);
        int dot = name.lastIndexOf('.');
        for (int n = 2; Files.exists(p); n++) {
            p = dir.resolve(name.substring(0, dot) + "_" + n + name.substring(dot));
        }
        return p;
    }

    /** 导出结果：写到哪个文件、文件名。 */
    public record Exported(boolean ok, @Nullable Path file, @Nullable String error) {
    }

    /**
     * 导出到 export/&lt;id&gt;.nbt 或 .schem。requester 非空且不是本机房主（专用服、局域网里的其他人）时，
     * 写完再按 EXPORT_FILE 把文件传给他。
     */
    public CompletableFuture<Exported> export(String id, boolean schem, @Nullable ServerPlayer requester, int reqId) {
        LibraryStore.StoredItem it = lib.store.get(id);
        if (it == null || it.fileHash().isEmpty()) {
            return CompletableFuture.completedFuture(new Exported(false, null,
                    it == null ? "msg.not_found" : "msg.template_missing"));
        }
        String hash = it.fileHash();
        String fileName = id + (schem ? ".schem" : ".nbt");
        Path target = layout().exportDir().resolve(fileName);
        CompletableFuture<Exported> out = new CompletableFuture<>();
        lib.io.execute(() -> {
            byte[] bytes;
            SwTemplate t;
            try {
                t = lib.templates.resolve(hash, id, false);
                if (t == null) {
                    throw new IOException("template " + hash + " not found");
                }
                bytes = Exporters.gzip(schem ? Exporters.toSchem(t) : Exporters.toNbt(t));
                IoExecutor.writeAtomic(target, bytes);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("structworkshop: cannot export {}: {}", id, e.toString());
                lib.main.execute(() -> out.complete(new Exported(false, null, "msg.io_error")));
                return;
            }
            lib.main.execute(() -> {
                MinecraftServer server = lib.server;
                if (requester != null && server != null && !server.isSingleplayerOwner(requester.getGameProfile())
                        && !lib.transfers.enqueue(requester, reqId, hash, TransferKind.EXPORT_FILE, fileName, bytes,
                        t.size())) {
                    // 文件已经写在服务端 export/ 里了，只是这个人的传输队列满了，发不过去
                    out.complete(new Exported(false, target, "msg.busy"));
                    return;
                }
                out.complete(new Exported(true, target, null));
            });
        });
        return out;
    }
}
