package pers.roinflam.structworkshop.library;

import com.google.common.collect.ListMultimap;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.LocateHit;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.service.CancelToken;
import pers.roinflam.structworkshop.service.WorldgenService;

// 探险家指南针只列注册表里的结构。右键它之后补发一份带上存档结构的清单。
// 选中我们的名字时它记下「搜索中」和名字，接着因为注册表里没有而抛空指针（网络层会接住），
// 指南针就停在「搜索中」；看到这个状态由我们来搜，结果写回指南针。
// 各版本（1.x / 2.x、四个加载器）方法名和参数略有出入，所以按名字找方法、按类型填参数，哪里对不上就整个停用
public final class ExplorersCompassCompat {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MOD = "explorerscompass";
    private static final String PKG = "com.chaosthedude.explorerscompass.";
    private static final ResourceLocation GROUP = SwIds.id("workshop");
    private static final int POLL_TICKS = 4;

    private static final Map<UUID, CancelToken> RUNNING = new HashMap<>();
    private static final Map<String, Method> METHODS = new HashMap<>();
    private static boolean broken;

    private ExplorersCompassCompat() {
    }

    // 指南针自己那份清单在 use() 里发，这里排到这个右键包处理完之后补发，所以总在它后面。
    // 不能等 tick 末：它的界面算暂停界面，单人时内置服务端在界面关掉前一直不 tick
    public static void onUseItem(Player player, ItemStack stack) {
        if (player instanceof ServerPlayer p && !broken && !p.isShiftKeyDown() && isCompass(stack)
                && !Platform.get().isFakePlayer(p)) {
            p.server.tell(new TickTask(p.server.getTickCount(), () -> sendList(p)));
        }
    }

    private static void sendList(ServerPlayer p) {
        Library lib = LibraryModule.current();
        if (broken || lib == null || p.hasDisconnected()) {
            return;
        }
        try {
            List<StructureEntry> mine = visible(lib, p.server);
            if (!mine.isEmpty()) {
                p.connection.send(Platform.get().explorersCompassPacket(syncPacket(p, mine)));
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            disable(e);
        }
    }

    static void clear() {
        RUNNING.clear();
    }

    private static void disable(Throwable e) {
        broken = true;
        clear();
        LOGGER.warn("structworkshop: Explorer's Compass support disabled, this version is not recognized", e);
    }

    public static void tick(Library lib, MinecraftServer server) {
        if (broken || compass() == null || server.getTickCount() % POLL_TICKS != 0) {
            return;
        }
        try {
            for (ServerPlayer p : lib.onlinePlayers()) {
                poll(lib, p, p.getMainHandItem());
                poll(lib, p, p.getOffhandItem());
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            disable(e);
        }
    }

    @Nullable
    private static Item compass() {
        if (!Platform.get().isModLoaded(MOD)) {
            return null;
        }
        Item i = BuiltInRegistries.ITEM.get(ResourceLocation.tryParse(MOD + ":" + MOD));
        return i == Items.AIR ? null : i;
    }

    private static boolean isCompass(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() == compass();
    }

    private static List<StructureEntry> visible(Library lib, MinecraftServer server)
            throws ReflectiveOperationException {
        List<Pattern> hidden = new ArrayList<>();
        if (config("structureBlacklist") instanceof List<?> l) {
            for (Object o : l) {
                hidden.add(glob(String.valueOf(o)));
            }
        }
        List<StructureEntry> out = new ArrayList<>();
        for (StructureEntry e : SavedNames.listed(lib, server)) {
            String name = SwIds.id(e.id()).toString();
            if (hidden.stream().noneMatch(p -> p.matcher(name).matches())) {
                out.add(e);
            }
        }
        return out;
    }

    private static Pattern glob(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            b.append(c == '*' ? ".*" : c == '?' ? "." : Pattern.quote(String.valueOf(c)));
        }
        return Pattern.compile(b.toString());
    }

    @SuppressWarnings("unchecked")
    public static Object syncPacket(ServerPlayer p, List<StructureEntry> mine) throws ReflectiveOperationException {
        ServerLevel level = p.serverLevel();
        Class<?> util = Class.forName(PKG + "util.StructureUtils");
        List<ResourceLocation> vanilla = (List<ResourceLocation>) call(util, null,
                List.of("getAllowedStructureKeys", "getAllowedStructureIDs"), level);
        var dims = (ListMultimap<ResourceLocation, ResourceLocation>) call(util, null,
                List.of("getGeneratingDimensionsForAllowedStructures", "getGeneratingDimensionIDsForAllowedStructures"),
                level, vanilla);
        var types = (Map<ResourceLocation, ResourceLocation>) call(util, null,
                List.of("getStructureKeysToTypeKeys", "getStructureIDsToGroupIDs"), level);
        // 下面两张表 1.x 或 Fabric 版没有
        var groups = find(util, List.of("getTypeKeysToStructureKeys"), level) == null ? null
                : (ListMultimap<ResourceLocation, ResourceLocation>) call(util, null,
                        List.of("getTypeKeysToStructureKeys"), level);
        var xp = find(util, List.of("getXpLevelsForAllowedStructures"), level, vanilla) == null ? null
                : (Map<ResourceLocation, Integer>) call(util, null, List.of("getXpLevelsForAllowedStructures"),
                        level, vanilla);
        List<ResourceLocation> keys = new ArrayList<>(vanilla);
        for (StructureEntry e : mine) {
            ResourceLocation key = SwIds.id(e.id());
            keys.add(key);
            dims.putAll(key, SavedNames.dimensions(level.getServer(), e));
            types.put(key, GROUP);
            // groups 里不加：按组搜索会把我们的名字一起发回来，整组都搜不成
            if (xp != null) {
                xp.put(key, 0);
            }
        }
        boolean teleport = Boolean.TRUE.equals(config("allowTeleport")) && Boolean.TRUE.equals(call(
                Class.forName(PKG + "util.PlayerUtils"), null, List.of("canTeleport"), level.getServer(), p));
        List<Object> pool = new ArrayList<>(List.of(teleport, p.getAbilities().instabuild));
        if (config("maxNextSearches") instanceof Integer n) {
            pool.add(n);
        }
        pool.add(keys);
        if (xp != null) {
            pool.add(xp);
        }
        pool.add(dims);
        pool.add(types);
        if (groups != null) {
            pool.add(groups);
        }
        for (Constructor<?> c : Class.forName(PKG + "network.SyncPacket").getConstructors()) {
            Object[] args = c.getParameterCount() < 5 ? null : fill(c.getParameterTypes(), pool.toArray());
            if (args != null) {
                return c.newInstance(args);
            }
        }
        throw new NoSuchMethodException("SyncPacket constructor");
    }

    private static void poll(Library lib, ServerPlayer p, ItemStack stack) throws ReflectiveOperationException {
        if (!isCompass(stack)) {
            return;
        }
        String state = state(stack);
        boolean stuck = "SEARCHING".equals(state) && !RUNNING.containsKey(p.getUUID());
        if (!stuck && !("NOT_FOUND".equals(state) && (Integer) get(stack, "getSearchRadius") == 0)) {
            return;
        }
        ResourceLocation key = key(stack);
        StructureEntry e = key == null ? null : SavedNames.find(lib, p.server, key);
        if (e != null) {
            search(lib, p, stack, key, e);
        }
    }

    private static void search(Library lib, ServerPlayer p, ItemStack stack, ResourceLocation key, StructureEntry e)
            throws ReflectiveOperationException {
        UUID uuid = p.getUUID();
        CancelToken old = RUNNING.remove(uuid);
        if (old != null) {
            old.cancel();
        }
        var wrong = SavedNames.wrongDimension(p.serverLevel(), e);
        if (wrong != null || SwServices.worldgen() == WorldgenService.NOOP) {
            if (wrong != null) {
                Replies.toPlayer(p, wrong, false);
            }
            set(stack, "setNotFound", VanillaLocateBridge.SEARCH_RADIUS, 0);
            return;
        }
        set(stack, "setSearching", key, false, p);
        CancelToken token = lib.trackCommand();
        RUNNING.put(uuid, token);
        MinecraftServer server = p.server;
        SwServices.worldgen().locate(p.serverLevel(), e, p.blockPosition(), VanillaLocateBridge.SEARCH_RADIUS, true, token)
                .whenComplete((hits, err) -> {
                    lib.untrackCommand(token);
                    RUNNING.remove(uuid, token);
                    if (token.cancelled() || !server.isRunning() || server.isStopped()) {
                        return;
                    }
                    if (err != null) {
                        LOGGER.error("structworkshop: searching {} for Explorer's Compass failed", key, err);
                    }
                    ServerPlayer now = lib.player(uuid);
                    if (now != null) {
                        finish(now, key, err != null || hits.isEmpty() ? null : hits.get(0));
                    }
                });
    }

    // 搜的时候玩家可能把指南针收进了背包
    private static void finish(ServerPlayer p, ResourceLocation key, @Nullable LocateHit hit) {
        try {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (isCompass(s) && "SEARCHING".equals(state(s)) && key.equals(key(s))) {
                    write(s, key, hit);
                    return;
                }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            disable(e);
        }
    }

    private static void write(ItemStack s, ResourceLocation key, @Nullable LocateHit hit)
            throws ReflectiveOperationException {
        if (hit == null) {
            set(s, "setNotFound", VanillaLocateBridge.SEARCH_RADIUS, 1);
            return;
        }
        set(s, "setFound", key, false, hit.pos().getX(), hit.pos().getZ(), 1);
        set(s, "setDisplayCoordinates", !Boolean.FALSE.equals(config("displayCoordinates")));
    }

    private static String state(ItemStack s) throws ReflectiveOperationException {
        Object st = call(s.getItem().getClass(), s.getItem(), List.of("getCompassState", "getState"), s);
        return st instanceof Enum<?> e ? e.name() : "";
    }

    @Nullable
    private static ResourceLocation key(ItemStack s) throws ReflectiveOperationException {
        return (ResourceLocation) call(s.getItem().getClass(), s.getItem(),
                List.of("getStructureKey", "getStructureID"), s);
    }

    private static Object get(ItemStack s, String name) throws ReflectiveOperationException {
        return call(s.getItem().getClass(), s.getItem(), List.of(name), s);
    }

    private static void set(ItemStack s, String name, Object... args) throws ReflectiveOperationException {
        Object[] pool = new Object[args.length + 1];
        pool[0] = s;
        System.arraycopy(args, 0, pool, 1, args.length);
        call(s.getItem().getClass(), s.getItem(), List.of(name), pool);
    }

    // Forge 系是 ConfigHandler.GENERAL 里的配置项，Fabric 是 ExplorersCompassConfig 的静态字段
    @Nullable
    private static Object config(String name) throws ReflectiveOperationException {
        Class<?> c;
        Object holder = null;
        try {
            c = Class.forName(PKG + "config.ExplorersCompassConfig");
        } catch (ClassNotFoundException e) {
            holder = Class.forName(PKG + "config.ConfigHandler").getField("GENERAL").get(null);
            c = holder.getClass();
        }
        Object v;
        try {
            v = c.getField(name).get(holder);
        } catch (NoSuchFieldException e) {
            return null;
        }
        return v instanceof java.util.function.Supplier<?> s ? s.get() : v;
    }

    private static Object call(Class<?> owner, @Nullable Object self, List<String> names, Object... pool)
            throws ReflectiveOperationException {
        Method m = find(owner, names, pool);
        if (m == null) {
            throw new NoSuchMethodException(owner.getName() + "." + names);
        }
        return m.invoke(self, fill(m.getParameterTypes(), pool));
    }

    @Nullable
    private static Method find(Class<?> owner, List<String> names, Object... pool) {
        String id = owner.getName() + names;
        Method known = METHODS.get(id);
        if (known != null) {
            return known;
        }
        for (String name : names) {
            for (Method m : owner.getMethods()) {
                if (m.getName().equals(name) && fill(m.getParameterTypes(), pool) != null) {
                    METHODS.put(id, m);
                    return m;
                }
            }
        }
        return null;
    }

    // 每个形参取还没用过的第一个类型对得上的；同类型的靠先后，pool 的顺序不能乱
    @Nullable
    private static Object[] fill(Class<?>[] types, Object[] pool) {
        Object[] out = new Object[types.length];
        boolean[] used = new boolean[pool.length];
        for (int i = 0; i < types.length; i++) {
            for (int j = 0; j < pool.length && out[i] == null; j++) {
                if (!used[j] && boxed(types[i]).isInstance(pool[j])) {
                    out[i] = pool[j];
                    used[j] = true;
                }
            }
            if (out[i] == null) {
                return null;
            }
        }
        return out;
    }

    private static Class<?> boxed(Class<?> c) {
        return c == int.class ? Integer.class : c == boolean.class ? Boolean.class : c;
    }
}
