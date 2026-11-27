package pers.roinflam.structworkshop.overrides.content;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.SwPermissions;
import pers.roinflam.structworkshop.data.ReqError;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.net.c2s.C2SNativePreview;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.overrides.OverridesModule;

/**
 * 游戏内结构预览的请求处理：算好的结果按「结构 / 模板 + 第几种 + 改动表版本」缓存，
 * 同一份同时有人要只算一次；计算放在单独一条后台线程上排队，主线程只收发。
 * 只读，查看权限就够；每人另有一个只管「要新算」的限流，命中缓存不计。
 */
public final class NativePreviewService {
    /** 每人最多连续要 6 份新算的，之后每 2 秒回 1 份。 */
    static final double BURST = 6.0;
    static final double REFILL_PER_SECOND = 0.5;
    static final int MAX_QUEUED = 8;
    static final long WAIT_SECONDS = 20L;
    private static final int CACHE_ENTRIES = 48;
    private static final long CACHE_BYTES = 64L << 20;

    private static final ThreadPoolExecutor EXEC = new ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), r -> {
                Thread t = new Thread(r, "structworkshop-preview");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });

    private static final LinkedHashMap<String, CompletableFuture<NativePreview.Result>> CACHE =
            new LinkedHashMap<>(16, 0.75f, true);
    private static final Map<UUID, double[]> BUCKETS = new HashMap<>();
    /** 测试用：换掉上限。 */
    static volatile NativePreview.Limits limits = NativePreview.Limits.DEFAULT;

    static {
        EXEC.allowCoreThreadTimeOut(true);
    }

    private NativePreviewService() {
    }

    static String key(MinecraftServer server, @Nullable ResourceLocation structure, @Nullable ResourceLocation template,
                      int variant) {
        OverridesModule.Runtime rt = OverridesModule.runtime();
        long rev = rt == null ? 0L : rt.store.revision();
        // 单人存档换世界时服务器对象会换，改动表版本可能撞号，带上服务器的身份
        return System.identityHashCode(server) + "|" + rev + "|"
                + (template != null ? "t|" + template : "s|" + structure + "|" + variant);
    }

    /** 令牌桶，只在要新算时扣。 */
    public static synchronized boolean admit(UUID player) {
        long now = System.nanoTime();
        double[] b = BUCKETS.computeIfAbsent(player, k -> new double[]{BURST, now});
        double tokens = Math.min(BURST, b[0] + (now - (long) b[1]) / 1e9 * REFILL_PER_SECOND);
        b[1] = now;
        if (tokens < 1.0) {
            b[0] = tokens;
            return false;
        }
        b[0] = tokens - 1.0;
        return true;
    }

    /** 测试用。 */
    public static synchronized void reset() {
        BUCKETS.clear();
        CACHE.clear();
    }

    /** 主线程上调。取缓存或排队去算；返回 null 表示被限流或队列满了。 */
    @Nullable
    public static synchronized CompletableFuture<NativePreview.Result> obtain(MinecraftServer server, UUID player,
                                                                       @Nullable ResourceLocation structure,
                                                                       @Nullable ResourceLocation template,
                                                                       int variant) {
        String key = key(server, structure, template, variant);
        CompletableFuture<NativePreview.Result> f = CACHE.get(key);
        if (f != null) {
            return f;
        }
        if (EXEC.getQueue().size() >= MAX_QUEUED || !admit(player)) {
            return null;
        }
        NativePreview.Limits lim = limits;
        f = CompletableFuture.supplyAsync(() -> template != null ? NativePreview.template(server, template)
                : NativePreview.structure(server, structure, variant, lim), EXEC);
        CACHE.put(key, f);
        f.thenRun(NativePreviewService::trim);
        return f;
    }

    private static synchronized void trim() {
        long bytes = 0;
        for (CompletableFuture<NativePreview.Result> f : CACHE.values()) {
            NativePreview.Result r = f.getNow(null);
            bytes += r == null ? 0 : r.cost();
        }
        Iterator<CompletableFuture<NativePreview.Result>> it = CACHE.values().iterator();
        while ((CACHE.size() > CACHE_ENTRIES || bytes > CACHE_BYTES) && it.hasNext()) {
            CompletableFuture<NativePreview.Result> f = it.next();
            NativePreview.Result r = f.getNow(null);
            if (r == null) {
                continue;
            }
            bytes -= r.cost();
            it.remove();
        }
    }

    public static void handle(Library lib, ServerPlayer sender, C2SNativePreview msg) {
        int reqId = msg.reqId();
        if (!SwPermissions.has(sender, Perm.VIEW)) {
            failed(lib, sender, reqId, ReqError.DENIED, "msg.no_permission");
            return;
        }
        MinecraftServer server = sender.getServer();
        if (server == null) {
            failed(lib, sender, reqId, ReqError.ERROR, "msg.error");
            return;
        }
        CompletableFuture<NativePreview.Result> f = obtain(server, sender.getUUID(), msg.structure(), msg.template(),
                msg.variant());
        if (f == null) {
            failed(lib, sender, reqId, ReqError.BUSY, "native.preview.busy");
            return;
        }
        String name = (msg.template() != null ? msg.template() : msg.structure()).getPath().replace('/', '_');
        f.copy().completeOnTimeout(NativePreview.Result.of(NativePreview.Status.TIMEOUT), WAIT_SECONDS,
                TimeUnit.SECONDS).whenCompleteAsync((r, err) -> {
                    if (sender.hasDisconnected()) {
                        return;
                    }
                    if (err != null || r == null) {
                        failed(lib, sender, reqId, ReqError.ERROR, "native.preview.failed");
                        return;
                    }
                    send(lib, sender, reqId, name, r);
                }, lib.main());
    }

    private static void send(Library lib, ServerPlayer p, int reqId, String name, NativePreview.Result r) {
        switch (r.status()) {
            case OK -> {
                if (!lib.transfers().enqueue(p, reqId, r.hash(), TransferKind.TEMPLATE, name + ".swt", r.bytes(),
                        r.size())) {
                    failed(lib, p, reqId, ReqError.BUSY, "msg.busy");
                }
            }
            case OUTLINE -> {
                if (r.size() == null) {
                    failed(lib, p, reqId, ReqError.ERROR, "native.preview.too_large");
                } else if (!lib.transfers().enqueue(p, reqId, outlineHash(name, r), TransferKind.OUTLINE_ONLY, name,
                        new byte[0], r.size())) {
                    failed(lib, p, reqId, ReqError.BUSY, "msg.busy");
                }
            }
            case EMPTY -> failed(lib, p, reqId, ReqError.ERROR, "native.preview.code_built");
            case NO_START -> failed(lib, p, reqId, ReqError.ERROR, "native.preview.no_start");
            case TIMEOUT -> failed(lib, p, reqId, ReqError.ERROR, "native.preview.timeout");
            case NOT_FOUND -> failed(lib, p, reqId, ReqError.ERROR, "native.preview.not_found");
            default -> failed(lib, p, reqId, ReqError.ERROR, "native.preview.failed");
        }
    }

    // 只发外框时客户端按这个哈希记尺寸，算一个看着像哈希的 16 位十六进制
    private static String outlineHash(String name, NativePreview.Result r) {
        long h = 1125899906842597L;
        String s = name + r.size();
        for (int i = 0; i < s.length(); i++) {
            h = 31 * h + s.charAt(i);
        }
        return String.format("%016x", h);
    }

    private static void failed(Library lib, ServerPlayer p, int reqId, ReqError err, String key) {
        lib.out().send(p, new S2CRequestFailed(reqId, err, Component.translatable("structworkshop." + key)));
    }
}
