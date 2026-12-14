package pers.roinflam.structworkshop.client.ui.screen;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.terrainfit.TerrainFitClientState;
import pers.roinflam.structworkshop.client.ui.screen.logic.CategoryModel;
import pers.roinflam.structworkshop.client.ui.screen.logic.Draft;
import pers.roinflam.structworkshop.client.ui.screen.logic.RemapDraft;
import pers.roinflam.structworkshop.client.ui.screen.natives.NativeClientState;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.ClientSession;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.CategoryOp;
import pers.roinflam.structworkshop.data.CategoryStatus;
import pers.roinflam.structworkshop.data.EditStatus;
import pers.roinflam.structworkshop.data.EntryCodecs;
import pers.roinflam.structworkshop.data.EntryFormatException;
import pers.roinflam.structworkshop.data.EntrySummary;
import pers.roinflam.structworkshop.data.FieldError;
import pers.roinflam.structworkshop.data.LookupEntry;
import pers.roinflam.structworkshop.data.LookupKind;
import pers.roinflam.structworkshop.data.RemapSource;
import pers.roinflam.structworkshop.data.RemapStatus;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.RenamePair;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.data.UploadKind;
import pers.roinflam.structworkshop.net.c2s.C2SCancel;
import pers.roinflam.structworkshop.net.c2s.C2SCategoryOp;
import pers.roinflam.structworkshop.net.c2s.C2SContainers;
import pers.roinflam.structworkshop.net.c2s.C2SEntryRequest;
import pers.roinflam.structworkshop.net.c2s.C2SListRequest;
import pers.roinflam.structworkshop.net.c2s.C2SLookup;
import pers.roinflam.structworkshop.net.c2s.C2SPanel;
import pers.roinflam.structworkshop.net.c2s.C2SRemapApply;
import pers.roinflam.structworkshop.net.c2s.C2SRemapProbe;
import pers.roinflam.structworkshop.net.c2s.C2SUploadBegin;
import pers.roinflam.structworkshop.net.c2s.C2SUploadPart;
import pers.roinflam.structworkshop.net.s2c.S2CCategories;
import pers.roinflam.structworkshop.net.s2c.S2CCategoryResult;
import pers.roinflam.structworkshop.net.s2c.S2CContainers;
import pers.roinflam.structworkshop.net.s2c.S2CEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CEntryDetail;
import pers.roinflam.structworkshop.net.s2c.S2CEstimateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryChanged;
import pers.roinflam.structworkshop.net.s2c.S2CLibraryList;
import pers.roinflam.structworkshop.net.s2c.S2CLocateResult;
import pers.roinflam.structworkshop.net.s2c.S2CLookup;
import pers.roinflam.structworkshop.net.s2c.S2CNativeActionResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeChanged;
import pers.roinflam.structworkshop.net.s2c.S2CNativeDetail;
import pers.roinflam.structworkshop.net.s2c.S2CNativeEditResult;
import pers.roinflam.structworkshop.net.s2c.S2CNativeList;
import pers.roinflam.structworkshop.net.s2c.S2CNativeState;
import pers.roinflam.structworkshop.net.s2c.S2CNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CPlaceResult;
import pers.roinflam.structworkshop.net.s2c.S2CProgress;
import pers.roinflam.structworkshop.net.s2c.S2CRemapProbe;
import pers.roinflam.structworkshop.net.s2c.S2CRemapResult;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CSaveResult;
import pers.roinflam.structworkshop.net.s2c.S2CTerrainFitState;
import pers.roinflam.structworkshop.net.SwNetwork;
import pers.roinflam.structworkshop.service.LibraryClient;

// 只在客户端主线程用；不引用 net.minecraft.client.*，GameTest 里能直接喂包测
public final class LibraryClientState implements LibraryClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LibraryClientState INSTANCE = new LibraryClientState();

    public record Detail(String id, int revision, StructureEntry entry, int flags, List<FieldError> errors,
                         @Nullable String parseError) {
    }

    private final Map<String, EntrySummary> summaries = new LinkedHashMap<>();
    private long revision = -1;
    private boolean loaded;
    private boolean loading;
    private int listGen;
    @Nullable
    private Component listError;
    private final Map<Integer, List<EntrySummary>> pageBuffer = new HashMap<>();
    private int pagesExpected;
    private long pagesRevision;

    private final Map<String, Detail> details = new HashMap<>();
    private final Set<String> detailLoading = new HashSet<>();
    private final Set<String> detailStale = new HashSet<>();
    private final Map<String, Draft> drafts = new HashMap<>();
    private final Map<LookupKind, List<LookupEntry>> lookups = new EnumMap<>(LookupKind.class);
    private final Map<LookupKind, List<Consumer<List<LookupEntry>>>> lookupWaiters = new EnumMap<>(LookupKind.class);

    private int panelOpen;

    // 每个结构记最近收到的一份，用的时候和详情里的 template.hash 比
    private final Map<String, S2CContainers> containerLists = new HashMap<>();
    private final Map<String, List<Consumer<ContainersReply>>> containerWaiters = new HashMap<>();

    // 服务端推来的整张表；没收到过时按「自带分类开、自建为空」算
    private boolean categoryPresets = true;
    private List<String> categoryCustom = List.of();
    // 两样都到了才清「没有结构在用」的筛选键
    private boolean tableFresh, listFresh;
    // 登记在这里的回调在收到表和列表时统一换键、清理；登出也不清
    private final List<Consumer<CategoryModel.Fix>> keyFixers = new CopyOnWriteArrayList<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<RenamePair>> renameListeners = new CopyOnWriteArrayList<>();

    /** 测试里换成不发包的，免得在服务端上调 SwNetwork.toServer。 */
    private boolean offline;

    LibraryClientState() {
    }

    public static LibraryClientState get() {
        return INSTANCE;
    }

    public static LibraryClientState offlineForTest() {
        LibraryClientState s = new LibraryClientState();
        s.offline = true;
        return s;
    }

    public void addListener(Runnable r) {
        listeners.add(r);
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
    }

    public void addRenameListener(Consumer<RenamePair> l) {
        renameListeners.add(l);
    }

    public void removeRenameListener(Consumer<RenamePair> l) {
        renameListeners.remove(l);
    }

    void fire() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException e) {
                LOGGER.warn("library state listener failed", e);
            }
        }
    }

    public Collection<EntrySummary> summaries() {
        return Collections.unmodifiableCollection(summaries.values());
    }

    @Nullable
    public EntrySummary summary(String id) {
        return summaries.get(id);
    }

    public boolean loaded() {
        return loaded;
    }

    public boolean loading() {
        return loading;
    }

    public int listGen() {
        return listGen;
    }

    // 没开时摘要可能是上次留下的旧数据
    public boolean subscribed() {
        return panelOpen > 0;
    }

    // 只在保存框里取过一次、之后没订阅时，结构库一打开就显示「还没有结构」是错的，
    // 所以这种情况也算还没到
    public boolean listPending() {
        return !loaded || (loading && summaries.isEmpty());
    }

    @Nullable
    public Component listError() {
        return listError;
    }

    @Nullable
    public Detail detail(String id) {
        return details.get(id);
    }

    public boolean detailLoading(String id) {
        return detailLoading.contains(id);
    }

    public boolean detailStale(String id) {
        return detailStale.contains(id);
    }

    public List<StructureEntry> cachedEntries() {
        List<StructureEntry> out = new ArrayList<>();
        for (Detail d : details.values()) {
            out.add(d.entry());
        }
        return out;
    }

    @Nullable
    public Draft draft(String id) {
        return drafts.get(id);
    }

    @Nullable
    public Draft draftOrCreate(String id) {
        Draft d = drafts.get(id);
        if (d == null) {
            Detail det = details.get(id);
            if (det == null) {
                return null;
            }
            d = new Draft(det.entry());
            drafts.put(id, d);
        }
        return d;
    }

    public List<String> dirtyIds() {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, Draft> e : drafts.entrySet()) {
            if (e.getValue().dirty()) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    public void dropDraft(String id) {
        drafts.remove(id);
        fire();
    }

    @Nullable
    public List<LookupEntry> lookupCached(LookupKind kind) {
        return lookups.get(kind);
    }

    private int send(java.util.function.IntFunction<Object> msg, Consumer<Object> reply) {
        if (offline) {
            return 0;
        }
        return ClientRequests.send(msg, reply);
    }

    // 可以嵌套，保存框叠在结构库上
    public void openPanel() {
        if (panelOpen++ == 0) {
            tableFresh = false;
            listFresh = false;
            // 关着的这段时间退订了，游戏内结构的推送全漏了
            NativeClientState.get().markListStale();
            if (!offline) {
                SwNetwork.toServer(new C2SPanel(true));
            }
        }
        requestList();
    }

    public void closePanel() {
        if (panelOpen > 0 && --panelOpen == 0 && !offline) {
            SwNetwork.toServer(new C2SPanel(false));
        }
    }

    public void requestList() {
        loading = true;
        listError = null;
        pageBuffer.clear();
        pagesExpected = 0;
        send(C2SListRequest::new, this::onReply);
        fire();
    }

    public void requestDetail(String id) {
        if (!detailLoading.add(id)) {
            return;
        }
        send(r -> new C2SEntryRequest(r, id), this::onReply);
        fire();
    }

    public void lookup(LookupKind kind, boolean refresh, Consumer<List<LookupEntry>> onResult) {
        List<LookupEntry> cached = lookups.get(kind);
        if (cached != null && !refresh) {
            onResult.accept(cached);
            return;
        }
        List<Consumer<List<LookupEntry>>> waiting = lookupWaiters.computeIfAbsent(kind, k -> new ArrayList<>());
        waiting.add(onResult);
        if (waiting.size() == 1) {
            send(r -> new C2SLookup(r, kind), this::onReply);
        }
    }

    private void onReply(Object reply) {
        if (reply instanceof S2CLibraryList m) {
            onList(m);
        } else if (reply instanceof S2CEntryDetail m) {
            onEntryDetail(m);
        } else if (reply instanceof S2CLookup m) {
            onLookup(m);
        } else if (reply instanceof S2CRequestFailed m) {
            onRequestFailedInternal(m);
        }
    }

    private void onRequestFailedInternal(S2CRequestFailed m) {
        if (loading) {
            loading = false;
            listError = m.message();
        }
        detailLoading.clear();
        for (Map.Entry<LookupKind, List<Consumer<List<LookupEntry>>>> e : lookupWaiters.entrySet()) {
            List<LookupEntry> cached = lookups.getOrDefault(e.getKey(), List.of());
            for (Consumer<List<LookupEntry>> c : e.getValue()) {
                c.accept(cached);
            }
        }
        lookupWaiters.clear();
        fire();
    }

    @Override
    public void onList(S2CLibraryList m) {
        if (m.page() == 0) {
            pageBuffer.clear();
        }
        pagesExpected = Math.max(1, m.pages());
        pagesRevision = m.revision();
        pageBuffer.put(m.page(), m.entries());
        if (pageBuffer.size() < pagesExpected) {
            return;
        }
        summaries.clear();
        for (int i = 0; i < pagesExpected; i++) {
            for (EntrySummary s : pageBuffer.getOrDefault(i, List.of())) {
                summaries.put(s.id(), s);
            }
        }
        pageBuffer.clear();
        revision = pagesRevision;
        listGen++;
        loaded = true;
        loading = false;
        listError = null;
        details.keySet().removeIf(id -> !summaries.containsKey(id));
        for (EntrySummary s : summaries.values()) {
            Detail d = details.get(s.id());
            if (d != null && d.revision() < s.revision()) {
                detailStale.add(s.id());
            }
        }
        listFresh = true;
        fixKeys(List.of());
        fire();
    }

    @Override
    public void onChanged(S2CLibraryChanged m) {
        for (RenamePair r : m.renamed()) {
            rename(r);
        }
        for (String id : m.removed()) {
            summaries.remove(id);
            details.remove(id);
            detailStale.remove(id);
        }
        for (EntrySummary s : m.upserted()) {
            summaries.put(s.id(), s);
            Detail d = details.get(s.id());
            if (d != null && d.revision() < s.revision()) {
                detailStale.add(s.id());
            }
        }
        revision = Math.max(revision, m.revision());
        fixKeys(List.of());
        fire();
    }

    void rename(RenamePair r) {
        EntrySummary s = summaries.remove(r.from());
        if (s != null && !summaries.containsKey(r.to())) {
            // 摘要的 ID 由紧接着的 upserted 更新；先占位，免得列表闪一下
            summaries.put(r.to(), s);
        }
        Detail d = details.remove(r.from());
        if (d != null) {
            details.put(r.to(), new Detail(r.to(), d.revision(), d.entry().withId(r.to()), d.flags(), d.errors(),
                    d.parseError()));
        }
        Draft dr = drafts.remove(r.from());
        if (dr != null) {
            dr.renamed(r.to());
            drafts.put(r.to(), dr);
        }
        if (detailStale.remove(r.from())) {
            detailStale.add(r.to());
        }
        for (Consumer<RenamePair> l : renameListeners) {
            l.accept(r);
        }
    }

    @Override
    public void onEntryDetail(S2CEntryDetail m) {
        detailLoading.remove(m.id());
        detailStale.remove(m.id());
        acceptDetailJson(m.id(), m.revision(), m.json(), m.flags(), m.errors());
        fire();
    }

    @Nullable
    public Detail acceptDetailJson(String id, int rev, String json, int flags, List<FieldError> errors) {
        StructureEntry entry;
        try {
            entry = EntryCodecs.readJson(json).entry();
        } catch (EntryFormatException | RuntimeException e) {
            Detail old = details.get(id);
            Detail broken = new Detail(id, rev, old != null ? old.entry() : null, flags, errors, e.getMessage());
            if (old != null) {
                details.put(id, broken);
            }
            return old != null ? broken : null;
        }
        Detail d = new Detail(id, rev, entry, flags, errors, null);
        details.put(id, d);
        Draft dr = drafts.get(id);
        if (dr != null) {
            dr.replaceBaseIfClean(entry);
        }
        return d;
    }

    @Override
    public void onEditResult(S2CEditResult m) {
        // 发起的界面已经关了：成功的话把最新参数收进缓存，草稿按新基线接着留
        if ((m.status() == EditStatus.OK || m.status() == EditStatus.MERGED) && m.currentJson() != null) {
            Detail d = acceptDetailJson(m.id(), m.newRevision(), m.currentJson(), 0, m.errors());
            Draft dr = drafts.get(m.id());
            if (d != null && d.entry() != null && dr != null && dr.submitting()) {
                dr.rebase(d.entry());
            }
            fire();
        } else {
            Draft dr = drafts.get(m.id());
            if (dr != null) {
                dr.submitFailed();
            }
        }
    }

    @Override
    public void onSaveResult(S2CSaveResult m) {
        ToastKind kind = m.status() == pers.roinflam.structworkshop.data.SaveStatus.OK ? ToastKind.OK : ToastKind.WARN;
        if (m.status() == pers.roinflam.structworkshop.data.SaveStatus.OK) {
            SwClientServices.selection().onSaveSucceeded();
        }
        SwClientServices.toasts().show(kind, Names.t("save.status." + m.status().getSerializedName()), true);
    }

    @Override
    public void onPlaceResult(S2CPlaceResult m) {
        SwClientServices.toasts().show(ToastKind.INFO,
                Names.t("test.status." + m.outcome().status().getSerializedName()), true);
    }

    @Override
    public void onLocateResult(S2CLocateResult m) {
        // 测试区关了：结果不再有人看，丢掉
    }

    @Override
    public void onEstimate(S2CEstimateResult m) {
    }

    @Override
    public void onLookup(S2CLookup m) {
        lookups.put(m.kind(), List.copyOf(m.entries()));
        List<Consumer<List<LookupEntry>>> waiting = lookupWaiters.remove(m.kind());
        if (waiting != null) {
            for (Consumer<List<LookupEntry>> c : waiting) {
                c.accept(m.entries());
            }
        }
        fire();
    }

    @Override
    public void onProgress(S2CProgress m) {
    }

    @Override
    public void onRequestFailed(S2CRequestFailed m) {
        SwClientServices.toasts().show(ToastKind.WARN, m.message(), false);
    }

    @Override
    public void onCategories(S2CCategories m) {
        categoryPresets = m.presets();
        categoryCustom = List.copyOf(m.custom());
        tableFresh = true;
        List<CategoryModel.Rename> renames = new ArrayList<>();
        for (S2CCategories.Renamed r : m.renamed()) {
            renames.add(new CategoryModel.Rename(r.from(), r.to()));
        }
        fixKeys(renames);
        fire();
    }

    public boolean categoryPresets() {
        return categoryPresets;
    }

    public List<String> categoryCustom() {
        return categoryCustom;
    }

    public boolean categoriesReady() {
        return tableFresh && listFresh;
    }

    public List<CategoryModel.Category> categories() {
        return CategoryModel.build(categoryPresets, categoryCustom, summaries.values());
    }

    public List<String> categoryOrder() {
        return CategoryModel.order(categoryPresets, categoryCustom, summaries.values());
    }

    public CategoryModel.Fix categoryFix() {
        return CategoryModel.Fix.of(List.of(), categoryCustom, summaries.values(), categoriesReady());
    }

    // 收到表（带改名时先换键）、收齐列表、收到列表变动时都会调一次
    public void addKeyFixer(Consumer<CategoryModel.Fix> fixer) {
        keyFixers.add(fixer);
    }

    private void fixKeys(List<CategoryModel.Rename> renames) {
        CategoryModel.Fix f = CategoryModel.Fix.of(renames, categoryCustom, summaries.values(), categoriesReady());
        for (Consumer<CategoryModel.Fix> c : keyFixers) {
            try {
                c.accept(f);
            } catch (RuntimeException e) {
                LOGGER.warn("category key fixer failed", e);
            }
        }
    }

    // 失败（限流、服务端出错）时 done 收到 DENIED，同时照常弹提示；超过包上限的键或参数不发，当场回 INVALID
    // 表的推送排在回包之前，OK / EXISTS 时 categoryCustom() 里已经有结果键
    public void categoryOp(CategoryOp op, String key, String arg, Consumer<S2CCategoryResult> done) {
        String k = key == null ? "" : key;
        String a = arg == null ? "" : arg;
        if (utf8(k) > C2SCategoryOp.MAX_BYTES || utf8(a) > C2SCategoryOp.MAX_BYTES) {
            done.accept(new S2CCategoryResult(0, CategoryStatus.INVALID, "", 0, 0));
            return;
        }
        send(r -> new C2SCategoryOp(r, op, k, a), reply -> {
            if (reply instanceof S2CCategoryResult r) {
                done.accept(r);
            } else if (reply instanceof S2CRequestFailed m) {
                onRequestFailed(m);
                done.accept(new S2CCategoryResult(0, CategoryStatus.DENIED, "", 0, 0));
            }
        });
    }

    public void createCategory(String name, Consumer<S2CCategoryResult> done) {
        categoryOp(CategoryOp.CREATE, "", name, done);
    }

    private static int utf8(String s) {
        return s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    public record ContainersReply(@Nullable S2CContainers list, @Nullable ReqError error) {
    }

    public @Nullable S2CContainers containers(String id, String hash) {
        S2CContainers c = containerLists.get(id);
        return c != null && c.hash().equals(hash) ? c : null;
    }

    // 同一个结构已经在问的，排在那次后面一起回调，不重复发包；详情里 template.hash 变了再调才会重新问
    public void requestContainers(String id, String hash, Consumer<ContainersReply> done) {
        S2CContainers have = containers(id, hash);
        if (have != null) {
            done.accept(new ContainersReply(have, null));
            return;
        }
        List<Consumer<ContainersReply>> waiting = containerWaiters.get(id);
        if (waiting != null) {
            waiting.add(done);
            return;
        }
        List<Consumer<ContainersReply>> list = new ArrayList<>();
        list.add(done);
        containerWaiters.put(id, list);
        int req;
        try {
            req = send(r -> new C2SContainers(r, id), reply -> onContainersReply(id, reply));
        } catch (RuntimeException e) {
            LOGGER.warn("structworkshop: cannot request containers of {}", id, e);
            req = 0;
        }
        if (req == 0) {
            // 没发出去（离线测试、发包出错）：当场按失败回调
            onContainersReply(id, null);
        }
    }

    private void onContainersReply(String id, @Nullable Object reply) {
        ContainersReply out;
        if (reply instanceof S2CContainers c) {
            containerLists.put(id, c);
            out = new ContainersReply(c, null);
        } else if (reply instanceof S2CRequestFailed m) {
            out = new ContainersReply(null, m.error());
        } else {
            out = new ContainersReply(null, ReqError.ERROR);
        }
        List<Consumer<ContainersReply>> w = containerWaiters.remove(id);
        if (w != null) {
            for (Consumer<ContainersReply> c : w) {
                c.accept(out);
            }
        }
    }

    @Override
    public void onContainers(S2CContainers m) {
        containerLists.put(m.id(), m);
    }

    @Override
    public void onNativeList(S2CNativeList m) {
        NativeClientState.get().onNativeList(m);
    }

    @Override
    public void onNativeDetail(S2CNativeDetail m) {
        NativeClientState.get().onNativeDetail(m);
    }

    @Override
    public void onNativeEditResult(S2CNativeEditResult m) {
        NativeClientState.get().onNativeEditResult(m);
    }

    @Override
    public void onNativeChanged(S2CNativeChanged m) {
        NativeClientState.get().onNativeChanged(m);
    }

    @Override
    public void onNativeState(S2CNativeState m) {
        NativeClientState.get().onNativeState(m);
    }

    @Override
    public void onNativeActionResult(S2CNativeActionResult m) {
        NativeClientState.get().onNativeActionResult(m);
    }

    @Override
    public void onNativeTemplates(S2CNativeTemplates m) {
        NativeClientState.get().onNativeTemplates(m);
    }

    @Override
    public void onTerrainFitState(S2CTerrainFitState m) {
        TerrainFitClientState.accept(m);
    }

    public record ProbeReply(@Nullable S2CRemapProbe result, @Nullable ReqError error, @Nullable Component message) {
    }

    public record ApplyReply(@Nullable S2CRemapResult result, @Nullable ReqError error, @Nullable Component message) {
    }

    private static final Component SEND_FAILED = Component.translatable("structworkshop.msg.error");

    private static @Nullable List<String> remapNames(List<String> names) {
        List<String> out = List.copyOf(new java.util.LinkedHashSet<>(names));
        if (out.size() > C2SRemapProbe.MAX_NAMES) {
            return null;
        }
        for (String s : out) {
            if (utf8(s) > C2SRemapProbe.MAX_NAME_BYTES) {
                return null;
            }
        }
        return out;
    }

    // 回包的 items 和去重后的 names 顺序相同；没发出去返回 0，done 已当场收到 ERROR
    public int probeRemap(RemapSource source, List<String> names, @Nullable Consumer<S2CProgress> progress,
                          Consumer<ProbeReply> done) {
        List<String> list = remapNames(names);
        if (list == null) {
            done.accept(new ProbeReply(null, ReqError.ERROR, SEND_FAILED));
            return 0;
        }
        int req;
        try {
            req = send(r -> new C2SRemapProbe(r, source, list), reply -> {
                if (reply instanceof S2CProgress p) {
                    if (progress != null) {
                        progress.accept(p);
                    }
                } else if (reply instanceof S2CRemapProbe p) {
                    done.accept(new ProbeReply(p, null, null));
                } else if (reply instanceof S2CRequestFailed m) {
                    done.accept(new ProbeReply(null, m.error(), m.message()));
                }
            });
        } catch (RuntimeException e) {
            LOGGER.warn("structworkshop: cannot send missing block probe", e);
            req = 0;
        }
        if (req == 0) {
            done.accept(new ProbeReply(null, ReqError.ERROR, SEND_FAILED));
        }
        return req;
    }

    // 规则表连同名字超过单包上限时自动先分片上传；回 INVALID_RULE 时已经调过 RemapDraft.markInvalid
    public int applyRemap(RemapSource source, List<String> names, @Nullable RemapDraft draft,
                          @Nullable Consumer<S2CProgress> progress, Consumer<ApplyReply> done) {
        List<String> list = remapNames(names);
        if (list == null) {
            done.accept(new ApplyReply(null, ReqError.ERROR, SEND_FAILED));
            return 0;
        }
        String json = draft == null ? "{}" : draft.rulesJson();
        Consumer<Object> onReply = reply -> {
            if (reply instanceof S2CProgress p) {
                if (progress != null) {
                    progress.accept(p);
                }
            } else if (reply instanceof S2CRemapResult r) {
                if (draft != null) {
                    draft.markInvalid(r.status() == RemapStatus.INVALID_RULE ? r.badRule() : null);
                }
                done.accept(new ApplyReply(r, null, null));
            } else if (reply instanceof S2CRequestFailed m) {
                done.accept(new ApplyReply(null, m.error(), m.message()));
            }
        };
        int req;
        try {
            if (C2SRemapApply.inlineBytes(list, json) > C2SRemapApply.MAX_INLINE_BYTES) {
                req = offline ? 0 : ClientRequests.send(r -> {
                    int uploadId = uploadText(json);
                    return new C2SRemapApply(r, source, list, "", uploadId);
                }, onReply);
            } else {
                req = send(r -> new C2SRemapApply(r, source, list, json, 0), onReply);
            }
        } catch (RuntimeException e) {
            LOGGER.warn("structworkshop: cannot send missing block rules", e);
            req = 0;
        }
        if (req == 0) {
            done.accept(new ApplyReply(null, ReqError.ERROR, SEND_FAILED));
        }
        return req;
    }

    public void cancelRemap(int reqId) {
        if (reqId == 0) {
            return;
        }
        ClientRequests.cancel(reqId);
        if (!offline) {
            SwNetwork.toServer(new C2SCancel(reqId));
        }
    }

    private static int uploadText(String text) {
        byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int uploadId = ClientSession.nextReqId();
        String sha1;
        try {
            sha1 = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            sha1 = "";
        }
        SwNetwork.toServer(new C2SUploadBegin(ClientSession.nextReqId(), uploadId, UploadKind.EDIT, "rules.json",
                bytes.length, sha1));
        int index = 0;
        for (int off = 0; off < bytes.length; off += C2SUploadPart.MAX_DATA) {
            int n = Math.min(C2SUploadPart.MAX_DATA, bytes.length - off);
            byte[] part = new byte[n];
            System.arraycopy(bytes, off, part, 0, n);
            SwNetwork.toServer(new C2SUploadPart(uploadId, index++, part));
        }
        return uploadId;
    }

    public void putContainersForTest(S2CContainers c) {
        containerLists.put(c.id(), c);
    }

    public void putCategoriesForTest(boolean presets, List<String> custom, boolean listFresh) {
        this.categoryPresets = presets;
        this.categoryCustom = List.copyOf(custom);
        this.tableFresh = true;
        this.listFresh = listFresh;
    }

    public void reset() {
        summaries.clear();
        revision = -1;
        loaded = false;
        loading = false;
        listError = null;
        pageBuffer.clear();
        details.clear();
        detailLoading.clear();
        detailStale.clear();
        drafts.clear();
        lookups.clear();
        lookupWaiters.clear();
        panelOpen = 0;
        containerLists.clear();
        containerWaiters.clear();
        categoryPresets = true;
        categoryCustom = List.of();
        tableFresh = false;
        listFresh = false;
        NativeClientState.get().reset();
    }

    public void putDraftForTest(String id, Draft d) {
        drafts.put(id, d);
    }

    public void putSummaryForTest(EntrySummary s) {
        summaries.put(s.id(), s);
    }
}
