package pers.roinflam.structworkshop.neoforge.gametest;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.EventListener;
import net.neoforged.fml.ModList;
import pers.roinflam.structworkshop.core.StartupConfig;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.gametest.baseline.Baselines;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** 只在 Forge 上能导出的几份基准：配置规格、启动开关的读法、事件监听清单、客户端命令树。 */
final class NeoForgeBaselines {
    private static final String OWN = "pers.roinflam.structworkshop.";
    private static final Pattern LAMBDA = Pattern.compile("\\$\\$Lambda(\\$\\d+)?/0x[0-9a-f]+");
    private static final Pattern HASH = Pattern.compile("@[0-9a-f]{4,}");

    private NeoForgeBaselines() {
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

    private static void spec(ModConfigSpec root, UnmodifiableConfig level, List<String> path, List<String> out) {
        for (Map.Entry<String, Object> e : level.valueMap().entrySet()) {
            List<String> p = new ArrayList<>(path);
            p.add(e.getKey());
            String key = String.join(".", p);
            if (e.getValue() instanceof UnmodifiableConfig sub) {
                out.add("[" + key + "] comment=" + esc(root.getLevelComment(p)));
                spec(root, sub, p, out);
            } else if (e.getValue() instanceof ModConfigSpec.ValueSpec v) {
                ModConfigSpec.Range<?> range = v.getRange();
                out.add(key + " type=" + (v.getClazz() == null ? "?" : v.getClazz().getSimpleName())
                        + " default=" + esc(String.valueOf(v.getDefault()))
                        + " range=" + (range == null ? "-" : range.getMin() + "~" + range.getMax())
                        + " restart=" + restart(v.restartType())
                        + " comment=" + esc(v.getComment()));
            }
        }
    }

    // 旧版只有「要重进世界」一种，对应 WORLD；GAME 是新版才有的
    private static String restart(ModConfigSpec.RestartType t) {
        return switch (t) {
            case NONE -> "false";
            case WORLD -> "true";
            case GAME -> "game";
        };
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
     * 游戏总线和本模组总线上属于本模组的监听，按事件类分组，组内照总线实际的调用先后（优先级段从高到低）。
     * 测试服是专用服，只登记了服务端这一侧，客户端的监听不在这里面。
     */
    @SuppressWarnings("unchecked")
    private static List<String> listeners() {
        List<String> out = new ArrayList<>();
        try {
            IEventBus modBus = ModList.get().getModContainerById(SwIds.MODID)
                    .map(c -> c.getEventBus()).orElseThrow();
            Object[][] buses = {{"neoforge", NeoForge.EVENT_BUS}, {"mod", modBus}};
            for (Object[] b : buses) {
                Object bus = b[1];
                Field of = bus.getClass().getDeclaredField("listeners");
                of.setAccessible(true);
                Map<Object, List<EventListener>> owners = (Map<Object, List<EventListener>>) of.get(bus);
                Map<EventListener, Object> mine = new IdentityHashMap<>();
                owners.forEach((owner, ls) -> {
                    if (ownerName(owner).startsWith(OWN)) {
                        ls.forEach(l -> mine.put(l, owner));
                    }
                });
                Field llf = bus.getClass().getDeclaredField("listenerLists");
                llf.setAccessible(true);
                Object lock = llf.get(bus);
                Field mf = lock.getClass().getDeclaredField("backingMap");
                mf.setAccessible(true);
                Map<Class<?>, Object> lists = (Map<Class<?>, Object>) mf.get(lock);

                out.add("# bus " + b[0] + " (" + mine.size() + " registrations)");
                List<Class<?>> types = new ArrayList<>(lists.keySet());
                types.sort(Comparator.comparing(Class::getName));
                for (Class<?> type : types) {
                    // 每个事件类的 ListenerList 里 priorities 只放登记在这个类本身上的监听，父类的不在里面，不用再减
                    List<List<EventListener>> byPriority = ownListeners(lists.get(type));
                    for (EventPriority p : EventPriority.values()) {
                        for (EventListener l : byPriority.get(p.ordinal())) {
                            Object owner = mine.get(l);
                            if (owner == null) {
                                continue;
                            }
                            // 模组总线在旧版上不分优先级段，导出照旧写 "-"，好和 1.20.1 的基准对照
                            String priority = "mod".equals(b[0]) ? "-" : p.name();
                            // addListener 登记的只剩一个包装 lambda，看不出方法名，只记登记它的类
                            String what = String.valueOf(l);
                            out.add(type.getName() + " | " + priority + " | " + clean(ownerName(owner))
                                    + (what.startsWith("@SubscribeEvent: ") ? " | " + clean(what) : ""));
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<List<EventListener>> ownListeners(Object list) throws ReflectiveOperationException {
        Field pf = list.getClass().getDeclaredField("priorities");
        pf.setAccessible(true);
        return (List<List<EventListener>>) pf.get(list);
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
