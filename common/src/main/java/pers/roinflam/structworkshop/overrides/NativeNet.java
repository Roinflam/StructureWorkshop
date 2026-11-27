package pers.roinflam.structworkshop.overrides;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeGlobal;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.OrphanInfo;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.net.c2s.C2SNativeAction;
import pers.roinflam.structworkshop.net.c2s.C2SNativeDetail;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.net.c2s.C2SNativeList;
import pers.roinflam.structworkshop.net.c2s.C2SNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CNativeActionResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeChanged;
import pers.roinflam.structworkshop.net.s2c.S2CNativeDetail;
import pers.roinflam.structworkshop.net.s2c.S2CNativeEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeList;
import pers.roinflam.structworkshop.net.s2c.S2CNativeState;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.overrides.content.NativeContentNet;

/**
 * 游戏内结构相关的 C2S 包在服务端的落脚处。发包走 lib.out()，测试能换成记录器。
 * 动作的参数约定：RESET 的 arg 是路径（空 = 整条），SET_ENABLED 的 arg 是 true / false，
 * RESET_ALL 不带 confirm 时只回 NEED_CONFIRM 和要恢复几条，LOCATE 只看 ids 的第一个。
 */
public final class NativeNet {
    private static final int MAX_DETAIL_CHARS = S2CNativeDetail.MAX_JSON_CHARS;

    // 上一次推给订阅者的摘要；改动后只推变了的那几条
    private static @Nullable Pushed pushed;

    private record Pushed(OverridesModule.Runtime rt, Map<ResourceLocation, NativeSetSummary> sets,
                          Map<ResourceLocation, NativeStructureSummary> structures, List<OrphanInfo> orphans,
                          S2CNativeState state) {
    }

    private NativeNet() {
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }

    private static void failed(Library lib, ServerPlayer p, int reqId, ReqError err, String key, Object... args) {
        lib.out().send(p, new S2CRequestFailed(reqId, err, tr(key, args)));
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeList msg) {
        if (!SwPermissions.has(sender, Perm.VIEW)) {
            failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
            return;
        }
        OverridesModule.Runtime rt = OverridesModule.runtime();
        if (rt == null) {
            lib.out().send(sender, new S2CNativeList(msg.reqId(), 0, 0, 1, List.of(), List.of(), List.of(), List.of()));
            return;
        }
        NativeCatalog cat = new NativeCatalog(rt);
        for (S2CNativeList page : pages(msg.reqId(), rt.store.revision(), cat)) {
            lib.out().send(sender, page);
        }
    }

    public static List<S2CNativeList> pages(int reqId, long revision, NativeCatalog cat) {
        List<NativeSetSummary> sets = cat.setSummaries();
        List<NativeStructureSummary> structures = cat.structureSummaries();
        int pages = Math.max(1, Math.max(ceil(sets.size(), S2CNativeList.MAX_SETS),
                ceil(structures.size(), S2CNativeList.MAX_STRUCTURES)));
        List<OrphanInfo> orphans = cat.orphans();
        if (orphans.size() > S2CNativeList.MAX_ORPHANS) {
            orphans = orphans.subList(0, S2CNativeList.MAX_ORPHANS);
        }
        var ns = cat.namespaces();
        if (ns.size() > S2CNativeList.MAX_NAMESPACES) {
            ns = ns.subList(0, S2CNativeList.MAX_NAMESPACES);
        }
        List<S2CNativeList> out = new ArrayList<>(pages);
        for (int i = 0; i < pages; i++) {
            out.add(new S2CNativeList(reqId, revision, i, pages, i == 0 ? ns : List.of(),
                    slice(sets, i, S2CNativeList.MAX_SETS), slice(structures, i, S2CNativeList.MAX_STRUCTURES),
                    i == 0 ? orphans : List.of()));
        }
        return out;
    }

    private static int ceil(int n, int per) {
        return (n + per - 1) / per;
    }

    private static <T> List<T> slice(List<T> all, int page, int per) {
        int from = page * per;
        if (from >= all.size()) {
            return List.of();
        }
        return List.copyOf(all.subList(from, Math.min(all.size(), from + per)));
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeDetail msg) {
        if (!SwPermissions.has(sender, Perm.VIEW)) {
            failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
            return;
        }
        OverridesModule.Runtime rt = OverridesModule.runtime();
        JsonObject json = rt == null ? null : new NativeCatalog(rt).detail(msg.kind(), msg.id());
        if (json == null) {
            failed(lib, sender, msg.reqId(), ReqError.ERROR, "msg.not_found", msg.id().toString());
            return;
        }
        String text = json.toString();
        if (text.length() > MAX_DETAIL_CHARS) {
            json.add("biomesExpanded", new com.google.gson.JsonArray());
            json.addProperty("truncated", true);
            text = json.toString();
            if (text.length() > MAX_DETAIL_CHARS) {
                failed(lib, sender, msg.reqId(), ReqError.ERROR, "msg.error");
                return;
            }
        }
        lib.out().send(sender, new S2CNativeDetail(msg.reqId(), msg.kind(), msg.id(),
                rt.store.recordRev(msg.kind(), msg.id()), text));
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeEdit msg) {
        OverridesModule.Runtime rt = OverridesModule.runtime();
        EditResult r;
        JsonObject changes = parseObject(msg.changesJson());
        if (rt == null) {
            r = EditResult.UNAVAILABLE;
        } else if (changes == null) {
            r = new EditResult(NativeEditStatus.INVALID, rt.store.revision(),
                    List.of(FieldError.error("", "valid.native.bad_json")), List.of(), null, List.of());
        } else {
            r = rt.store.submit(sender, msg.kind(), msg.id(), msg.baseRev(), msg.force(), changes);
        }
        lib.out().send(sender, editResult(msg, r, sender.getGameProfile().getName(), System.currentTimeMillis()));
    }

    public static S2CNativeEditResult editResult(C2SNativeEdit msg, EditResult r, String by, long at) {
        return new S2CNativeEditResult(msg.reqId(), r.status(), msg.kind(), msg.id(), r.newRev(), r.errors(),
                fitPaths(r.conflictPaths(), S2CNativeEditResult.MAX_PATH_CHARS),
                r.current() == null ? null : r.current().toString(),
                fitPaths(r.restartPaths(), S2CNativeEditResult.MAX_RESTART_CHARS), by, at);
    }

    /**
     * 回包里每条路径有长度上限，超了编码时直接抛异常（原版僵尸村庄的模板 ID 加上 "weights." 就有 77 字符）。
     * 超长的折成第一段（weights.xxx → weights），不去重：客户端拿 restartPaths 只数个数。
     */
    static List<String> fitPaths(List<String> paths, int maxChars) {
        if (paths.stream().allMatch(p -> p.length() <= maxChars)) {
            return paths;
        }
        List<String> out = new ArrayList<>(paths.size());
        for (String p : paths) {
            if (p.length() > maxChars) {
                int dot = p.indexOf('.');
                p = dot > 0 && dot <= maxChars ? p.substring(0, dot) : p.substring(0, maxChars);
            }
            out.add(p);
        }
        return out;
    }

    private static @Nullable JsonObject parseObject(String text) {
        try {
            JsonElement e = JsonParser.parseString(text);
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeAction msg) {
        if (msg.action().content()) {
            NativeContentNet.handle(lib, sender, msg);
            return;
        }
        NativeAction a = msg.action();
        Perm need = a == NativeAction.RESET && msg.kind() == NativeKind.GLOBAL ? Perm.ADMIN : a.required();
        if (!SwPermissions.has(sender, need)) {
            reply(lib, sender, msg, NativeActionStatus.DENIED, List.of(tr("msg.no_permission")), 0, 0);
            return;
        }
        OverridesModule.Runtime rt = OverridesModule.runtime();
        if (rt == null || (a != NativeAction.LOCATE && !rt.store.available())) {
            reply(lib, sender, msg, NativeActionStatus.UNAVAILABLE, List.of(), 0, 0);
            return;
        }
        if (a != NativeAction.LOCATE && rt.store.writeBlocked()) {
            reply(lib, sender, msg, NativeActionStatus.UNAVAILABLE, List.of(tr("native.reason.write_blocked")), 0, 0);
            return;
        }
        switch (a) {
            case RESET -> {
                int done = 0, failedN = 0;
                for (ResourceLocation id : msg.ids()) {
                    if (reset(rt, sender, msg.kind(), id, msg.arg())) {
                        done++;
                    } else {
                        failedN++;
                    }
                }
                reply(lib, sender, msg, failedN > 0 && done == 0 ? NativeActionStatus.NOT_FOUND
                        : NativeActionStatus.OK, List.of(), done, failedN);
            }
            case RESET_ALL -> {
                int n = new NativeCatalog(rt).editedCount();
                if (!msg.confirm()) {
                    reply(lib, sender, msg, NativeActionStatus.NEED_CONFIRM,
                            List.of(tr("native.reset_all.confirm", n)), 0, 0);
                    return;
                }
                rt.store.resetAll();
                reply(lib, sender, msg, NativeActionStatus.OK, List.of(tr("native.reset_all.done", n)), n, 0);
            }
            case DELETE_ORPHAN -> {
                NativeCatalog cat = new NativeCatalog(rt);
                int done = 0, failedN = 0;
                for (ResourceLocation id : msg.ids()) {
                    if (cat.isOrphan(msg.kind(), id) && rt.store.resetRecord(msg.kind(), id)) {
                        done++;
                    } else {
                        failedN++;
                    }
                }
                reply(lib, sender, msg, done == 0 && failedN > 0 ? NativeActionStatus.NOT_FOUND
                        : NativeActionStatus.OK, List.of(), done, failedN);
            }
            case SET_ENABLED -> {
                if (msg.kind() != NativeKind.STRUCTURE
                        || !(msg.arg().equals("true") || msg.arg().equals("false"))) {
                    reply(lib, sender, msg, NativeActionStatus.INVALID, List.of(), 0, msg.ids().size());
                    return;
                }
                boolean on = msg.arg().equals("true");
                int done = 0, failedN = 0;
                List<Component> lines = new ArrayList<>();
                for (ResourceLocation id : msg.ids()) {
                    EditResult r = setEnabled(rt, sender, id, on);
                    if (r.status() == NativeEditStatus.OK || r.status() == NativeEditStatus.MERGED) {
                        done++;
                    } else {
                        failedN++;
                        if (lines.size() < S2CNativeActionResult.MAX_LINES) {
                            lines.add(tr("native.action.failed_one", id.toString(), r.status().name()));
                        }
                    }
                }
                reply(lib, sender, msg, done == 0 && failedN > 0 ? NativeActionStatus.INVALID
                        : NativeActionStatus.OK, lines, done, failedN);
            }
            case LOCATE -> {
                if (msg.ids().isEmpty()) {
                    reply(lib, sender, msg, NativeActionStatus.INVALID, List.of(), 0, 0);
                    return;
                }
                Consumer<NativeLocate.Result> send = res -> {
                    if (!sender.hasDisconnected()) {
                        reply(lib, sender, msg, res.found() ? NativeActionStatus.OK : NativeActionStatus.NOT_FOUND,
                                res.lines(), res.found() ? 1 : 0, res.found() ? 0 : 1);
                    }
                };
                NativeLocate.Result now = NativeLocate.find(rt, sender.serverLevel(), sender.blockPosition(),
                        msg.ids().get(0), send);
                if (now != null) {
                    send.accept(now);
                }
            }
            default -> reply(lib, sender, msg, NativeActionStatus.INVALID, List.of(), 0, 0);
        }
    }

    static boolean reset(OverridesModule.Runtime rt, @Nullable ServerPlayer by, NativeKind kind, ResourceLocation id,
                         String path) {
        if (path == null || path.isEmpty()) {
            return rt.store.resetRecord(kind, id);
        }
        JsonObject ch = new JsonObject();
        ch.add(path, JsonNull.INSTANCE);
        NativeEditStatus s = rt.store.submit(by, kind, id, 0, true, ch).status();
        return s == NativeEditStatus.OK || s == NativeEditStatus.MERGED;
    }

    static EditResult setEnabled(OverridesModule.Runtime rt, @Nullable ServerPlayer by, ResourceLocation id,
                                 boolean on) {
        JsonObject ch = new JsonObject();
        ch.addProperty("enabled", on);
        return rt.store.submit(by, NativeKind.STRUCTURE, id, 0, true, ch);
    }

    private static void reply(Library lib, ServerPlayer p, C2SNativeAction msg, NativeActionStatus st,
                              List<Component> lines, int done, int failedN) {
        lib.out().send(p, new S2CNativeActionResult(msg.reqId(), st, "", lines, done, failedN));
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeTemplates msg) {
        NativeContentNet.handle(lib, sender, msg);
    }

    public static void sendState(Library lib, ServerPlayer player) {
        lib.out().send(player, state(OverridesModule.runtime()));
    }

    static S2CNativeState state(@Nullable OverridesModule.Runtime rt) {
        if (rt == null) {
            return new S2CNativeState(false, (byte) 0, false, 0,
                    new NativeGlobal(1f, true, false, false, false, List.of()), 0, 0);
        }
        NativeCatalog cat = new NativeCatalog(rt);
        return new S2CNativeState(rt.available(), rt.reason(), rt.partial(), rt.store.revision(), cat.global(),
                cat.editedCount(), cat.disabledCount());
    }

    /** 开服完成时记下第一份摘要，之后的推送拿它比。 */
    static void prime(OverridesModule.Runtime rt) {
        NativeCatalog cat = new NativeCatalog(rt);
        pushed = new Pushed(rt, cat.setSummaryMap(), cat.structureSummaryMap(), cat.orphans(), state(rt));
    }

    static void forget() {
        pushed = null;
    }

    /** 改动表变了（编辑、重读、库变了）：给开着结构库的人推变了的摘要，状态变了再推状态。 */
    static void pushChanges(OverridesModule.Runtime rt) {
        Pushed old = pushed;
        if (old == null || old.rt != rt) {
            prime(rt);
            return;
        }
        Library lib = LibraryModule.current();
        NativeCatalog cat = new NativeCatalog(rt);
        Map<ResourceLocation, NativeSetSummary> sets = cat.setSummaryMap();
        Map<ResourceLocation, NativeStructureSummary> structures = cat.structureSummaryMap();
        List<OrphanInfo> orphans = cat.orphans();
        S2CNativeState st = state(rt);
        pushed = new Pushed(rt, sets, structures, orphans, st);
        if (lib == null) {
            return;
        }
        List<NativeSetSummary> ds = new ArrayList<>();
        sets.forEach((id, s) -> {
            if (!Objects.equals(old.sets.get(id), s)) {
                ds.add(s);
            }
        });
        List<NativeStructureSummary> dt = new ArrayList<>();
        structures.forEach((id, s) -> {
            if (!Objects.equals(old.structures.get(id), s)) {
                dt.add(s);
            }
        });
        List<OrphanInfo> gone = new ArrayList<>(old.orphans);
        gone.removeAll(orphans);
        List<S2CNativeChanged> packets = changed(st.revision(), ds, dt, gone);
        boolean stateChanged = !st.equals(old.state);
        if (packets.isEmpty() && !stateChanged) {
            return;
        }
        for (ServerPlayer p : lib.subs().subscribers()) {
            if (stateChanged) {
                lib.out().send(p, st);
            }
            for (S2CNativeChanged c : packets) {
                lib.out().send(p, c);
            }
        }
    }

    public static List<S2CNativeChanged> changed(long rev, List<NativeSetSummary> sets, List<NativeStructureSummary> structures,
                                          List<OrphanInfo> gone) {
        List<S2CNativeChanged> out = new ArrayList<>();
        int n = Math.max(ceil(sets.size(), S2CNativeChanged.MAX_SETS),
                Math.max(ceil(structures.size(), S2CNativeChanged.MAX_STRUCTURES),
                        ceil(gone.size(), S2CNativeChanged.MAX_ORPHANS)));
        for (int i = 0; i < n; i++) {
            out.add(new S2CNativeChanged(rev, slice(sets, i, S2CNativeChanged.MAX_SETS),
                    slice(structures, i, S2CNativeChanged.MAX_STRUCTURES),
                    slice(gone, i, S2CNativeChanged.MAX_ORPHANS)));
        }
        return out;
    }
}
