package pers.roinflam.structworkshop.forge.gametest;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.IEventListener;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLModContainer;
import pers.roinflam.structworkshop.core.StartupConfig;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.gametest.baseline.Baselines;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** 只在 Forge 上能导出的几份基准：配置规格、启动开关的读法、事件监听清单、客户端命令树。 */
final class ForgeBaselines {
    private static final String OWN = "pers.roinflam.structworkshop.";
    private static final Pattern LAMBDA = Pattern.compile("\\$\\$Lambda(\\$\\d+)?/0x[0-9a-f]+");
    private static final Pattern HASH = Pattern.compile("@[0-9a-f]{4,}");

    private ForgeBaselines() {
    }

    static List<TestFunction> all() {
        List<TestFunction> out = new ArrayList<>();
        out.add(Baselines.task("config", h -> {
            List<String> lines = new ArrayList<>();
            lines.add("# common " + SwIds.MODID + "-common.toml");
            spec(SwConfig.SPEC, SwConfig.SPEC.getSpec(), new ArrayList<>(), lines);
            lines.add("# client " + SwIds.MODID + "-client.toml");
            spec(SwClientConfig.SPEC, SwClientConfig.SPEC.getSpec(), new ArrayList<>(), lines);
            Baselines.write("config.txt", lines);
        }));
        out.add(Baselines.task("startup", h -> Baselines.write("startup.txt", startup())));
        out.add(Baselines.task("listeners", h -> Baselines.write("listeners.txt", listeners())));
        out.add(Baselines.task("client_commands", h -> Baselines.write("client-commands.txt",
                clientCommands(h.getLevel().getServer()))));
        return out;
    }

    private static void spec(ForgeConfigSpec root, UnmodifiableConfig level, List<String> path, List<String> out) {
        for (Map.Entry<String, Object> e : level.valueMap().entrySet()) {
            List<String> p = new ArrayList<>(path);
            p.add(e.getKey());
            String key = String.join(".", p);
            if (e.getValue() instanceof UnmodifiableConfig sub) {
                out.add("[" + key + "] comment=" + esc(root.getLevelComment(p)));
                spec(root, sub, p, out);
            } else if (e.getValue() instanceof ForgeConfigSpec.ValueSpec v) {
                Object range = v.getRange();
                out.add(key + " type=" + (v.getClazz() == null ? "?" : v.getClazz().getSimpleName())
                        + " default=" + esc(String.valueOf(v.getDefault()))
                        + " range=" + (range == null ? "-" : rangeText(range))
                        + " restart=" + v.needsWorldRestart()
                        + " comment=" + esc(v.getComment()));
            }
        }
    }

    // Range 在早期的 Forge 47 里是 private 类，写成类型就编译不过
    private static String rangeText(Object range) {
        try {
            Method min = range.getClass().getDeclaredMethod("getMin");
            Method max = range.getClass().getDeclaredMethod("getMax");
            min.setAccessible(true);
            max.setAccessible(true);
            return min.invoke(range) + "~" + max.invoke(range);
        } catch (ReflectiveOperationException e) {
            return "?";
        }
    }

    private static String esc(String s) {
        return s == null ? "null" : s.replace("\\", "\\\\").replace("\n", "\\n");
    }

    // 照 StartupConfig.load 的读法逐个喂文本：解析失败整份按默认值，键缺失或值不对按默认值。
    // 读不懂那行照旧写 ParsingException（当初 night-config 抛的），和基准逐字节比得上。
    private static List<String> startup() {
        List<String> out = new ArrayList<>();
        String defaultText;
        try {
            Field f = StartupConfig.class.getDeclaredField("DEFAULT_TEXT");
            f.setAccessible(true);
            defaultText = (String) f.get(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        out.add("absent -> registerWandItem=true (file written with default text)");
        String[][] cases = {
                {"default", defaultText},
                {"false", "registerWandItem = false\n"},
                {"true", "registerWandItem = true\n"},
                {"empty", ""},
                {"missing_key", "otherKey = 1\n"},
                {"string_FALSE", "registerWandItem = \"FALSE\"\n"},
                {"string_yes", "registerWandItem = \"yes\"\n"},
                {"int", "registerWandItem = 0\n"},
                {"in_table", "[startup]\nregisterWandItem = false\n"},
                {"broken", "registerWandItem = = false\n"},
                {"duplicate", "registerWandItem = false\nregisterWandItem = true\n"},
        };
        for (String[] c : cases) {
            String result;
            try {
                result = "registerWandItem=" + StartupConfig.readRegisterWandItem(c[1]);
            } catch (IllegalArgumentException e) {
                result = "registerWandItem=true (unreadable: ParsingException)";
            } catch (Exception e) {
                result = "registerWandItem=true (unreadable: " + e.getClass().getSimpleName() + ")";
            }
            out.add(c[0] + " -> " + result);
        }
        return out;
    }

    /**
     * 游戏总线和本模组总线上属于本模组的监听，按事件类分组，组内照总线实际的调用先后（含优先级分段）。
     * 测试服是专用服，只登记了服务端这一侧，客户端的监听不在这里面。
     */
    @SuppressWarnings("unchecked")
    private static List<String> listeners() {
        List<String> out = new ArrayList<>();
        try {
            Class<?> helper = Class.forName("net.minecraftforge.eventbus.api.EventListenerHelper");
            Field lf = helper.getDeclaredField("listeners");
            lf.setAccessible(true);
            Object lock = lf.get(null);
            Field mf = lock.getClass().getDeclaredField("map");
            mf.setAccessible(true);
            Map<Class<?>, Object> lists = (Map<Class<?>, Object>) mf.get(lock);

            IEventBus modBus = ModList.get().getModContainerById(SwIds.MODID)
                    .map(c -> ((FMLModContainer) c).getEventBus()).orElseThrow();
            Object[][] buses = {{"forge", MinecraftForge.EVENT_BUS}, {"mod", modBus}};
            for (Object[] b : buses) {
                Object bus = b[1];
                Field idf = bus.getClass().getDeclaredField("busID");
                idf.setAccessible(true);
                int busId = idf.getInt(bus);
                Field of = bus.getClass().getDeclaredField("listeners");
                of.setAccessible(true);
                Map<Object, List<IEventListener>> owners = (Map<Object, List<IEventListener>>) of.get(bus);
                Map<IEventListener, Object> mine = new IdentityHashMap<>();
                owners.forEach((owner, ls) -> {
                    if (ownerName(owner).startsWith(OWN)) {
                        ls.forEach(l -> mine.put(l, owner));
                    }
                });
                out.add("# bus " + b[0] + " (" + mine.size() + " registrations)");
                List<Class<?>> types = new ArrayList<>(lists.keySet());
                types.sort(Comparator.comparing(Class::getName));
                for (Class<?> type : types) {
                    IEventListener[] here = listenersOf(lists.get(type), busId);
                    IEventListener[] parent = type.getSuperclass() == null ? null
                            : listenersOf(lists.get(type.getSuperclass()), busId);
                    // 模组总线不分优先级段，数组里没有分段标记
                    String priority = "-";
                    for (IEventListener l : here) {
                        if (l instanceof EventPriority p) {
                            priority = p.name();
                            continue;
                        }
                        Object owner = mine.get(l);
                        if (owner == null || (parent != null && Arrays.stream(parent).anyMatch(x -> x == l))) {
                            continue;
                        }
                        // addListener 登记的只剩一个包装 lambda，看不出方法名，只记登记它的类
                        String what = String.valueOf(l);
                        out.add(type.getName() + " | " + priority + " | " + clean(ownerName(owner))
                                + (what.startsWith("ASM: ") ? " | " + clean(what) : ""));
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    private static IEventListener[] listenersOf(Object list, int busId) throws ReflectiveOperationException {
        if (list == null) {
            return new IEventListener[0];
        }
        return (IEventListener[]) list.getClass().getMethod("getListeners", int.class).invoke(list, busId);
    }

    private static String ownerName(Object owner) {
        return owner instanceof Class<?> c ? c.getName() : owner.getClass().getName();
    }

    private static String clean(String s) {
        return HASH.matcher(LAMBDA.matcher(s).replaceAll("\\$\\$Lambda")).replaceAll("");
    }

    // /swclient 只在客户端登记；这里把两处登记方法对着一个空的命令树各调一次再导出。
    private static List<String> clientCommands(MinecraftServer server) {
        CommandDispatcher<CommandSourceStack> d = new CommandDispatcher<>();
        List<String> notes = new ArrayList<>();
        String[] owners = {OWN + "client.ui.kit.UiKitModule", OWN + "client.preview.PreviewModule"};
        for (String owner : owners) {
            try {
                Method m = Class.forName(owner).getDeclaredMethod("registerClientCommands", CommandDispatcher.class);
                m.invoke(null, d);
            } catch (Throwable t) {
                notes.add("# " + owner + " unavailable: " + t);
            }
        }
        List<String> out = new ArrayList<>(notes);
        out.addAll(Baselines.commandTree(d, server, List.of("swclient")));
        out.removeIf(Objects::isNull);
        return out;
    }
}
