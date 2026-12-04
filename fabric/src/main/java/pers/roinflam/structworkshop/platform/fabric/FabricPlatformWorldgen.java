package pers.roinflam.structworkshop.platform.fabric;

import com.mojang.logging.LogUtils;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.slf4j.Logger;
import pers.roinflam.structworkshop.core.SwIds;
import pers.roinflam.structworkshop.data.PieceData;
import pers.roinflam.structworkshop.fabric.mixin.StructureAccessor;
import pers.roinflam.structworkshop.platform.BeardHint;
import pers.roinflam.structworkshop.platform.PlatformWorldgen;
import pers.roinflam.structworkshop.worldgen.WorkshopPiece;

/**
 * Fabric 没有可改的结构信息，直接换原版 Structure.settings。换掉之后原值就取不回了，
 * 调用方（改动表的基线）必须在第一次写之前记下。
 */
public final class FabricPlatformWorldgen implements PlatformWorldgen {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** 承载自存结构的两个结构；Forge 系的 JSON 写 forge:any，Fabric 写空表，开服前换成全部群系。 */
    private static final List<ResourceKey<Structure>> HOSTS = List.of(
            ResourceKey.create(Registries.STRUCTURE, SwIds.id("normal")),
            ResourceKey.create(Registries.STRUCTURE, SwIds.id("late")));

    @Override
    public Structure.StructureSettings structureSettings(Structure structure) {
        return ((StructureAccessor) structure).structworkshop$getSettings();
    }

    @Override
    public void setStructureSettings(Structure structure, Structure.StructureSettings settings) {
        ((StructureAccessor) structure).structworkshop$setSettings(settings);
    }

    @Override
    public boolean structureSettingsWritable(List<String> missing) {
        String item = "Structure.settings (" + StructureAccessor.class.getSimpleName() + ")";
        if (!StructureAccessor.class.isAssignableFrom(Structure.class)) {
            missing.add(item + ": mixin not applied");
            return false;
        }
        try {
            Structure.StructureSettings a = settings();
            Structure.StructureSettings b = settings();
            Structure probe = new Probe(a);
            setStructureSettings(probe, b);
            if (structureSettings(probe) == b && probe.biomes() == b.biomes()) {
                return true;
            }
            missing.add("structure biomes: read back mismatch");
        } catch (Throwable e) {
            missing.add(item + ": " + e);
        }
        return false;
    }

    private static Structure.StructureSettings settings() {
        return new Structure.StructureSettings(HolderSet.direct(), Map.of(),
                GenerationStep.Decoration.SURFACE_STRUCTURES, TerrainAdjustment.NONE);
    }

    // 世界生成注册表开服后不再变，当下的全部群系就是以后的全部群系
    @Override
    public HolderSet<Biome> allBiomes(RegistryAccess access) {
        Registry<Biome> biomes = access.registryOrThrow(Registries.BIOME);
        return HolderSet.direct(biomes.holders().toList());
    }

    @Override
    public StructurePiece newPiece(Object data, BoundingBox box) {
        return new WorkshopPiece((PieceData) data, box);
    }

    @Override
    public StructurePiece readPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        return new WorkshopPiece(context, tag);
    }

    // 别的模组的部件在 Fabric 上没有统一的找平接口，走原版分支
    @Override
    @Nullable
    public BeardHint beardHint(StructurePiece piece) {
        return piece instanceof BeardHint h ? h : null;
    }

    /**
     * 开服前、建世界之前调：两个承载结构的群系换成全部群系（C.4）。要在改动表记基线和世界生成建快照之前，
     * 建世界时原版按群系缓存的「哪些结构可能出现」才会把它们算进去。
     */
    public static void widenHostBiomes(MinecraftServer server) {
        widenHostBiomes(server.registryAccess());
    }

    public static void widenHostBiomes(RegistryAccess access) {
        Optional<? extends Registry<Structure>> found = access.registry(Registries.STRUCTURE);
        if (found.isEmpty() || access.registry(Registries.BIOME).isEmpty()) {
            return;
        }
        Registry<Structure> structures = found.get();
        HolderSet<Biome> all = PlatformWorldgen.get().allBiomes(access);
        for (ResourceKey<Structure> key : HOSTS) {
            Structure s = structures.get(key);
            if (s == null) {
                LOGGER.error("structworkshop: host structure {} is missing, saved structures will not generate",
                        key.location());
                continue;
            }
            Structure.StructureSettings cur = ((StructureAccessor) s).structworkshop$getSettings();
            if (cur.biomes().size() != 0) {
                continue;
            }
            ((StructureAccessor) s).structworkshop$setSettings(new Structure.StructureSettings(all,
                    cur.spawnOverrides(), cur.step(), cur.terrainAdaptation()));
        }
    }

    /** 自检用的空结构，只为了有一个能写 settings 的对象。 */
    private static final class Probe extends Structure {
        Probe(StructureSettings settings) {
            super(settings);
        }

        @Override
        protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
            return Optional.empty();
        }

        @Override
        public StructureType<?> type() {
            throw new UnsupportedOperationException();
        }
    }
}
