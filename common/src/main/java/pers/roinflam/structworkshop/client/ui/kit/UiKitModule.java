package pers.roinflam.structworkshop.client.ui.kit;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import pers.roinflam.structworkshop.client.ui.theme.SkinTextures;
import pers.roinflam.structworkshop.client.ui.theme.Skins;
import pers.roinflam.structworkshop.client.ui.theme.UiThemeId;
import pers.roinflam.structworkshop.core.SwClientServices;

/**
 * ui-kit 的模块入口：提供提示出口（有结构库之类的 SwScreen 开着就弹界面内提示，否则弹世界里的提示）、
 * 注册客户端命令 /swclient kit（打开控件陈列页），客户端配置载入 / 重载时重算强调色。
 */
public final class UiKitModule {
    private UiKitModule() {
    }

    public static void init() {
        SwClientServices.setToasts((kind, message, world) -> {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (!world && mc.screen instanceof SwScreen screen) {
                    screen.toasts().show(kind, message);
                } else {
                    SwWorldToast.show(kind, message, null);
                }
            });
        });
        // 折行缓存的键里没有主题，换了主题（字级可能变）清掉
        Skins.addListener(UiText::clearCaches);
        SkinTextures.registerReloadListener();
    }

    public static void onClientConfigLoaded() {
        UiTheme.reloadAccent();
        Skins.reloadFromConfig();
    }

    public static void onClientConfigReloaded() {
        // 热改是在配置监视线程上来的：排回渲染线程再换强调色和主题，免得一帧画到一半配色或主题变了一半
        Minecraft.getInstance().tell(() -> {
            UiTheme.reloadAccent();
            ThemeSwitcher.onConfigReload();
        });
    }

    public static void registerClientCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        // /swclient ui theme <book|classic|advancement|workshop>：换界面主题，和主题对话框选定一样写配置。
        // 用字符串参数而不是逐个 literal，这样 ADVANCEMENT、Book 这类写法也认；补全只给小写。
        LiteralArgumentBuilder<CommandSourceStack> theme = Commands.literal("theme")
                .then(Commands.argument("id", StringArgumentType.word())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(themeSuggestions(), b))
                        .executes(ctx -> runTheme(StringArgumentType.getString(ctx, "id"),
                                msg -> ctx.getSource().sendSuccess(() -> msg, false),
                                ctx.getSource()::sendFailure)));
        dispatcher.register(Commands.literal("swclient").then(Commands.literal("kit").executes(ctx -> runKit()))
                .then(Commands.literal("ui").then(theme)));
    }

    // 命令树各平台自己搭（命令源类型不同），执行体和补全候选都在下面

    /** /swclient kit */
    public static int runKit() {
        // 命令是在聊天框里执行的，聊天框随后会把界面设回 null，所以排到下一轮再开
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new KitGalleryScreen()));
        return 1;
    }

    /** /swclient ui theme 的补全，只给小写。 */
    public static List<String> themeSuggestions() {
        return Arrays.stream(UiThemeId.values()).map(t -> t.name().toLowerCase(Locale.ROOT)).toList();
    }

    /** /swclient ui theme <id> */
    public static int runTheme(String raw, Consumer<Component> success, Consumer<Component> failure) {
        UiThemeId id = parseTheme(raw);
        if (id == null) {
            String all = Arrays.stream(UiThemeId.values())
                    .map(t -> t.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
            failure.accept(Component.translatable("structworkshop.ui.theme.unknown", raw, all));
            return 0;
        }
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> ThemeSwitcher.choose(id));
        success.accept(Component.translatable("structworkshop.ui.theme.switched", Component.translatable(id.nameKey())));
        return 1;
    }

    static UiThemeId parseTheme(String raw) {
        for (UiThemeId t : UiThemeId.values()) {
            if (t.name().equalsIgnoreCase(raw)) {
                return t;
            }
        }
        return null;
    }

    /** 打开控件陈列页（开发和验收用）。 */
    public static void openGallery() {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.setScreen(new KitGalleryScreen()));
    }
}
