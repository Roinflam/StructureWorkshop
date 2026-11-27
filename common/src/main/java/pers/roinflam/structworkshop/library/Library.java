package pers.roinflam.structworkshop.library;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.service.CancelToken;

/**
 * 一个服务器生命周期里结构库的全部运行时状态：存储、模板、修改记录、回收站、选区、抓取、保存、导入导出、
 * 订阅推送、传输、长任务。开服时建一个（{@link LibraryModule}），关服丢掉；测试里用临时目录另建一个，
 * 和正在跑的服务器互不影响。
 *
 * <p>global 为真时每次换快照都经 {@link SwServices#fireLibraryChanged} 通知世界生成；测试实例不通知，
 * 免得把测试用的结构塞进真正的生成快照。
 */
public final class Library {
    private static final Logger LOGGER = LogUtils.getLogger();

    final @Nullable MinecraftServer server;
    final FileLayout layout;
    final IoExecutor io;
    final Executor main;
    final Outbox out;
    final boolean global;
    final TemplateStore templates;
    final LibraryStore store;
    final CategoryTable categories = new CategoryTable();
    final CategoryService categoryService;
    private boolean categoryReloadKept;
    final ImportRules importRules;
    private boolean importRulesReloadKept;
    final EditService edits;
    final TrashService trash;
    final EntryOps ops;
    final SelectionManager selections;
    final RegionCapturer capturer;
    final SaveService saves;
    final ImportExport importExport;
    final Subscriptions subs;
    final Transfers transfers;
    /** 进行中的定位 / 估算：玩家 → (reqId → 取消标记)。 */
    final Map<UUID, Map<Integer, CancelToken>> tasks = new ConcurrentHashMap<>();
    /**
     * 每人正在跑的缺失方块探测或应用（玩家 → reqId），同时只许一个（设计 15.9 的 3-1）。任务走完一定会移除；
     * 登出、失去权限时 {@link #cancelTasks} 让它跳过还没轮到的部分、尽快走完。放在库上而不是网络处理器上：
     * 关服时没走完的任务跟着这个库一起扔掉，下次开服不会残留。
     */
    final Map<UUID, Integer> remapJobs = new ConcurrentHashMap<>();
    /** 命令（/sw locate、/sw estimate）发起的定位 / 估算：没有 reqId，只记取消标记。 */
    private final Set<CancelToken> commandTasks = ConcurrentHashMap.newKeySet();
    /** 命令里要确认的操作（删除、重新选址）：「谁|做什么」→ 第一次执行的时间。 */
    final Map<String, Long> confirms = new java.util.HashMap<>();
    private int ticks;
    /** 按 UUID 找在线玩家、列出在线玩家；默认查服务器的玩家列表，测试里换成自己的。 */
    private Function<UUID, ServerPlayer> playerLookup;
    private Supplier<Collection<ServerPlayer>> online;
    private @Nullable FolderWatcher watcher;

    public Library(@Nullable MinecraftServer server, FileLayout layout, IoExecutor io, Executor main, Outbox out,
                   ServerValidationContext.ContextFactory validation, boolean global) {
        this.server = server;
        this.layout = layout;
        this.io = io;
        this.main = main;
        this.out = out;
        this.global = global;
        this.templates = new TemplateStore(layout, io, () -> SwConfig.WORLDGEN_TEMPLATE_CACHE_MB.get() * 1024L * 1024L);
        this.subs = new Subscriptions(this);
        this.store = new LibraryStore(layout, io, main, templates, validation, this::onPublish);
        this.edits = new EditService(store);
        this.trash = new TrashService(store, SwConfig.STORAGE_TRASH_KEEP_DAYS::get, SwConfig.STORAGE_HISTORY_KEEP::get);
        this.ops = new EntryOps(store, edits, trash);
        store.attachCategories(categories);
        this.categoryService = new CategoryService(store, categories, ops);
        this.selections = new SelectionManager(out);
        this.capturer = new RegionCapturer(io::execute, main);
        this.saves = new SaveService(this);
        this.importRules = new ImportRules(layout.importRules(), io, main);
        this.importExport = new ImportExport(this);
        this.transfers = new Transfers(this);
        this.playerLookup = id -> server == null ? null : server.getPlayerList().getPlayer(id);
        this.online = () -> server == null ? List.of() : server.getPlayerList().getPlayers();
    }

    /** 测试用：不经过服务器的玩家列表找人。 */
    public void setPlayers(Function<UUID, ServerPlayer> lookup, Supplier<Collection<ServerPlayer>> online) {
        this.playerLookup = lookup;
        this.online = online;
    }

    @Nullable ServerPlayer player(UUID id) {
        return playerLookup.apply(id);
    }

    Collection<ServerPlayer> onlinePlayers() {
        return online.get();
    }

    /** 正式运行：config/structworkshop + &lt;存档&gt;/structworkshop，单线程 IO 执行器，回调排回服务端主线程。 */
    public static Library forServer(MinecraftServer server) {
        Path root = Platform.get().configDir().resolve(SwIds.MODID);
        Path world = server.getWorldPath(LevelResource.ROOT).resolve(SwIds.MODID);
        return new Library(server, new FileLayout(root, world), IoExecutor.create(), server::execute, Outbox.NETWORK,
                ServerValidationContext.forServer(server), true);
    }

    private void onPublish(LibraryStore.Published p) {
        if (global && p.structures()) {
            SwServices.fireLibraryChanged(p.snapshot());
        }
        subs.broadcast(p);
        if (p.categories()) {
            categories.sent(SwConfig.LIBRARY_PRESET_CATEGORIES.get(), io, main, layout.categories());
        }
    }

    /** 读分类表文件（开服时当场读完）。 */
    private void loadCategories() {
        java.nio.file.Path file = layout.categories();
        CategoryTable.Loaded l = io.isDirect() ? CategoryTable.read(file) : io.supply(() -> CategoryTable.read(file)).join();
        categories.load(l);
    }

    /**
     * 重读分类表（{@code /sw reload}）：排在 IO 线程上，之前排队的写入先落盘再读；读完回主线程换上，
     * 下一次发布时对账、推送。读的这段时间里表被改过就不换（那次改动排在读之后写进了文件）。
     */
    public void reloadCategories() {
        int mods = categories.mods();
        java.nio.file.Path file = layout.categories();
        io.execute(() -> {
            CategoryTable.Loaded l = CategoryTable.read(file);
            main.execute(() -> categoryReloadKept = !categories.reloaded(l, mods));
        });
    }

    /**
     * 上一次 {@code /sw reload} 读分类表时，表在读的那段时间里被别人改过，手改的文件没有换上（内存里的表照常写回文件）。
     * 结构重读的回调排在分类表之后回主线程，所以在 {@link #reloadAll} 的 done 里读到的就是这一次的结果。
     */
    public boolean categoryReloadKept() {
        return categoryReloadKept;
    }

    /** 读记住的缺失方块规则（开服时当场读完）。 */
    private void loadImportRules() {
        Path file = layout.importRules();
        importRules.load(io.isDirect() ? ImportRules.read(file) : io.supply(() -> ImportRules.read(file)).join());
    }

    /** 重读记住的缺失方块规则（{@code /sw reload}），做法同 {@link #reloadCategories}。 */
    public void reloadImportRules() {
        int mods = importRules.mods();
        Path file = layout.importRules();
        io.execute(() -> {
            ImportRules.Loaded l = ImportRules.read(file);
            main.execute(() -> importRulesReloadKept = !importRules.reloaded(l, mods));
        });
    }

    /** 上一次 {@code /sw reload} 读 import-rules.json 时，表在读的那段时间里被改过，手改的文件没有换上。 */
    public boolean importRulesReloadKept() {
        return importRulesReloadKept;
    }

    /**
     * {@code /sw reload}：先重读分类表和记住的缺失方块规则，再重读全部结构（都排在 IO 线程上，回主线程的顺序和提交顺序一样）。
     */
    public void reloadAll(String by, java.util.function.Consumer<LibraryStore.ReloadStats> done) {
        reloadCategories();
        reloadImportRules();
        store.reloadAll(by, done);
    }

    /** 配置热改后：自带分类开关变了就重发分类表。 */
    public void configReloaded() {
        categories.presetsMaybeChanged(SwConfig.LIBRARY_PRESET_CATEGORIES.get());
        store.publish();
        SwServices.worldgen().configReloaded();
    }

    /** 开服：清理回收站和 history、写 README、读世界缓存索引、第一次加载并发出快照。 */
    public LibraryStore.ReloadStats start() {
        if (io.isDirect()) {
            trash.cleanup();
        } else {
            io.supply(() -> {
                trash.cleanup();
                return null;
            }).join();
        }
        ReadmeWriter.write(layout, io);
        templates.loadIndex();
        loadCategories();
        loadImportRules();
        LibraryStore.ReloadStats stats = store.loadInitial();
        LOGGER.info("structworkshop: library loaded, {} structures ({} with problems)", stats.total(),
                stats.problems());
        if (global && SwConfig.STORAGE_WATCH_FOLDER.get()) {
            watcher = FolderWatcher.start(layout.structures());
        }
        return stats;
    }

    /** 服务端每 tick 末尾。 */
    public void tick() {
        ticks++;
        capturer.tick();
        transfers.tick();
        subs.tick(ticks);
        if (watcher != null) {
            watcher.tick(store);
        }
        if (ticks % 200 == 0) {
            templates.flushIndex();
        }
    }

    /** 关服前：取消抓取和传输（撤票），把索引写掉。 */
    public void stopping() {
        if (watcher != null) {
            watcher.close();
            watcher = null;
        }
        capturer.cancelAll();
        transfers.clear();
        cancelAllTasks();
        templates.flushIndex();
    }

    /** 关服后：等 IO 写完、清空内存。tick 里崩了时不会先走 {@link #stopping}，所以长任务在这里也取消一遍。 */
    public void stopped() {
        cancelAllTasks();
        io.shutdown();
        store.clear();
        categories.clear();
        importRules.clear();
        edits.clear();
        selections.clearAll();
        subs.clear();
        templates.clearMemory();
    }

    /** 玩家退出：选区、订阅、传输、上传、长任务、进行中的抓取全部清掉。 */
    public void logout(ServerPlayer player) {
        UUID id = player.getUUID();
        selections.forget(id);
        subs.forget(id);
        transfers.forget(id);
        capturer.cancel(id);
        cancelTasks(id);
    }

    private void cancelAllTasks() {
        for (Map<Integer, CancelToken> m : tasks.values()) {
            m.values().forEach(CancelToken::cancel);
        }
        tasks.clear();
        commandTasks.forEach(CancelToken::cancel);
        commandTasks.clear();
    }

    /** 命令发起的定位 / 估算记一笔，关服时一起取消；返回给这次用的取消标记。 */
    CancelToken trackCommand() {
        CancelToken t = new CancelToken();
        commandTasks.add(t);
        return t;
    }

    void untrackCommand(CancelToken t) {
        commandTasks.remove(t);
    }

    void cancelTasks(UUID player) {
        Map<Integer, CancelToken> m = tasks.remove(player);
        if (m != null) {
            m.values().forEach(CancelToken::cancel);
        }
    }

    public @Nullable MinecraftServer server() {
        return server;
    }

    public FileLayout layout() {
        return layout;
    }

    /**
     * 删除时选了「撤销本世界中还没放完的」的模板，sid 的 piece 还放不放。标记按模板哈希记；库里现在有这个 ID、
     * 用的还是这份模板（从回收站恢复了、重新保存或导入回来了，或者删掉的只是同模板的复制品），它的 piece 照常放。
     */
    public boolean isRevoked(String hash, String sid) {
        if (!templates.isRevoked(hash)) {
            return false;
        }
        StructureEntry live = store.snapshot().all().get(sid);
        return live == null || !hash.equals(live.template().hash());
    }

    public LibraryStore store() {
        return store;
    }

    public CategoryTable categories() {
        return categories;
    }

    public CategoryService categoryService() {
        return categoryService;
    }

    public ImportRules importRules() {
        return importRules;
    }

    public TemplateStore templates() {
        return templates;
    }

    public EditService edits() {
        return edits;
    }

    public TrashService trash() {
        return trash;
    }

    public EntryOps ops() {
        return ops;
    }

    public SelectionManager selections() {
        return selections;
    }

    public RegionCapturer capturer() {
        return capturer;
    }

    public SaveService saves() {
        return saves;
    }

    /** 这个人有没有正在跑的缺失方块探测或应用（测试核对任务结束后放开了用）。 */
    public boolean remapRunning(UUID player) {
        return remapJobs.containsKey(player);
    }

    public ImportExport importExport() {
        return importExport;
    }

    public Subscriptions subs() {
        return subs;
    }

    public Transfers transfers() {
        return transfers;
    }

    public Outbox out() {
        return out;
    }

    public IoExecutor io() {
        return io;
    }

    public Executor main() {
        return main;
    }
}
