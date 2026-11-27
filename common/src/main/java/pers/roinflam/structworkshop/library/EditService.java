package pers.roinflam.structworkshop.library;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;

/**
 * 所有参数改动的唯一入口（设计 6.8）：不管从界面、命令、列表开关还是重载来，都在这里 revision + 1、记下改了哪些路径。
 *
 * <p>补丁合并：服务端留着每个结构最近 32 次修改各改了哪些路径（重启清空）。客户端的 baseRevision 落后时，
 * (base, current] 里每个版本的记录都在、而且和本次的路径没有交集才自动合并（MERGED）；
 * 有交集、记录不全、或者 base 比当前还新，一律 CONFLICT。
 */
public final class EditService {
    public static final int KEEP = 32;
    /** 不参与冲突判断的路径：每次改动都会顺带刷新它们。 */
    private static final Set<String> BOOKKEEPING = Set.of("revision", "meta.modified", "meta.modifiedBy");

    /** 一次修改的记录。paths 为 null 表示「全部路径」（重载时发现文件被手改，查不到具体改了哪里）。 */
    public record Change(int revision, @Nullable Set<String> paths, String by, long at) {
    }

    /** 一次修改的结果，原样对应 S2CEditResult 的字段。 */
    public record Outcome(EditStatus status, String id, int newRevision, List<FieldError> errors,
                          List<String> conflictPaths, @Nullable String currentJson, String by, long at) {
        public S2CEditResult toPacket(int reqId) {
            List<String> paths = conflictPaths.size() > S2CEditResult.MAX_CONFLICT_PATHS
                    ? conflictPaths.subList(0, S2CEditResult.MAX_CONFLICT_PATHS) : conflictPaths;
            String json = currentJson != null && currentJson.length() <= S2CEditResult.MAX_JSON_CHARS
                    ? currentJson : null;
            String b = by.length() > S2CEditResult.MAX_BY ? by.substring(0, S2CEditResult.MAX_BY) : by;
            String i = id.length() > S2CEditResult.MAX_ID ? id.substring(0, S2CEditResult.MAX_ID) : id;
            return new S2CEditResult(reqId, status, i, newRevision, errors, List.copyOf(paths), json, b, at);
        }

        static Outcome of(EditStatus status, String id, List<FieldError> errors) {
            return new Outcome(status, id, 0, errors, List.of(), null, "", 0L);
        }
    }

    private final LibraryStore store;
    private final Map<String, Deque<Change>> log = new HashMap<>();

    public EditService(LibraryStore store) {
        this.store = store;
        store.attachEdits(this);
    }

    // ---- 记录 ----

    void record(String id, int revision, @Nullable Set<String> paths, String by) {
        Deque<Change> d = log.computeIfAbsent(id, k -> new ArrayDeque<>());
        d.addLast(new Change(revision, paths == null ? null : Set.copyOf(paths), by, System.currentTimeMillis()));
        while (d.size() > KEEP) {
            d.removeFirst();
        }
    }

    /** 重载发现文件变了：记成「全部路径」，手里拿着旧版本草稿的人提交时一律冲突。 */
    public void recordAll(String id, int revision, String by) {
        record(id, revision, null, by);
    }

    public void forget(String id) {
        log.remove(id);
    }

    /** 改 ID 时路径记录跟着搬到新 ID 下。 */
    public void rename(String from, String to) {
        Deque<Change> d = log.remove(from);
        if (d != null) {
            log.put(to, d);
        }
    }

    public void clear() {
        log.clear();
    }

    public List<Change> changes(String id) {
        Deque<Change> d = log.get(id);
        return d == null ? List.of() : List.copyOf(d);
    }

    // ---- 补丁 ----

    /**
     * 解析补丁 JSON：顶层对象，键是字段路径，值是新值。列表字段可以用「路径+」「路径-」表示往列表里加 / 删
     * （批量加标签用），在 {@link #expand} 里展开成整份新列表。
     */
    public static Map<String, JsonElement> parseChanges(String json) throws EntryFormatException {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonParseException e) {
            throw new EntryFormatException("bad changes json: " + e.getMessage(), 0);
        }
        if (!(root instanceof JsonObject obj)) {
            throw new EntryFormatException("changes must be an object", 0);
        }
        Map<String, JsonElement> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
            out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    private static String basePath(String key) {
        return key.endsWith("+") || key.endsWith("-") ? key.substring(0, key.length() - 1) : key;
    }

    /** 把「路径+ / 路径-」按当前条目展开成整份列表；其余原样。 */
    static Map<String, JsonElement> expand(StructureEntry current, Map<String, JsonElement> changes)
            throws EntryFormatException {
        Map<String, JsonElement> out = new LinkedHashMap<>();
        JsonObject tree = null;
        for (Map.Entry<String, JsonElement> e : changes.entrySet()) {
            String key = e.getKey();
            if (!key.endsWith("+") && !key.endsWith("-")) {
                out.put(key, e.getValue());
                continue;
            }
            String path = basePath(key);
            EntryPaths.PathInfo info = EntryPaths.info(path);
            if (info == null || info.kind() != EntryPaths.Kind.LIST) {
                throw new EntryFormatException("not a list: " + path, 0);
            }
            if (tree == null) {
                tree = EntryCodecs.toTree(current);
            }
            JsonElement base = out.containsKey(path) ? out.get(path) : EntryPaths.get(tree, path);
            List<JsonElement> list = new ArrayList<>();
            if (base instanceof JsonArray arr) {
                arr.forEach(list::add);
            }
            List<JsonElement> items = new ArrayList<>();
            if (e.getValue() instanceof JsonArray arr) {
                arr.forEach(items::add);
            } else {
                items.add(e.getValue());
            }
            if (key.endsWith("+")) {
                for (JsonElement x : items) {
                    if (!list.contains(x)) {
                        list.add(x);
                    }
                }
            } else {
                list.removeAll(items);
            }
            JsonArray next = new JsonArray();
            list.forEach(next::add);
            out.put(path, next);
        }
        return out;
    }

    /**
     * 应用一份补丁。base 是客户端打开时的 revision；force 为真时不查冲突直接覆盖（「用我的覆盖」，以及命令）。
     * 只允许改 {@link EntryPaths#editable} 的路径；改完过校验器，本次新冒出来的错误级问题会拒绝（原来就有的不挡，
     * 免得一个旧问题让整个结构改不动）。
     */
    public Outcome patch(String id, int base, Map<String, JsonElement> rawChanges, boolean force, String by) {
        LibraryStore.StoredItem it = store.get(id);
        if (it == null) {
            return Outcome.of(EditStatus.NOT_FOUND, id, List.of());
        }
        StructureEntry cur = it.entry();
        if (cur == null || it.readOnly()) {
            return Outcome.of(EditStatus.READ_ONLY, id, List.of());
        }
        if (store.isBusy(id)) {
            // 改 ID、删除、覆盖保存正在 IO 线程上挪文件：这时写进去的 .json 会落在挪完之后，改动丢掉还会留下旧 ID 的文件
            return Outcome.of(EditStatus.BUSY, id, List.of());
        }
        List<FieldError> pathErrors = new ArrayList<>();
        for (String key : rawChanges.keySet()) {
            String path = basePath(key);
            if (!EntryPaths.editable(path)) {
                pathErrors.add(FieldError.error(path, "msg.not_editable", path));
            }
        }
        if (!pathErrors.isEmpty()) {
            return Outcome.of(EditStatus.INVALID, id, pathErrors);
        }
        Map<String, JsonElement> changes;
        try {
            changes = expand(cur, rawChanges);
        } catch (EntryFormatException e) {
            return Outcome.of(EditStatus.INVALID, id, List.of(FieldError.error("", "msg.bad_value", e.getMessage())));
        }
        EditStatus okStatus = EditStatus.OK;
        Change lastOther = null;
        int current = cur.revision();
        if (!force && base != current) {
            Conflict c = conflict(id, base, current, changes.keySet());
            if (c != null) {
                return new Outcome(EditStatus.CONFLICT, id, current, List.of(), c.paths, currentJson(it), c.by, c.at);
            }
            okStatus = EditStatus.MERGED;
            List<Change> since = changes(id);
            lastOther = since.isEmpty() ? null : since.get(since.size() - 1);
        }
        StructureEntry next;
        try {
            next = applyChecked(cur, changes);
        } catch (FieldException e) {
            return Outcome.of(EditStatus.INVALID, id, List.of(e.error));
        }
        String cat = next.meta().category();
        if (!cat.equals(cur.meta().category()) && !CategoryKeys.acceptable(cat)) {
            // 新写进来的分类键要合规（旧文件里不合规的只给警告，见设计 15.2）
            return Outcome.of(EditStatus.INVALID, id,
                    List.of(FieldError.error("meta.category", "valid.bad_category", "meta.category")));
        }
        List<FieldError> before = it.problems();
        List<FieldError> after = validate(next);
        if (newErrors(cur, before, next, after)) {
            return Outcome.of(EditStatus.INVALID, id, after);
        }
        StructureEntry committed = commitEntry(id, cur, next, changedPaths(cur, next, changes.keySet()), by);
        String who = okStatus == EditStatus.MERGED && lastOther != null ? lastOther.by() : by;
        long at = okStatus == EditStatus.MERGED && lastOther != null ? lastOther.at() : System.currentTimeMillis();
        return new Outcome(okStatus, id, committed.revision(), store.get(id).problems(), List.of(),
                currentJson(store.get(id)), who, at);
    }

    private record Conflict(List<String> paths, String by, long at) {
    }

    /** null = 能合并；否则是冲突的路径（记录不全时为空）和最近一次相关修改的人和时间。 */
    private @Nullable Conflict conflict(String id, int base, int current, Set<String> mine) {
        List<Change> all = changes(id);
        if (base > current) {
            Change last = all.isEmpty() ? null : all.get(all.size() - 1);
            return new Conflict(List.of(), last == null ? "" : last.by(), last == null ? 0L : last.at());
        }
        List<Change> since = new ArrayList<>();
        for (Change c : all) {
            if (c.revision() > base && c.revision() <= current) {
                since.add(c);
            }
        }
        Set<Integer> revs = new HashSet<>();
        for (Change c : since) {
            revs.add(c.revision());
        }
        Change last = since.isEmpty() ? (all.isEmpty() ? null : all.get(all.size() - 1)) : since.get(since.size() - 1);
        String lastBy = last == null ? "" : last.by();
        long lastAt = last == null ? 0L : last.at();
        for (int r = base + 1; r <= current; r++) {
            if (!revs.contains(r)) {
                return new Conflict(List.of(), lastBy, lastAt);
            }
        }
        LinkedHashSet<String> hit = new LinkedHashSet<>();
        Change hitBy = null;
        boolean mineShifts = shiftsPrimary(mine);
        for (Change c : since) {
            if (c.paths() == null) {
                return new Conflict(List.of(), c.by(), c.at());
            }
            for (String p : mine) {
                if (c.paths().contains(p)) {
                    hit.add(p);
                    hitBy = c;
                }
            }
            // 主放法被一方删掉 / 换掉时，另一方改的主放法字段会落到顶上来的那种上：整组算冲突
            if (mineShifts || shiftsPrimary(c.paths())) {
                boolean theirs = c.paths().stream().anyMatch(EditService::placeGroup);
                if (theirs) {
                    for (String p : mine) {
                        if (placeGroup(p)) {
                            hit.add(p);
                            hitBy = c;
                        }
                    }
                }
            }
        }
        if (hit.isEmpty()) {
            return null;
        }
        return new Conflict(new ArrayList<>(hit), hitBy.by(), hitBy.at());
    }

    private static final class FieldException extends Exception {
        final FieldError error;

        FieldException(FieldError error) {
            super(error.key());
            this.error = error;
        }
    }

    /** 逐条试一遍，哪个路径的值不对就报哪个路径，再整体应用。 */
    private static StructureEntry applyChecked(StructureEntry cur, Map<String, JsonElement> changes)
            throws FieldException {
        for (Map.Entry<String, JsonElement> e : changes.entrySet()) {
            try {
                EntryPaths.apply(cur, Map.of(e.getKey(), e.getValue()));
            } catch (EntryFormatException | RuntimeException ex) {
                throw new FieldException(FieldError.error(e.getKey(), "valid.default_used", e.getKey()));
            }
        }
        try {
            return EntryPaths.apply(cur, changes);
        } catch (EntryFormatException | RuntimeException ex) {
            throw new FieldException(FieldError.error("", "msg.bad_value", String.valueOf(ex.getMessage())));
        }
    }

    private static Set<String> changedPaths(StructureEntry from, StructureEntry to, Set<String> requested) {
        Set<String> paths = new LinkedHashSet<>(EntryPaths.diff(from, to).keySet());
        // 值没变的也照记：别人手里的旧草稿改了同一处，提交时照样提示
        paths.addAll(requested);
        paths.removeAll(BOOKKEEPING);
        return paths;
    }

    private List<FieldError> validate(StructureEntry e) {
        List<StructureEntry> others = new ArrayList<>();
        for (LibraryStore.StoredItem o : store.items()) {
            if (o.entry() != null && !o.id.equals(e.id())) {
                others.add(o.entry());
            }
        }
        return pers.roinflam.structworkshop.data.EntryValidator.validate(e, store.validation().create(others));
    }

    /**
     * 改后有没有冒出新错误。跟放法走的错误按「那种放法的内容 + 子路径」比，不按下标：
     * 删掉前面一种、主放法换人后，后面那种原有的错误只是换了下标，不算新错误。
     */
    private static boolean newErrors(StructureEntry from, List<FieldError> before, StructureEntry to,
                                     List<FieldError> after) {
        Set<String> old = new HashSet<>();
        for (FieldError f : before) {
            if (f.severity() == Severity.ERROR) {
                old.add(errorKey(from, f));
            }
        }
        for (FieldError f : after) {
            if (f.severity() == Severity.ERROR && !old.contains(errorKey(to, f))) {
                return true;
            }
        }
        return false;
    }

    private static String errorKey(StructureEntry e, FieldError f) {
        String p = f.path();
        int k = 0;
        String sub = p;
        if (p.startsWith(MORE_PLACES_PREFIX)) {
            int dot = p.indexOf('.', MORE_PLACES_PREFIX.length());
            k = -1;
            if (dot > 0) {
                try {
                    k = Integer.parseInt(p.substring(MORE_PLACES_PREFIX.length(), dot));
                    sub = p.substring(dot + 1);
                } catch (NumberFormatException ignored) {
                    k = -1;
                }
            }
        }
        String rest = "|" + f.key() + "|" + f.args();
        if (k >= 0 && k < e.placeCount() && EntryValidator.perPlacePath(sub)) {
            return "place:" + e.places().get(k) + "|" + sub + rest;
        }
        return p + rest;
    }

    private static final String MORE_PLACES_PREFIX = "morePlaces.";

    /** 跟放法走的路径（主放法那几项 + morePlaces 整个列表）。 */
    private static boolean placeGroup(String path) {
        return path.equals("morePlaces") || EntryValidator.perPlacePath(path);
    }

    /** 这一组路径既动了 morePlaces 又动了主放法：多半是主放法被删 / 换了，主放法那几项的含义跟着变了。 */
    private static boolean shiftsPrimary(Collection<String> paths) {
        boolean more = false;
        boolean primary = false;
        for (String p : paths) {
            if (p.equals("morePlaces")) {
                more = true;
            } else if (EntryValidator.perPlacePath(p)) {
                primary = true;
            }
        }
        return more && primary;
    }

    // ---- 直接改（列表开关、批量、命令、重新选址……） ----

    /**
     * 不查冲突地改一条：change 给出新条目（revision 由这里管），改了哪些路径按前后差异自动算。
     * 返回改后的条目；条目不存在、只读、正在改 ID / 删除 / 覆盖保存（{@link LibraryStore#isBusy}）时返回 null。
     */
    public @Nullable StructureEntry commit(String id, UnaryOperator<StructureEntry> change, String by) {
        LibraryStore.StoredItem it = store.get(id);
        if (it == null || it.entry() == null || it.readOnly() || store.isBusy(id)) {
            return null;
        }
        StructureEntry cur = it.entry();
        StructureEntry next = change.apply(cur);
        return commitEntry(id, cur, next, changedPaths(cur, next, Set.of()), by);
    }

    /** 记下修改并写回：revision + 1、修改时间、修改者。 */
    StructureEntry commitEntry(String id, StructureEntry cur, StructureEntry next, Set<String> paths, String by) {
        int rev = cur.revision() + 1;
        StructureEntry.Meta m = next.meta();
        StructureEntry out = next.withRevision(rev).withMeta(new StructureEntry.Meta(m.name(), m.description(),
                m.category(), m.tags(), m.author(), m.notes(), m.created(), Instant.now(), by));
        store.replaceEntry(id, out);
        record(id, rev, paths, by);
        return out;
    }

    public static @Nullable String currentJson(@Nullable LibraryStore.StoredItem it) {
        if (it == null || it.entry() == null) {
            return null;
        }
        return EntryCodecs.writeJson(it.entry(), it.unknown());
    }
}
