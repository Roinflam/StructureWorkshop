package pers.roinflam.structworkshop.core;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.overrides.OverridesSnapshot;
import pers.roinflam.structworkshop.service.LibraryService;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.service.OverridesApi;
import pers.roinflam.structworkshop.service.ServerNetHandler;
import pers.roinflam.structworkshop.service.TerrainFitApi;
import pers.roinflam.structworkshop.service.WorldgenService;

// 字段用 volatile：世界生成线程会读，模块在主线程 set
public final class SwServices {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile LibraryService library = LibraryService.NOOP;
    private static volatile WorldgenService worldgen = WorldgenService.NOOP;
    private static volatile ServerNetHandler serverNet = ServerNetHandler.NOOP;
    private static volatile OverridesApi overrides = OverridesApi.NOOP;
    private static volatile TerrainFitApi terrainFit = TerrainFitApi.NOOP;
    private static final List<Consumer<LibrarySnapshot>> LIBRARY_LISTENERS = new CopyOnWriteArrayList<>();
    // 监听表放这里而不是实现里：有的模块会在改动表的实现装上之前登记
    private static final List<Consumer<OverridesSnapshot>> OVERRIDES_LISTENERS = new CopyOnWriteArrayList<>();

    private SwServices() {
    }

    public static LibraryService library() {
        return library;
    }

    public static void setLibrary(LibraryService s) {
        library = s;
    }

    public static WorldgenService worldgen() {
        return worldgen;
    }

    public static void setWorldgen(WorldgenService s) {
        worldgen = s;
    }

    public static ServerNetHandler serverNet() {
        return serverNet;
    }

    public static void setServerNet(ServerNetHandler s) {
        serverNet = s;
    }

    public static OverridesApi overrides() {
        return overrides;
    }

    public static void setOverrides(OverridesApi s) {
        overrides = s;
    }

    public static TerrainFitApi terrainFit() {
        return terrainFit;
    }

    public static void setTerrainFit(TerrainFitApi s) {
        terrainFit = s;
    }

    // 和具体的 LibraryService 实现无关，测试换成替身时监听照样在
    public static void addLibraryListener(Consumer<LibrarySnapshot> listener) {
        LIBRARY_LISTENERS.add(listener);
    }

    // 一个监听抛异常只记日志，不影响别的监听，也不会顺着开服事件把服务器带崩
    public static void fireLibraryChanged(LibrarySnapshot snapshot) {
        for (Consumer<LibrarySnapshot> l : LIBRARY_LISTENERS) {
            try {
                l.accept(snapshot);
            } catch (RuntimeException e) {
                LOGGER.error("library listener failed on snapshot {}", snapshot.version(), e);
            }
        }
    }

    public static void addOverridesListener(Consumer<OverridesSnapshot> listener) {
        OVERRIDES_LISTENERS.add(listener);
    }

    public static void fireOverridesChanged(OverridesSnapshot snapshot) {
        for (Consumer<OverridesSnapshot> l : OVERRIDES_LISTENERS) {
            try {
                l.accept(snapshot);
            } catch (RuntimeException e) {
                LOGGER.error("overrides listener failed on revision {}", snapshot.revision(), e);
            }
        }
    }
}
