package pers.roinflam.structworkshop.terrainfit;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * piece 悬空多高只按噪声地形算，同一个盒子谁来问都一样，缓存只为省取样。
 * 按值做键：区块卸载重读后 piece 对象换了也能命中。
 */
public final class HoverCache {
    record Key(ResourceKey<Level> dim, BoundingBox box, int groundTop) {
    }

    record LandKey(ResourceKey<Level> dim, Fit fit) {
    }

    private static final ConcurrentHashMap<Object, Integer> MAP = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<LandKey, Landing> LANDS = new ConcurrentHashMap<>();

    private HoverCache() {
    }

    static int get(ResourceKey<Level> dim, BoundingBox box, int groundTop, IntSupplier compute) {
        return get(new Key(dim, box, groundTop), compute);
    }

    @Nullable
    static Landing landing(ResourceKey<Level> dim, Fit fit, Supplier<Landing> compute) {
        LandKey k = new LandKey(dim, fit);
        Landing v = LANDS.get(k);
        if (v != null) {
            return v;
        }
        v = compute.get();
        if (v == null) {
            return null;
        }
        if (LANDS.size() >= FitParams.HOVER_CACHE_MAX) {
            LANDS.clear();
        }
        LANDS.put(k, v);
        return v;
    }

    private static int get(Object k, IntSupplier compute) {
        Integer v = MAP.get(k);
        if (v != null) {
            return v;
        }
        int h = compute.getAsInt();
        if (MAP.size() >= FitParams.HOVER_CACHE_MAX) {
            MAP.clear();
        }
        MAP.put(k, h);
        return h;
    }

    public static void clear() {
        MAP.clear();
        LANDS.clear();
    }

    public static int size() {
        return MAP.size();
    }
}
