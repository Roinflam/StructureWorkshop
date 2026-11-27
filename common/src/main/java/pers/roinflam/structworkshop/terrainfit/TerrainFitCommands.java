package pers.roinflam.structworkshop.terrainfit;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import pers.roinflam.structworkshop.core.Perm;
import pers.roinflam.structworkshop.core.Replies;
import pers.roinflam.structworkshop.core.SwPermissions;

/** /sw terrain 下的子命令（DESIGN 19.10）。 */
public final class TerrainFitCommands {
    // here 里一个结构最多列这么多个 piece，村庄动辄几十个，全列会刷屏
    private static final int MAX_PIECE_LINES = 32;

    private static final SuggestionProvider<CommandSourceStack> STRUCTURES = (c, b) ->
            SharedSuggestionProvider.suggestResource(
                    c.getSource().registryAccess().registryOrThrow(Registries.STRUCTURE).keySet(), b);

    private TerrainFitCommands() {
    }

    public static void register(LiteralArgumentBuilder<CommandSourceStack> terrain, CommandBuildContext ctx) {
        terrain.then(Commands.literal("status").requires(s -> can(s, Perm.VIEW))
                .executes(TerrainFitCommands::status));
        terrain.then(Commands.literal("on").requires(s -> can(s, Perm.ADMIN)).executes(c -> toggle(c, true)));
        terrain.then(Commands.literal("off").requires(s -> can(s, Perm.ADMIN)).executes(c -> toggle(c, false)));
        terrain.then(Commands.literal("here").requires(s -> can(s, Perm.VIEW))
                .executes(TerrainFitCommands::here));
        terrain.then(Commands.literal("why").requires(s -> can(s, Perm.VIEW))
                .then(Commands.argument("id", ResourceLocationArgument.id()).suggests(STRUCTURES)
                        .executes(c -> why(c, ResourceLocationArgument.getId(c, "id")))));
    }

    private static boolean can(CommandSourceStack s, Perm p) {
        return SwPermissions.has(s, p);
    }

    private static MutableComponent tr(String key, Object... args) {
        return Component.translatable("terrainfit.cmd." + key, args);
    }

    private static Component reason(FitReason r) {
        return Component.translatable(r.langKey());
    }

    // ---- status

    private static int status(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        Replies.ok(src, tr(TerrainFitService.enabledInConfig() ? "status.enabled" : "status.disabled"));
        Replies.line(src, cutLine("status.cut_on", "status.cut_off"));
        TerrainFitSelfCheck.Result check = TerrainFitSelfCheck.result();
        Replies.line(src, check.available() ? tr("status.active")
                : tr("status.inactive", Component.translatable("terrainfit.unavailable." + check.reasonCode())));
        List<String> dims = TerrainFitConfig.readList(TerrainFitConfig.DIMENSION_BLACKLIST,
                TerrainFitConfig.DEFAULT_DIMENSION_BLACKLIST);
        Replies.line(src, tr("status.dims", dims.isEmpty() ? tr("status.dims_none")
                : Component.literal(String.join(", ", dims))));
        TerrainFitStats.Snapshot s = TerrainFitStats.snapshot();
        Replies.line(src, tr("status.chunks", s.emptyChunks() + s.busyChunks(), s.busyChunks()));
        Replies.line(src, tr("status.time", String.format(Locale.ROOT, "%.2f", s.busyAvgMillis()),
                String.format(Locale.ROOT, "%.1f", s.emptyAvgMicros())));
        Replies.line(src, tr("status.filled", s.columns(), s.blocks()));
        Replies.line(src, tr("status.cut", s.cutColumns(), s.cutBlocks()));
        Replies.line(src, tr("status.errors", s.errors()));
        return 1;
    }

    // 削高的开关和两个上限读配置文件，和总开关一个口径
    private static Component cutLine(String on, String off) {
        FitParams d = FitParams.DEFAULT;
        if (!TerrainFitConfig.read(TerrainFitConfig.CUT_ENABLED, TerrainFitConfig.CUT_DEFAULT)) {
            return tr(off);
        }
        return tr(on, TerrainFitConfig.read(TerrainFitConfig.CUT_MAX_DEPTH, d.cutDepth()),
                TerrainFitConfig.read(TerrainFitConfig.CUT_WIDTH, d.cutWidth()));
    }

    // ---- on / off

    private static int toggle(CommandContext<CommandSourceStack> c, boolean on) {
        CommandSourceStack src = c.getSource();
        if (TerrainFitService.enabledInConfig() == on) {
            Replies.ok(src, tr(on ? "already_on" : "already_off"));
            return 0;
        }
        TerrainFitService svc = TerrainFitService.active();
        if (svc == null) {
            svc = new TerrainFitService();
        }
        if (!svc.setEnabled(src.getServer(), on, src.getTextName())) {
            Replies.fail(src, tr("config_not_loaded"));
            return 0;
        }
        Replies.ok(src, tr(on ? "turned_on" : "turned_off"));
        return 1;
    }

    // ---- here

    private static int here(CommandContext<CommandSourceStack> c) {
        CommandSourceStack src = c.getSource();
        ServerLevel level = src.getLevel();
        FitRules rules = TerrainFitService.rules(src.getServer());
        if (rules == null) {
            Replies.fail(src, tr("status.no_rules"));
            return 0;
        }
        ChunkPos cp = new ChunkPos(BlockPos.containing(src.getPosition()));
        Set<StructureStart> starts = startsAround(level, cp);
        Replies.ok(src, tr("here.header", cp.x, cp.z, level.dimension().location().toString()));
        FitReason worldOff = worldReason(rules, level);
        int w = rules.params().reach();
        int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ(), x1 = x0 + 15, z1 = z0 + 15;
        Map<StructureStart, List<PieceLine>> pieces = new IdentityHashMap<>();
        TerrainFitFeature.Collected collected = null;
        if (worldOff == null && !starts.isEmpty()) {
            TerrainFitFeature.Explain explain = (st, piece, skipped) -> {
                BoundingBox b = piece.getBoundingBox();
                // 非刚性的 piece 在范围判断之前就报了，远处的不列
                if (b.maxX() < x0 - w || b.minX() > x1 + w || b.maxZ() < z0 - w || b.minZ() > z1 + w) {
                    return;
                }
                pieces.computeIfAbsent(st, k -> new ArrayList<>()).add(pieceLine(piece, skipped));
            };
            // level.getSeaLevel() 恒为 63，别的维度要问生成器
            int sea = level.getChunkSource().getGenerator().getSeaLevel();
            collected = TerrainFitFeature.collect(starts, rules, cp, sea, hover(level), explain,
                    null);
        }
        if (starts.isEmpty()) {
            Replies.line(src, tr("here.none"));
        }
        // 一片区块里常有同一种小结构的好几个起点，内容一字不差的合成一组，标个数
        Map<String, List<Component>> groups = new LinkedHashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (StructureStart st : starts) {
            FitRules.Verdict v = rules.verdict(st.getStructure());
            Component name = Component.literal(v.id() == null ? st.getStructure().getClass().getName()
                    : v.id().toString());
            FitReason r = worldOff != null ? worldOff : rules.resolve(v);
            String key = r == FitReason.OWN ? "here.structure_own"
                    : r.handled() ? "here.structure_on" : "here.structure_off";
            List<Component> block = new ArrayList<>();
            block.add(tr(key, name, reason(r)));
            StringBuilder sig = new StringBuilder(name.getString()).append('|').append(r.name());
            if (r.handled()) {
                List<PieceLine> lines = pieces.getOrDefault(st, List.of());
                for (int i = 0; i < lines.size() && i < MAX_PIECE_LINES; i++) {
                    block.add(lines.get(i).text());
                }
                if (lines.size() > MAX_PIECE_LINES) {
                    block.add(tr("here.more", lines.size() - MAX_PIECE_LINES));
                }
                lines.forEach(l -> sig.append('\n').append(l.what()).append('|').append(l.skipped()));
            }
            groups.putIfAbsent(sig.toString(), block);
            counts.merge(sig.toString(), 1, Integer::sum);
        }
        for (Map.Entry<String, List<Component>> g : groups.entrySet()) {
            List<Component> block = g.getValue();
            int n = counts.get(g.getKey());
            Replies.line(src, n > 1 ? block.get(0).copy().append(Component.literal(" ×" + n)
                    .withStyle(ChatFormatting.GRAY)) : block.get(0));
            for (int i = 1; i < block.size(); i++) {
                Replies.line(src, block.get(i));
            }
        }
        TerrainFitStats.Recent recent = TerrainFitStats.recent(level.dimension(), cp);
        if (recent != null) {
            Replies.line(src, tr("here.columns", recent.filled(), recent.cut()));
        } else if (collected == null || collected.fits().isEmpty()) {
            // 只记有结构要补的区块，记录里没有又算不出要补的，就是本来没有
            Replies.line(src, tr("here.nothing"));
        } else {
            Replies.line(src, tr("here.unknown"));
        }
        return 1;
    }

    private record PieceLine(String what, @Nullable FitReason skipped) {
        Component text() {
            Component w = Component.literal(what);
            return skipped == null ? tr("here.piece_on", w) : tr("here.piece_off", w, reason(skipped));
        }
    }

    private static PieceLine pieceLine(StructurePiece piece, @Nullable FitReason skipped) {
        ResourceLocation type = BuiltInRegistries.STRUCTURE_PIECE.getKey(piece.getType());
        BoundingBox b = piece.getBoundingBox();
        return new PieceLine((type == null ? "?" : type.getPath()) + " (" + b.minX() + ", " + b.minY()
                + ", " + b.minZ() + ") ~ (" + b.maxX() + ", " + b.maxY() + ", " + b.maxZ() + ")", skipped);
    }

    // 和地物里收起点的范围一样：本区块和四周八个区块引用到的、起点在 8 个区块以内的
    private static Set<StructureStart> startsAround(ServerLevel level, ChunkPos cp) {
        Set<StructureStart> out = new LinkedHashSet<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkAccess c = level.getChunk(cp.x + dx, cp.z + dz, ChunkStatus.STRUCTURE_REFERENCES, false);
                if (c == null) {
                    continue;
                }
                for (Map.Entry<Structure, LongSet> e : c.getAllReferences().entrySet()) {
                    LongIterator it = e.getValue().iterator();
                    while (it.hasNext()) {
                        long l = it.nextLong();
                        int sx = ChunkPos.getX(l), sz = ChunkPos.getZ(l);
                        if (Math.abs(sx - cp.x) > 8 || Math.abs(sz - cp.z) > 8) {
                            continue;
                        }
                        ChunkAccess sc = level.getChunk(sx, sz, ChunkStatus.STRUCTURE_STARTS);
                        StructureStart st = level.structureManager()
                                .getStartForStructure(SectionPos.bottomOf(sc), e.getKey(), sc);
                        if (st != null && st.isValid()) {
                            out.add(st);
                        }
                    }
                }
            }
        }
        return out;
    }

    private static TerrainFitFeature.HoverFn hover(ServerLevel level) {
        return TerrainFitFeature.noiseHover(level.dimension(), level.getChunkSource().getGenerator(), level,
                level.getChunkSource().randomState());
    }

    /** 第 1、2 条：按世界判的；都没中时为 null。 */
    @Nullable
    private static FitReason worldReason(FitRules rules, ServerLevel level) {
        if (!rules.enabled()) {
            return FitReason.GLOBAL_OFF;
        }
        if (rules.dimensionOff(level.dimension()) || level.dimensionType().hasCeiling()) {
            return FitReason.DIMENSION;
        }
        return null;
    }

    // ---- why

    private static int why(CommandContext<CommandSourceStack> c, ResourceLocation id) {
        CommandSourceStack src = c.getSource();
        ServerLevel level = src.getLevel();
        Optional<Holder.Reference<Structure>> h = src.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolder(ResourceKey.create(Registries.STRUCTURE, id));
        if (h.isEmpty()) {
            Replies.fail(src, tr("why.unknown", id.toString()));
            return 0;
        }
        FitRules rules = TerrainFitService.rules(src.getServer());
        if (rules == null) {
            Replies.fail(src, tr("status.no_rules"));
            return 0;
        }
        Replies.ok(src, tr("why.header", id.toString(), level.dimension().location().toString()));
        FitReason r = walk(src, rules, level, id, rules.verdict(h.get().value()));
        String result = r == FitReason.OWN ? "why.result_own" : r.handled() ? "why.result_on" : "why.result_off";
        if (r.handled()) {
            Replies.line(src, cutLine("why.cut_on", "why.cut_off"));
        }
        Replies.line(src, tr(result, reason(r)));
        return 1;
    }

    // 照 DESIGN 19.4 的顺序一条条列，第一条能下结论的停下
    private static FitReason walk(CommandSourceStack src, FitRules rules, ServerLevel level, ResourceLocation id,
                                  FitRules.Verdict v) {
        boolean globalOff = !rules.enabled();
        step(src, 1, globalOff);
        if (globalOff) {
            return FitReason.GLOBAL_OFF;
        }
        boolean dimOff = rules.dimensionOff(level.dimension()) || level.dimensionType().hasCeiling();
        step(src, 2, dimOff);
        if (dimOff) {
            return FitReason.DIMENSION;
        }
        if (v.id() == null) {
            return FitReason.NO_ID;
        }
        boolean own = v.reason() == FitReason.OWN;
        step(src, 3, own);
        if (own) {
            return FitReason.OWN;
        }
        FitHooks.Choice choice = FitHooks.overrides.apply(id);
        Replies.line(src, tr("why.step", 4, tr("why.step.4"), tr(switch (choice) {
            case ON -> "why.forced_on";
            case OFF -> "why.forced_off";
            default -> "why.no";
        })));
        if (choice != FitHooks.Choice.DEFAULT) {
            return choice == FitHooks.Choice.ON ? FitReason.FORCED_ON : FitReason.FORCED_OFF;
        }
        int decided = switch (v.reason()) {
            case EXCLUDED -> 5;
            case INCLUDED -> 6;
            case SKIP_TAG -> 7;
            case BURY -> 8;
            case UNDERGROUND_STEP -> 9;
            default -> 10;
        };
        for (int n = 5; n <= decided; n++) {
            step(src, n, n == decided);
        }
        return v.reason();
    }

    private static void step(CommandSourceStack src, int n, boolean hit) {
        Replies.line(src, tr("why.step", n, tr("why.step." + n), tr(hit ? "why.yes" : "why.no")));
    }
}
