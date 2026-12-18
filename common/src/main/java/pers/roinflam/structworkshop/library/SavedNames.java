package pers.roinflam.structworkshop.library;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.worldgen.GenSnapshotBuilder;

// 存的结构不进注册表，对外按 structworkshop:<ID> 认；和注册表里的名字（normal、late 等）撞了就让给注册表
public final class SavedNames {
    private static final int MAX_DIMS = 5;

    private SavedNames() {
    }

    public static List<StructureEntry> listed(Library lib, MinecraftServer server) {
        Registry<Structure> reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<StructureEntry> out = new ArrayList<>();
        for (StructureEntry e : lib.store().snapshot().usable()) {
            if (e.enabled() && e.naturalAllowed() && !reg.containsKey(SwIds.id(e.id()))) {
                out.add(e);
            }
        }
        return out;
    }

    @Nullable
    public static StructureEntry find(Library lib, MinecraftServer server, ResourceLocation name) {
        if (!SwIds.MODID.equals(name.getNamespace())) {
            return null;
        }
        for (StructureEntry e : listed(lib, server)) {
            if (e.id().equals(name.getPath())) {
                return e;
            }
        }
        return null;
    }

    static CompletableFuture<Suggestions> suggest(Library lib, MinecraftServer server, SuggestionsBuilder b) {
        String typed = b.getRemaining().toLowerCase(Locale.ROOT);
        for (StructureEntry e : listed(lib, server)) {
            String full = SwIds.id(e.id()).toString();
            if (full.startsWith(typed) || SharedSuggestionProvider.matchesSubStr(typed, e.id())) {
                b.suggest(full, Component.literal(e.meta().name()));
            }
        }
        return b.buildFuture();
    }

    public static List<ResourceLocation> dimensions(MinecraftServer server, StructureEntry e) {
        List<ResourceLocation> out = new ArrayList<>();
        for (ServerLevel l : server.getAllLevels()) {
            if (GenSnapshotBuilder.allowedIn(e, l.dimension())) {
                out.add(l.dimension().location());
            }
        }
        return out;
    }

    // 本维度能生成时返回 null
    @Nullable
    public static Component wrongDimension(ServerLevel level, StructureEntry e) {
        if (GenSnapshotBuilder.allowedIn(e, level.dimension())) {
            return null;
        }
        List<ResourceLocation> dims = dimensions(level.getServer(), e);
        MutableComponent list = Component.literal(dims.isEmpty() ? "-" : "");
        for (int i = 0; i < Math.min(dims.size(), MAX_DIMS); i++) {
            list.append((i == 0 ? "" : ", ") + dims.get(i));
        }
        if (dims.size() > MAX_DIMS) {
            list.append(", ...");
        }
        return Component.translatable("structworkshop.cmd.locate_wrong_dim", e.meta().name(),
                level.dimension().location().toString(), list);
    }
}
