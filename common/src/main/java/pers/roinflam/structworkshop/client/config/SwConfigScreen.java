package pers.roinflam.structworkshop.client.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import me.shedaniel.clothconfig2.api.AbstractConfigListEntry;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.ForgeConfigSpec;
import pers.roinflam.structworkshop.client.SwClientEntry;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.ConfigEdit;
import pers.roinflam.structworkshop.core.ConfigReload;
import pers.roinflam.structworkshop.core.StartupConfig;
import pers.roinflam.structworkshop.core.SwClientConfig;
import pers.roinflam.structworkshop.core.SwConfig;
import pers.roinflam.structworkshop.library.SwCommands;

/**
 * 模组列表「配置」按钮打开的 Cloth Config 界面，三份配置各占一页，配置里的每一节折成一组。
 *
 * <p>项是遍历配置规格生成的，名字和说明取语言键 {@code structworkshop.config.<文件>.<节>.<键>}（说明加 {@code .tooltip}），
 * 配置里加了项这里自动多出来；漏写语言键由 GameTest 挡下。
 *
 * <p>common 那份联机时以服务器为准：连着别人的服务器（含局域网里的客人）只显示一段说明，不列项；
 * 单人和局域网房主保存后在服务器线程上写回并照 /sw reload 重读，变化回报到聊天栏；标题界面只写文件。
 */
public final class SwConfigScreen {
    private static final String P = "structworkshop.config.";
    private static final String[] SCALES = {"auto", "follow", "1", "2", "3", "4", "5", "6"};

    private SwConfigScreen() {
    }

    public static Screen create(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        ConfigBuilder builder = ConfigBuilder.create()
                .setParentScreen(parent)
                .setTitle(Component.translatable(P + "title"));
        ConfigEntryBuilder entries = builder.entryBuilder();

        Map<ForgeConfigSpec.ConfigValue<?>, Object> client = new LinkedHashMap<>();
        ConfigCategory clientPage = builder.getOrCreateCategory(Component.translatable(P + "tab.client"));
        clientPage.addEntry(note(entries, "client.note"));
        if (SwClientConfig.SPEC.isLoaded()) {
            new Walker(entries, SwClientConfig.SPEC, "client", true,
                    (path, cv, v) -> client.put(cv, v)).fill(clientPage);
        }

        Map<List<String>, Object> common = new LinkedHashMap<>();
        ConfigCategory commonPage = builder.getOrCreateCategory(Component.translatable(P + "tab.common"));
        boolean remote = mc.getSingleplayerServer() == null && mc.getConnection() != null;
        if (remote || !SwConfig.SPEC.isLoaded()) {
            commonPage.addEntry(note(entries, "common.remote"));
        } else {
            commonPage.addEntry(note(entries, mc.getSingleplayerServer() != null ? "common.note_world" : "common.note_menu"));
            new Walker(entries, SwConfig.SPEC, "common", false,
                    (path, cv, v) -> common.put(path, v)).fill(commonPage);
        }

        boolean[] wand = {StartupConfig.fileValue()};
        boolean wandBefore = wand[0];
        ConfigCategory startupPage = builder.getOrCreateCategory(Component.translatable(P + "tab.startup"));
        startupPage.addEntry(note(entries, "startup.note"));
        String wandKey = P + "startup." + StartupConfig.KEY;
        startupPage.addEntry(entries.startBooleanToggle(Component.translatable(wandKey), wand[0])
                .setDefaultValue(true)
                .setTooltip(tooltip(wandKey + ".tooltip", defaultLine(Component.translatable("text.cloth-config.boolean.value.true"))))
                .setSaveConsumer(v -> wand[0] = v)
                .build());

        builder.setSavingRunnable(() -> {
            saveClient(client);
            saveCommon(mc, common);
            if (wand[0] != wandBefore) {
                StartupConfig.write(wand[0]);
            }
        });
        return builder.build();
    }

    private static void saveClient(Map<ForgeConfigSpec.ConfigValue<?>, Object> values) {
        boolean changed = false;
        for (Map.Entry<ForgeConfigSpec.ConfigValue<?>, Object> e : values.entrySet()) {
            if (!e.getKey().get().equals(e.getValue())) {
                set(e.getKey(), e.getValue());
                changed = true;
            }
        }
        if (changed) {
            SwClientConfig.SPEC.save();
            SwClientEntry.configReloaded();
        }
    }

    private static void saveCommon(Minecraft mc, Map<List<String>, Object> values) {
        if (values.isEmpty()) {
            return;
        }
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) {
            ConfigEdit.applyCommon(values, false);
            return;
        }
        var self = mc.player == null ? null : mc.player.getUUID();
        server.execute(() -> {
            ConfigReload.Outcome o = ConfigEdit.applyCommon(values, true);
            ServerPlayer host = self == null ? null : server.getPlayerList().getPlayer(self);
            if (host != null) {
                SwCommands.reportConfigSaved(host.createCommandSourceStack(), o);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static <T> void set(ForgeConfigSpec.ConfigValue<T> cv, Object value) {
        cv.set((T) value);
    }

    private static AbstractConfigListEntry<?> note(ConfigEntryBuilder entries, String key) {
        return entries.startTextDescription(Component.translatable(P + key).withStyle(ChatFormatting.GRAY)).build();
    }

    private interface Sink {
        void accept(List<String> path, ForgeConfigSpec.ConfigValue<?> value, Object newValue);
    }

    /** 遍历一份配置规格：每节一组，组里按规格里的先后排。 */
    private static final class Walker {
        private final ConfigEntryBuilder entries;
        private final ForgeConfigSpec spec;
        private final String file;
        private final boolean expanded;
        private final Sink sink;

        Walker(ConfigEntryBuilder entries, ForgeConfigSpec spec, String file, boolean expanded, Sink sink) {
            this.entries = entries;
            this.spec = spec;
            this.file = file;
            this.expanded = expanded;
            this.sink = sink;
        }

        void fill(ConfigCategory page) {
            for (Map.Entry<String, Object> top : spec.getValues().valueMap().entrySet()) {
                if (!(top.getValue() instanceof UnmodifiableConfig section)) {
                    continue;
                }
                List<AbstractConfigListEntry> children = new ArrayList<>();
                for (Map.Entry<String, Object> child : section.valueMap().entrySet()) {
                    AbstractConfigListEntry<?> entry = value(List.of(top.getKey(), child.getKey()), child.getValue());
                    if (entry != null) {
                        children.add(entry);
                    }
                }
                if (!children.isEmpty()) {
                    page.addEntry(entries.startSubCategory(Component.translatable(key(List.of(top.getKey()))), children)
                            .setExpanded(expanded)
                            .build());
                }
            }
        }

        private String key(List<String> path) {
            return P + file + "." + String.join(".", path);
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        @Nullable
        private AbstractConfigListEntry<?> value(List<String> path, Object node) {
            if (!(node instanceof ForgeConfigSpec.ConfigValue<?> cv)) {
                return null;
            }
            ForgeConfigSpec.ValueSpec vs = spec.getSpec().get(path);
            if (vs == null) {
                return null;
            }
            String key = key(path);
            Component name = Component.translatable(key);
            String joined = String.join(".", path);
            Object def = vs.getDefault();
            Object[] range = range(vs);

            if (file.equals("client") && joined.equals("ui.scale")) {
                return entries.startSelector(name, SCALES, (String) cv.get())
                        .setDefaultValue((String) def)
                        .setNameProvider(s -> scaleName(key, s))
                        .setTooltip(tooltip(key + ".tooltip", defaultLine(scaleName(key, (String) def))))
                        .setSaveConsumer(v -> sink.accept(path, cv, v))
                        .build();
            }
            if (file.equals("client") && joined.equals("ui.accent")) {
                return entries.startColorField(name, rgb((String) cv.get()))
                        .setDefaultValue(rgb((String) def))
                        .setTooltip(tooltip(key + ".tooltip", defaultLine(Component.literal((String) def))))
                        .setSaveConsumer(v -> sink.accept(path, cv, String.format(Locale.ROOT, "#%06X", v & 0xFFFFFF)))
                        .build();
            }
            if (cv instanceof ForgeConfigSpec.BooleanValue b) {
                return entries.startBooleanToggle(name, b.get())
                        .setDefaultValue((Boolean) def)
                        .setTooltip(tooltip(key + ".tooltip",
                                defaultLine(Component.translatable("text.cloth-config.boolean.value." + def))))
                        .setSaveConsumer(v -> sink.accept(path, cv, v))
                        .build();
            }
            if (cv instanceof ForgeConfigSpec.IntValue i) {
                int min = range == null ? Integer.MIN_VALUE : (Integer) range[0];
                int max = range == null ? Integer.MAX_VALUE : (Integer) range[1];
                Component[] tip = tooltip(key + ".tooltip", defaultLine(Component.literal(String.valueOf(def))),
                        range == null ? null : Component.translatable(P + "range", range[0], range[1]));
                // OP 等级只有 0～4 五档，拖动比输入方便
                if (range != null && max - min <= 8) {
                    return entries.startIntSlider(name, i.get(), min, max)
                            .setDefaultValue((Integer) def)
                            .setTooltip(tip)
                            .setSaveConsumer(v -> sink.accept(path, cv, v))
                            .build();
                }
                return entries.startIntField(name, i.get())
                        .setDefaultValue((Integer) def)
                        .setMin(min).setMax(max)
                        .setTooltip(tip)
                        .setSaveConsumer(v -> sink.accept(path, cv, v))
                        .build();
            }
            if (cv instanceof ForgeConfigSpec.EnumValue e) {
                return enumEntry(path, key, name, e, (Enum) def);
            }
            Object current = cv.get();
            if (current instanceof String s) {
                Component d = ((String) def).isEmpty() ? Component.translatable(P + "value.empty") : Component.literal((String) def);
                return entries.startStrField(name, s)
                        .setDefaultValue((String) def)
                        .setTooltip(tooltip(key + ".tooltip", defaultLine(d)))
                        .setErrorSupplier(v -> invalid(vs, v))
                        .setSaveConsumer(v -> sink.accept(path, cv, v))
                        .build();
            }
            if (current instanceof List<?> list) {
                List<String> strings = list.stream().map(String::valueOf).toList();
                return entries.startStrList(name, new ArrayList<>(strings))
                        .setDefaultValue(new ArrayList<>(((List<?>) def).stream().map(String::valueOf).toList()))
                        .setTooltip(tooltip(key + ".tooltip"))
                        .setErrorSupplier(v -> invalid(vs, v))
                        .setSaveConsumer(v -> sink.accept(path, cv, new ArrayList<>(v)))
                        .build();
            }
            return null;
        }

        private <E extends Enum<E>> AbstractConfigListEntry<?> enumEntry(List<String> path, String key, Component name,
                                                                        ForgeConfigSpec.EnumValue<E> value, E def) {
            E current = value.get();
            return entries.startEnumSelector(name, current.getDeclaringClass(), current)
                    .setDefaultValue(def)
                    .setEnumNameProvider(e -> enumName(key, e))
                    .setTooltip(tooltip(key + ".tooltip", defaultLine(enumName(key, def))))
                    .setSaveConsumer(v -> sink.accept(path, value, v))
                    .build();
        }
    }

    private static Component enumName(String key, Enum<?> e) {
        // 主题名和结构库「界面主题」里用的是同一套
        if (e instanceof UiThemeId) {
            return Component.translatable("structworkshop.ui.theme." + e.name().toLowerCase(Locale.ROOT));
        }
        return Component.translatable(key + "." + e.name().toLowerCase(Locale.ROOT));
    }

    private static Component scaleName(String key, String s) {
        return s.equals("auto") || s.equals("follow") ? Component.translatable(key + "." + s) : Component.literal(s);
    }

    private static int rgb(String s) {
        try {
            return Integer.parseInt(s.substring(1), 16);
        } catch (RuntimeException e) {
            return 0xE08A4C;
        }
    }

    private static Component defaultLine(Component value) {
        return Component.translatable(P + "default", value);
    }

    private static Optional<Component> invalid(ForgeConfigSpec.ValueSpec vs, Object candidate) {
        return vs.test(candidate) ? Optional.empty() : Optional.of(Component.translatable(P + "invalid"));
    }

    /**
     * ForgeConfigSpec.Range 在 Forge Config API Port 里是包内可见的，代码里写这个类型 Fabric 上会 IllegalAccessError，
     * 所以经反射取上下限。
     */
    @Nullable
    private static Object[] range(ForgeConfigSpec.ValueSpec vs) {
        Object r = vs.getRange();
        if (r == null) {
            return null;
        }
        try {
            return new Object[]{call(r, "getMin"), call(r, "getMax")};
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        Method m = target.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(target);
    }

    /** 说明一段，空一行，再列默认值、范围。Cloth 的悬停框不会自己折行，按窗口宽度先折好。 */
    private static Component[] tooltip(String key, @Nullable Component... extra) {
        List<Component> out = new ArrayList<>();
        if (I18n.exists(key)) {
            out.addAll(wrap(I18n.get(key)));
        }
        boolean gap = !out.isEmpty();
        for (Component c : extra) {
            if (c == null) {
                continue;
            }
            if (gap) {
                out.add(Component.empty());
                gap = false;
            }
            out.addAll(wrap(c.getString()).stream().map(l -> (Component) l.copy().withStyle(ChatFormatting.GRAY)).toList());
        }
        return out.toArray(Component[]::new);
    }

    // 原版折行只在空格处断，中文里夹着命令或 ID 时会断出很短的行；这里中文按字断、英文按词断
    private static List<Component> wrap(String text) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int width = Math.max(120, Math.min(300, mc.getWindow().getGuiScaledWidth() - 40));
        List<Component> out = new ArrayList<>();
        for (String line : text.split("\n", -1)) {
            int start = 0;
            if (line.isEmpty()) {
                out.add(Component.empty());
            }
            while (start < line.length()) {
                int end = fit(font, line, start, width);
                out.add(Component.literal(line.substring(start, end).stripTrailing()));
                start = end;
                while (start < line.length() && line.charAt(start) == ' ') {
                    start++;
                }
            }
        }
        return out;
    }

    private static int fit(Font font, String s, int start, int width) {
        int lastBreak = -1;
        for (int i = start + 1; i <= s.length(); i++) {
            if (font.width(s.substring(start, i)) > width) {
                return lastBreak > start ? lastBreak : Math.max(start + 1, i - 1);
            }
            if (i < s.length() && canBreak(s.charAt(i - 1), s.charAt(i))) {
                lastBreak = i;
            }
        }
        return s.length();
    }

    private static final String NO_LINE_START = "，。、；：！？）」』》%,.;:!?)";

    private static boolean canBreak(char prev, char next) {
        if (NO_LINE_START.indexOf(next) >= 0) {
            return false;
        }
        return prev == ' ' || prev >= 0x2E80 || next >= 0x2E80;
    }
}
