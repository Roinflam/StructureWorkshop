package pers.roinflam.structworkshop.client.preview;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.client.ui.kit.SwScreen;
import pers.roinflam.structworkshop.client.ui.kit.TextRole;
import pers.roinflam.structworkshop.client.ui.kit.UiText;
import pers.roinflam.structworkshop.client.ui.kit.UiTheme;
import pers.roinflam.structworkshop.platform.Platform;
import pers.roinflam.structworkshop.template.SwTemplate;
import pers.roinflam.structworkshop.template.SwTemplateIO;

// 命令 /swclient preview <文件> 直接打开 structures/ 里的 .swt，不经服务端，也不依赖结构库界面
public final class PreviewDevScreen extends SwScreen {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final String fileName;
    private final StructurePreview preview = new StructurePreview();
    @Nullable
    private SwTemplate template;
    @Nullable
    private Component problem;

    private PreviewDevScreen(String fileName) {
        super(Component.translatable("structworkshop.preview.dev.title"));
        this.fileName = fileName;
        preview.setProMode(true);
        preview.onBlockPicked(pos -> LOGGER.info("picked container at {} in {}", pos, fileName));
    }

    static Path structuresDir() {
        return Platform.get().configDir().resolve("structworkshop").resolve("structures");
    }

    static List<String> listFiles() {
        List<String> out = new ArrayList<>();
        Path dir = structuresDir();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.swt")) {
            for (Path p : ds) {
                out.add(p.getFileName().toString());
            }
        } catch (IOException e) {
            LOGGER.debug("could not list {}", dir, e);
        }
        out.sort(String::compareTo);
        return out;
    }

    // 名字可以不带 .swt；不许带路径
    static void open(String name) {
        String trimmed = name.trim();
        String n = trimmed.endsWith(".swt") ? trimmed : trimmed + ".swt";
        PreviewDevScreen screen = new PreviewDevScreen(n);
        Path dir = structuresDir();
        Path file = dir.resolve(n).normalize();
        Minecraft mc = Minecraft.getInstance();
        if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
            screen.problem = Component.translatable("structworkshop.preview.dev.not_found", n);
        } else {
            CompletableFuture.supplyAsync(() -> {
                try {
                    return SwTemplateIO.read(file);
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }, Util.ioPool()).whenComplete((t, err) -> mc.execute(() -> {
                if (t != null) {
                    screen.template = t;
                    screen.preview.setGroundLayer(0);
                    screen.preview.setSource(PreviewSource.ofTemplate(t));
                } else {
                    LOGGER.warn("could not read {}", file, err);
                    screen.problem = Component.translatable("structworkshop.preview.dev.read_failed", n);
                }
            }));
        }
        // 聊天框发完命令会关掉自己，等这一帧过去再开
        mc.tell(() -> mc.setScreen(screen));
    }

    @Override
    protected void buildLayout(float w, float h) {
        float m = UiTheme.S4;
        float side = Math.min(200f, w * 0.3f);
        preview.bounds(m, m, w - side - 3 * m, h - 2 * m);
        addSw(preview);
    }

    @Override
    protected void drawContent(GuiGraphics g, float mx, float my, float pt) {
        float m = UiTheme.S4;
        float side = Math.min(200f, uiW() * 0.3f);
        float x = uiW() - side - m;
        float y = m;
        float lh = UiText.lineHeight(TextRole.BODY) + UiTheme.S1;
        UiText.drawEllipsized(g, Component.literal(fileName), x, y, side, TextRole.TITLE, UiTheme.TEXT_PRIMARY);
        y += UiText.lineHeight(TextRole.TITLE) + UiTheme.S3;
        if (problem != null) {
            for (var line : UiText.wrap(problem, side, TextRole.BODY)) {
                UiText.drawLines(g, List.of(line), x, y, TextRole.BODY, UiTheme.DANGER);
                y += lh;
            }
            return;
        }
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("structworkshop.preview.dev.state", preview.state().name(),
                Math.round(preview.progress() * 100)));
        if (template != null) {
            lines.add(Component.translatable("structworkshop.preview.size", template.sizeX(), template.sizeY(),
                    template.sizeZ()));
            lines.add(Component.translatable("structworkshop.preview.dev.hash", template.hash()));
        }
        PreviewMesh.Detail detail = preview.detail();
        if (detail != null) {
            lines.add(Component.translatable("structworkshop.preview.dev.detail",
                    Component.translatable("structworkshop.preview.detail." + detail.name().toLowerCase())));
        }
        PreviewStats stats = preview.stats();
        if (stats != null) {
            lines.add(Component.translatable("structworkshop.preview.dev.counts", stats.blocks(),
                    stats.blockEntities(), stats.containers(), stats.commandBlocks()));
            lines.add(Component.translatable("structworkshop.preview.dev.sink", stats.suggestedSink()));
        }
        lines.add(Component.translatable("structworkshop.preview.dev.meshes", PreviewCache.liveMeshes(),
                PreviewMeshBuilder.pending()));
        for (Component c : lines) {
            UiText.drawEllipsized(g, c, x, y, side, TextRole.BODY, UiTheme.TEXT_SECONDARY);
            y += lh;
        }
    }
}
