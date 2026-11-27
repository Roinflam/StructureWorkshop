package pers.roinflam.structworkshop.library;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.loot.LootDataType;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.CategoryKeys;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.ContainerInfo;
import pers.roinflam.structworkshop.data.EntryAction;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntryPaths;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.EntryValidator;
import pers.roinflam.structworkshop.data.EstimateResult;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.LocateStatus;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.Phase;
import pers.roinflam.structworkshop.data.RemapRule;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.PlaceOutcome;
import pers.roinflam.structworkshop.data.PlaceStatus;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.SaveStatus;
import pers.roinflam.structworkshop.data.Severity;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TemplatePurpose;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.net.c2s.C2SBatchEdit;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SCategoryOp;
import pers.roinflam.structworkshop.net.c2s.C2SContainers;
import pers.roinflam.structworkshop.net.c2s.C2SEntryAction;
import pers.roinflam.structworkshop.net.c2s.C2SEntryEdit;
import pers.roinflam.structworkshop.net.c2s.C2SEntryRequest;
import pers.roinflam.structworkshop.net.c2s.C2SEstimate;
import pers.roinflam.structworkshop.net.c2s.C2SListRequest;
import pers.roinflam.structworkshop.net.c2s.C2SLocate;
import pers.roinflam.structworkshop.net.c2s.C2SLookup;
import pers.roinflam.structworkshop.net.c2s.C2SNativeAction;
import pers.roinflam.structworkshop.net.c2s.C2SNativeDetail;
import pers.roinflam.structworkshop.net.c2s.C2SNativeEdit;
import pers.roinflam.structworkshop.net.c2s.C2SNativeList;
import pers.roinflam.structworkshop.net.c2s.C2SNativePreview;
import pers.roinflam.structworkshop.net.c2s.C2SNativeTemplates;
import pers.roinflam.structworkshop.net.c2s.C2SPanel;
import pers.roinflam.structworkshop.net.c2s.C2SRemapApply;
import pers.roinflam.structworkshop.net.c2s.C2SRemapProbe;
import pers.roinflam.structworkshop.net.c2s.C2SSaveRequest;
import pers.roinflam.structworkshop.net.c2s.C2SSelectionOp;
import pers.roinflam.structworkshop.net.c2s.C2SSetPoint;
import pers.roinflam.structworkshop.net.c2s.C2STemplateRequest;
import pers.roinflam.structworkshop.net.c2s.C2STerrainFitSet;
import pers.roinflam.structworkshop.net.c2s.C2STestPlace;
import pers.roinflam.structworkshop.net.c2s.C2SUndo;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CEntryDetail;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryList;
import pers.roinflam.structworkshop.net.s2c.S2CLocateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLookup;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;
import pers.roinflam.structworkshop.net.s2c.S2CToast;
import pers.roinflam.structworkshop.overrides.NativeNet;
import pers.roinflam.structworkshop.overrides.content.NativePreviewService;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.service.ServerNetHandler;
import pers.roinflam.structworkshop.service.WorldgenService;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 第七节所有客户端包的服务端处理。每个包都先过通用检查（设计 7、6.7）：权限在服务端重新查，
 * 限流每人每秒 30 个、突发 60 个（上传分片不计），限流命中和处理时出异常都不悄悄丢——带 reqId 的回
 * S2CRequestFailed，客户端那边的请求就此结束等待。没有权限时回各自的 DENIED，不改任何状态。
 */
public final class ServerNetHandlerImpl implements ServerNetHandler {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final double RATE_PER_SECOND = 30.0;
    public static final double BURST = 60.0;
    public static final long LOCATE_COOLDOWN_MS = 2000;
    public static final long ESTIMATE_COOLDOWN_MS = 5000;
    public static final int MAX_LOCATE_RADIUS = 30000;

    private final Supplier<Library> libs;
    private final Map<UUID, double[]> buckets = new ConcurrentHashMap<>();
    private final Map<UUID, long[]> cooldowns = new ConcurrentHashMap<>();

    public ServerNetHandlerImpl(Supplier<Library> libs) {
        this.libs = libs;
    }

    // ---- 通用检查 ----

    /** 令牌桶：容量 60，每秒回 30 个。 */
    boolean admit(UUID player) {
        long now = System.nanoTime();
        double[] b = buckets.computeIfAbsent(player, k -> new double[]{BURST, now});
        synchronized (b) {
            double tokens = Math.min(BURST, b[0] + (now - (long) b[1]) / 1e9 * RATE_PER_SECOND);
            b[1] = now;
            if (tokens < 1.0) {
                b[0] = tokens;
                return false;
            }
            b[0] = tokens - 1.0;
            return true;
        }
    }

    /** 测试用：把某人的令牌桶填满（前一个测试刷光了也不影响下一个）。 */
    public void resetLimits(UUID player) {
        buckets.remove(player);
        cooldowns.remove(player);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("structworkshop." + key, args);
    }

    private static void failed(Library lib, ServerPlayer p, int reqId, ReqError err, String key, Object... args) {
        lib.out.send(p, new S2CRequestFailed(reqId, err, tr(key, args)));
    }

    private static void toast(Library lib, ServerPlayer p, ToastKind kind, String key, Object... args) {
        lib.out.send(p, new S2CToast(kind, tr(key, args), true));
    }

    /** 处理一个带 reqId 的包：没有库、被限流、出异常都回失败包。 */
    private void withReq(ServerPlayer p, int reqId, Handler body) {
        Library lib = libs.get();
        if (lib == null) {
            Outbox.NETWORK.send(p, new S2CRequestFailed(reqId, ReqError.ERROR, tr("msg.error")));
            return;
        }
        if (!admit(p.getUUID())) {
            failed(lib, p, reqId, ReqError.BUSY, "msg.busy");
            return;
        }
        try {
            body.run(lib);
        } catch (RuntimeException e) {
            LOGGER.error("structworkshop: request {} from {} failed", reqId, p.getGameProfile().getName(), e);
            failed(lib, p, reqId, ReqError.ERROR, "msg.error");
        }
    }

    /** 不带 reqId 的包：限流时给个提示，异常只记日志。 */
    private void noReq(ServerPlayer p, boolean limited, Handler body) {
        Library lib = libs.get();
        if (lib == null) {
            return;
        }
        if (limited && !admit(p.getUUID())) {
            toast(lib, p, ToastKind.WARN, "msg.busy");
            return;
        }
        try {
            body.run(lib);
        } catch (RuntimeException e) {
            LOGGER.error("structworkshop: packet from {} failed", p.getGameProfile().getName(), e);
        }
    }

    @FunctionalInterface
    private interface Handler {
        void run(Library lib);
    }

    private static String by(ServerPlayer p) {
        return p.getGameProfile().getName();
    }

    // ---- 选区 ----

    @Override
    public void handle(ServerPlayer sender, C2SSetPoint msg) {
        noReq(sender, true, lib -> {
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                toast(lib, sender, ToastKind.WARN, "msg.no_permission");
                return;
            }
            SelectionManager.Result r = lib.selections.setPoint(sender, msg.which(), msg.pos(), msg.mode());
            if (!r.ok()) {
                toast(lib, sender, ToastKind.WARN, r.error(), r.args());
            }
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SSelectionOp msg) {
        noReq(sender, true, lib -> {
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                toast(lib, sender, ToastKind.WARN, "msg.no_permission");
                return;
            }
            SelectionManager.Result r = lib.selections.op(sender, msg.op(), msg.dir(), msg.amount());
            if (!r.ok()) {
                toast(lib, sender, ToastKind.WARN, r.error(), r.args());
            }
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SPanel msg) {
        noReq(sender, false, lib -> {
            if (msg.open() && !SwPermissions.has(sender, Perm.VIEW)) {
                if (SwPermissions.has(sender, Perm.EDIT)) {
                    // 只有 edit 的人能开保存框：不订阅，但要一份分类表给分类下拉用
                    lib.subs.sendCategories(sender);
                    return;
                }
                toast(lib, sender, ToastKind.WARN, "msg.no_permission");
                return;
            }
            if (msg.open() && !lib.subs.subscribed(sender.getUUID())) {
                // 先发分类表，再照常等列表请求（设计 15.2「同步」）。已经订阅的人连发打开不再回表：
                // 表变了会推给他，重发只是白占带宽
                lib.subs.sendCategories(sender);
                NativeNet.sendState(lib, sender);
                SwServices.terrainFit().onSubscribe(sender);
            }
            lib.subs.setOpen(sender, msg.open());
        });
    }

    // ---- 列表与详情 ----

    @Override
    public void handle(ServerPlayer sender, C2SListRequest msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
                return;
            }
            List<EntrySummary> all = lib.store.summaries();
            int per = S2CLibraryList.MAX_ENTRIES;
            int pages = Math.max(1, (all.size() + per - 1) / per);
            for (int page = 0; page < pages; page++) {
                List<EntrySummary> slice = all.subList(page * per, Math.min(all.size(), (page + 1) * per));
                lib.out.send(sender, new S2CLibraryList(msg.reqId(), lib.store.version(), page, pages,
                        List.copyOf(slice)));
            }
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SEntryRequest msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
                return;
            }
            LibraryStore.StoredItem it = Ids.valid(msg.id()) ? lib.store.get(msg.id()) : null;
            if (it == null) {
                failed(lib, sender, msg.reqId(), ReqError.ERROR, "msg.not_found", msg.id());
                return;
            }
            String json = EditService.currentJson(it);
            if (json == null || json.length() > S2CEntryDetail.MAX_JSON_CHARS) {
                json = "";
            }
            int rev = it.entry() == null ? 0 : it.entry().revision();
            List<FieldError> problems = it.problems();
            if (it.jsonLine() >= 0) {
                problems = new ArrayList<>(problems);
                problems.add(0, FieldError.error("", "status.json_broken", String.valueOf(it.jsonLine())));
            }
            lib.out.send(sender, new S2CEntryDetail(msg.reqId(), msg.id(), rev, json, it.flags(),
                    cap(problems, S2CEntryDetail.MAX_ERRORS)));
        });
    }

    private static <T> List<T> cap(List<T> list, int max) {
        return list.size() > max ? List.copyOf(list.subList(0, max)) : List.copyOf(list);
    }

    /**
     * 自定义载荷原版上限 1 MB，Forge 和 Fabric 都不替它拆包，候选项按条数截完还可能超（按各字段的字符上限算，最坏约 7 MB），
     * 再按编码后的字节截一次：条目变少，线格式不变。
     */
    static List<LookupEntry> capBytes(List<LookupEntry> list) {
        FriendlyByteBuf tmp = new FriendlyByteBuf(Unpooled.buffer(512));
        long total = 0;
        try {
            for (int i = 0; i < list.size(); i++) {
                tmp.clear();
                list.get(i).write(tmp);
                total += tmp.writerIndex();
                if (total > LOOKUP_MAX_BYTES) {
                    return List.copyOf(list.subList(0, i));
                }
            }
        } finally {
            tmp.release();
        }
        return list;
    }

    // 留出包头和 reqId / kind / 条数的余量
    private static final int LOOKUP_MAX_BYTES = 1_000_000;

    // ---- 修改 ----

    @Override
    public void handle(ServerPlayer sender, C2SEntryEdit msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                editResult(lib, sender, msg.reqId(), EditStatus.DENIED, msg.id(), List.of());
                return;
            }
            if (!Ids.valid(msg.id())) {
                editResult(lib, sender, msg.reqId(), EditStatus.NOT_FOUND, msg.id(), List.of());
                return;
            }
            String text = msg.changesJson();
            if (msg.uploadId() != 0) {
                text = lib.transfers.takeText(sender.getUUID(), msg.uploadId());
                if (text == null) {
                    editResult(lib, sender, msg.reqId(), EditStatus.INVALID, msg.id(),
                            List.of(FieldError.error("", "msg.upload_broken")));
                    return;
                }
            }
            Map<String, JsonElement> changes;
            try {
                changes = EditService.parseChanges(text);
            } catch (EntryFormatException e) {
                editResult(lib, sender, msg.reqId(), EditStatus.INVALID, msg.id(),
                        List.of(FieldError.error("", "msg.bad_value", String.valueOf(e.getMessage()))));
                return;
            }
            EditService.Outcome o = lib.edits.patch(msg.id(), msg.baseRevision(), changes, msg.force(), by(sender));
            if (o.status() == EditStatus.OK || o.status() == EditStatus.MERGED) {
                lib.store.publish();
            }
            lib.out.send(sender, o.toPacket(msg.reqId()));
        });
    }

    private static void editResult(Library lib, ServerPlayer p, int reqId, EditStatus status, String id,
                                   List<FieldError> errors) {
        lib.out.send(p, new EditService.Outcome(status, clipId(id), 0, cap(errors, S2CEditResult.MAX_ERRORS),
                List.of(), null, "", 0L).toPacket(reqId));
    }

    private static String clipId(String id) {
        return id.length() > S2CEditResult.MAX_ID ? id.substring(0, S2CEditResult.MAX_ID) : id;
    }

    /** 操作成功后的回包：单个结构时带上它最新的整份参数。 */
    private static void okResult(Library lib, ServerPlayer p, int reqId, String id, List<FieldError> errors) {
        LibraryStore.StoredItem it = lib.store.get(id);
        String json = EditService.currentJson(it);
        int rev = it != null && it.entry() != null ? it.entry().revision() : 0;
        EditStatus st = errors.isEmpty() ? EditStatus.OK : EditStatus.INVALID;
        lib.out.send(p, new EditService.Outcome(st, clipId(id), rev, cap(errors, S2CEditResult.MAX_ERRORS),
                List.of(), json, by(p), System.currentTimeMillis()).toPacket(reqId));
    }

    private static EditStatus statusOf(@Nullable String error) {
        if ("msg.not_found".equals(error)) {
            return EditStatus.NOT_FOUND;
        }
        if ("msg.read_only".equals(error)) {
            return EditStatus.READ_ONLY;
        }
        if ("msg.busy".equals(error)) {
            return EditStatus.BUSY;
        }
        return EditStatus.INVALID;
    }

    @Override
    public void handle(ServerPlayer sender, C2SEntryAction msg) {
        withReq(sender, msg.reqId(), lib -> {
            EntryAction a = msg.action();
            Perm need = a == EntryAction.PURGE || a == EntryAction.RELOAD_FILE ? Perm.ADMIN : Perm.EDIT;
            String first = msg.ids().isEmpty() ? "" : msg.ids().get(0);
            if (!SwPermissions.has(sender, need)) {
                editResult(lib, sender, msg.reqId(), EditStatus.DENIED, first, List.of());
                return;
            }
            boolean trashKeys = a == EntryAction.RESTORE || a == EntryAction.PURGE;
            for (String id : msg.ids()) {
                boolean ok = trashKeys ? Ids.TRASH_KEY.matcher(id).matches() : Ids.valid(id);
                if (!ok) {
                    editResult(lib, sender, msg.reqId(), EditStatus.INVALID, id,
                            List.of(FieldError.error("id", "valid.bad_id", id)));
                    return;
                }
            }
            if (msg.ids().isEmpty() && a != EntryAction.PURGE && a != EntryAction.IMPORT_FILE) {
                editResult(lib, sender, msg.reqId(), EditStatus.INVALID, "",
                        List.of(FieldError.error("id", "valid.required", "id")));
                return;
            }
            action(lib, sender, msg.reqId(), a, msg.ids(), msg.arg());
        });
    }

    private void action(Library lib, ServerPlayer p, int reqId, EntryAction a, List<String> ids, String arg) {
        String by = by(p);
        String first = ids.isEmpty() ? "" : ids.get(0);
        switch (a) {
            case ENABLE, DISABLE, RESEED, SET_CATEGORY -> {
                String category = "";
                if (a == EntryAction.SET_CATEGORY) {
                    var v = CategoryKeys.valueOf(arg);
                    if (v.isEmpty()) {
                        editResult(lib, p, reqId, EditStatus.INVALID, first,
                                List.of(FieldError.error("meta.category", "valid.bad_category", "meta.category")));
                        return;
                    }
                    category = v.get();
                }
                String cat = category;
                List<FieldError> errors = new ArrayList<>();
                EntryOps.Result last = null;
                for (String id : ids) {
                    EntryOps.Result r = switch (a) {
                        case ENABLE -> lib.ops.setEnabled(id, true, by);
                        case DISABLE -> lib.ops.setEnabled(id, false, by);
                        case RESEED -> lib.ops.reseed(id, by);
                        default -> lib.ops.setCategory(id, cat, by);
                    };
                    last = r;
                    if (!r.ok()) {
                        errors.add(FieldError.error(id, r.error(), r.args().toArray(new String[0])));
                    }
                }
                lib.store.publish();
                if (ids.size() == 1 && last != null && !last.ok()) {
                    editResult(lib, p, reqId, statusOf(last.error()), first, errors);
                } else {
                    okResult(lib, p, reqId, first, errors);
                }
            }
            case DUPLICATE -> lib.ops.duplicate(first, arg.isBlank() ? null : arg.trim(), by)
                    .thenAccept(r -> opsReply(lib, p, reqId, r));
            case RENAME_ID -> lib.ops.renameId(first, arg.trim(), by).thenAccept(r -> opsReply(lib, p, reqId, r));
            case DELETE -> {
                boolean revoke = "revoke".equals(arg);
                List<CompletableFuture<TrashService.Result>> fs = new ArrayList<>();
                for (String id : ids) {
                    fs.add(lib.trash.delete(id, by, revoke));
                }
                joinTrash(lib, p, reqId, first, fs);
            }
            case RESTORE -> {
                List<CompletableFuture<TrashService.Result>> fs = new ArrayList<>();
                fs.add(lib.trash.restore(first, arg.isBlank() ? null : arg.trim(), by));
                joinTrash(lib, p, reqId, first, fs);
            }
            case PURGE -> {
                List<CompletableFuture<Integer>> fs = new ArrayList<>();
                if (ids.isEmpty()) {
                    fs.add(lib.trash.purge(null));
                } else {
                    for (String k : ids) {
                        fs.add(lib.trash.purge(k));
                    }
                }
                CompletableFuture.allOf(fs.toArray(new CompletableFuture[0]))
                        .thenRun(() -> okResult(lib, p, reqId, first, List.of()));
            }
            case RELOAD_FILE -> {
                int[] left = {ids.size()};
                for (String id : ids) {
                    lib.store.reloadOne(id, by, stats -> {
                        if (--left[0] == 0) {
                            okResult(lib, p, reqId, first, List.of());
                        }
                    });
                }
            }
            case IMPORT_FILE -> lib.importExport.importFile(arg, first.isEmpty() ? null : first, java.util.Map.of(), by)
                    .thenAccept(r -> {
                        opsReply(lib, p, reqId, r);
                        if (r.ok() && !r.args().isEmpty() && !"0".equals(r.args().get(0))) {
                            toast(lib, p, ToastKind.INFO, "msg.stripped_cmd", r.args().get(0));
                        }
                    });
            case EXPORT_NBT, EXPORT_SCHEM -> lib.importExport.export(first, a == EntryAction.EXPORT_SCHEM, p, reqId)
                    .thenAccept(x -> {
                        if (!x.ok()) {
                            editResult(lib, p, reqId, statusOf(x.error()), first,
                                    List.of(FieldError.error(first, String.valueOf(x.error()), first)));
                            return;
                        }
                        okResult(lib, p, reqId, first, List.of());
                        MinecraftServer server = lib.server;
                        if (server == null || server.isSingleplayerOwner(p.getGameProfile())) {
                            toast(lib, p, ToastKind.OK, "msg.exported", String.valueOf(x.file()));
                        }
                    });
            case RELOCATE_FIXED -> {
                if (SwServices.worldgen() == WorldgenService.NOOP) {
                    failed(lib, p, reqId, ReqError.ERROR, "msg.not_available");
                    return;
                }
                for (String id : ids) {
                    SwServices.worldgen().relocateFixed(id);
                }
                // 列表上的「固定点是按旧参数选的址」跟着清掉
                lib.store.publish();
                okResult(lib, p, reqId, first, List.of());
            }
        }
    }

    private static void opsReply(Library lib, ServerPlayer p, int reqId, EntryOps.Result r) {
        if (r.ok()) {
            okResult(lib, p, reqId, r.id(), List.of());
        } else {
            editResult(lib, p, reqId, statusOf(r.error()), r.id(),
                    List.of(FieldError.error(r.id(), String.valueOf(r.error()), r.args().toArray(new String[0]))));
        }
    }

    private static void joinTrash(Library lib, ServerPlayer p, int reqId, String first,
                                  List<CompletableFuture<TrashService.Result>> fs) {
        CompletableFuture.allOf(fs.toArray(new CompletableFuture[0])).thenRun(() -> {
            List<FieldError> errors = new ArrayList<>();
            String id = first;
            for (CompletableFuture<TrashService.Result> f : fs) {
                TrashService.Result r = f.join();
                if (r.ok()) {
                    id = fs.size() == 1 ? r.id() : id;
                } else {
                    errors.add(FieldError.error(r.id(), String.valueOf(r.error()), r.args()));
                }
            }
            if (fs.size() == 1 && !errors.isEmpty()) {
                editResult(lib, p, reqId, statusOf(errors.get(0).key()), first, errors);
            } else {
                okResult(lib, p, reqId, id, errors);
            }
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SBatchEdit msg) {
        withReq(sender, msg.reqId(), lib -> {
            String first = msg.ids().isEmpty() ? "" : msg.ids().get(0);
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                editResult(lib, sender, msg.reqId(), EditStatus.DENIED, first, List.of());
                return;
            }
            Map<String, JsonElement> changes;
            try {
                changes = EditService.parseChanges(msg.changesJson());
            } catch (EntryFormatException e) {
                editResult(lib, sender, msg.reqId(), EditStatus.INVALID, first,
                        List.of(FieldError.error("", "msg.bad_value", String.valueOf(e.getMessage()))));
                return;
            }
            List<FieldError> errors = new ArrayList<>();
            int ok = 0;
            for (String id : msg.ids()) {
                if (!Ids.valid(id)) {
                    errors.add(FieldError.error(id, "valid.bad_id", id));
                    continue;
                }
                LibraryStore.StoredItem it = lib.store.get(id);
                int base = it != null && it.entry() != null ? it.entry().revision() : 0;
                EditService.Outcome o = lib.edits.patch(id, base, changes, true, by(sender));
                if (o.status() == EditStatus.OK || o.status() == EditStatus.MERGED) {
                    ok++;
                } else if (o.errors().isEmpty()) {
                    errors.add(FieldError.error(id, "msg." + o.status().name().toLowerCase(java.util.Locale.ROOT),
                            id));
                } else {
                    FieldError fe = o.errors().get(0);
                    errors.add(new FieldError(id + ":" + fe.path(), fe.severity(), fe.key(), fe.args()));
                }
            }
            if (ok > 0) {
                lib.store.publish();
            }
            EditStatus st = errors.isEmpty() ? EditStatus.OK : EditStatus.INVALID;
            lib.out.send(sender, new EditService.Outcome(st, clipId(first), 0, cap(errors, S2CEditResult.MAX_ERRORS),
                    List.of(), null, by(sender), System.currentTimeMillis()).toPacket(msg.reqId()));
        });
    }

    // ---- 保存 ----

    @Override
    public void handle(ServerPlayer sender, C2SSaveRequest msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                lib.out.send(sender, new S2CSaveResult(msg.reqId(), SaveStatus.DENIED, clipId(msg.form().id()), "",
                        List.of()));
                return;
            }
            int reqId = msg.reqId();
            lib.saves.save(sender, msg.form(), f -> lib.out.send(sender, new S2CProgress(reqId, Phase.CAPTURE,
                            (float) f, tr("msg.capturing", (int) Math.round(f * 100)))),
                    o -> {
                        var line = SaveService.failureLine(o);
                        if (line != null) {
                            sender.sendSystemMessage(line);
                        }
                        lib.out.send(sender, new S2CSaveResult(reqId, o.status(), clipId(o.id()),
                                clipId(o.suggestedId()), cap(o.wireErrors(), S2CSaveResult.MAX_ERRORS)));
                    });
        });
    }

    // ---- 模板传输 ----

    @Override
    public void handle(ServerPlayer sender, C2STemplateRequest msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
                return;
            }
            if (msg.purpose() == TemplatePurpose.DOWNLOAD && !SwConfig.NETWORK_ALLOW_DOWNLOAD.get()) {
                failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.not_available");
                return;
            }
            if (!Ids.valid(msg.id()) || !Ids.HASH.matcher(msg.hash()).matches()) {
                failed(lib, sender, msg.reqId(), ReqError.ERROR, "msg.not_found", msg.id());
                return;
            }
            String id = msg.id(), hash = msg.hash();
            int reqId = msg.reqId();
            if (lib.transfers.full(sender.getUUID())) {
                failed(lib, sender, reqId, ReqError.BUSY, "msg.busy");
                return;
            }
            lib.io.execute(() -> {
                byte[] bytes = lib.templates.readBytes(hash, id, false);
                SwTemplate t = bytes == null ? null : lib.templates.resolve(hash, id, false);
                lib.main.execute(() -> {
                    if (bytes == null || t == null) {
                        failed(lib, sender, reqId, ReqError.ERROR, "msg.template_missing", id);
                        return;
                    }
                    if (!lib.transfers.enqueue(sender, reqId, hash, TransferKind.TEMPLATE, id + ".swt", bytes,
                            t.size())) {
                        failed(lib, sender, reqId, ReqError.BUSY, "msg.busy");
                    }
                });
            });
        });
    }

    // ---- 试放、撤销、定位、估算（交给世界生成模块） ----

    /** 已存参数套上客户端发来的草稿补丁（不含 template.*），过校验器；有错误级问题抛异常。 */
    static StructureEntry draft(Library lib, StructureEntry base, @Nullable String changesJson)
            throws DraftException {
        if (changesJson == null || changesJson.isBlank()) {
            return base;
        }
        try {
            Map<String, JsonElement> changes = EditService.expand(base, EditService.parseChanges(changesJson));
            for (String path : changes.keySet()) {
                if (path.startsWith("template") || !EntryPaths.editable(path)) {
                    throw new DraftException(List.of(FieldError.error(path, "msg.not_editable", path)));
                }
            }
            StructureEntry e = EntryPaths.apply(base, changes);
            List<StructureEntry> others = new ArrayList<>();
            for (StructureEntry o : lib.store.snapshot().all().values()) {
                if (!o.id().equals(base.id())) {
                    others.add(o);
                }
            }
            List<FieldError> errors = new ArrayList<>();
            for (FieldError fe : EntryValidator.validate(e, lib.store.validation().create(others))) {
                if (fe.severity() == Severity.ERROR) {
                    errors.add(fe);
                }
            }
            if (!errors.isEmpty()) {
                throw new DraftException(errors);
            }
            return e;
        } catch (EntryFormatException e) {
            throw new DraftException(List.of(FieldError.error("", "msg.bad_value", String.valueOf(e.getMessage()))));
        }
    }

    /** 解析不了的也算有改动。 */
    static boolean hasChanges(@Nullable String changesJson) {
        if (changesJson == null || changesJson.isBlank()) {
            return false;
        }
        try {
            return !EditService.parseChanges(changesJson).isEmpty();
        } catch (EntryFormatException e) {
            return true;
        }
    }

    static final class DraftException extends Exception {
        final List<FieldError> errors;

        DraftException(List<FieldError> errors) {
            super("invalid draft");
            this.errors = errors;
        }
    }

    private static void placeResult(Library lib, ServerPlayer p, int reqId, PlaceStatus s) {
        lib.out.send(p, new S2CPlaceResult(reqId, new PlaceOutcome(s, List.of(), null, false)));
    }

    @Override
    public void handle(ServerPlayer sender, C2STestPlace msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.PLACE)) {
                placeResult(lib, sender, msg.reqId(), PlaceStatus.DENIED);
                return;
            }
            StructureEntry base = Ids.valid(msg.id()) ? lib.store.entry(msg.id()) : null;
            if (base == null) {
                placeResult(lib, sender, msg.reqId(), PlaceStatus.NOT_FOUND);
                return;
            }
            // 带草稿试放等于先改参数再放，没有 edit 的只能按已存参数放
            if (hasChanges(msg.changesJson()) && !SwPermissions.has(sender, Perm.EDIT)) {
                placeResult(lib, sender, msg.reqId(), PlaceStatus.DENIED);
                return;
            }
            StructureEntry entry;
            try {
                entry = draft(lib, base, msg.changesJson());
            } catch (DraftException e) {
                failed(lib, sender, msg.reqId(), ReqError.ERROR, "msg.invalid", e.errors.size());
                return;
            }
            BlockPos pos = msg.pos();
            ServerLevel level = sender.serverLevel();
            double max = SwConfig.PLACEMENT_MAX_TEST_DISTANCE.get();
            if (sender.position().distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > max * max) {
                placeResult(lib, sender, msg.reqId(), PlaceStatus.TOO_FAR);
                return;
            }
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) {
                placeResult(lib, sender, msg.reqId(), PlaceStatus.UNLOADED);
                return;
            }
            int reqId = msg.reqId();
            SwServices.worldgen().place(level, sender, entry, pos, msg.rotation(), msg.mirror(), msg.mode(),
                    msg.confirmNoUndo()).whenComplete((o, err) -> lib.main.execute(() -> {
                        if (o == null) {
                            failed(lib, sender, reqId, ReqError.ERROR, "msg.error");
                        } else {
                            lib.out.send(sender, new S2CPlaceResult(reqId, o));
                        }
                    }));
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SUndo msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.PLACE)) {
                placeResult(lib, sender, msg.reqId(), PlaceStatus.DENIED);
                return;
            }
            int reqId = msg.reqId();
            SwServices.worldgen().undo(sender).whenComplete((o, err) -> lib.main.execute(() -> {
                if (o == null) {
                    failed(lib, sender, reqId, ReqError.ERROR, "msg.error");
                } else {
                    lib.out.send(sender, new S2CPlaceResult(reqId, o));
                    // 界面上只弹一句状态；跳过了格子要让人知道，逐条发到聊天栏
                    if (o.checks().stream().anyMatch(l -> !l.ok())) {
                        for (pers.roinflam.structworkshop.data.CheckLine l : o.checks()) {
                            sender.sendSystemMessage(net.minecraft.network.chat.Component.literal(l.ok() ? " ✔ " : " ✘ ")
                                    .withStyle(l.ok() ? net.minecraft.ChatFormatting.GREEN
                                            : net.minecraft.ChatFormatting.YELLOW).append(l.label()));
                        }
                    }
                }
            }));
        });
    }

    /** 冷却：slot 0 定位、1 估算。没过冷却返回 false。 */
    private boolean cooled(UUID player, int slot, long ms) {
        long now = System.currentTimeMillis();
        long[] c = cooldowns.computeIfAbsent(player, k -> new long[2]);
        synchronized (c) {
            if (now - c[slot] < ms) {
                return false;
            }
            c[slot] = now;
            return true;
        }
    }

    private static CancelToken track(Library lib, UUID player, int reqId) {
        CancelToken t = new CancelToken();
        lib.tasks.computeIfAbsent(player, k -> new ConcurrentHashMap<>()).put(reqId, t);
        return t;
    }

    private static void untrack(Library lib, UUID player, int reqId) {
        Map<Integer, CancelToken> m = lib.tasks.get(player);
        if (m != null) {
            m.remove(reqId);
        }
    }

    @Override
    public void handle(ServerPlayer sender, C2SLocate msg) {
        withReq(sender, msg.reqId(), lib -> {
            int reqId = msg.reqId();
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                lib.out.send(sender, new S2CLocateResult(reqId, LocateStatus.DENIED, List.of()));
                return;
            }
            StructureEntry e = Ids.valid(msg.id()) ? lib.store.entry(msg.id()) : null;
            if (e == null) {
                lib.out.send(sender, new S2CLocateResult(reqId, LocateStatus.NOT_FOUND, List.of()));
                return;
            }
            if (!cooled(sender.getUUID(), 0, LOCATE_COOLDOWN_MS)) {
                lib.out.send(sender, new S2CLocateResult(reqId, LocateStatus.BUSY, List.of()));
                return;
            }
            int radius = Math.max(16, Math.min(MAX_LOCATE_RADIUS, msg.radius()));
            CancelToken token = track(lib, sender.getUUID(), reqId);
            SwServices.worldgen().locate(sender.serverLevel(), e, sender.blockPosition(), radius, msg.verify(), token)
                    .whenComplete((hits, err) -> lib.main.execute(() -> {
                        untrack(lib, sender.getUUID(), reqId);
                        if (token.cancelled()) {
                            return;
                        }
                        List<LocateHit> list = hits == null ? List.of() : cap(hits, S2CLocateResult.MAX_HITS);
                        lib.out.send(sender, new S2CLocateResult(reqId, list.isEmpty() ? LocateStatus.NONE
                                : LocateStatus.OK, list));
                    }));
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SEstimate msg) {
        withReq(sender, msg.reqId(), lib -> {
            int reqId = msg.reqId();
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                failed(lib, sender, reqId, ReqError.DENIED, "msg.no_permission");
                return;
            }
            StructureEntry base = Ids.valid(msg.id()) ? lib.store.entry(msg.id()) : null;
            if (base == null) {
                failed(lib, sender, reqId, ReqError.ERROR, "msg.not_found", msg.id());
                return;
            }
            if (msg.window() < 256 || msg.window() > 8192) {
                failed(lib, sender, reqId, ReqError.ERROR, "msg.bad_value", String.valueOf(msg.window()));
                return;
            }
            StructureEntry entry;
            try {
                entry = draft(lib, base, msg.changesJson());
            } catch (DraftException e) {
                failed(lib, sender, reqId, ReqError.ERROR, "msg.invalid", e.errors.size());
                return;
            }
            if (!cooled(sender.getUUID(), 1, ESTIMATE_COOLDOWN_MS)) {
                failed(lib, sender, reqId, ReqError.BUSY, "msg.busy");
                return;
            }
            ServerLevel level = sender.serverLevel();
            BlockPos center = msg.aroundPlayer() ? sender.blockPosition() : level.getSharedSpawnPos();
            CancelToken token = track(lib, sender.getUUID(), reqId);
            long[] last = {0L};
            SwServices.worldgen().estimate(level, entry, center, msg.window(), r -> {
                long now = System.currentTimeMillis();
                if (now - last[0] >= 250 && !r.done()) {
                    last[0] = now;
                    lib.main.execute(() -> {
                        if (!token.cancelled()) {
                            lib.out.send(sender, new S2CEstimateResult(reqId, r));
                        }
                    });
                }
            }, token).whenComplete((r, err) -> lib.main.execute(() -> {
                untrack(lib, sender.getUUID(), reqId);
                if (token.cancelled()) {
                    return;
                }
                if (r == null) {
                    failed(lib, sender, reqId, ReqError.ERROR, "msg.error");
                    return;
                }
                EstimateResult fin = r.done() ? r : new EstimateResult(1f, true, r.sampled(), r.candidates(),
                        r.passed(), r.rejects(), r.perMillion(), r.nearestToSpawn(), r.points(), r.hints());
                lib.out.send(sender, new S2CEstimateResult(reqId, fin));
            }));
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SCancel msg) {
        Library lib = libs.get();
        if (lib == null) {
            return;
        }
        Map<Integer, CancelToken> m = lib.tasks.get(sender.getUUID());
        CancelToken t = m == null ? null : m.remove(msg.reqId());
        if (t != null) {
            t.cancel();
        }
        lib.transfers.cancel(sender, msg.reqId());
    }

    // ---- 选择器数据 ----

    @Override
    public void handle(ServerPlayer sender, C2SLookup msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
                return;
            }
            List<LookupEntry> list = lookup(lib, msg.kind());
            lib.out.send(sender, new S2CLookup(msg.reqId(), msg.kind(), capBytes(cap(list, S2CLookup.MAX_ENTRIES))));
        });
    }

    static List<LookupEntry> lookup(Library lib, pers.roinflam.structworkshop.data.LookupKind kind) {
        List<LookupEntry> out = new ArrayList<>();
        MinecraftServer server = lib.server;
        switch (kind) {
            case LOOT_TABLES -> {
                if (server != null) {
                    List<ResourceLocation> keys = new ArrayList<>(server.getLootData().getKeys(LootDataType.TABLE));
                    keys.sort(null);
                    for (ResourceLocation k : keys) {
                        out.add(new LookupEntry(k.toString(), 0, ""));
                    }
                }
            }
            case STRUCTURE_SETS -> {
                if (server != null) {
                    List<ResourceLocation> keys = new ArrayList<>(server.registryAccess()
                            .registryOrThrow(Registries.STRUCTURE_SET).keySet());
                    keys.sort(null);
                    for (ResourceLocation k : keys) {
                        out.add(new LookupEntry(k.toString(), 0, ""));
                    }
                }
            }
            case IMPORT_FILES -> out.addAll(lib.importExport.listFiles());
            case TRASH -> {
                for (TrashService.TrashItem t : lib.trash.listNow()) {
                    String name = t.name().length() > 128 ? t.name().substring(0, 128) : t.name();
                    out.add(new LookupEntry(t.key(), t.daysLeft(), name));
                }
            }
            case CATEGORIES -> {
                Map<String, Integer> counts = new TreeMap<>();
                for (LibraryStore.StoredItem it : lib.store.items()) {
                    if (it.entry() != null && !it.entry().meta().category().isEmpty()) {
                        counts.merge(it.entry().meta().category(), 1, Integer::sum);
                    }
                }
                counts.forEach((k, v) -> out.add(new LookupEntry(k, v, k.length() > 128 ? k.substring(0, 128) : k)));
            }
        }
        return out;
    }

    // ---- 上传 ----

    @Override
    public void handle(ServerPlayer sender, C2SUploadBegin msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                failed(lib, sender, msg.reqId(), ReqError.DENIED, "msg.no_permission");
                return;
            }
            lib.transfers.begin(sender, msg);
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SUploadPart msg) {
        noReq(sender, false, lib -> {
            if (SwPermissions.has(sender, Perm.EDIT)) {
                lib.transfers.part(sender, msg);
            }
        });
    }

    // ---- 分类表 ----

    @Override
    public void handle(ServerPlayer sender, C2SCategoryOp msg) {
        withReq(sender, msg.reqId(), lib -> {
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                lib.out.send(sender, new S2CCategoryResult(msg.reqId(), CategoryStatus.DENIED, "", 0, 0));
                return;
            }
            CategoryService.Outcome o = lib.categoryService.apply(msg.op(), msg.key(), msg.arg(), by(sender));
            if (!lib.subs.subscribed(sender.getUUID())) {
                // 只有 edit、没开结构库的人（在保存框里新建分类）收不到推送，单发一份新表，
                // 排在回包前面，客户端收到 OK 时表里已经有新键
                lib.subs.sendCategories(sender);
            }
            String key = o.key().length() > S2CCategoryResult.MAX_CHARS ? "" : o.key();
            lib.out.send(sender, new S2CCategoryResult(msg.reqId(), o.status(), key, o.moved(), o.failed()));
        });
    }

    // ---- 容器清单（设计 15.3「容器清单」） ----

    /** 方块 → 能不能用战利品表；要新建方块实体实例，只在主线程上算，按方块记下。 */
    private final Map<net.minecraft.resources.ResourceLocation, Boolean> lootableCache = new HashMap<>();
    /** 清单不在手上、正排在 IO 线程上补算的人；每人同时只许一个。 */
    private final Set<UUID> containerReads = new HashSet<>();

    @Override
    public void handle(ServerPlayer sender, C2SContainers msg) {
        withReq(sender, msg.reqId(), lib -> {
            int reqId = msg.reqId();
            String id = msg.id();
            if (!SwPermissions.has(sender, Perm.VIEW)) {
                failed(lib, sender, reqId, ReqError.DENIED, "msg.no_permission");
                return;
            }
            if (!Ids.valid(id) || lib.store.entry(id) == null) {
                failed(lib, sender, reqId, ReqError.ERROR, "msg.not_found", id);
                return;
            }
            ContainerScan.Listing have = lib.store.containersOf(id);
            if (have != null) {
                sendContainers(lib, sender, reqId, id, have);
                return;
            }
            LibraryStore.StoredItem it = lib.store.get(id);
            if (it == null || it.fileHash().isEmpty()) {
                failed(lib, sender, reqId, ReqError.ERROR, "msg.template_missing", id);
                return;
            }
            // 极少见：清单不在手上（探测缓存被清）。读一次模板补算，每人同时只许一个在途
            UUID who = sender.getUUID();
            if (!containerReads.add(who)) {
                failed(lib, sender, reqId, ReqError.BUSY, "msg.busy");
                return;
            }
            lib.io.execute(() -> {
                LibraryStore.SwtProbe p;
                try {
                    p = lib.store.probeForContainers(id);
                } catch (RuntimeException e) {
                    LOGGER.warn("structworkshop: cannot list containers of {}", id, e);
                    p = null;
                }
                LibraryStore.SwtProbe got = p;
                lib.main.execute(() -> {
                    containerReads.remove(who);
                    if (got == null || !lib.store.acceptContainers(id, got)) {
                        failed(lib, sender, reqId, ReqError.ERROR, "msg.template_missing", id);
                        return;
                    }
                    sendContainers(lib, sender, reqId, id, got.containerList());
                });
            });
        });
    }

    private void sendContainers(Library lib, ServerPlayer p, int reqId, String id, ContainerScan.Listing l) {
        List<ContainerInfo> items = new ArrayList<>(l.items().size());
        for (ContainerInfo c : l.items()) {
            items.add(c.withLootable(lootableCache.computeIfAbsent(c.block(), ContainerScan::lootable)));
        }
        LibraryStore.StoredItem it = lib.store.get(id);
        String hash = it == null ? "" : it.fileHash();
        lib.out.send(p, new S2CContainers(reqId, id, hash, l.total(), items));
    }

    // ---- 缺失方块的探测和应用（设计 15.4「网络流程」） ----

    /** 去掉重复的名字，保留第一次出现的顺序；回包的 items 和它一一对应。 */
    private static List<String> distinct(List<String> names) {
        return List.copyOf(new java.util.LinkedHashSet<>(names));
    }

    /** 占上这个人的缺失方块任务；已经有一个在跑时回 BUSY 并返回 false。 */
    private static boolean claimRemap(Library lib, ServerPlayer p, int reqId) {
        if (lib.remapJobs.putIfAbsent(p.getUUID(), reqId) != null) {
            failed(lib, p, reqId, ReqError.BUSY, "msg.remap_running");
            return false;
        }
        return true;
    }

    private static void releaseRemap(Library lib, ServerPlayer p, int reqId) {
        lib.remapJobs.remove(p.getUUID(), reqId);
        untrack(lib, p.getUUID(), reqId);
    }

    private static ImportExport.BatchProgress progress(Library lib, ServerPlayer p, int reqId, int total,
                                                       String key) {
        return (i, name) -> {
            S2CProgress m = new S2CProgress(reqId, Phase.IMPORT, total == 0 ? 0f : (float) i / total,
                    tr(key, RemapCommands.shown(name), i + 1, total));
            lib.main.execute(() -> lib.out.send(p, m));
        };
    }

    @Override
    public void handle(ServerPlayer sender, C2SRemapProbe msg) {
        withReq(sender, msg.reqId(), lib -> {
            int reqId = msg.reqId();
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                failed(lib, sender, reqId, ReqError.DENIED, "msg.no_permission");
                return;
            }
            if (!claimRemap(lib, sender, reqId)) {
                return;
            }
            List<String> names = distinct(msg.names());
            CancelToken token = track(lib, sender.getUUID(), reqId);
            CompletableFuture<ImportExport.Probed> f;
            try {
                f = lib.importExport.probe(msg.source(), names, token,
                        progress(lib, sender, reqId, names.size(), "msg.remap_probe_progress"));
            } catch (RuntimeException e) {
                releaseRemap(lib, sender, reqId);
                throw e;
            }
            f.whenComplete((r, err) -> lib.main.execute(() -> {
                releaseRemap(lib, sender, reqId);
                if (token.cancelled()) {
                    return;
                }
                if (r == null) {
                    LOGGER.warn("structworkshop: probe {} failed", reqId, err);
                    failed(lib, sender, reqId, ReqError.ERROR, "msg.error");
                    return;
                }
                lib.out.send(sender, new S2CRemapProbe(reqId, msg.source(), r.items(), r.kinds(), r.moreKinds()));
            }));
        });
    }

    @Override
    public void handle(ServerPlayer sender, C2SRemapApply msg) {
        withReq(sender, msg.reqId(), lib -> {
            int reqId = msg.reqId();
            if (!SwPermissions.has(sender, Perm.EDIT)) {
                failed(lib, sender, reqId, ReqError.DENIED, "msg.no_permission");
                return;
            }
            String text = msg.rulesJson();
            if (msg.uploadId() != 0) {
                text = lib.transfers.takeText(sender.getUUID(), msg.uploadId());
                if (text == null) {
                    failed(lib, sender, reqId, ReqError.ERROR, "msg.upload_broken");
                    return;
                }
            }
            Map<String, RemapRule> rules;
            try {
                rules = text.isBlank() ? Map.of() : RemapRule.parse(text);
            } catch (RemapRule.BadRules e) {
                RemapStatus st = "msg.remap_too_many".equals(e.key) ? RemapStatus.TOO_MANY_RULES
                        : RemapStatus.INVALID_RULE;
                String bad = st == RemapStatus.INVALID_RULE && e.args.length > 0 ? e.args[0] : "";
                lib.out.send(sender, S2CRemapResult.rejected(reqId, st, bad));
                return;
            }
            ImportRules.Bad bad = ImportRules.checkAll(rules, SwConfig.CAPTURE_STRIP_COMMAND_BLOCKS.get());
            if (bad != null) {
                lib.out.send(sender, S2CRemapResult.rejected(reqId, RemapStatus.INVALID_RULE, bad.name()));
                return;
            }
            if (!claimRemap(lib, sender, reqId)) {
                return;
            }
            List<String> names = distinct(msg.names());
            CancelToken token = track(lib, sender.getUUID(), reqId);
            Map<String, RemapRule> frozen = rules;
            CompletableFuture<ImportExport.Applied> f;
            try {
                f = lib.importExport.applyBatch(msg.source(), names, frozen, by(sender), token,
                        progress(lib, sender, reqId, names.size(), "msg.remap_apply_progress"));
            } catch (RuntimeException e) {
                releaseRemap(lib, sender, reqId);
                throw e;
            }
            f.whenComplete((r, err) -> lib.main.execute(() -> {
                releaseRemap(lib, sender, reqId);
                if (r == null) {
                    LOGGER.warn("structworkshop: remap batch {} failed", reqId, err);
                    failed(lib, sender, reqId, ReqError.ERROR, "msg.error");
                    return;
                }
                // 一批只合并一次；全都没轮到（刚发就取消了）就当没选过
                if (r.attempted() > 0) {
                    lib.importRules.remember(frozen);
                }
                lib.store.publish();
                lib.out.send(sender, new S2CRemapResult(reqId, RemapStatus.OK, "", r.items(), r.replaced().size(),
                        r.voided().size()));
            }));
        });
    }

    // ---- 游戏内结构、地形贴合（权限和具体处理都在各自模块里） ----

    @Override
    public void handle(ServerPlayer sender, C2SNativeList msg) {
        withReq(sender, msg.reqId(), lib -> NativeNet.handle(lib, sender, msg));
    }

    @Override
    public void handle(ServerPlayer sender, C2SNativeDetail msg) {
        withReq(sender, msg.reqId(), lib -> NativeNet.handle(lib, sender, msg));
    }

    @Override
    public void handle(ServerPlayer sender, C2SNativeEdit msg) {
        withReq(sender, msg.reqId(), lib -> NativeNet.handle(lib, sender, msg));
    }

    @Override
    public void handle(ServerPlayer sender, C2SNativeAction msg) {
        withReq(sender, msg.reqId(), lib -> NativeNet.handle(lib, sender, msg));
    }

    @Override
    public void handle(ServerPlayer sender, C2SNativeTemplates msg) {
        withReq(sender, msg.reqId(), lib -> NativeNet.handle(lib, sender, msg));
    }

    @Override
    public void handle(ServerPlayer sender, C2STerrainFitSet msg) {
        noReq(sender, true, lib -> SwServices.terrainFit().handleSet(sender, msg));
    }

    @Override
    public void handle(ServerPlayer sender, C2SNativePreview msg) {
        withReq(sender, msg.reqId(), lib -> NativePreviewService.handle(lib, sender, msg));
    }
}
