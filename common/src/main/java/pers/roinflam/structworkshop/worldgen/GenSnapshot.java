package pers.roinflam.structworkshop.worldgen;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

// 只在服务端主线程上整体重建，static volatile 整体替换；生成线程只读。
// version 全局递增，0 表示还没建（空快照），各处线程内缓存都带 version 当键；scale / own 是建它时的全局倍率和 spacing.own，改动表换了这两样就要重建
public record GenSnapshot(long version, Map<ResourceKey<Level>, DimIndex> dims, Map<String, GenEntry> byId,
                          List<String> warnings, float scale, boolean own) {
    public static final GenSnapshot EMPTY = new GenSnapshot(0L, Map.of(), Map.of(), List.of(), 1f, true);

    private static final AtomicLong VERSIONS = new AtomicLong();
    private static volatile GenSnapshot current = EMPTY;

    public record DimIndex(DimInfo info, GenEntry[] grid, GenEntry[] fixedOrRings) {
        public boolean isEmpty() {
            return grid.length == 0 && fixedOrRings.length == 0;
        }
    }

    public static GenSnapshot current() {
        return current;
    }

    /** 只在服务端主线程上调。 */
    public static void set(GenSnapshot snapshot) {
        current = snapshot;
    }

    public static long nextVersion() {
        return VERSIONS.incrementAndGet();
    }

    public boolean ready() {
        return version != 0L;
    }

    public DimIndex dim(ResourceKey<Level> dim) {
        return dims.get(dim);
    }

    // 定位 / 估算用草稿时用；新版本号
    public GenSnapshot with(ResourceKey<Level> dim, DimIndex index, GenEntry entry) {
        Map<ResourceKey<Level>, DimIndex> d = new HashMap<>(dims);
        d.put(dim, index);
        Map<String, GenEntry> b = new HashMap<>(byId);
        b.put(entry.id, entry);
        return new GenSnapshot(nextVersion(), Map.copyOf(d), Map.copyOf(b), warnings, scale, own);
    }
}
