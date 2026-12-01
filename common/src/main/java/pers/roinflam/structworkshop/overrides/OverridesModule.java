package pers.roinflam.structworkshop.overrides;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.library.FileLayout;
import pers.roinflam.structworkshop.library.IoExecutor;
import pers.roinflam.structworkshop.library.Library;
import pers.roinflam.structworkshop.library.LibraryModule;
import pers.roinflam.structworkshop.overrides.access.StructurifyCompat;
import pers.roinflam.structworkshop.overrides.access.VanillaAccess;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.service.OverridesApi;

/**
 * 游戏内结构改动表的模块入口。开服分两段（17.5）：HIGH 读 overrides.json、发第一份快照（排在结构库之后，
 * 世界生成模块在 NORMAL 建生成快照时就能拿到倍率）；LOWEST 建基线并套用，让同一个事件里别的模组先跑完。
 */
public final class OverridesModule {
    private static final Logger LOGGER = LogUtils.getLogger();
    // S2CNativeState.reasonCode：0～4 是访问层自检的原因，5 是配置 natives.enabled 关掉了
    public static final byte REASON_DISABLED = 5;

    private static volatile @Nullable Runtime current;

    /** 一次开服的全部状态，关服时整个扔掉。 */
    public static final class Runtime {
        public final MinecraftServer server;
        public final OverridesStore store;
        public final VanillaAccess.Check check;
        private BaselineData baseline = BaselineData.EMPTY;
        private @Nullable Applier applier;
        private @Nullable LevelTables tables;
        private boolean available;
        private byte reason;

        Runtime(MinecraftServer server, OverridesStore store, VanillaAccess.Check check) {
            this.server = server;
            this.store = store;
            this.check = check;
        }

        public BaselineData baseline() {
            return baseline;
        }

        public @Nullable Applier applier() {
            return applier;
        }

        public @Nullable LevelTables tables() {
            return tables;
        }

        public boolean available() {
            return available;
        }

        /** 定位结果要重启后才准（运行中补表、清缓存那几项找不到）。 */
        public boolean partial() {
            return available && check.partial();
        }

        public byte reason() {
            return reason;
        }
    }

    private OverridesModule() {
    }

    public static @Nullable Runtime runtime() {
        return current;
    }

    public static void init() {
        SwServices.addOverridesListener(OverridesModule::onSnapshot);
        SwServices.addLibraryListener(s -> {
            Runtime rt = current;
            if (rt != null) {
                rt.store.libraryChanged();
            }
        });
    }

    public static void onLevelUnload(ServerLevel level) {
        Runtime rt = current;
        if (rt != null && rt.tables != null) {
            rt.tables.onLevelUnload(level);
        }
    }

    public static void onTagsLoaded(RegistryAccess registries) {
        if (SwServer.get() != null) {
            onTagsUpdated();
        }
    }

    public static void onServerTickEnd(MinecraftServer server) {
        Runtime rt = current;
        if (rt != null && rt.applier != null && rt.available) {
            rt.applier.tick();
        }
        NativeLocate.tick(server);
    }

    public static void onAboutToStartEarly(MinecraftServer server) {
        Runtime old = current;
        if (old != null) {
            old.store.stopped();
        }
        Library lib = LibraryModule.current();
        FileLayout layout = lib != null ? lib.layout()
                : new FileLayout(Platform.get().configDir().resolve(SwIds.MODID), (Path) null);
        OverridesStore store = new OverridesStore(layout.overrides(), layout.overridesBroken(), layout.overridesBackup(),
                IoExecutor.create());
        VanillaAccess.Check check = VanillaAccess.get().selfCheck();
        Runtime rt = new Runtime(server, store, check);
        rt.available = check.available() && SwConfig.NATIVES_ENABLED.get();
        rt.reason = !check.available() ? check.reasonCode()
                : SwConfig.NATIVES_ENABLED.get() ? VanillaAccess.Check.REASON_NONE : REASON_DISABLED;
        store.setAvailable(rt.available);
        store.load();
        current = rt;
        SwServices.setOverrides(store);
        if (!SwConfig.NATIVES_ENABLED.get()) {
            LOGGER.info("structworkshop: natives.enabled is off, overrides.json is not applied");
        }
    }

    public static void onAboutToStartLate(MinecraftServer server) {
        Runtime rt = current;
        if (rt == null) {
            return;
        }
        VanillaAccess va = VanillaAccess.get();
        try {
            rt.baseline = Baseline.build(server.registryAccess(), va);
        } catch (RuntimeException ex) {
            LOGGER.error("structworkshop: cannot record the defaults of native structures, overrides disabled", ex);
            rt.available = false;
            rt.store.setAvailable(false);
            return;
        }
        rt.store.setBaseline(rt.baseline);
        if (!rt.available) {
            return;
        }
        Applier applier = new Applier(server.registryAccess(), va, rt.baseline);
        LevelTables tables = new LevelTables(va, rt.check,
                server.registryAccess().registryOrThrow(Registries.STRUCTURE_SET));
        tables.setServer(server);
        applier.setTables(tables);
        applier.setReconcile(SwConfig.NATIVES_RECONCILE.get());
        rt.store.setRestartPolicy(applier::restart);
        rt.tables = tables;
        try {
            applier.applyAtStart(rt.store.snapshot());
        } catch (RuntimeException ex) {
            LOGGER.error("structworkshop: applying overrides.json failed", ex);
        }
        rt.applier = applier;
    }

    public static void onStarted(MinecraftServer server) {
        Runtime rt = current;
        if (rt != null && rt.applier != null && rt.available) {
            rt.applier.reconcile();
        }
        if (rt != null) {
            NativeNet.prime(rt);
        }
    }

    public static void onStopped(MinecraftServer server) {
        Runtime rt = current;
        current = null;
        NativeLocate.stop();
        NativeNet.forget();
        SwServices.setOverrides(OverridesApi.NOOP);
        if (rt != null) {
            rt.store.stopped();
            if (rt.applier != null) {
                rt.applier.clear();
            }
            if (rt.tables != null) {
                rt.tables.clear();
            }
        }
    }

    public static void onLevelLoad(ServerLevel level) {
        Runtime rt = current;
        if (rt == null || rt.tables == null || rt.applier == null || !rt.available) {
            return;
        }
        StructurifyCompat.resync();
        try {
            rt.tables.onLevelLoad(level, rt.store.snapshot());
        } catch (RuntimeException ex) {
            LOGGER.error("structworkshop: cannot adjust structure tables of {}", level.dimension().location(), ex);
        }
        if (rt.tables.unkeyedDetected()) {
            LOGGER.error("structworkshop: the overworld structure sets have no registry keys (a hybrid server "
                    + "replaced them), native structure overrides are disabled");
            downgrade(rt, VanillaAccess.Check.REASON_UNKEYED_HOLDERS);
            NativeNet.pushChanges(rt);
            return;
        }
        rt.applier.scheduleReconcile();
    }

    // 开服时已经写进去的改动退回基线，之后不再套用
    private static void downgrade(Runtime rt, byte reason) {
        Applier a = rt.applier;
        rt.available = false;
        rt.reason = reason;
        rt.store.setAvailable(false);
        if (a != null) {
            try {
                a.applyRuntime(OverridesSnapshot.EMPTY);
            } catch (RuntimeException ex) {
                LOGGER.error("structworkshop: cannot revert native structure overrides", ex);
            }
        }
    }

    private static void onTagsUpdated() {
        Runtime rt = current;
        if (rt != null && rt.applier != null && rt.available) {
            rt.applier.applyRuntime(rt.store.snapshot());
        }
    }

    private static void onSnapshot(OverridesSnapshot snap) {
        Runtime rt = current;
        if (rt == null) {
            return;
        }
        if (rt.applier != null && rt.available) {
            rt.applier.applyRuntime(snap);
        }
        // 开服过程中（ServerStarted 之前）的快照不推，那时还没人订阅
        NativeNet.pushChanges(rt);
    }

    /** /sw reload：手改 overrides.json 后重读并重新套用。文件读不出来时返回原因，生效中的改动不动。 */
    public static @Nullable String reload() {
        Runtime rt = current;
        return rt == null ? null : rt.store.reload();
    }
}
