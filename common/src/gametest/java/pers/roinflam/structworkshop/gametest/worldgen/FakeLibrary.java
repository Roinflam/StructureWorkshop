package pers.roinflam.structworkshop.gametest.worldgen;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.service.LibraryService;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.template.SwTemplate;

/**
 * 测试用的结构库替身：条目和模板都在内存里，不碰文件。
 * 用法：{@code FakeLibrary.install(...)} 换上，测完 {@link #close()} 换回原来的实现。
 */
final class FakeLibrary implements LibraryService, AutoCloseable {
    private static long versions = 1_000_000L;

    private final LibrarySnapshot snapshot;
    private final Map<String, SwTemplate> templates = new HashMap<>();
    private final LibraryService previous;

    private FakeLibrary(List<StructureEntry> entries, Map<String, SwTemplate> templates) {
        Map<String, StructureEntry> all = new LinkedHashMap<>();
        for (StructureEntry e : entries) {
            all.put(e.id(), e);
        }
        this.snapshot = new LibrarySnapshot(++versions, List.copyOf(entries), Map.copyOf(all));
        this.templates.putAll(templates);
        this.previous = SwServices.library();
    }

    static FakeLibrary install(List<StructureEntry> entries, Map<String, SwTemplate> templates) {
        FakeLibrary f = new FakeLibrary(entries, templates);
        SwServices.setLibrary(f);
        return f;
    }

    @Override
    public LibrarySnapshot snapshot() {
        return snapshot;
    }

    @Override
    public @Nullable SwTemplate resolveTemplate(String hash, String sid, @Nullable MinecraftServer server) {
        return templates.get(hash);
    }

    @Override
    public void pinTemplate(MinecraftServer server, String hash) {
    }

    @Override
    public boolean isRevoked(MinecraftServer server, String hash, String sid) {
        return false;
    }

    @Override
    public void close() {
        SwServices.setLibrary(previous);
    }
}
