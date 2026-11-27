package pers.roinflam.structworkshop.client.ui.screen.natives;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDetail;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeDraft;
import pers.roinflam.structworkshop.client.ui.screen.logic.NativeQuery;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.data.NativeAction;
import pers.roinflam.structworkshop.data.NativeEditStatus;
import pers.roinflam.structworkshop.data.NativeGlobal;
import pers.roinflam.structworkshop.data.NativeKind;
import pers.roinflam.structworkshop.data.NativeSetSummary;
import pers.roinflam.structworkshop.data.NativeStructureSummary;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.data.NsLabel;
import pers.roinflam.structworkshop.data.OrphanInfo;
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
import pers.roinflam.structworkshop.net.s2c.S2CNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;

/** 客户端的游戏内结构缓存。不引用 net.minecraft.client.*，GameTest 里能直接喂包测。 */
public final class NativeClientState {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final NativeClientState INSTANCE = new NativeClientState();

    public record Key(NativeKind kind, ResourceLocation id) {
        public static Key global() {
            return new Key(NativeKind.GLOBAL, C2SNativeEdit.GLOBAL_ID);
        }
    }

    /** 一个结构的模板清单，各页攒齐后的样子。 */
    public record Templates(@Nullable ResourceLocation structure, String query,
                            pers.roinflam.structworkshop.data.ContentClass klass, int total,
                            List<NativeTemplateInfo> items, boolean complete) {
    }

    private final Map<String, String> labels = new LinkedHashMap<>();
    private final Map<ResourceLocation, NativeSetSummary> sets = new LinkedHashMap<>();
    private final Map<ResourceLocation, NativeStructureSummary> structures = new LinkedHashMap<>();
    private final List<OrphanInfo> orphans = new ArrayList<>();
    private long revision = -1;
    private boolean loaded, loading, listStale;
    private int listGen;
    @Nullable
    private Component listError;
    private final Map<Integer, S2CNativeList> pageBuffer = new HashMap<>();

    @Nullable
    private S2CNativeState state;

    private final Map<Key, NativeDetail> details = new HashMap<>();
    private final Set<Key> detailLoading = new HashSet<>();
    private final Set<Key> detailStale = new HashSet<>();
    private final Map<Key, NativeDraft> drafts = new HashMap<>();
    /** 冲突回包：界面弹框用，处理完由界面清掉。 */
    private final Map<Key, S2CNativeEditResult> conflicts = new HashMap<>();

    private final Map<String, Templates> templates = new HashMap<>();
    private final Map<String, List<NativeTemplateInfo>> templatePages = new HashMap<>();
    private final Map<String, List<Consumer<Templates>>> templateWaiters = new HashMap<>();

    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private boolean openNative;
    private boolean offline;

    private NativeClientState() {
    }

    public static NativeClientState get() {
        return INSTANCE;
    }

    public static NativeClientState offlineForTest() {
        NativeClientState s = new NativeClientState();
        s.offline = true;
        return s;
    }

    public void addListener(Runnable r) {
        listeners.add(r);
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private void fire() {
        for (Runnable r : listeners) {
            try {
                r.run();
            } catch (RuntimeException e) {
                LOGGER.warn("native state listener failed", e);
            }
        }
    }

    // ---- 读 ----

    public Collection<NativeStructureSummary> structures() {
        return structures.values();
    }

    @Nullable
    public NativeStructureSummary structure(ResourceLocation id) {
        return structures.get(id);
    }

    public Collection<NativeSetSummary> sets() {
        return sets.values();
    }

    @Nullable
    public NativeSetSummary set(ResourceLocation id) {
        return sets.get(id);
    }

    public List<OrphanInfo> orphans() {
        return List.copyOf(orphans);
    }

    public String label(String ns) {
        String l = labels.get(ns);
        return l == null || l.isEmpty() ? ns : l;
    }

    public NativeQuery.Context context() {
        NativeDetail g = details.get(Key.global());
        Set<ResourceLocation> scaled = g == null ? Set.of() : Set.copyOf(g.scaledSets());
        return new NativeQuery.Context(sets, labels, scaled);
    }

    public long revision() {
        return revision;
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

    @Nullable
    public Component listError() {
        return listError;
    }

    public boolean stateKnown() {
        return state != null;
    }

    /** 没收到状态包时按可用算，免得打开时先闪一下「不可用」。 */
    public boolean available() {
        return state == null || state.available();
    }

    public byte reasonCode() {
        return state == null ? S2CNativeState.REASON_NONE : state.reasonCode();
    }

    public boolean partial() {
        return state != null && state.partial();
    }

    public NativeGlobal global() {
        return state == null ? NativeGlobal.DEFAULT : state.global();
    }

    public int editedCount() {
        return state == null ? 0 : state.edited();
    }

    public int disabledCount() {
        return state == null ? 0 : state.disabled();
    }

    @Nullable
    public NativeDetail detail(Key k) {
        return details.get(k);
    }

    public boolean detailLoading(Key k) {
        return detailLoading.contains(k);
    }

    public boolean detailStale(Key k) {
        return detailStale.contains(k);
    }

    @Nullable
    public NativeDraft draft(Key k) {
        return drafts.get(k);
    }

    @Nullable
    public NativeDraft draftOrCreate(Key k) {
        NativeDraft d = drafts.get(k);
        if (d == null) {
            NativeDetail det = details.get(k);
            if (det == null) {
                return null;
            }
            d = new NativeDraft(det);
            drafts.put(k, d);
        }
        return d;
    }

    public List<Key> dirtyKeys() {
        List<Key> out = new ArrayList<>();
        drafts.forEach((k, d) -> {
            if (d.dirty()) {
                out.add(k);
            }
        });
        return out;
    }

    public void dropDraft(Key k) {
        drafts.remove(k);
        fire();
    }

    @Nullable
    public S2CNativeEditResult conflict(Key k) {
        return conflicts.get(k);
    }

    public void clearConflict(Key k) {
        conflicts.remove(k);
    }

    @Nullable
    public Templates templates(@Nullable ResourceLocation structure, String query) {
        return templates.get(templateKey(structure, query));
    }

    // ---- 发请求 ----

    private int send(IntFunction<Object> msg, Consumer<Object> reply) {
        if (offline) {
            return 0;
        }
        return ClientRequests.send(msg, reply);
    }

    public void requestList() {
        loading = true;
        listStale = false;
        listError = null;
        pageBuffer.clear();
        send(C2SNativeList::new, this::onReply);
        fire();
    }

    /** 切到「游戏内结构」时调；已经有一份就不重取（改动靠推送跟上），除非界面关过、漏了推送。 */
    public void ensureList() {
        if ((!loaded || listStale) && !loading) {
            requestList();
        }
    }

    /** 结构库界面重新打开时调：下一次 ensureList 重取清单，清单到了详情也跟着算过期。 */
    public void markListStale() {
        if (loaded) {
            listStale = true;
        }
    }

    public boolean listStale() {
        return listStale;
    }

    public void requestDetail(Key k) {
        if (!detailLoading.add(k)) {
            return;
        }
        send(r -> new C2SNativeDetail(r, k.kind(), k.id()), reply -> {
            if (reply instanceof S2CNativeDetail m) {
                onNativeDetail(m);
            } else {
                detailLoading.remove(k);
                fire();
            }
        });
        fire();
    }

    /** 没有或过期了才取。 */
    public void ensureDetail(Key k) {
        if ((!details.containsKey(k) || detailStale.contains(k)) && !detailLoading.contains(k)) {
            requestDetail(k);
        }
    }

    /**
     * 提交一条草稿。done 收到回包（含失败）；没有改动、没有草稿时直接返回 false。
     */
    public boolean submit(Key k, boolean force, Consumer<S2CNativeEditResult> done) {
        NativeDraft d = drafts.get(k);
        if (d == null || !d.dirty() || d.submitting()) {
            return false;
        }
        d.beginSubmit();
        String json = d.toJson();
        long base = d.baseRev();
        int req = send(r -> new C2SNativeEdit(r, k.kind(), k.id(), base, force, json), reply -> {
            if (reply instanceof S2CNativeEditResult m) {
                onNativeEditResult(m);
                done.accept(m);
            } else {
                NativeDraft dr = drafts.get(k);
                if (dr != null) {
                    dr.submitFailed();
                }
                done.accept(failed(k, reply));
                fire();
            }
        });
        if (req == 0 && !offline) {
            d.submitFailed();
            return false;
        }
        fire();
        return true;
    }

    private static S2CNativeEditResult failed(Key k, Object reply) {
        String msg = reply instanceof S2CRequestFailed f ? f.message().getString() : "";
        return new S2CNativeEditResult(0, NativeEditStatus.BUSY, k.kind(), k.id(), 0L, List.of(), List.of(), null,
                List.of(), msg, 0L);
    }

    public void action(NativeAction action, NativeKind kind, List<ResourceLocation> ids, String arg, boolean confirm,
                       Consumer<S2CNativeActionResult> done) {
        send(r -> new C2SNativeAction(r, action, kind, ids, arg, confirm), reply -> {
            if (reply instanceof S2CNativeActionResult m) {
                done.accept(m);
            } else {
                Component line = reply instanceof S2CRequestFailed f ? f.message() : Component.empty();
                done.accept(new S2CNativeActionResult(0,
                        pers.roinflam.structworkshop.data.NativeActionStatus.ERROR, "", List.of(line), 0, 0));
            }
        });
    }

    /**
     * 取模板清单，各页连着取、攒齐了再回调；有缓存且不要求刷新时直接回调缓存。structure 为空 = 按模板 ID 查找。
     */
    public void requestTemplates(@Nullable ResourceLocation structure, String query, boolean refresh,
                                 Consumer<Templates> done) {
        String key = templateKey(structure, query);
        Templates cached = templates.get(key);
        if (cached != null && cached.complete() && !refresh) {
            done.accept(cached);
            return;
        }
        List<Consumer<Templates>> w = templateWaiters.computeIfAbsent(key, x -> new ArrayList<>());
        w.add(done);
        if (w.size() == 1) {
            templatePages.put(key, new ArrayList<>());
            requestTemplatePage(structure, query, 0);
        }
    }

    private void requestTemplatePage(@Nullable ResourceLocation structure, String query, int page) {
        String key = templateKey(structure, query);
        send(r -> new C2SNativeTemplates(r, structure, query, page), reply -> {
            if (reply instanceof S2CNativeTemplates m) {
                acceptTemplatePage(key, query, m);
            } else {
                Templates t = new Templates(structure, query,
                        pers.roinflam.structworkshop.data.ContentClass.CODE, 0,
                        templatePages.getOrDefault(key, List.of()), false);
                finishTemplates(key, t);
            }
        });
    }

    void acceptTemplatePage(String key, String query, S2CNativeTemplates m) {
        List<NativeTemplateInfo> acc = templatePages.computeIfAbsent(key, x -> new ArrayList<>());
        if (m.page() == 0) {
            acc.clear();
        }
        acc.addAll(m.items());
        if (m.page() + 1 < m.pages() && templateWaiters.containsKey(key) && !offline) {
            requestTemplatePage(m.structure(), query, m.page() + 1);
            return;
        }
        finishTemplates(key, new Templates(m.structure(), query, m.klass(), m.total(), List.copyOf(acc), true));
    }

    private void finishTemplates(String key, Templates t) {
        templatePages.remove(key);
        templates.put(key, t);
        List<Consumer<Templates>> w = templateWaiters.remove(key);
        if (w != null) {
            for (Consumer<Templates> c : w) {
                c.accept(t);
            }
        }
        fire();
    }

    /** 模板改了状态（拿进库、顶替、撤销）之后清掉缓存，下次进内容页重取。 */
    public void invalidateTemplates(@Nullable ResourceLocation structure) {
        templates.keySet().removeIf(k -> k.startsWith(structure == null ? "?" : structure + "?"));
    }

    private static String templateKey(@Nullable ResourceLocation structure, String query) {
        return (structure == null ? "" : structure.toString()) + "?" + query;
    }

    private void onReply(Object reply) {
        if (reply instanceof S2CNativeList m) {
            onNativeList(m);
        } else if (reply instanceof S2CRequestFailed m) {
            if (loading) {
                loading = false;
                listError = m.message();
            }
            fire();
        }
    }

    // ---- 回包 ----

    public void onNativeList(S2CNativeList m) {
        if (m.page() == 0) {
            pageBuffer.clear();
        }
        int pages = Math.max(1, m.pages());
        pageBuffer.put(m.page(), m);
        if (pageBuffer.size() < pages) {
            return;
        }
        labels.clear();
        sets.clear();
        structures.clear();
        orphans.clear();
        for (int i = 0; i < pages; i++) {
            S2CNativeList p = pageBuffer.get(i);
            if (p == null) {
                continue;
            }
            for (NsLabel l : p.namespaces()) {
                labels.put(l.ns(), l.label());
            }
            for (NativeSetSummary s : p.sets()) {
                sets.put(s.id(), s);
            }
            for (NativeStructureSummary s : p.structures()) {
                structures.put(s.id(), s);
            }
            orphans.addAll(p.orphans());
        }
        pageBuffer.clear();
        revision = m.revision();
        loaded = true;
        loading = false;
        listError = null;
        listGen++;
        // 详情没有修订号可比，整份清单换过之后都当过期，选中时重取
        detailStale.addAll(details.keySet());
        fire();
    }

    public void onNativeDetail(S2CNativeDetail m) {
        Key k = new Key(m.kind(), m.id());
        detailLoading.remove(k);
        detailStale.remove(k);
        NativeDetail d = NativeDetail.parse(m.kind(), m.id(), m.rev(), m.json());
        if (d != null) {
            details.put(k, d);
            NativeDraft dr = drafts.get(k);
            if (dr != null) {
                dr.replaceBaseIfClean(d);
            }
        } else {
            LOGGER.warn("unreadable native detail for {} {}", m.kind(), m.id());
        }
        fire();
    }

    public void onNativeEditResult(S2CNativeEditResult m) {
        Key k = new Key(m.kind(), m.id());
        NativeDraft dr = drafts.get(k);
        NativeDetail cur = m.currentJson() == null ? null
                : NativeDetail.parse(m.kind(), m.id(), m.newRev(), m.currentJson());
        switch (m.status()) {
            case OK, MERGED -> {
                if (cur != null) {
                    details.put(k, cur);
                    detailStale.remove(k);
                    if (dr != null) {
                        dr.rebase(cur);
                    }
                } else {
                    detailStale.add(k);
                    if (dr != null) {
                        dr.submitFailed();
                        dr.discard();
                    }
                }
                if (dr != null && !dr.dirty()) {
                    drafts.remove(k);
                }
            }
            case CONFLICT -> {
                if (dr != null) {
                    dr.submitFailed();
                }
                if (cur != null) {
                    details.put(k, cur);
                }
                conflicts.put(k, m);
            }
            default -> {
                if (dr != null) {
                    dr.submitFailed();
                }
            }
        }
        fire();
    }

    public void onNativeChanged(S2CNativeChanged m) {
        for (NativeSetSummary s : m.sets()) {
            sets.put(s.id(), s);
            detailStale.add(new Key(NativeKind.SET, s.id()));
        }
        for (NativeStructureSummary s : m.structures()) {
            structures.put(s.id(), s);
            detailStale.add(new Key(NativeKind.STRUCTURE, s.id()));
        }
        for (OrphanInfo o : m.orphansRemoved()) {
            orphans.remove(o);
        }
        revision = Math.max(revision, m.revision());
        fire();
    }

    public void onNativeState(S2CNativeState m) {
        boolean globalChanged = state == null || !state.global().equals(m.global());
        state = m;
        if (globalChanged) {
            detailStale.add(Key.global());
        }
        fire();
    }

    public void onNativeActionResult(S2CNativeActionResult m) {
        // 带回调的请求不会走到这里；迟到的回包只刷新一下界面
        fire();
    }

    public void onNativeTemplates(S2CNativeTemplates m) {
        // 同上：没人等的模板页不收
    }

    public void reset() {
        labels.clear();
        sets.clear();
        structures.clear();
        orphans.clear();
        pageBuffer.clear();
        revision = -1;
        loaded = false;
        loading = false;
        listStale = false;
        listError = null;
        state = null;
        details.clear();
        detailLoading.clear();
        detailStale.clear();
        drafts.clear();
        conflicts.clear();
        templates.clear();
        templatePages.clear();
        templateWaiters.clear();
        fire();
    }

    /** 下一次打开结构库时切到「游戏内结构」。 */
    public void requestNativeSource() {
        openNative = true;
    }

    public boolean consumeNativeSource() {
        boolean v = openNative;
        openNative = false;
        return v;
    }

    // ---- 测试用 ----

    public void putDetailForTest(NativeDetail d) {
        details.put(new Key(d.kind(), d.id()), d);
    }

    public void acceptTemplatesForTest(String query, S2CNativeTemplates m) {
        String key = templateKey(m.structure(), query);
        templateWaiters.computeIfAbsent(key, x -> new ArrayList<>());
        acceptTemplatePage(key, query, m);
    }
}
