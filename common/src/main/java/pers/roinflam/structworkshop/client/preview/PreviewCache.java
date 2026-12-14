package pers.roinflam.structworkshop.client.preview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

// 所有烘出来的网格（包括保存框那种不进缓存的）都登记在这里，统一负责关：60 秒没被画过的关掉，没在画的最多留 3 个。
// VertexBuffer 必须在渲染线程关，所以这里的方法都只在渲染线程调；资源重载时代号 +1，正在烘焙的按代号丢弃
final class PreviewCache {
    static final long IDLE_KEEP_MS = 60_000;
    static final int IDLE_KEEP_COUNT = 3;
    static final long IN_USE_MS = 1_000;

    record Key(String hash, String quality, String biome) {
    }

    private static final Map<Key, PreviewMesh> BY_KEY = new LinkedHashMap<>();
    private static final Set<PreviewMesh> ALL = Collections.newSetFromMap(new IdentityHashMap<>());
    private static volatile int generation;

    private PreviewCache() {
    }

    static int generation() {
        return generation;
    }

    @Nullable
    static PreviewMesh get(Key key) {
        PreviewMesh m = BY_KEY.get(key);
        if (m != null && (m.closed() || m.generation != generation)) {
            BY_KEY.remove(key);
            return null;
        }
        return m;
    }

    static void put(Key key, PreviewMesh mesh) {
        PreviewMesh old = BY_KEY.put(key, mesh);
        if (old != null && old != mesh) {
            old.close();
            ALL.remove(old);
        }
        track(mesh);
    }

    static void track(PreviewMesh mesh) {
        ALL.add(mesh);
    }

    static void tick() {
        long now = System.currentTimeMillis();
        List<PreviewMesh> idle = new ArrayList<>();
        for (PreviewMesh m : new ArrayList<>(ALL)) {
            if (m.closed()) {
                ALL.remove(m);
                continue;
            }
            long age = now - m.lastUsed;
            if (age > IDLE_KEEP_MS || m.generation != generation) {
                closeMesh(m);
            } else if (age > IN_USE_MS) {
                idle.add(m);
            }
        }
        if (idle.size() > IDLE_KEEP_COUNT) {
            idle.sort((a, b) -> Long.compare(b.lastUsed, a.lastUsed));
            for (int i = IDLE_KEEP_COUNT; i < idle.size(); i++) {
                closeMesh(idle.get(i));
            }
        }
    }

    private static void closeMesh(PreviewMesh m) {
        m.close();
        ALL.remove(m);
        BY_KEY.values().removeIf(x -> x == m);
    }

    // 图集重拼后 UV 变了，所以要关掉所有网格，排队的烘焙作废
    static void invalidateAll() {
        generation++;
        PreviewMeshBuilder.cancelAll();
        closeAll();
    }

    static void closeAll() {
        for (PreviewMesh m : new ArrayList<>(ALL)) {
            m.close();
        }
        ALL.clear();
        BY_KEY.clear();
    }

    static int liveMeshes() {
        return ALL.size();
    }
}
