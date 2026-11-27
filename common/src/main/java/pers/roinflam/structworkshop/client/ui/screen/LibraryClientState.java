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

/**
 * 客户端这边结构库的全部状态：列表摘要、详情缓存、各结构的草稿、选择器候选项、面板订阅。
 * 界面关了草稿也留着（再打开接着改），登出时清空。
 *
 * <p>也是 {@link LibraryClient} 的实现：没人认领的回包（界面已经关了、列表的后续分页、别人推来的变更）都落到这里。
 * 只在客户端主线程用；不引用 net.minecraft.client.*，GameTest 里能直接喂包测。
 */
public final class LibraryClientState implements LibraryClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final LibraryClientState INSTANCE = new LibraryClientState();

    /** 一个结构的完整参数（详情回包解析后的样子）。 */
    public record Detail(String id, int revision, StructureEntry entry, int flags, List<FieldError> errors,
                         @Nullable String parseError) {
    }

    private final Map<String, EntrySummary> summaries = new LinkedHashMap<>();
    private long revision = -1;
    private boolean loaded;
    private boolean loading;
    /** 收齐过几份完整列表；界面用它判断「打开以后有没有拿到过一份新的」。 */
    private int listGen;
    @Nullable
    private Component listError;
    // 分页拼装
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

    // 容器清单（设计 15.3「容器清单」）：每个结构记最近收到的一份，用的时候和详情里的 template.hash 比
    private final Map<String, S2CContainers> containerLists = new HashMap<>();
    private final Map<String, List<Consumer<ContainersReply>>> containerWaiters = new HashMap<>();

    // 分类表（设计 15.2「客户端」）：服务端推来的整张表；没收到过时按「自带分类开、自建为空」算
    private boolean categoryPresets = true;
    private List<String> categoryCustom = List.of();
    /** 这次打开结构库以来收到过表 / 收齐过列表。两样都到了才清「没有结构在用」的筛选键。 */
    private boolean tableFresh, listFresh;
    /** 记着分类键的地方（筛选、保存框的上次分类）登记在这里，收到表和列表时统一换键、清理；登出也不清。 */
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

    /** 新建一个不发包的独立实例（测试用）。 */
    public static LibraryClientState offlineForTest() {
        LibraryClientState s = new LibraryClientState();
        s.offline = true;
        return s;
    }

    // ================================================================ 监听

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

    // ================================================================ 读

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

    /** 收齐过几份完整列表（每次 onList 拼完一份加一）。 */
    public int listGen() {
        return listGen;
    }

    /** 结构库开着、在收变更推送：手里的摘要是最新的。没开时摘要可能是上次留下的旧数据。 */
    public boolean subscribed() {
        return panelOpen > 0;
    }

    /**
     * 列表还没到：从没拿到过，或者手里是空的旧列表、新的一份还在路上（只在保存框里取过一次、之后没订阅，
     * 结构库一打开就显示「还没有结构」是错的）。这时结构库显示骨架。
     */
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

    /** 列表里的版本号比详情新：别人改过，要重新取。 */
    public boolean detailStale(String id) {
        return detailStale.contains(id);
    }

    /** 已缓存的完整参数（校验「和别的结构参数全一样」用）。 */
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

    /** 取草稿，没有就按当前详情建一个；详情还没到返回 null。 */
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

    /** 有未应用改动的结构。 */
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

    // ================================================================ 发请求

    private int send(java.util.function.IntFunction<Object> msg, Consumer<Object> reply) {
        if (offline) {
            return 0;
        }
        return ClientRequests.send(msg, reply);
    }

    /** 结构库界面打开：订阅变更推送，并取一次列表。可以嵌套（保存框叠在结构库上）。 */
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

    /** 取一个结构的完整参数；同一个结构同时只发一个。 */
    public void requestDetail(String id) {
        if (!detailLoading.add(id)) {
            return;
        }
        send(r -> new C2SEntryRequest(r, id), this::onReply);
        fire();
    }

    /** 取选择器候选项；有缓存且不要求刷新时直接回调缓存。 */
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

    /** 这些请求的回包统一交回自己的接收方法。 */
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
        // 列表 / 详情 / 候选项请求失败：停止转圈，列表出错时界面显示「载入失败」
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

    // ================================================================ 回包（LibraryClient）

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
        // 详情里版本落后的标成过期；列表里没有了的详情丢掉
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

    /** 旧 ID → 新 ID：摘要、详情、草稿都挂到新 ID 上，正在看它的界面跟着换选中项。 */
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

    /** 收到一份完整参数（详情回包，或修改回包里的 currentJson）。解析失败时记下原因，草稿不动。 */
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
        // 保存框已经关了才会到这里；结果照样告诉玩家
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
        // 同上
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

    // ================================================================ 分类表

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

    /** 收到表时服务端的「自带分类」开关（没收到过时为真）。 */
    public boolean categoryPresets() {
        return categoryPresets;
    }

    /** 表里的自建分类，按表的顺序。 */
    public List<String> categoryCustom() {
        return categoryCustom;
    }

    /** 这次打开以来表和列表都收到了：此时摘要里没有、表里也没有的键才算失效。 */
    public boolean categoriesReady() {
        return tableFresh && listFresh;
    }

    /** 界面用的分类列表（全部 → 自带 → 自建 → 未分类），见 {@link CategoryModel#build}。 */
    public List<CategoryModel.Category> categories() {
        return CategoryModel.build(categoryPresets, categoryCustom, summaries.values());
    }

    /** 分组标题、下拉框用的键顺序（不含「全部」）。 */
    public List<String> categoryOrder() {
        return CategoryModel.order(categoryPresets, categoryCustom, summaries.values());
    }

    /** 当前的清理条件（不带改名），界面自己记着的键要现查时用。 */
    public CategoryModel.Fix categoryFix() {
        return CategoryModel.Fix.of(List.of(), categoryCustom, summaries.values(), categoriesReady());
    }

    /**
     * 登记一处记着分类键的地方。收到表（带改名时先换键）、收齐列表、收到列表变动时都会调一次，
     * 由它把自己记着的键换掉、清掉失效的。
     */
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

    /**
     * 发一个分类操作（设计 15.2「操作」）。回包到了调 done；请求失败（被限流、服务端出错）时 done 收到
     * 状态为 {@code DENIED} 的结果，同时照常弹失败提示。键或参数超过包的上限时不发，当场回 {@code INVALID}。
     * 表的推送排在回包之前，收到 {@code OK} / {@code EXISTS} 时 {@link #categoryCustom()} 里已经有结果键。
     */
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

    /** 新建一个空的自建分类（规格 3.3 的「新建分类…」），回 {@code OK} / {@code EXISTS} 时结果键就是要选中的。 */
    public void createCategory(String name, Consumer<S2CCategoryResult> done) {
        categoryOp(CategoryOp.CREATE, "", name, done);
    }

    private static int utf8(String s) {
        return s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
    }

    // ================================================================ 容器清单

    /** 要容器清单的结果：成功时 list 非空；失败时 error 是原因（DENIED 没权限、ERROR 模板读不出、BUSY 正忙）。 */
    public record ContainersReply(@Nullable S2CContainers list, @Nullable ReqError error) {
    }

    /** 已经收到过、并且对应的是 hash 这个模板的清单；没有返回 null。 */
    public @Nullable S2CContainers containers(String id, String hash) {
        S2CContainers c = containerLists.get(id);
        return c != null && c.hash().equals(hash) ? c : null;
    }

    /**
     * 要某个结构的容器清单。手上已有对应 hash 的当场回调；同一个结构已经在问的，排在那次后面一起回调，不重复发包。
     * 详情里 template.hash 变了（更新过模板）再调一次就会重新问。
     */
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

    // ================================================================ 缺失方块（设计 15.4「网络流程」）

    /** 探测的结果：成功时 result 非空；失败时 error 是原因（DENIED 没权限、BUSY 上一个还没完、ERROR 其余），message 是给人看的话。 */
    public record ProbeReply(@Nullable S2CRemapProbe result, @Nullable ReqError error, @Nullable Component message) {
    }

    /** 应用的结果：result 非空时看它的 status 和 items；失败同 {@link ProbeReply}。 */
    public record ApplyReply(@Nullable S2CRemapResult result, @Nullable ReqError error, @Nullable Component message) {
    }

    private static final Component SEND_FAILED = Component.translatable("structworkshop.msg.error");

    /** 去重、查条数和长度；不合格返回 null。 */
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

    /**
     * 探测一批文件（导入框里勾的，最多 32 个）或结构里的缺失方块。服务端每读一个回一次 {@link S2CProgress}（交给 progress，
     * 可为 null），最后回 {@link S2CRemapProbe}；回包的 items 和去重后的 names 顺序相同。
     * 返回 reqId，取消时交给 {@link #cancelRemap}；没发出去返回 0，done 已当场收到 ERROR。
     */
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

    /**
     * 按 draft 里的选择导入这批文件或处理这批结构（names 和探测时的一样）。规则表连同名字超过单包上限时自动先分片上传。
     * 进度、返回值、取消同 {@link #probeRemap}。draft 为 null 等于不带规则（探测出来没有缺失方块时）。
     * 回 INVALID_RULE 时已经调过 {@link RemapDraft#markInvalid}。
     */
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

    /** 不再等这次探测 / 应用，并让服务端跳过还没轮到的部分（应用时已经做完的不会撤回）。 */
    public void cancelRemap(int reqId) {
        if (reqId == 0) {
            return;
        }
        ClientRequests.cancel(reqId);
        if (!offline) {
            SwNetwork.toServer(new C2SCancel(reqId));
        }
    }

    /** 分片上传一段文本，返回上传号；之后发的包按上传号取。和详情页上传大补丁同一个做法。 */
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

    /** 测试用：直接放一份清单进来。 */
    public void putContainersForTest(S2CContainers c) {
        containerLists.put(c.id(), c);
    }

    /** 测试用：直接喂一张表。 */
    public void putCategoriesForTest(boolean presets, List<String> custom, boolean listFresh) {
        this.categoryPresets = presets;
        this.categoryCustom = List.copyOf(custom);
        this.tableFresh = true;
        this.listFresh = listFresh;
    }

    /** 登出：全部清空。 */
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

    /** 测试用：把一份草稿直接放进来。 */
    public void putDraftForTest(String id, Draft d) {
        drafts.put(id, d);
    }

    /** 测试和界面用：把一份摘要直接放进来。 */
    public void putSummaryForTest(EntrySummary s) {
        summaries.put(s.id(), s);
    }
}
