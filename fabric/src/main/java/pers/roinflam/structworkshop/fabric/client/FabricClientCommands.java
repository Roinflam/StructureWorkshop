package pers.roinflam.structworkshop.fabric.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.SharedSuggestionProvider;
import pers.roinflam.structworkshop.client.preview.PreviewModule;
import pers.roinflam.structworkshop.client.ui.kit.UiKitModule;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/**
 * /swclient 的两棵命令树，和 UiKitModule、PreviewModule 里 Forge 版的结构一一对应（命令源类型不同，只能各写一份）。
 * 两棵都挂在 swclient 下，Brigadier 会合并。
 */
final class FabricClientCommands {
    private FabricClientCommands() {
    }

    static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        registerUiKit(dispatcher);
        registerPreview(dispatcher);
    }

    private static void registerUiKit(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(literal("swclient")
                .then(literal("kit").executes(ctx -> UiKitModule.runKit()))
                .then(literal("ui").then(literal("theme")
                        .then(argument("id", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(UiKitModule.themeSuggestions(), b))
                                .executes(ctx -> UiKitModule.runTheme(StringArgumentType.getString(ctx, "id"),
                                        ctx.getSource()::sendFeedback, ctx.getSource()::sendError))))));
    }

    private static void registerPreview(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(literal("swclient")
                .then(literal("preview")
                        .then(argument("file", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(PreviewModule.previewFiles(), b))
                                .executes(ctx -> PreviewModule.runPreview(StringArgumentType.getString(ctx, "file"))))));
    }
}
