package pers.roinflam.structworkshop.client.preview;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.ClientRequests;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.data.TemplatePurpose;
import pers.roinflam.structworkshop.data.ToastKind;
import pers.roinflam.structworkshop.data.TransferKind;
import pers.roinflam.structworkshop.net.c2s.C2STemplateRequest;
import pers.roinflam.structworkshop.net.s2c.S2CRequestFailed;
import pers.roinflam.structworkshop.net.s2c.S2CTransferAbort;
import pers.roinflam.structworkshop.net.s2c.S2CTransferBegin;
import pers.roinflam.structworkshop.net.s2c.S2CTransferPart;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.service.TemplateClient;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

/**
 * 客户端模板缓存（设计 10.6「数据」、6.6 联机导出）：内存 LRU（按字节，preview.cacheMB）→ 磁盘
 * &lt;游戏目录&gt;/structworkshop/cache（preview.diskCacheMB）→ 向服务端发 C2STemplateRequest。
 * 同时是 {@link TemplateClient}：接收服务端分片发来的模板、只发外框的 OUTLINE_ONLY 和联机导出的文件。
 *
 * <p>网络包的 handle 在客户端主线程调进来；解析和磁盘读写放到后台 / IO 线程，结果再交回主线程，
 * 所以 future 的回调都在主线程上跑。本类不引用 net.minecraft.client.*（主线程执行器由 PreviewModule 设进来），
 * GameTest 服上也能直接测接收流程。
 */
public final class ClientTemplateCache implements TemplateClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ClientTemplateCache INSTANCE = new ClientTemplateCache();

    /** 服务端说这个结构太大、只发了外框时，request 返回的 future 以它结束；尺寸见 {@link #outlineSize}。 */
    public static final class OutlineOnlyException extends RuntimeException {
        public OutlineOnlyException(String hash) {
            super("template " + hash + " is too large to preview, outline only", null, false, false);
        }
    }

    /** 请求失败（服务端拒绝、传输中止、文件坏了）；message 是给玩家看的原因。 */
    public static final class TemplateUnavailableException extends RuntimeException {
        private final Component reason;

        public TemplateUnavailableException(Component reason) {
            super(reason.getString(), null, false, false);
            this.reason = reason;
        }

        public Component reason() {
            return reason;
        }
    }

    private record Incoming(TransferKind kind, String hash, @Nullable String requestedHash, String fileName,
                            TransferBuffer buffer) {
    }

    private final LinkedHashMap<String, SwTemplate> memory = new LinkedHashMap<>(16, 0.75f, true);
    private long memoryBytes;
    private final Map<String, CompletableFuture<SwTemplate>> pending = new HashMap<>();
    /** 发出去的 C2STemplateRequest：reqId → 请求的哈希。 */
    private final Map<Integer, String> requests = new HashMap<>();
    private final Map<Integer, Incoming> transfers = new HashMap<>();
    private final Map<String, Float> progress = new HashMap<>();
    private final Map<String, Vec3i> outlines = new HashMap<>();

    private volatile Executor mainThread = Runnable::run;
    private volatile Executor background = Util.backgroundExecutor();
    private volatile Executor io = Util.ioPool();
    @Nullable
    private volatile Path rootOverride;
    @Nullable
    private volatile Consumer<Path> exportListener;
    /** 测试用：不往服务端发请求，磁盘里没有就直接失败。 */
    private volatile boolean offline;

    private ClientTemplateCache() {
    }

    public static ClientTemplateCache get() {
        return INSTANCE;
    }

    // ---- 公开查询 ----

    /**
     * 要一份模板：内存有就立即完成；否则查磁盘，再没有就向服务端请求。同一个哈希的并发请求合并成一个。
     * 太大只发外框的以 {@link OutlineOnlyException} 结束，其余失败以 {@link TemplateUnavailableException} 结束。
     * 回调在客户端主线程。
     */
    public CompletableFuture<SwTemplate> request(String entryId, String hash) {
        CompletableFuture<SwTemplate> f;
        synchronized (this) {
            SwTemplate hit = memory.get(hash);
            if (hit != null) {
                return CompletableFuture.completedFuture(hit);
            }
            if (outlines.containsKey(hash)) {
                return CompletableFuture.failedFuture(new OutlineOnlyException(hash));
            }
            CompletableFuture<SwTemplate> existing = pending.get(hash);
            if (existing != null) {
                return existing;
            }
            f = new CompletableFuture<>();
            pending.put(hash, f);
            progress.put(hash, 0f);
        }
        TemplateDiskCache disk = disk();
        CompletableFuture.supplyAsync(() -> {
            byte[] bytes = disk.read(hash);
            if (bytes == null) {
                return null;
            }
            try {
                SwTemplate t = SwTemplateIO.read(bytes);
                if (!t.hash().equals(hash)) {
                    LOGGER.warn("cached template {} has hash {}, dropping it", hash, t.hash());
                    disk.delete(hash);
                    return null;
                }
                return t;
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("cached template {} is unreadable, dropping it", hash, e);
                disk.delete(hash);
                return null;
            }
        }, io).whenCompleteAsync((t, err) -> {
            if (t != null) {
                loaded(t, hash, null);
            } else {
                sendRequest(entryId, hash);
            }
        }, mainThread);
        return f;
    }

    /**
     * 游戏内结构的预览（{@link PreviewSource#ofNative}）：不查磁盘（服务端现算，键不是内容哈希），
     * 收到的模板按实际哈希进内存和磁盘缓存，另按键记一份，同一个键再要直接命中。失败和只发外框同 {@link #request}。
     */
    public CompletableFuture<SwTemplate> requestNative(PreviewSource src) {
        String key = src.hash() == null ? "" : src.hash();
        CompletableFuture<SwTemplate> f;
        synchronized (this) {
            SwTemplate hit = memory.get(key);
            if (hit != null) {
                return CompletableFuture.completedFuture(hit);
            }
            if (outlines.containsKey(key)) {
                return CompletableFuture.failedFuture(new OutlineOnlyException(key));
            }
            CompletableFuture<SwTemplate> existing = pending.get(key);
            if (existing != null) {
                return existing;
            }
            f = new CompletableFuture<>();
            pending.put(key, f);
            progress.put(key, 0f);
        }
        net.minecraft.resources.ResourceLocation structure = net.minecraft.resources.ResourceLocation.tryParse(
                src.entryId() == null ? "" : src.entryId());
        if (structure == null || offline) {
            failLater(key, new TemplateUnavailableException(
                    Component.translatable("structworkshop.preview.error.offline"))).run();
            return f;
        }
        net.minecraft.resources.ResourceLocation template = src.nativeTemplate();
        int variant = src.nativeVariant();
        try {
            int reqId = ClientRequests.send(id -> new pers.roinflam.structworkshop.net.c2s.C2SNativePreview(id,
                    structure, template, variant), reply -> {
                        if (reply instanceof S2CRequestFailed fail) {
                            synchronized (this) {
                                requests.values().remove(key);
                            }
                            failLater(key, new TemplateUnavailableException(fail.message())).run();
                        }
                    });
            synchronized (this) {
                requests.put(reqId, key);
            }
        } catch (RuntimeException e) {
            LOGGER.debug("native preview request for {} not sent", key, e);
            failLater(key, new TemplateUnavailableException(
                    Component.translatable("structworkshop.preview.error.offline"))).run();
        }
        return f;
    }

    /** 内存里已有就返回，没有返回 null；不触发请求。 */
    @Nullable
    public synchronized SwTemplate getNow(String hash) {
        return memory.get(hash);
    }

    /** 这份模板的接收进度 0..1（磁盘读取算 0，传输按字节）；已在内存里为 1。 */
    public synchronized float progress(String hash) {
        if (memory.containsKey(hash)) {
            return 1f;
        }
        Float p = progress.get(hash);
        return p == null ? 0f : p;
    }

    /** 太大、服务端只发了外框时为真。 */
    public synchronized boolean outlineOnly(String hash) {
        return outlines.containsKey(hash);
    }

    /** 只发外框时的尺寸。 */
    @Nullable
    public synchronized Vec3i outlineSize(String hash) {
        return outlines.get(hash);
    }

    /** 这个哈希是不是正在取（读盘或传输中）。 */
    public synchronized boolean loading(String hash) {
        return pending.containsKey(hash);
    }

    /** 清空内存缓存和外框记录（磁盘缓存不动）。 */
    public void clear() {
        synchronized (this) {
            memory.clear();
            memoryBytes = 0;
            outlines.clear();
        }
    }

    // ---- TemplateClient ----

    @Override
    public void onBegin(S2CTransferBegin m) {
        List<Runnable> after = new ArrayList<>();
        synchronized (this) {
            String requested = requests.remove(m.reqId());
            if (m.kind() != TransferKind.EXPORT_FILE && requested != null) {
                // 传输开始了：后面的分片、中止都不带 reqId，这个请求的回调用不着了
                ClientRequests.cancel(m.reqId());
            }
            switch (m.kind()) {
                case OUTLINE_ONLY -> {
                    Vec3i size = new Vec3i(m.sizeX(), m.sizeY(), m.sizeZ());
                    outlines.put(m.hash(), size);
                    if (requested != null) {
                        outlines.put(requested, size);
                    }
                    after.add(failLater(m.hash(), new OutlineOnlyException(m.hash())));
                    if (requested != null && !requested.equals(m.hash())) {
                        after.add(failLater(requested, new OutlineOnlyException(requested)));
                    }
                }
                case TEMPLATE, EXPORT_FILE -> {
                    TransferBuffer buf;
                    try {
                        buf = new TransferBuffer(m.totalBytes(), m.parts());
                    } catch (IllegalStateException e) {
                        LOGGER.warn("rejected transfer {}: {}", m.transferId(), e.getMessage());
                        if (m.kind() == TransferKind.TEMPLATE) {
                            Component why = Component.translatable("structworkshop.preview.error.transfer");
                            after.add(failLater(m.hash(), new TemplateUnavailableException(why)));
                            if (requested != null) {
                                after.add(failLater(requested, new TemplateUnavailableException(why)));
                            }
                        } else {
                            after.add(() -> exportFailed(m.fileName()));
                        }
                        break;
                    }
                    Incoming in = new Incoming(m.kind(), m.hash(), requested, m.fileName(), buf);
                    transfers.put(m.transferId(), in);
                    if (m.kind() == TransferKind.TEMPLATE) {
                        progress.put(m.hash(), 0f);
                        if (requested != null) {
                            progress.put(requested, 0f);
                        }
                    }
                    if (buf.complete()) {
                        transfers.remove(m.transferId());
                        after.add(() -> finish(in));
                    }
                }
            }
        }
        after.forEach(Runnable::run);
    }

    @Override
    public void onPart(S2CTransferPart m) {
        Incoming done = null;
        Incoming broken = null;
        synchronized (this) {
            Incoming in = transfers.get(m.transferId());
            if (in == null) {
                return;
            }
            try {
                if (in.buffer().accept(m.index(), m.data())) {
                    transfers.remove(m.transferId());
                    done = in;
                }
                if (in.kind() == TransferKind.TEMPLATE) {
                    float p = in.buffer().progress();
                    progress.put(in.hash(), p);
                    if (in.requestedHash() != null) {
                        progress.put(in.requestedHash(), p);
                    }
                }
            } catch (IllegalStateException e) {
                LOGGER.warn("transfer {} broken: {}", m.transferId(), e.getMessage());
                transfers.remove(m.transferId());
                broken = in;
            }
        }
        if (done != null) {
            finish(done);
        } else if (broken != null) {
            failed(broken, Component.translatable("structworkshop.preview.error.transfer"));
        }
    }

    @Override
    public void onAbort(S2CTransferAbort m) {
        Incoming in;
        synchronized (this) {
            in = transfers.remove(m.transferId());
        }
        if (in != null) {
            failed(in, m.reason());
        }
    }

    // ---- 内部 ----

    private void sendRequest(String entryId, String hash) {
        if (offline) {
            failLater(hash, new TemplateUnavailableException(
                    Component.translatable("structworkshop.preview.error.offline"))).run();
            return;
        }
        try {
            int reqId = ClientRequests.send(id -> new C2STemplateRequest(id, entryId, hash, TemplatePurpose.PREVIEW),
                    reply -> {
                        if (reply instanceof S2CRequestFailed f) {
                            synchronized (this) {
                                requests.values().remove(hash);
                            }
                            failLater(hash, new TemplateUnavailableException(f.message())).run();
                        }
                    });
            synchronized (this) {
                requests.put(reqId, hash);
            }
        } catch (RuntimeException e) {
            // 没连着服务器（主菜单里打开了开发屏之类），发不出去
            LOGGER.debug("template request for {} not sent", hash, e);
            failLater(hash, new TemplateUnavailableException(
                    Component.translatable("structworkshop.preview.error.offline"))).run();
        }
    }

    private void finish(Incoming in) {
        if (in.kind() == TransferKind.EXPORT_FILE) {
            saveExport(in);
            return;
        }
        byte[] bytes = in.buffer().bytes();
        CompletableFuture.supplyAsync(() -> {
            try {
                return SwTemplateIO.read(bytes);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }, background).whenCompleteAsync((t, err) -> {
            if (err != null || t == null) {
                LOGGER.warn("received template {} is unreadable", in.hash(), err);
                failed(in, Component.translatable("structworkshop.preview.error.corrupt"));
                return;
            }
            if (!in.hash().isEmpty() && !t.hash().equals(in.hash())) {
                LOGGER.warn("received template announced as {} hashes to {}", in.hash(), t.hash());
            }
            loaded(t, in.hash(), in.requestedHash());
            long limit = diskLimitBytes();
            TemplateDiskCache disk = disk();
            io.execute(() -> disk.write(t.hash(), bytes, limit));
        }, mainThread);
    }

    /** 拿到模板：进内存缓存，完成等着它的所有 future（按实际哈希、通告的哈希、请求的哈希）。 */
    private void loaded(SwTemplate t, String announced, @Nullable String requested) {
        List<CompletableFuture<SwTemplate>> done = new ArrayList<>();
        synchronized (this) {
            putMemory(t);
            for (String h : new String[] {t.hash(), announced, requested}) {
                if (h == null) {
                    continue;
                }
                progress.remove(h);
                CompletableFuture<SwTemplate> f = pending.remove(h);
                if (f != null) {
                    done.add(f);
                }
                if (!h.equals(t.hash())) {
                    // 请求时用的旧哈希也能直接命中（服务端那边模板已经换了）
                    memory.putIfAbsent(h, t);
                }
            }
        }
        for (CompletableFuture<SwTemplate> f : done) {
            f.complete(t);
        }
    }

    private void putMemory(SwTemplate t) {
        SwTemplate old = memory.put(t.hash(), t);
        if (old == null) {
            memoryBytes += t.estimatedBytes();
        }
        long limit = memoryLimitBytes();
        Iterator<Map.Entry<String, SwTemplate>> it = memory.entrySet().iterator();
        while (memoryBytes > limit && memory.size() > 1 && it.hasNext()) {
            Map.Entry<String, SwTemplate> e = it.next();
            if (e.getValue() == t) {
                continue;
            }
            it.remove();
            if (e.getKey().equals(e.getValue().hash())) {
                memoryBytes -= e.getValue().estimatedBytes();
            }
        }
    }

    private void failed(Incoming in, Component reason) {
        if (in.kind() == TransferKind.EXPORT_FILE) {
            exportFailed(in.fileName());
            return;
        }
        failLater(in.hash(), new TemplateUnavailableException(reason)).run();
        if (in.requestedHash() != null) {
            failLater(in.requestedHash(), new TemplateUnavailableException(reason)).run();
        }
    }

    private Runnable failLater(String hash, RuntimeException why) {
        CompletableFuture<SwTemplate> f;
        synchronized (this) {
            f = pending.remove(hash);
            progress.remove(hash);
        }
        return () -> {
            if (f != null) {
                f.completeExceptionally(why);
            }
        };
    }

    // ---- 联机导出 ----

    private void saveExport(Incoming in) {
        String name = safeExportName(in.fileName());
        if (name == null) {
            LOGGER.warn("refused to save export with file name {}", in.fileName());
            exportFailed(in.fileName());
            return;
        }
        byte[] bytes = in.buffer().bytes();
        Path dir = root().resolve("export");
        io.execute(() -> {
            Path target = dir.resolve(name);
            try {
                Files.createDirectories(dir);
                Path tmp = dir.resolve(name + ".part");
                Files.write(tmp, bytes);
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                LOGGER.warn("could not save exported file {}", target, e);
                mainThread.execute(() -> exportFailed(name));
                return;
            }
            mainThread.execute(() -> {
                SwClientServices.toasts().show(ToastKind.OK,
                        Component.translatable("structworkshop.preview.export.saved", "structworkshop/export/" + name),
                        true);
                Consumer<Path> l = exportListener;
                if (l != null) {
                    l.accept(target);
                }
            });
        });
    }

    private void exportFailed(String fileName) {
        SwClientServices.toasts().show(ToastKind.ERROR,
                Component.translatable("structworkshop.preview.export.failed", fileName), true);
    }

    /**
     * 导出文件名只留最后一段，字母数字（含中文）、下划线、点、减号、空格以外的字符换成下划线；
     * 只收 .nbt / .schem，不许以点开头。不合格返回 null。
     */
    @Nullable
    public static String safeExportName(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw;
        int cut = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (cut >= 0) {
            s = s.substring(cut + 1);
        }
        StringBuilder sb = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            if (Character.isLetterOrDigit(cp) || cp == '_' || cp == '.' || cp == '-' || cp == ' ') {
                sb.appendCodePoint(cp);
            } else {
                sb.append('_');
            }
        });
        String out = sb.toString().strip();
        if (out.isEmpty() || out.startsWith(".") || out.length() > 128) {
            return null;
        }
        String lower = out.toLowerCase(java.util.Locale.ROOT);
        if (!lower.endsWith(".nbt") && !lower.endsWith(".schem")) {
            return null;
        }
        return out;
    }

    // ---- 配置与目录 ----

    private Path root() {
        Path r = rootOverride;
        return r != null ? r : Platform.get().gameDir().resolve("structworkshop");
    }

    private TemplateDiskCache disk() {
        return new TemplateDiskCache(root().resolve("cache"));
    }

    private static long memoryLimitBytes() {
        try {
            return SwClientConfig.PREVIEW_CACHE_MB.get() * 1024L * 1024L;
        } catch (RuntimeException e) {
            return 256L << 20;
        }
    }

    private static long diskLimitBytes() {
        try {
            return SwClientConfig.PREVIEW_DISK_CACHE_MB.get() * 1024L * 1024L;
        } catch (RuntimeException e) {
            return 512L << 20;
        }
    }

    // ---- 由 PreviewModule 设置 / 测试用 ----

    /** 回调交回哪个线程（客户端设成 Minecraft 主线程）。 */
    void setMainThread(Executor executor) {
        this.mainThread = executor;
    }

    /** 联机导出存好以后再做点什么（客户端用来在聊天栏放一条能点开文件夹的消息）。 */
    void setExportListener(@Nullable Consumer<Path> listener) {
        this.exportListener = listener;
    }

    /** 测试用（GameTest 在别的包里）：换缓存根目录、执行器，以及是否假装没连服务器。传 null、false 还原。 */
    public void configureForTest(@Nullable Path root, @Nullable Executor sameThread, boolean offline) {
        this.rootOverride = root;
        this.offline = offline;
        if (sameThread != null) {
            this.mainThread = sameThread;
            this.background = sameThread;
            this.io = sameThread;
        } else {
            this.mainThread = Runnable::run;
            this.background = Util.backgroundExecutor();
            this.io = Util.ioPool();
        }
    }

    /** 登出：正在收的传输作废，等着的请求全部以失败结束（内存和磁盘缓存保留，哈希是内容寻址的，换服也能用）。 */
    void onLogout() {
        List<CompletableFuture<SwTemplate>> waiting;
        synchronized (this) {
            waiting = new ArrayList<>(pending.values());
            pending.clear();
            requests.clear();
            transfers.clear();
            progress.clear();
            outlines.clear();
        }
        TemplateUnavailableException why = new TemplateUnavailableException(
                Component.translatable("structworkshop.preview.error.offline"));
        waiting.forEach(f -> f.completeExceptionally(why));
    }
}
