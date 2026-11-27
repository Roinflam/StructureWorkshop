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

/**
 * 3D 预览模块入口：登记模板接收服务（{@link ClientTemplateCache}）、预览着色器和资源重载监听；
 * 登出清理、缩略图生成（界面渲染之前）和开发用的客户端命令 /swclient preview &lt;文件&gt; 由 SwClientEntry 调。
 * 只做登记，不调用别的模块的服务。
 */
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

    /** 界面渲染之前（还没开任何裁剪）：每帧最多生成一张缩略图，顺手推一下烘焙队列。 */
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

    /** /swclient preview 的补全。 */
    public static List<String> previewFiles() {
        return PreviewDevScreen.listFiles();
    }

    /** /swclient preview <file> */
    public static int runPreview(String file) {
        PreviewDevScreen.open(file);
        return 1;
    }

    /** 联机导出存到本机后，在聊天栏放一条能点开文件夹的消息（提示框不能点）。 */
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
