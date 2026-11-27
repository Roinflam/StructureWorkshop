package pers.roinflam.structworkshop.overrides.content;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.data.ContentClass;
import pers.roinflam.structworkshop.data.NativeActionStatus;
import pers.roinflam.structworkshop.data.NativeTemplateInfo;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.TemplateState;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryStore;
import pers.roinflam.structworkshop.net.c2s.C2SNativeAction;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot.PoolRecord;
import pers.roinflam.structworkshop.net.c2s.C2SNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CNativeTemplates;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;

/** 模板列表和顶替、样品这类动作。只收 NativeAction.content() 为真的动作。 */
public final class NativeContentNet {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int PAGE = S2CNativeTemplates.MAX_ITEMS;
    // 每人同时只列一个结构的模板；只在主线程上碰
    private static final Set<UUID> LISTING = new HashSet<>();

    private NativeContentNet() {
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeAction msg) {
        if (!msg.action().content()) {
            return;
        }
        if (!SwPermissions.has(sender, msg.action().required())) {
            lib.out().send(sender, ContentResult.fail(NativeActionStatus.DENIED, "denied").toPacket(msg.reqId()));
            return;
        }
        ContentActions.run(lib, sender, msg.action(), msg.ids(), msg.arg(), msg.confirm())
                .whenCompleteAsync((r, err) -> {
                    if (err != null) {
                        LOGGER.warn("structworkshop: native action {} failed", msg.action(), err);
                        r = ContentResult.fail(NativeActionStatus.ERROR, "io_error");
                    }
                    lib.out().send(sender, r.toPacket(msg.reqId()));
                }, lib.main());
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativeTemplates msg) {
        if (!SwPermissions.has(sender, Perm.VIEW)) {
            lib.out().send(sender, new S2CRequestFailed(msg.reqId(), ReqError.DENIED,
                    Component.translatable("structworkshop.msg.no_permission")));
            return;
        }
        UUID who = sender.getUUID();
        if (!LISTING.add(who)) {
            lib.out().send(sender, new S2CRequestFailed(msg.reqId(), ReqError.BUSY,
                    Component.translatable("structworkshop.msg.busy")));
            return;
        }
        MinecraftServer server = sender.getServer();
        ResourceLocation structure = msg.structure();
        listing(server, structure, structure == null ? msg.query() : "").whenCompleteAsync((l, err) -> {
            LISTING.remove(who);
            if (err != null || l == null) {
                if (err != null) {
                    LOGGER.warn("structworkshop: cannot list templates of {}", structure, err);
                }
                lib.out().send(sender, new S2CRequestFailed(msg.reqId(), ReqError.ERROR, ContentResult.tr(
                        err != null ? "io_error" : "structure_not_found", String.valueOf(structure))));
                return;
            }
            List<NativeTemplateInfo> all = infos(lib, server, l, structure == null ? "" : msg.query());
            int pages = Math.max(1, (all.size() + PAGE - 1) / PAGE);
            int page = Math.max(0, Math.min(msg.page(), pages - 1));
            List<NativeTemplateInfo> items = all.subList(page * PAGE, Math.min(all.size(), (page + 1) * PAGE));
            lib.out().send(sender, new S2CNativeTemplates(msg.reqId(), structure, l.klass(), page, pages, all.size(),
                    items));
        }, lib.main());
    }

    /** structure 为空时按模板 ID 查找 query。数池的引用数也放在后台线程上做。 */
    public static CompletableFuture<TemplateIndex.Listing> listing(MinecraftServer server,
                                                                   @Nullable ResourceLocation structure,
                                                                   String query) {
        CompletableFuture<TemplateIndex.Listing> f = structure == null ? TemplateIndex.search(server, query)
                : TemplateIndex.list(server, structure);
        return f.thenApplyAsync(l -> {
            TemplateIndex.poolRefs(server);
            if (l != null) {
                // 新加进池的小块不在原样清单里，先把它们的摘要读进缓存，主线程上叠行时不碰文件
                Map<ResourceLocation, PoolRecord> pools = SwServices.overrides().snapshot().pools();
                for (ResourceLocation p : l.pools()) {
                    PoolRecord rec = pools.get(p);
                    if (rec != null) {
                        rec.add().forEach(a -> TemplateIndex.summary(server, a.template()));
                    }
                }
            }
            return l;
        }, Util.backgroundExecutor());
    }

    /** 主线程上调：查顶替状态和拿进库后的条目。filter 的每个词都要出现在模板 ID 里。 */
    public static List<NativeTemplateInfo> infos(Library lib, MinecraftServer server, TemplateIndex.Listing l,
                                                 String filter) {
        Map<String, String> adopted = adoptedTemplates(lib);
        Map<ResourceLocation, Integer> refs = TemplateIndex.poolRefs(server);
        String[] words = filter.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<NativeTemplateInfo> out = new ArrayList<>();
        for (Shown sh : rows(server, l)) {
            TemplateIndex.Row r = sh.row();
            if (!matches(r.id().toString(), words)) {
                continue;
            }
            TemplateReader.Summary s = r.summary();
            String entry = adopted.getOrDefault(r.id().toString(), "");
            if (entry.length() > NativeTemplateInfo.MAX_ENTRY) {
                entry = "";
            }
            out.add(new NativeTemplateInfo(r.id(), s == null ? 0 : s.size().getX(), s == null ? 0 : s.size().getY(),
                    s == null ? 0 : s.size().getZ(), s == null ? 0 : s.jigsaws().size(),
                    s == null ? 0 : s.markers().size(), refs.getOrDefault(r.id(), 0), r.pool(), r.weight(), entry,
                    sh.state()));
        }
        return out;
    }

    record Shown(TemplateIndex.Row row, TemplateState state) {
    }

    /** 清单按原样列，再叠上改动表里的池记录：改过的权重、拿掉的标出来，新加的补在后面。 */
    static List<Shown> rows(MinecraftServer server, TemplateIndex.Listing l) {
        Map<ResourceLocation, PoolRecord> pools = SwServices.overrides().snapshot().pools();
        List<Shown> out = new ArrayList<>();
        Set<ResourceLocation> listed = new HashSet<>();
        for (TemplateIndex.Row r : l.rows()) {
            listed.add(r.id());
            TemplateState st = TemplateSubstitution.state(r.id());
            PoolRecord rec = r.pool() == null ? null : pools.get(r.pool());
            int w = r.weight();
            if (rec != null) {
                w = rec.weights().getOrDefault(r.id(), w);
                if (rec.remove().contains(r.id())) {
                    st = TemplateState.REMOVED;
                }
            }
            out.add(new Shown(w == r.weight() ? r : new TemplateIndex.Row(r.id(), r.summary(), r.pool(), w), st));
        }
        for (ResourceLocation p : l.pools()) {
            PoolRecord rec = pools.get(p);
            if (rec == null) {
                continue;
            }
            for (OverridesSnapshot.PoolAdd a : rec.add()) {
                if (listed.add(a.template())) {
                    out.add(new Shown(new TemplateIndex.Row(a.template(), TemplateIndex.summary(server, a.template()),
                            p, a.weight()), TemplateState.ADDED));
                }
            }
        }
        return out;
    }

    private static boolean matches(String id, String[] words) {
        for (String w : words) {
            if (!w.isEmpty() && !id.contains(w)) {
                return false;
            }
        }
        return true;
    }

    /** 模板 ID → 拿进库后的条目（同一个模板拿进过几次取 ID 排最前的）。 */
    static Map<String, String> adoptedTemplates(Library lib) {
        Map<String, String> out = new HashMap<>();
        for (LibraryStore.StoredItem it : lib.store().items()) {
            StructureEntry e = it.entry();
            if (e == null || !e.origin().kind().equals(StructureEntry.Origin.KIND_TEMPLATE)) {
                continue;
            }
            out.merge(e.origin().id(), it.id, (a, b) -> a.compareTo(b) <= 0 ? a : b);
        }
        return out;
    }
}
