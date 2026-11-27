package pers.roinflam.structworkshop.library;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 涉及挪文件的条目操作：写一对新文件（保存、导入）、换模板（旧的进 history）、复制、改 ID，
 * 以及只改参数的几种快捷操作（启停、换一批位置、改分类）。参数部分一律经 {@link EditService} 记录。
 */
public final class EntryOps {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 操作结果：ok 时 id 是落地后的 ID；失败时 error 是不带前缀的语言键。 */
    public record Result(boolean ok, String id, @Nullable String error, List<String> args,
                         @Nullable StructureEntry entry) {
        public static Result ok(String id, @Nullable StructureEntry e) {
            return new Result(true, id, null, List.of(), e);
        }

        public static Result fail(String id, String error, String... args) {
            return new Result(false, id, error, List.of(args), null);
        }
    }

    /** 写出的模板：新文件的概况和哈希。 */
    public record Written(LibraryStore.SwtProbe probe, String hash) {
    }

    /** 模板文件写完读不回来（消息是读的时候报的错，已去掉包名）。 */
    public static final class ReadbackException extends IOException {
        public ReadbackException(String message) {
            super(message);
        }
    }

    private final LibraryStore store;
    private final EditService edits;
    private final TrashService trash;

    public EntryOps(LibraryStore store, EditService edits, TrashService trash) {
        this.store = store;
        this.edits = edits;
        this.trash = trash;
    }

    private FileLayout layout() {
        return store.layout();
    }

    // ---- 写文件（IO 线程上调） ----

    /**
     * 写一对文件：先 .swt 再 .json（设计 4.1）。overwrite 时原来的 .swt 移进 history/&lt;id&gt;/&lt;旧哈希&gt;.swt，
     * 再按 historyKeep 清多余的。entryFor 拿到新模板的哈希和概况后给出要写的参数（null = 不写 .json）。
     */
    public Written writePair(String id, SwTemplate template, boolean overwrite,
                      java.util.function.Function<Written, StructureEntry> entryFor) throws IOException {
        SwTemplateIO.Written w = SwTemplateIO.write(template);
        Path swt = layout().swt(id);
        if (!overwrite && store.onDisk(id)) {
            // 新建：占 ID 之后才有人往 structures/ 里拷了同名文件，别覆盖它
            throw new java.nio.file.FileAlreadyExistsException(swt.toString());
        }
        Path newHist = null;
        Path histRef = null;
        String histHash = null;
        byte[] oldBytes = null;
        if (overwrite && Files.isRegularFile(swt)) {
            String oldHash;
            try {
                oldBytes = Files.readAllBytes(swt);
                oldHash = SwTemplateIO.hashOf(oldBytes);
            } catch (IOException e) {
                oldBytes = null;
                oldHash = null;
            }
            if (oldHash != null && !oldHash.equals(w.hash())) {
                Path hist = layout().historyFile(id, oldHash);
                if (!Files.exists(hist)) {
                    // 旧模板先完整复制进 history 再换新文件：新文件没写成时原文件还在原处，不会两头都没有
                    IoExecutor.writeAtomic(hist, oldBytes);
                    newHist = hist;
                }
                histRef = hist;
                histHash = oldHash;
            }
        }
        try {
            IoExecutor.writeAtomic(swt, w.gzip());
        } catch (IOException | RuntimeException ex) {
            if (newHist != null) {
                Files.deleteIfExists(newHist);
            }
            throw ex;
        }
        if (histRef != null) {
            store.templates().addRef(histHash, new TemplateStore.Ref(histRef, id, 1));
        }
        store.forgetProbe(swt);
        SwTemplate withHash = template.withHash(w.hash());
        store.templates().put(withHash);
        Written written = new Written(store.probe(swt), w.hash());
        if (!written.probe().ok()) {
            // 读不回的模板不能留在原处：新建的删掉，覆盖的把旧文件放回去（history 里那份照留）
            store.forgetProbe(swt);
            if (overwrite && oldBytes != null) {
                IoExecutor.writeAtomic(swt, oldBytes);
            } else if (!overwrite) {
                Files.deleteIfExists(swt);
            }
            String err = written.probe().error();
            throw new ReadbackException(err == null ? "unreadable"
                    : err.replaceFirst("^(?:[\\w$]+\\.)+([\\w$]+)", "$1"));
        }
        try {
            StructureEntry e = entryFor.apply(written);
            if (e != null) {
                IoExecutor.writeAtomic(layout().json(id),
                        EntryCodecs.writeJson(e, new JsonObject()).getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException ex) {
            if (!overwrite) {
                // 新建没成：刚写的 .swt 删掉，不然库里多一个只有模板没有参数的残片
                store.forgetProbe(swt);
                Files.deleteIfExists(swt);
            }
            throw ex;
        }
        if (overwrite) {
            trash.pruneHistory(id, w.hash());
        }
        return written;
    }

    // ---- 复制 ----

    /** 复制一份：默认停用、按新 ID 重算位置种子，名称后面加「 (2)」这类序号避开重名。 */
    public CompletableFuture<Result> duplicate(String id, @Nullable String wanted, String by) {
        LibraryStore.StoredItem it = store.get(id);
        if (it == null || it.entry() == null) {
            return done(Result.fail(id, "msg.not_found", id));
        }
        if (it.fileHash().isEmpty()) {
            return done(Result.fail(id, "msg.template_missing", id));
        }
        Set<String> used = store.usedIds();
        String target = wanted == null || wanted.isBlank() ? Ids.suggest(id, used) : wanted;
        if (!Ids.valid(target)) {
            return done(Result.fail(target, "valid.bad_id"));
        }
        if (!store.reserve(target)) {
            return done(Result.fail(target, "msg.id_taken", target));
        }
        StructureEntry src = it.entry();
        Instant now = Instant.now();
        StructureEntry.Meta m = src.meta();
        StructureEntry.PlacementRules p = src.placement();
        StructureEntry copy = src.withId(target).withEnabled(false).withRevision(1)
                .withMeta(new StructureEntry.Meta(freeName(m.name()), m.description(), m.category(), m.tags(),
                        m.author(), m.notes(), now, now, by))
                .withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(), p.spread(),
                        p.chance(), StructureEntry.saltFor(target), p.priority(), p.weight(), p.minSpawnDistance(),
                        p.maxSpawnDistance(), p.avoid(), p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), p.scale()));
        JsonObject unknown = it.unknown().deepCopy();
        Path from = layout().swt(id);
        CompletableFuture<Result> out = new CompletableFuture<>();
        store.io().execute(() -> {
            LibraryStore.SwtProbe probe;
            try {
                IoExecutor.writeAtomic(layout().swt(target), Files.readAllBytes(from));
                IoExecutor.writeAtomic(layout().json(target),
                        EntryCodecs.writeJson(copy, unknown).getBytes(StandardCharsets.UTF_8));
                probe = store.probe(layout().swt(target));
            } catch (IOException | RuntimeException e) {
                LOGGER.error("structworkshop: cannot duplicate {}", id, e);
                store.main().execute(() -> {
                    store.release(target);
                    out.complete(Result.fail(id, "msg.io_error", id));
                });
                return;
            }
            store.main().execute(() -> {
                store.install(target, copy, unknown, probe);
                edits.record(target, copy.revision(), null, by);
                store.publish();
                out.complete(Result.ok(target, copy));
            });
        });
        return out;
    }

    /** 名称和库里已有的重了就加「 (2)」「 (3)」……。 */
    String freeName(String name) {
        if (store.findByName(name, null) == null) {
            return name;
        }
        for (int n = 2; ; n++) {
            String candidate = name + " (" + n + ")";
            if (candidate.length() > 64) {
                candidate = name.substring(0, Math.max(0, 64 - (" (" + n + ")").length())) + " (" + n + ")";
            }
            if (store.findByName(candidate, null) == null) {
                return candidate;
            }
        }
    }

    // ---- 改 ID ----

    /** 改 ID：两个文件和 history 目录跟着改名，位置种子不变；路径记录搬到新 ID 下，订阅者收到改名映射。 */
    public CompletableFuture<Result> renameId(String from, String to, String by) {
        LibraryStore.StoredItem it = store.get(from);
        if (it == null || it.entry() == null) {
            return done(Result.fail(from, "msg.not_found", from));
        }
        if (it.readOnly()) {
            return done(Result.fail(from, "msg.read_only", from));
        }
        if (!Ids.valid(to)) {
            return done(Result.fail(to, "valid.bad_id"));
        }
        if (from.equals(to)) {
            return done(Result.ok(to, it.entry()));
        }
        if (store.isBusy(from)) {
            return done(Result.fail(from, "msg.busy"));
        }
        if (!store.reserve(to)) {
            return done(Result.fail(to, "msg.id_taken", to));
        }
        store.markBusy(from);
        StructureEntry cur = it.entry();
        int rev = cur.revision() + 1;
        StructureEntry.Meta m = cur.meta();
        StructureEntry next = cur.withId(to).withRevision(rev).withMeta(new StructureEntry.Meta(m.name(),
                m.description(), m.category(), m.tags(), m.author(), m.notes(), m.created(), Instant.now(), by));
        JsonObject unknown = it.unknown().deepCopy();
        CompletableFuture<Result> out = new CompletableFuture<>();
        store.io().execute(() -> {
            try {
                if (Files.exists(layout().swt(from))) {
                    IoExecutor.moveAtomic(layout().swt(from), layout().swt(to));
                }
                IoExecutor.writeAtomic(layout().json(to),
                        EntryCodecs.writeJson(next, unknown).getBytes(StandardCharsets.UTF_8));
                IoExecutor.deleteQuietly(layout().json(from));
                Path hFrom = layout().history(from);
                Path hTo = layout().history(to);
                if (Files.isDirectory(hFrom) && !Files.exists(hTo)) {
                    Files.createDirectories(hTo.getParent());
                    Files.move(hFrom, hTo);
                }
                store.forgetProbe(layout().swt(from));
            } catch (IOException | RuntimeException e) {
                LOGGER.error("structworkshop: cannot rename {} to {}", from, to, e);
                store.main().execute(() -> {
                    store.clearBusy(from);
                    store.release(to);
                    out.complete(Result.fail(from, "msg.io_error", from));
                });
                return;
            }
            store.main().execute(() -> {
                store.clearBusy(from);
                store.release(to);
                store.renameItem(from, to, next);
                edits.rename(from, to);
                edits.record(to, rev, Set.of("id"), by);
                store.publish();
                out.complete(Result.ok(to, next));
            });
        });
        return out;
    }

    // ---- 只改参数的快捷操作（主线程，同步） ----

    public Result setEnabled(String id, boolean on, String by) {
        return simple(id, e -> e.withEnabled(on), by);
    }

    /** 换一批位置：新的随机正数位置种子（只影响新区块）。 */
    public Result reseed(String id, String by) {
        int salt = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
        return simple(id, e -> {
            StructureEntry.PlacementRules p = e.placement();
            return e.withPlacement(new StructureEntry.PlacementRules(p.mode(), p.spacing(), p.separation(),
                    p.spread(), p.chance(), salt, p.priority(), p.weight(), p.minSpawnDistance(),
                    p.maxSpawnDistance(), p.avoid(), p.avoidAll(), p.avoidOwn(), p.fixed(), p.rings(), p.scale()));
        }, by);
    }

    public Result setCategory(String id, String category, String by) {
        return simple(id, e -> {
            StructureEntry.Meta m = e.meta();
            return e.withMeta(new StructureEntry.Meta(m.name(), m.description(), category, m.tags(), m.author(),
                    m.notes(), m.created(), m.modified(), m.modifiedBy()));
        }, by);
    }

    private Result simple(String id, java.util.function.UnaryOperator<StructureEntry> f, String by) {
        LibraryStore.StoredItem it = store.get(id);
        if (it == null) {
            return Result.fail(id, "msg.not_found", id);
        }
        if (store.isBusy(id)) {
            return Result.fail(id, "msg.busy");
        }
        if (it.readOnly()) {
            return Result.fail(id, "msg.read_only", id);
        }
        StructureEntry e = edits.commit(id, f, by);
        return e == null ? Result.fail(id, "msg.read_only", id) : Result.ok(id, e);
    }

    private static CompletableFuture<Result> done(Result r) {
        return CompletableFuture.completedFuture(r);
    }
}
