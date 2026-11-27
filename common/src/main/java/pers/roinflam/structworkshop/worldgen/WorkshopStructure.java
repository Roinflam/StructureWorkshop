package pers.roinflam.structworkshop.worldgen;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwRegistries;
import pers.roinflam.structworkshop.core.SwServices;
import pers.roinflam.structworkshop.data.WorkshopStage;

/**
 * 承载结构：jar 里只有两个（normal / late），保存的结构不进注册表，
 * 起点判定时从结构库快照里挑，逻辑全部委托给 WorldgenService。
 * 另有 64 个 substitute 为真的，不进任何结构集，留给顶替游戏内结构时借用。
 */
public final class WorkshopStructure extends Structure {
    public static final MapCodec<WorkshopStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            WorkshopStage.CODEC.fieldOf("stage").forGetter(WorkshopStructure::stage),
            Codec.BOOL.optionalFieldOf("substitute", false).forGetter(WorkshopStructure::substitute)
    ).apply(i, WorkshopStructure::new));

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> AFTER_PLACE_WARNED = ConcurrentHashMap.newKeySet();

    private final WorkshopStage stage;
    private final boolean substitute;
    @Nullable
    private volatile Holder<Structure> self;

    public WorkshopStructure(Structure.StructureSettings settings, WorkshopStage stage, boolean substitute) {
        super(settings);
        this.stage = stage;
        this.substitute = substitute;
    }

    /** 这个承载结构负责的生成时机；显式存成字段，不从 step() 反推（Forge 的结构修改器能改 step）。 */
    public WorkshopStage stage() {
        return stage;
    }

    public boolean substitute() {
        return substitute;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        if (substitute) {
            Holder<Structure> h = holder(ctx.registryAccess());
            return h.unwrapKey().isPresent() ? SubstituteResolver.find(h, ctx) : Optional.empty();
        }
        return SwServices.worldgen().findGenerationPoint(stage, ctx);
    }

    /** 顶替规则按承载结构的键查，要带键的 Holder；查到一次就记住（同一个服务端里这个对象一直在注册表里）。 */
    Holder<Structure> holder(RegistryAccess access) {
        Holder<Structure> h = self;
        if (h == null) {
            h = access.registryOrThrow(Registries.STRUCTURE).wrapAsHolder(this);
            if (h.unwrapKey().isPresent()) {
                self = h;
            }
        }
        return h;
    }

    /** 顶替让开、退回原结构时起点里是原结构的 piece，原结构放完之后的那一步（神殿的可疑的沙子、府邸的圆石底座）照它自己的做。 */
    @Override
    public void afterPlace(WorldGenLevel level, StructureManager manager, ChunkGenerator generator, RandomSource random,
                           BoundingBox box, ChunkPos chunk, PiecesContainer pieces) {
        if (!substitute || pieces.isEmpty() || pieces.pieces().get(0) instanceof WorkshopPiece) {
            return;
        }
        Structure original = SubstituteResolver.original(
                SwServices.overrides().substituteRule(holder(level.registryAccess())), level.registryAccess());
        if (original == null) {
            return;
        }
        // 起点里没记退回的是哪个原结构，只能按现在的规则查。运行中撤掉一条顶替、承载编号又分给了别的原结构时，
        // 拿到的是另一个结构的收尾，它要是按自己的 piece 类型强转就会抛出来；在这里抛出去整个服就崩了
        try {
            original.afterPlace(level, manager, generator, random, box, chunk, pieces);
        } catch (RuntimeException | LinkageError e) {
            ResourceLocation id = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(original);
            if (AFTER_PLACE_WARNED.add(String.valueOf(id))) {
                LOGGER.warn("structworkshop: skipped the finishing step of {} for a replaced structure in chunk {}",
                        id, chunk, e);
            }
        }
    }

    @Override
    public StructureType<?> type() {
        return SwRegistries.STRUCTURE.get();
    }
}
