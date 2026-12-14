package pers.roinflam.structworkshop.client.preview;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import pers.roinflam.structworkshop.core.SwClientServices;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.platform.ClientPlatform;

public final class PreviewModule {
    private PreviewModule() {
    }

    public static void init() {
        ClientTemplateCache cache = ClientTemplateCache.get();
        cache.setMainThread(r -> Minecraft.getInstance().execute(r));
        cache.setExportListener(PreviewModule::announceExport);
        SwClientServices.setTemplates(cache);

        PreviewShaders.register();
        // 资源重载后图集重拼、模型重烘：所有网格和缩略图作废，动画方块的模型也要重烘
        ClientPlatform.get().registerReloadListener(SwIds.id("preview"), (ResourceManagerReloadListener) rm -> {
            PreviewCache.invalidateAll();
            ThumbnailAtlas.get().clear();
            AnimatedBlocks.invalidate();
        });
    }

    // 这时还没开任何裁剪
    public static void onScreenRenderPre() {
        PreviewMeshBuilder.pump();
        ThumbnailAtlas.get().generateOne();
    }

    public static void onClientTickEnd() {
        PreviewCache.tick();
        PreviewMeshBuilder.pump();
        GhostPlacement.onClientTickEnd();
    }

    public static void onLogout() {
        GhostPlacement.cancel();
        PreviewMeshBuilder.cancelAll();
        PreviewCache.closeAll();
        ThumbnailAtlas.get().clear();
        ClientTemplateCache.get().onLogout();
    }

    public static void registerClientCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("swclient")
                .then(Commands.literal("preview")
                        .then(Commands.argument("file", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(previewFiles(), b))
                                .executes(ctx -> runPreview(StringArgumentType.getString(ctx, "file"))))));
    }

    // 命令树各平台自己搭（命令源类型不同），执行体和补全候选在下面

    public static List<String> previewFiles() {
        return PreviewDevScreen.listFiles();
    }

    public static int runPreview(String file) {
        PreviewDevScreen.open(file);
        return 1;
    }

    // 提示框不能点，所以放聊天栏
    private static void announceExport(java.nio.file.Path file) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        String dir = file.getParent().toAbsolutePath().toString();
        Component open = Component.translatable("structworkshop.preview.export.open_folder").withStyle(s -> s
                .withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, dir)));
        mc.player.displayClientMessage(Component.translatable("structworkshop.preview.export.saved",
                "structworkshop/export/" + file.getFileName()).append(" ").append(open), false);
    }
}
