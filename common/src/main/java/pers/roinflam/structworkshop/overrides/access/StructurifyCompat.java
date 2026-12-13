package pers.roinflam.structworkshop.overrides.access;

import com.google.common.collect.MapMaker;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentMap;
import javax.annotation.Nullable;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.slf4j.Logger;

// Structurify 按注册名给结构、结构集挂了自己的配置（默认值是开服时抄的原值）：间距 / salt / 频率每次读都换成配置值，
// 群系读一次就缓存，所以结构工坊写进字段的改动会被盖住。改过的项摘掉它挂的集名、群系塞进它的缓存，撤销时还回去。
public final class StructurifyCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String API = "com.faboslav.structurify.common.api.";

    private static final @Nullable Method SET_BIOMES;
    private static final @Nullable Method GET_BIOMES;
    private static final @Nullable Method SET_SET_ID;
    private static final @Nullable Method GET_SET_ID;
    private static final @Nullable Method ORIGINAL_SPACING;
    private static final @Nullable Method ORIGINAL_SEPARATION;
    private static volatile boolean broken;

    // 弱键按身份比。值是摘掉之前挂的集名（Optional：ConcurrentMap 不收 null）
    private static final ConcurrentMap<Object, Optional<String>> detached = new MapMaker().weakKeys().makeMap();
    private static final ConcurrentMap<Structure, HolderSet<Biome>> pinned = new MapMaker().weakKeys().makeMap();

    static {
        Method sb = null, gb = null, ss = null, gs = null;
        Method spacing = null, separation = null;
        try {
            sb = find(Structure.class, "structurify$setStructureBiomes", HolderSet.class);
            gb = find(Structure.class, "structurify$getStructureBiomes");
            ss = find(StructurePlacement.class, "structurify$setStructureSetId", String.class);
            gs = find(StructurePlacement.class, "structurify$getStructureSetId");
            spacing = find(RandomSpreadStructurePlacement.class, "structurify$getOriginalSpacing");
            separation = find(RandomSpreadStructurePlacement.class, "structurify$getOriginalSeparation");
        } catch (Throwable t) {
            LOGGER.warn("structworkshop: Structurify api lookup failed, compatibility disabled", t);
            sb = gb = ss = gs = null;
        }
        if (sb == null || gb == null || ss == null || gs == null) {
            sb = gb = ss = gs = null;
        } else {
            LOGGER.info("structworkshop: Structurify detected, Structure Workshop edits take precedence for the "
                    + "values they change");
        }
        SET_BIOMES = sb;
        GET_BIOMES = gb;
        SET_SET_ID = ss;
        GET_SET_ID = gs;
        ORIGINAL_SPACING = spacing;
        ORIGINAL_SEPARATION = separation;
    }

    private StructurifyCompat() {
    }

    // Structurify 的接口是 mixin 挂到原版类上的，不按类名 Class.forName（加载器不一定看得见），从类自己的接口里找
    private static @Nullable Method find(Class<?> target, String name, Class<?>... params) {
        Deque<Class<?>> todo = new ArrayDeque<>();
        Set<Class<?>> seen = new HashSet<>();
        for (Class<?> k = target; k != null; k = k.getSuperclass()) {
            todo.addAll(List.of(k.getInterfaces()));
        }
        while (!todo.isEmpty()) {
            Class<?> i = todo.poll();
            if (!seen.add(i)) {
                continue;
            }
            if (i.getName().startsWith(API)) {
                try {
                    return i.getMethod(name, params);
                } catch (NoSuchMethodException ignored) {
                }
            }
            todo.addAll(List.of(i.getInterfaces()));
        }
        return null;
    }

    public static boolean active() {
        return SET_BIOMES != null && !broken;
    }

    // 全局倍率也会作用于没有结构集名的临时摆放对象。用 Structurify 自己的原值接口交叉核对两个字段。
    static boolean matchesOriginalSpacing(RandomSpreadStructurePlacement p, int spacing, int separation)
            throws ReflectiveOperationException {
        return active() && ORIGINAL_SPACING != null && ORIGINAL_SEPARATION != null
                && (int) ORIGINAL_SPACING.invoke(p) == spacing && (int) ORIGINAL_SEPARATION.invoke(p) == separation;
    }

    private static void fail(Throwable t) {
        if (!broken) {
            broken = true;
            LOGGER.error("structworkshop: calling Structurify failed, compatibility disabled", t);
        }
    }

    private static @Nullable String setId(Object o) throws ReflectiveOperationException {
        return (String) GET_SET_ID.invoke(o);
    }

    public static void detach(Object o) {
        if (!active() || !GET_SET_ID.getDeclaringClass().isInstance(o)) {
            return;
        }
        try {
            String id = setId(o);
            Optional<String> was = detached.get(o);
            if (was == null || id != null) {
                detached.put(o, Optional.ofNullable(id));
            }
            if (id != null) {
                SET_SET_ID.invoke(o, (Object) null);
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    public static void attach(Object o) {
        Optional<String> was = detached.remove(o);
        if (was == null || was.isEmpty() || !active()) {
            return;
        }
        try {
            if (setId(o) == null) {
                SET_SET_ID.invoke(o, was.get());
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    public static void pinBiomes(Structure s, HolderSet<Biome> biomes) {
        if (!active()) {
            return;
        }
        pinned.put(s, biomes);
        try {
            SET_BIOMES.invoke(s, biomes);
        } catch (Throwable t) {
            fail(t);
        }
    }

    public static void unpinBiomes(Structure s) {
        if (pinned.remove(s) == null || !active()) {
            return;
        }
        try {
            SET_BIOMES.invoke(s, (Object) null);
        } catch (Throwable t) {
            fail(t);
        }
    }

    // Structurify 开服和存配置时会把集名全挂回去、群系缓存全清掉；它的开服监听在我们前面还是后面没法保证，
    // 所以建世界时、之后每隔一阵再对一遍
    public static void resync() {
        if (!active() || (detached.isEmpty() && pinned.isEmpty())) {
            return;
        }
        try {
            for (Map.Entry<Object, Optional<String>> e : detached.entrySet()) {
                String id = setId(e.getKey());
                if (id != null) {
                    e.setValue(Optional.of(id));
                    SET_SET_ID.invoke(e.getKey(), (Object) null);
                }
            }
            for (Map.Entry<Structure, HolderSet<Biome>> e : pinned.entrySet()) {
                if (GET_BIOMES.invoke(e.getKey()) != e.getValue()) {
                    SET_BIOMES.invoke(e.getKey(), e.getValue());
                }
            }
        } catch (Throwable t) {
            fail(t);
        }
    }

    public static void clear() {
        detached.clear();
        pinned.clear();
    }
}
