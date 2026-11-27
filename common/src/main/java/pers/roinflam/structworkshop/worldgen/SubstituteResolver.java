package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.data.StructureEntry;
import pers.roinflam.structworkshop.data.SubstituteOverlap;
import pers.roinflam.structworkshop.overrides.SubRule;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.service.LibrarySnapshot;
import pers.roinflam.structworkshop.worldgen.LevelRegistry.LevelInfo;

/**
 * 整座顶替（设计 17.6）：承载结构被原来的结构集选中后，按自己查顶替规则，对顶替者跑判定的旋转、水平位置、高度和出界。
 * 位置由原来的集决定，群系由原版按承载结构的群系判，所以顶替者自己的间距、概率、出生点距离、avoid、overlap、
 * 维度和群系条件都不看。顶替者自己的「在世界中生成」开关也不看，一般是关着的。
 * 顶替者会压到邻近结构时照 worldgen.substituteOverlap 退回原结构或者留空（SubstituteClash）。
 */
public final class SubstituteResolver {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 顶替者编译好的样子，按条目 ID 存；库里的条目对象换了（改过参数）就重编。 */
    private static final Map<String, GenEntry> COMPILED = new ConcurrentHashMap<>();

    private SubstituteResolver() {
    }

    static void clear() {
        COMPILED.clear();
        SubstituteClash.clear();
    }

    @SuppressWarnings("unchecked")
    private static final Holder<StructureSet>[] NO_SETS = new Holder[0];

    /** 这条规则现在能不能生成：顶替者在库里、有模板、宽度一个起点管得下。 */
    @Nullable
    static GenEntry target(@Nullable SubRule rule, LibrarySnapshot lib) {
        if (rule == null) {
            return null;
        }
        StructureEntry e = lib.all().get(rule.entryId());
        if (e == null || e.template().hash().isEmpty()) {
            return null;
        }
        GenEntry g = COMPILED.get(e.id());
        if (g == null || g.src != e) {
            g = new GenEntry(e, NO_SETS, new int[0], GenEntry.BiomeFilter.ANY);
            COMPILED.put(e.id(), g);
        }
        // 分块接力靠自家网格枚举接力块，顶替出来的起点用不上
        return g.maxHorizontal > SwIds.SINGLE_START_MAX ? null : g;
    }

    /** 生成线程调。carrier 是带键的承载结构 Holder。 */
    static Optional<Structure.GenerationStub> find(Holder<Structure> carrier, Structure.GenerationContext ctx) {
        GenSnapshot snap = GenSnapshot.current();
        if (!snap.ready()) {
            return Optional.empty();
        }
        SubRule rule = SwServices.overrides().substituteRule(carrier);
        GenEntry g = target(rule, WorldgenServiceImpl.INSTANCE.library());
        if (g == null) {
            return Optional.empty();
        }
        LevelInfo li = LevelRegistry.forRandomState(ctx.randomState());
        if (li == null) {
            return Optional.empty();
        }
        GenSnapshot.DimIndex dim = snap.dim(li.dim());
        DimInfo di = dim != null ? dim.info() : li.level() != null
                ? DimInfo.of(li.level().dimensionType(), ctx.chunkGenerator().getSeaLevel()) : null;
        if (di == null) {
            return Optional.empty();
        }
        Decision d = decide(g, li.seed(), di, new NoiseTerrainSampler(ctx.chunkGenerator(), ctx.randomState(),
                ctx.heightAccessor()), ctx.chunkPos());
        if (d == null) {
            return Optional.empty();
        }
        PieceData data = d.pieceData();
        Optional<Structure.GenerationStub> stub = Optional.of(new Structure.GenerationStub(d.locatePos(), builder -> {
            MinecraftServer s = li.level() != null ? li.level().getServer() : WorldgenServiceImpl.INSTANCE.server();
            if (s != null) {
                SwServices.library().pinTemplate(s, data.hash());
            }
            if (WgSettings.logPlacements()) {
                LOGGER.info("structworkshop: {} replaced by {} at chunk [{}, {}] in {}, origin {}", rule.original(),
                        data.sid(), ctx.chunkPos().x, ctx.chunkPos().z, li.dim().location(), data.origin());
            }
            builder.addPiece(PlatformWorldgen.get().newPiece(data, d.box()));
        }));
        SubstituteOverlap mode = WgSettings.substituteOverlap();
        if (mode == SubstituteOverlap.IGNORE || SubstituteClash.probing()) {
            return stub;
        }
        Structure original = original(rule, ctx.registryAccess());
        SubstituteClash.Clash clash = SubstituteClash.check(carrier, original, d.box(), ctx, li);
        if (clash == null) {
            return stub;
        }
        boolean back = mode == SubstituteOverlap.ORIGINAL && original != null;
        if (WgSettings.logPlacements()) {
            LOGGER.info("structworkshop: {} not replaced by {} at chunk [{}, {}] in {}: would overlap {} starting at "
                            + "chunk [{}, {}]; {}", rule.original(), data.sid(), ctx.chunkPos().x, ctx.chunkPos().z,
                    li.dim().location(), clash.with(), clash.at().x, clash.at().z,
                    back ? "generating the original instead" : "generating nothing here");
        }
        if (!back) {
            return Optional.empty();
        }
        return original.findValidGenerationPoint(new Structure.GenerationContext(ctx.registryAccess(),
                ctx.chunkGenerator(), ctx.biomeSource(), ctx.randomState(), ctx.structureTemplateManager(), ctx.seed(),
                ctx.chunkPos(), ctx.heightAccessor(), ctx.validBiome()));
    }

    /** 被顶替的原结构；找不到或者原结构本身就是结构工坊的承载结构时为 null。 */
    @Nullable
    static Structure original(@Nullable SubRule rule, RegistryAccess access) {
        if (rule == null) {
            return null;
        }
        Structure s = access.registryOrThrow(Registries.STRUCTURE).get(rule.original());
        return s instanceof WorkshopStructure ? null : s;
    }

    @Nullable
    static Decision decide(GenEntry g, long seed, DimInfo di, TerrainSampler ts, ChunkPos cp) {
        Evaluator.Result r = Evaluator.evaluate(g, seed, di, ts, cp.x, cp.z, null, null, null, false);
        return r.passed() ? r.decision : null;
    }
}
